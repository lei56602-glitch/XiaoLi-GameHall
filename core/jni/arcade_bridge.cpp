// SPDX-License-Identifier: GPL-2.0-or-later
// Minimal libretro frontend bridge for the separately loaded MAME 2016 core.
// The existing FCEUmm/JNI engine is not modified by this file.
#include <jni.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <dlfcn.h>
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <cstdio>
#include <cstdarg>
#include <iterator>
#include <cstring>
#include <deque>
#include <fstream>
#include <mutex>
#include <string>
#include <vector>
#include "libretro.h"

#define ALOGI(...) __android_log_print(ANDROID_LOG_INFO, "XiaoLiArcade", __VA_ARGS__)
#define ALOGE(...) __android_log_print(ANDROID_LOG_ERROR, "XiaoLiArcade", __VA_ARGS__)

namespace {
using set_environment_t = void (*)(retro_environment_t);
using set_video_t = void (*)(retro_video_refresh_t);
using set_audio_t = void (*)(retro_audio_sample_t);
using set_audio_batch_t = void (*)(retro_audio_sample_batch_t);
using set_input_poll_t = void (*)(retro_input_poll_t);
using set_input_state_t = void (*)(retro_input_state_t);
using api_version_t = unsigned (*)();
using init_t = void (*)();
using deinit_t = void (*)();
using load_game_t = bool (*)(const retro_game_info*);
using unload_game_t = void (*)();
using run_t = void (*)();
using reset_t = void (*)();
using get_av_info_t = void (*)(retro_system_av_info*);
using serialize_size_t = size_t (*)();
using serialize_t = bool (*)(void*, size_t);
using unserialize_t = bool (*)(const void*, size_t);
using set_controller_t = void (*)(unsigned, unsigned);

void* g_core = nullptr;
set_environment_t p_set_environment = nullptr;
set_video_t p_set_video = nullptr;
set_audio_t p_set_audio = nullptr;
set_audio_batch_t p_set_audio_batch = nullptr;
set_input_poll_t p_set_input_poll = nullptr;
set_input_state_t p_set_input_state = nullptr;
api_version_t p_api_version = nullptr;
init_t p_init = nullptr;
deinit_t p_deinit = nullptr;
load_game_t p_load_game = nullptr;
unload_game_t p_unload_game = nullptr;
run_t p_run = nullptr;
reset_t p_reset = nullptr;
get_av_info_t p_get_av_info = nullptr;
serialize_size_t p_serialize_size = nullptr;
serialize_t p_serialize = nullptr;
unserialize_t p_unserialize = nullptr;
set_controller_t p_set_controller = nullptr;

std::string g_system_dir;
std::string g_content_dir;
std::string g_save_dir;
std::string g_error;
std::string g_diagnostic_path;
std::string g_diagnostic_log_path;
bool g_first_frame_logged = false;
std::atomic<uint64_t> g_run_frame_count{0};
std::atomic<uint64_t> g_video_callback_count{0};

void diagnostic_stage(const char* stage) {
    if (!g_diagnostic_path.empty()) {
        std::ofstream out(g_diagnostic_path, std::ios::trunc);
        if (out) out << stage << "\n";
    }
    __android_log_print(ANDROID_LOG_INFO, "XiaoLiArcade", "STAGE: %s", stage);
}

void diagnostic_log(const char* message) {
    if (g_diagnostic_log_path.empty()) return;
    std::ofstream out(g_diagnostic_log_path, std::ios::app);
    if (out) out << "[NATIVE] " << message << "\n";
}
std::atomic<int> g_pad{0};
std::atomic<int> g_pixel_format{RETRO_PIXEL_FORMAT_XRGB8888};
std::atomic<int> g_width{640};
std::atomic<int> g_height{480};
std::atomic<int> g_sample_rate{48000};
std::mutex g_audio_mutex;
std::deque<int16_t> g_audio;
std::mutex g_frame_mutex;
std::vector<uint32_t> g_frame;
std::mutex g_window_mutex;
ANativeWindow* g_window = nullptr;
bool g_game_loaded = false;
bool g_core_initialized = false;

template <typename T>
bool symbol(T& target, const char* name) {
    target = reinterpret_cast<T>(dlsym(g_core, name));
    if (!target) {
        g_error = std::string("街机核心缺少接口：") + name;
        return false;
    }
    return true;
}

void draw_surface(const std::vector<uint32_t>& pixels, unsigned width, unsigned height) {
    std::lock_guard<std::mutex> lock(g_window_mutex);
    if (!g_window || pixels.empty() || width == 0 || height == 0) return;
    ANativeWindow_Buffer buffer{};
    if (ANativeWindow_lock(g_window, &buffer, nullptr) != 0) return;
    const int dstW = buffer.width;
    const int dstH = buffer.height;
    const float scale = std::min(static_cast<float>(dstW) / width, static_cast<float>(dstH) / height);
    const int drawW = std::max(1, static_cast<int>(width * scale));
    const int drawH = std::max(1, static_cast<int>(height * scale));
    const int left = (dstW - drawW) / 2;
    const int top = (dstH - drawH) / 2;
    if (buffer.format == WINDOW_FORMAT_RGB_565) {
        auto* base = static_cast<uint16_t*>(buffer.bits);
        for (int y = 0; y < dstH; ++y) {
            auto* row = base + y * buffer.stride;
            std::fill(row, row + dstW, static_cast<uint16_t>(0));
        }
        for (int y = 0; y < drawH; ++y) {
            const unsigned sy = std::min(height - 1, static_cast<unsigned>(y / scale));
            auto* row = base + (top + y) * buffer.stride + left;
            for (int x = 0; x < drawW; ++x) {
                const unsigned sx = std::min(width - 1, static_cast<unsigned>(x / scale));
                const uint32_t c = pixels[sy * width + sx];
                row[x] = static_cast<uint16_t>(((c >> 19) & 0x1f) << 11 | ((c >> 10) & 0x3f) << 5 | ((c >> 3) & 0x1f));
            }
        }
    } else {
        auto* base = static_cast<uint8_t*>(buffer.bits);
        for (int y = 0; y < dstH; ++y) {
            auto* row = reinterpret_cast<uint32_t*>(base + y * buffer.stride * 4);
            std::fill(row, row + dstW, 0xff000000u);
        }
        for (int y = 0; y < drawH; ++y) {
            const unsigned sy = std::min(height - 1, static_cast<unsigned>(y / scale));
            auto* row = base + (top + y) * buffer.stride * 4 + left * 4;
            for (int x = 0; x < drawW; ++x) {
                const unsigned sx = std::min(width - 1, static_cast<unsigned>(x / scale));
                const uint32_t c = pixels[sy * width + sx];
                row[x * 4 + 0] = static_cast<uint8_t>((c >> 16) & 0xff);
                row[x * 4 + 1] = static_cast<uint8_t>((c >> 8) & 0xff);
                row[x * 4 + 2] = static_cast<uint8_t>(c & 0xff);
                row[x * 4 + 3] = 0xff;
            }
        }
    }
    ANativeWindow_unlockAndPost(g_window);
}

void video_refresh(const void* data, unsigned width, unsigned height, size_t pitch) {
    if (!data || width == 0 || height == 0 || width > 4096 || height > 4096) return;
    std::vector<uint32_t> frame(static_cast<size_t>(width) * height);
    const auto format = g_pixel_format.load();
    const auto* bytes = static_cast<const uint8_t*>(data);
    for (unsigned y = 0; y < height; ++y) {
        const auto* row = bytes + static_cast<size_t>(y) * pitch;
        for (unsigned x = 0; x < width; ++x) {
            uint32_t argb = 0xff000000u;
            if (format == RETRO_PIXEL_FORMAT_XRGB8888) {
                uint32_t value;
                std::memcpy(&value, row + x * 4, sizeof(value));
                argb |= value & 0x00ffffffu;
            } else if (format == RETRO_PIXEL_FORMAT_RGB565) {
                uint16_t value;
                std::memcpy(&value, row + x * 2, sizeof(value));
                const uint32_t r = (value >> 11) & 0x1f;
                const uint32_t g = (value >> 5) & 0x3f;
                const uint32_t b = value & 0x1f;
                argb |= ((r * 255 / 31) << 16) | ((g * 255 / 63) << 8) | (b * 255 / 31);
            } else {
                uint16_t value;
                std::memcpy(&value, row + x * 2, sizeof(value));
                const uint32_t r = (value >> 10) & 0x1f;
                const uint32_t g = (value >> 5) & 0x1f;
                const uint32_t b = value & 0x1f;
                argb |= ((r * 255 / 31) << 16) | ((g * 255 / 31) << 8) | (b * 255 / 31);
            }
            frame[static_cast<size_t>(y) * width + x] = argb;
        }
    }
    g_width.store(static_cast<int>(width));
    g_height.store(static_cast<int>(height));
    {
        std::lock_guard<std::mutex> lock(g_frame_mutex);
        g_frame.swap(frame);
    }
    const uint64_t videoCount = g_video_callback_count.fetch_add(1) + 1;
    if (videoCount % 60 == 0) {
        char stage[128];
        std::snprintf(stage, sizeof(stage), "native: video callback %llu converted; entering ANativeWindow draw", static_cast<unsigned long long>(videoCount));
        diagnostic_stage(stage);
    }
    draw_surface(g_frame, width, height);
    if (videoCount % 60 == 0) {
        char stage[128];
        std::snprintf(stage, sizeof(stage), "native: video callback %llu draw returned", static_cast<unsigned long long>(videoCount));
        diagnostic_stage(stage);
    }
}

void audio_sample(int16_t left, int16_t right) {
    std::lock_guard<std::mutex> lock(g_audio_mutex);
    constexpr size_t maxSamples = 65536;
    if (g_audio.size() >= maxSamples) {
        g_audio.pop_front();
        g_audio.pop_front();
    }
    g_audio.push_back(left);
    g_audio.push_back(right);
}

size_t audio_sample_batch(const int16_t* data, size_t frames) {
    if (!data) return 0;
    std::lock_guard<std::mutex> lock(g_audio_mutex);
    constexpr size_t maxSamples = 65536;
    const size_t samples = frames * 2;
    if (samples >= maxSamples) {
        g_audio.clear();
        data += samples - maxSamples;
        frames = maxSamples / 2;
    } else {
        while (g_audio.size() + samples > maxSamples) {
            g_audio.pop_front();
            g_audio.pop_front();
        }
    }
    for (size_t i = 0; i < frames * 2; ++i) g_audio.push_back(data[i]);
    return frames;
}

void input_poll() {}

int16_t input_state(unsigned port, unsigned device, unsigned, unsigned id) {
    if (port != 0 || (device & RETRO_DEVICE_MASK) != RETRO_DEVICE_JOYPAD) return 0;
    const int pad = g_pad.load();
    switch (id) {
        case RETRO_DEVICE_ID_JOYPAD_A: return (pad & 0x02) ? 1 : 0; // on-screen A
        case RETRO_DEVICE_ID_JOYPAD_B: return (pad & 0x01) ? 1 : 0; // on-screen B
        case RETRO_DEVICE_ID_JOYPAD_X: return (pad & 0x02) ? 1 : 0; // C single-fire
        case RETRO_DEVICE_ID_JOYPAD_Y: return (pad & 0x01) ? 1 : 0; // D single-jump
        case RETRO_DEVICE_ID_JOYPAD_SELECT: return (pad & 0x04) ? 1 : 0;
        case RETRO_DEVICE_ID_JOYPAD_START: return (pad & 0x08) ? 1 : 0;
        case RETRO_DEVICE_ID_JOYPAD_UP: return (pad & 0x10) ? 1 : 0;
        case RETRO_DEVICE_ID_JOYPAD_DOWN: return (pad & 0x20) ? 1 : 0;
        case RETRO_DEVICE_ID_JOYPAD_LEFT: return (pad & 0x40) ? 1 : 0;
        case RETRO_DEVICE_ID_JOYPAD_RIGHT: return (pad & 0x80) ? 1 : 0;
        case RETRO_DEVICE_ID_JOYPAD_L: return (pad & 0x04) ? 1 : 0;
        case RETRO_DEVICE_ID_JOYPAD_R: return (pad & 0x08) ? 1 : 0;
        default: return 0;
    }
}

void core_log(enum retro_log_level level, const char* format, ...) {
    int priority = ANDROID_LOG_INFO;
    if (level == RETRO_LOG_ERROR) priority = ANDROID_LOG_ERROR;
    else if (level == RETRO_LOG_WARN) priority = ANDROID_LOG_WARN;
    va_list args;
    va_start(args, format);
    char message[1024]{};
    vsnprintf(message, sizeof(message), format, args);
    va_end(args);
    __android_log_print(priority, "MAME2016", "%s", message);
    diagnostic_log(message);
    if (level == RETRO_LOG_ERROR && g_error.empty()) {
        g_error = std::string("MAME 核心错误：") + message;
    }
}

bool environment(unsigned command, void* data) {
    switch (command) {
        case RETRO_ENVIRONMENT_GET_CAN_DUPE:
            if (data) *static_cast<bool*>(data) = true;
            return true;
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
            if (!data) return false;
            g_pixel_format.store(*static_cast<retro_pixel_format*>(data));
            return true;
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
            if (data) *static_cast<const char**>(data) = g_system_dir.c_str();
            return true;
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
            if (data) *static_cast<const char**>(data) = g_save_dir.c_str();
            return true;
        case RETRO_ENVIRONMENT_GET_CONTENT_DIRECTORY:
            if (data) *static_cast<const char**>(data) = g_content_dir.c_str();
            return true;
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
            if (data) static_cast<retro_log_callback*>(data)->log = core_log;
            return true;
        case RETRO_ENVIRONMENT_GET_VARIABLE:
            if (data) static_cast<retro_variable*>(data)->value = nullptr;
            return false;
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
            if (data) *static_cast<bool*>(data) = false;
            return true;
        case RETRO_ENVIRONMENT_SET_VARIABLES:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_INTL:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2:
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL:
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:
        case RETRO_ENVIRONMENT_SET_MESSAGE:
        case RETRO_ENVIRONMENT_SET_MESSAGE_EXT:
        case RETRO_ENVIRONMENT_SET_GEOMETRY:
        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO:
        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL:
        case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME:
        case RETRO_ENVIRONMENT_SET_ROTATION:
        case RETRO_ENVIRONMENT_SET_MEMORY_MAPS:
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_INTERFACE:
            return true;
        case RETRO_ENVIRONMENT_GET_LANGUAGE:
            if (data) *static_cast<unsigned*>(data) = RETRO_LANGUAGE_ENGLISH;
            return true;
        default:
            return false;
    }
}

void close_core() {
    if (g_game_loaded && p_unload_game) p_unload_game();
    g_game_loaded = false;
    if (g_core_initialized && p_deinit) p_deinit();
    g_core_initialized = false;
    if (g_core) dlclose(g_core);
    g_core = nullptr;
    p_set_environment = nullptr; p_set_video = nullptr; p_set_audio = nullptr;
    p_set_audio_batch = nullptr; p_set_input_poll = nullptr; p_set_input_state = nullptr;
    p_api_version = nullptr; p_init = nullptr; p_deinit = nullptr; p_load_game = nullptr;
    p_unload_game = nullptr; p_run = nullptr; p_reset = nullptr; p_get_av_info = nullptr;
    p_serialize_size = nullptr; p_serialize = nullptr; p_unserialize = nullptr; p_set_controller = nullptr;
    std::lock_guard<std::mutex> lock(g_audio_mutex);
    g_audio.clear();
}

bool load_core(const std::string& corePath, const std::string& romPath,
               const std::string& systemDir, const std::string& saveDir) {
    close_core();
    g_error.clear();
    g_first_frame_logged = false;
    g_run_frame_count.store(0);
    g_video_callback_count.store(0);
    diagnostic_stage("native: dlopen MAME shared core");
    g_system_dir = systemDir;
    const size_t contentSlash = romPath.find_last_of('/');
    g_content_dir = contentSlash == std::string::npos ? systemDir : romPath.substr(0, contentSlash);
    g_save_dir = saveDir;
    ALOGI("MAME platform system directory: %s", g_system_dir.c_str());
    ALOGI("MAME content/ROM directory: %s", g_content_dir.c_str());
    diagnostic_log(("PLATFORM_SYSTEM_DIRECTORY: " + g_system_dir).c_str());
    diagnostic_log(("CONTENT_ROM_DIRECTORY: " + g_content_dir).c_str());
    g_pad.store(0);
    g_pixel_format.store(RETRO_PIXEL_FORMAT_XRGB8888);
    g_core = dlopen(corePath.c_str(), RTLD_NOW | RTLD_LOCAL);
    if (!g_core) {
        const char* loaderError = dlerror();
        g_error = std::string("无法加载街机核心：") + (loaderError ? loaderError : "dlopen error");
        return false;
    }
    diagnostic_stage("native: resolve libretro symbols");
    bool ok = symbol(p_set_environment, "retro_set_environment") &&
        symbol(p_set_video, "retro_set_video_refresh") &&
        symbol(p_set_audio, "retro_set_audio_sample") &&
        symbol(p_set_audio_batch, "retro_set_audio_sample_batch") &&
        symbol(p_set_input_poll, "retro_set_input_poll") &&
        symbol(p_set_input_state, "retro_set_input_state") &&
        symbol(p_api_version, "retro_api_version") &&
        symbol(p_init, "retro_init") &&
        symbol(p_deinit, "retro_deinit") &&
        symbol(p_load_game, "retro_load_game") &&
        symbol(p_unload_game, "retro_unload_game") &&
        symbol(p_run, "retro_run") &&
        symbol(p_reset, "retro_reset") &&
        symbol(p_serialize_size, "retro_serialize_size") &&
        symbol(p_serialize, "retro_serialize") &&
        symbol(p_unserialize, "retro_unserialize");
    if (!ok) { close_core(); return false; }
    if (p_api_version() != RETRO_API_VERSION) {
        g_error = "街机核心 libretro API 版本不兼容";
        close_core();
        return false;
    }
    p_set_environment(environment);
    p_set_video(video_refresh);
    p_set_audio(audio_sample);
    p_set_audio_batch(audio_sample_batch);
    p_set_input_poll(input_poll);
    p_set_input_state(input_state);
    if (dlsym(g_core, "retro_set_controller_port_device")) {
        p_set_controller = reinterpret_cast<set_controller_t>(dlsym(g_core, "retro_set_controller_port_device"));
        p_set_controller(0, RETRO_DEVICE_JOYPAD);
    }
    diagnostic_stage("native: entering retro_init");
    p_init();
    g_core_initialized = true;
    diagnostic_stage("native: retro_init returned; entering retro_load_game");
    retro_game_info info{};
    info.path = romPath.c_str();
    if (!p_load_game(&info)) {
        if (g_error.empty()) {
            g_error = "MAME 核心拒绝加载该 ROM。请核对 ROMset 版本、父 ROM 依赖及 BIOS 文件。";
        }
        ALOGE("retro_load_game failed: %s", g_error.c_str());
        close_core();
        return false;
    }
    g_game_loaded = true;
    diagnostic_stage("native: retro_load_game returned success; querying AV info");
    if (dlsym(g_core, "retro_get_system_av_info")) {
        p_get_av_info = reinterpret_cast<get_av_info_t>(dlsym(g_core, "retro_get_system_av_info"));
        retro_system_av_info av{};
        p_get_av_info(&av);
        if (av.timing.sample_rate >= 8000.0 && av.timing.sample_rate <= 192000.0)
            g_sample_rate.store(static_cast<int>(av.timing.sample_rate));
        if (av.geometry.base_width > 0 && av.geometry.base_width < 4096) g_width.store(static_cast<int>(av.geometry.base_width));
        if (av.geometry.base_height > 0 && av.geometry.base_height < 4096) g_height.store(static_cast<int>(av.geometry.base_height));
    }
    diagnostic_stage("native: core initialization complete; first retro_run pending");
    ALOGI("MAME 2016 loaded %s", romPath.c_str());
    return true;
}

std::string jstring_to_string(JNIEnv* env, jstring value) {
    if (!value) return {};
    const char* chars = env->GetStringUTFChars(value, nullptr);
    std::string result = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(value, chars);
    return result;
}
} // namespace

extern "C" {
JNIEXPORT void JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_setDiagnosticPath(JNIEnv* env, jobject, jstring path) {
    g_diagnostic_path = jstring_to_string(env, path);
    g_diagnostic_log_path = g_diagnostic_path;
    const auto dot = g_diagnostic_log_path.find_last_of('.');
    if (dot != std::string::npos) g_diagnostic_log_path.replace(dot, std::string::npos, ".log");
    diagnostic_stage("native: diagnostic path configured");
}

JNIEXPORT jboolean JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_loadCore(JNIEnv* env, jobject, jstring corePath,
        jstring romPath, jstring systemDir, jstring saveDir) {
    const bool ok = load_core(jstring_to_string(env, corePath), jstring_to_string(env, romPath),
                              jstring_to_string(env, systemDir), jstring_to_string(env, saveDir));
    return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_unload(JNIEnv*, jobject) { close_core(); }

JNIEXPORT void JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_runFrame(JNIEnv*, jobject) {
    if (g_game_loaded && p_run) {
        const uint64_t frame = g_run_frame_count.fetch_add(1) + 1;
        if (!g_first_frame_logged) diagnostic_stage("native: entering first retro_run");
        if (frame % 60 == 1 && frame > 1) {
            char stage[128];
            std::snprintf(stage, sizeof(stage), "native: entering retro_run frame %llu", static_cast<unsigned long long>(frame));
            diagnostic_stage(stage);
        }
        p_run();
        if (!g_first_frame_logged) { g_first_frame_logged = true; diagnostic_stage("native: first retro_run returned"); }
        if (frame % 60 == 0) {
            char stage[128];
            std::snprintf(stage, sizeof(stage), "native: retro_run frame %llu returned", static_cast<unsigned long long>(frame));
            diagnostic_stage(stage);
        }
    }
}

JNIEXPORT void JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_reset(JNIEnv*, jobject) {
    if (g_game_loaded && p_reset) p_reset();
}

JNIEXPORT void JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_setPad1(JNIEnv*, jobject, jint bits) {
    g_pad.store(bits);
}

JNIEXPORT jint JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_readAudio(JNIEnv* env, jobject, jshortArray output) {
    if (!output) return 0;
    const jsize capacity = env->GetArrayLength(output);
    if (capacity < 2) return 0;
    jshort* dst = env->GetShortArrayElements(output, nullptr);
    if (!dst) return 0;
    int frames = 0;
    {
        std::lock_guard<std::mutex> lock(g_audio_mutex);
        const size_t count = std::min(static_cast<size_t>(capacity), g_audio.size()) & ~static_cast<size_t>(1);
        for (size_t i = 0; i < count; ++i) { dst[i] = g_audio.front(); g_audio.pop_front(); }
        frames = static_cast<int>(count / 2);
    }
    env->ReleaseShortArrayElements(output, dst, 0);
    return frames;
}

JNIEXPORT jint JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_audioSampleRate(JNIEnv*, jobject) {
    return g_sample_rate.load();
}

JNIEXPORT void JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_setSurface(JNIEnv* env, jobject, jobject surface) {
    ANativeWindow* next = surface ? ANativeWindow_fromSurface(env, surface) : nullptr;
    std::lock_guard<std::mutex> lock(g_window_mutex);
    if (g_window) ANativeWindow_release(g_window);
    g_window = next;
    if (g_window) ANativeWindow_setBuffersGeometry(g_window, 0, 0, WINDOW_FORMAT_RGBA_8888);
}

JNIEXPORT jboolean JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_saveState(JNIEnv* env, jobject, jstring path) {
    if (!g_game_loaded || !p_serialize_size || !p_serialize) return JNI_FALSE;
    const size_t size = p_serialize_size();
    if (size == 0 || size > 128u * 1024u * 1024u) return JNI_FALSE;
    std::vector<uint8_t> state(size);
    if (!p_serialize(state.data(), state.size())) return JNI_FALSE;
    std::ofstream output(jstring_to_string(env, path), std::ios::binary | std::ios::trunc);
    if (!output) return JNI_FALSE;
    output.write(reinterpret_cast<const char*>(state.data()), static_cast<std::streamsize>(state.size()));
    return output.good() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_loadState(JNIEnv* env, jobject, jstring path) {
    if (!g_game_loaded || !p_unserialize) return JNI_FALSE;
    std::ifstream input(jstring_to_string(env, path), std::ios::binary);
    if (!input) return JNI_FALSE;
    std::vector<uint8_t> state((std::istreambuf_iterator<char>(input)), std::istreambuf_iterator<char>());
    if (state.empty() || state.size() > 128u * 1024u * 1024u) return JNI_FALSE;
    return p_unserialize(state.data(), state.size()) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_videoWidth(JNIEnv*, jobject) { return g_width.load(); }

JNIEXPORT jint JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_videoHeight(JNIEnv*, jobject) { return g_height.load(); }

JNIEXPORT jstring JNICALL
Java_com_leixiaoli_gamehall_core_jni_ArcadeNative_lastError(JNIEnv* env, jobject) {
    return env->NewStringUTF(g_error.c_str());
}
}
