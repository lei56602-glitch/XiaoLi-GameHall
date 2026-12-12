// SPDX-License-Identifier: MIT
// libretro frontend that drives the FCEUmm core.
//
// Features:
//   * Hardware-accelerated rendering via ANativeWindow (SurfaceView)
//   * Core options variable system (NTSC filter, aspect ratio, palette, etc.)
//   * 256x240 ARGB frame buffer for fallback Bitmap rendering
//   * Lock-free-ish stereo audio ring buffer
//   * Controller state + save-state serialization
//
// All retro_* calls happen on a single emulation thread (see NesEngine in
// Kotlin), so no extra internal locking is needed around the core itself.
// The frame and audio buffers are mutex-guarded because the UI / AudioTrack
// threads read them concurrently.

#include "rom_loader.h"
#include "hqx/hqx.h"
#include "gles_renderer.h"

#include <libretro.h>
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>

#include <atomic>
#include <algorithm>
#include <cctype>
#include <cmath>
#include <cstdarg>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <map>
#include <mutex>
#include <string>
#include <vector>

#define TAG "nescore-rom"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace nescore::rom {

// NES internal resolution.
static constexpr int kNesW = 256;
static constexpr int kNesH = 240;

// ---------------------------------------------------------------------------
// State
// ---------------------------------------------------------------------------
static bool s_loaded = false;
static int  s_sampleRate = 0;
static int  s_region = 0;
static double s_frameRate = 60.0988;
static std::string s_systemDir;
static std::string s_saveDir;
static std::string s_coreMessage;  // last message from the core (e.g. FDS BIOS missing)

// Frame buffer (ARGB, 0xAARRGGBB). Written by video_cb, read by
// copyFramebufferARGB. Also used as the source for ANativeWindow blitting.
static std::mutex s_frameMtx;
static uint32_t s_frame[kNesW * kNesH];
static std::atomic<bool> s_newFrame{false};

// Current video dimensions from the core (may change with NTSC filter etc.)
static unsigned s_videoW = kNesW;
static unsigned s_videoH = kNesH;

// Controller bits (see setControllerInput layout).
static std::atomic<uint16_t> s_pad1{0};
static std::atomic<uint16_t> s_pad2{0};

// FDS game detection (for logging only — the disk is auto-inserted
// by FDSInit() during PowerNES(), so no manual R button press is needed).
static std::atomic<bool> s_isFdsGame{false};

// Video filter type:
//   0=none, 1=scanline, 2=crt, 3=dot, 4=xbr, 5=hq2x, 6=hq4x, 7=xbr+dot,
//   8=4xbr, 9=4xbr+dot, 10=hq4x+dot
static std::atomic<int> s_videoFilter{0};
static std::atomic<int> s_videoLayoutMode{0}; // 0=contain 4:3, 1=stretch, 2=cover
static std::atomic<float> s_videoZoom{1.0f};
static std::atomic<float> s_videoOffsetX{0.0f};
static std::atomic<float> s_videoOffsetY{0.0f};

// 2x upscale buffer for XBR/HQ2X (256x240 → 512x480)
static uint32_t s_xbrBuffer[kNesW * 2 * kNesH * 2];

// Intermediate buffer for 4xBR cascade pass 1 (256x240 → 512x480)
static uint32_t s_xbrMidBuffer[kNesW * 2 * kNesH * 2];

// 4x upscale buffer for HQ4X/4xBR (256x240 → 1024x960)
static uint32_t s_hq4xBuffer[kNesW * 4 * kNesH * 4];

// Audio ring buffer: interleaved stereo int16 samples.
static constexpr size_t kAudioCap = 1u << 15; // 32768 samples (~0.37s @44.1k stereo)
static int16_t s_audioRing[kAudioCap];
static size_t  s_audioWrite = 0;
static size_t  s_audioRead  = 0;
static size_t  s_audioCount = 0;
static std::mutex s_audioMtx;

// ---------------------------------------------------------------------------
// ANativeWindow — hardware-accelerated direct surface rendering
// ---------------------------------------------------------------------------
static ANativeWindow* s_window = nullptr;
static std::mutex s_windowMtx;

// ---------------------------------------------------------------------------
// Core options — key/value map served to the core via GET_VARIABLE
// ---------------------------------------------------------------------------
static std::mutex s_optMtx;
static std::map<std::string, std::string> s_options;
static std::atomic<bool> s_optionsChanged{false};

// Initialize FCEUmm core options with sensible defaults.
// Values MUST match FCEUmm's libretro_core_options.h defaults exactly.
// Audio options (sndquality, sndlowpass, sndvolume, sndrate_hint) are
// intentionally NOT set here — when the core calls GET_VARIABLE for a key
// that doesn't exist in our map, our callback returns false and the core
// falls back to its own built-in defaults from option_defs[]. This ensures
// audio always uses FCEUmm's native defaults without any frontend interference.
static void initDefaultOptions() {
    // --- System ---
    s_options["fceumm_region"]                  = "Auto";
    s_options["fceumm_game_genie"]              = "disabled";
    s_options["fceumm_show_adv_system_options"]  = "disabled";

    // --- Video ---
    s_options["fceumm_ntsc_filter"]             = "disabled";
    s_options["fceumm_palette"]                 = "default";
    s_options["fceumm_aspect"]                  = "8:7 PAR";
    s_options["fceumm_overscan_h_left"]         = "0";
    s_options["fceumm_overscan_h_right"]        = "0";
    s_options["fceumm_overscan_v_top"]          = "0";
    s_options["fceumm_overscan_v_bottom"]       = "0";

    // --- Audio (NOT set — let FCEUmm use its built-in defaults) ---
    // fceumm_sndrate_hint   default = "Auto"
    // fceumm_sndquality     default = "Low"
    // fceumm_sndlowpass     default = "disabled"
    // fceumm_sndvolume      default = "7" (70%)
    // fceumm_show_adv_sound_options default = "disabled"
    s_options["fceumm_show_adv_sound_options"]  = "disabled";

    // --- Input ---
    s_options["fceumm_turbo_enable"]            = "None";
    s_options["fceumm_turbo_delay"]             = "3";

    // --- Hacks ---
    s_options["fceumm_overclocking"]            = "disabled";
    s_options["fceumm_nospritelimit"]           = "disabled";

    // --- Other (matched from libretro_core_options.h) ---
    s_options["fceumm_show_crosshair"]          = "enabled";
    s_options["fceumm_aspect_orient"]           = "horizontal";
    s_options["fceumm_su_swap"]                 = "disabled";
    s_options["fceumm_disable_swap"]            = "disabled";
}

// ---------------------------------------------------------------------------
// libretro callbacks
// ---------------------------------------------------------------------------
static void libretroLog(retro_log_level level, const char* fmt, ...) {
    int prio = ANDROID_LOG_INFO;
    switch (level) {
        case RETRO_LOG_ERROR: prio = ANDROID_LOG_ERROR; break;
        case RETRO_LOG_WARN:  prio = ANDROID_LOG_WARN;  break;
        case RETRO_LOG_DEBUG: prio = ANDROID_LOG_DEBUG; break;
        default: break;
    }
    va_list ap;
    va_start(ap, fmt);
    __android_log_vprint(prio, "fceumm", fmt, ap);
    va_end(ap);
}

static bool cb_environment(unsigned cmd, void* data) {
    switch (cmd) {
        case RETRO_ENVIRONMENT_GET_CAN_DUPE:
            if (data) *static_cast<bool*>(data) = true;
            return true;

        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT:
            // Accept the core's request (XRGB8888 with FRONTEND_SUPPORTS_RGB888).
            return true;

        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE:
            if (data) {
                auto* log = static_cast<retro_log_callback*>(data);
                log->log = libretroLog;
            }
            return true;

        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY:
            if (data) *static_cast<const char**>(data) = s_systemDir.c_str();
            LOGI("GET_SYSTEM_DIRECTORY -> %s", s_systemDir.c_str());
            return !s_systemDir.empty();

        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY:
            if (data) *static_cast<const char**>(data) = s_saveDir.c_str();
            return !s_saveDir.empty();

        case RETRO_ENVIRONMENT_GET_CONTENT_DIRECTORY:
            if (data) *static_cast<const char**>(data) = s_systemDir.c_str();
            return !s_systemDir.empty();

        // The core registers these; we accept.
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS:
        case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO:
        case RETRO_ENVIRONMENT_SET_CONTENT_INFO_OVERRIDE:
        case RETRO_ENVIRONMENT_SET_VARIABLES:
            return true;

        case RETRO_ENVIRONMENT_SET_MESSAGE: {
            // Capture core messages (e.g. "FDS BIOS image missing") for error reporting
            if (data) {
                auto* msg = static_cast<const retro_message*>(data);
                if (msg && msg->msg) {
                    s_coreMessage = msg->msg;
                    LOGE("Core message: %s", msg->msg);
                }
            }
            return true;
        }

        case RETRO_ENVIRONMENT_GET_VARIABLE: {
            if (!data) return false;
            auto* var = static_cast<retro_variable*>(data);
            if (!var->key) return false;
            std::lock_guard<std::mutex> lk(s_optMtx);
            auto it = s_options.find(var->key);
            if (it != s_options.end()) {
                var->value = it->second.c_str();
                return true;
            }
            return false;
        }

        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE:
            if (data) {
                *static_cast<bool*>(data) = s_optionsChanged.exchange(false,
                    std::memory_order_acq_rel);
            }
            return true;

        // FDS BIOS loading uses filestream_open(), which falls back to
        // retro_vfs_file_open_impl() (from vfs_implementation.c, compiled in)
        // when no VFS interface is provided. This fallback works correctly on
        // Android for standard filesystem paths, so we don't need to provide
        // a VFS interface — returning false lets the core use the fallback.
        case RETRO_ENVIRONMENT_GET_VFS_INTERFACE:
            return false;

        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS:
            return false; // we answer per-button input_state queries

        case RETRO_ENVIRONMENT_SET_MEMORY_MAPS:
            return false;

        default:
            return false;
    }
}

// Blit a row of XRGB8888 pixels to the ANativeWindow buffer (ARGB_8888).
// On Android, ANativeWindow buffers with format WINDOW_FORMAT_RGBA_8888 or
// WINDOW_FORMAT_RGBX_8888 store pixels as RGBA in memory. We need to convert
// XRGB (0xXXRRGGBB) to RGBA (0xRRGGBBAA or 0xRRGGBBXX).
static inline uint32_t xrgbToRgba(uint32_t px) {
    // XRGB8888: 0xXXRRGGBB -> RGBA8888: 0xRRGGBBAA (alpha = 0xFF)
    return ((px & 0x00FFFFFF) << 8) | 0x000000FFu;
}

static void blitToSurface(const uint32_t* src, unsigned w, unsigned h, size_t srcStride) {
    std::lock_guard<std::mutex> lk(s_windowMtx);
    if (!s_window || !src || w == 0 || h == 0) return;

    ANativeWindow_Buffer buf{};
    if (ANativeWindow_lock(s_window, &buf, nullptr) != 0) return;
    const int dstW = buf.width;
    const int dstH = buf.height;
    if (dstW <= 0 || dstH <= 0) {
        ANativeWindow_unlockAndPost(s_window);
        return;
    }

    const int filter = s_videoFilter.load(std::memory_order_relaxed);
    const int mode = s_videoLayoutMode.load(std::memory_order_relaxed);
    const float zoom = std::clamp(s_videoZoom.load(std::memory_order_relaxed), 0.5f, 2.0f);
    const float targetAspect = 4.0f / 3.0f;
    const float viewAspect = static_cast<float>(dstW) / static_cast<float>(dstH);
    float rectW = static_cast<float>(dstW);
    float rectH = static_cast<float>(dstH);
    if (mode != 1) {
        const bool cover = mode == 2;
        if (cover) {
            if (viewAspect > targetAspect) rectH = rectW / targetAspect;
            else rectW = rectH * targetAspect;
        } else {
            if (viewAspect > targetAspect) rectW = rectH * targetAspect;
            else rectH = rectW / targetAspect;
        }
    }
    rectW *= zoom;
    rectH *= zoom;
    const float rectX = (static_cast<float>(dstW) - rectW) * 0.5f
        + s_videoOffsetX.load(std::memory_order_relaxed) * dstW;
    const float rectY = (static_cast<float>(dstH) - rectH) * 0.5f
        + s_videoOffsetY.load(std::memory_order_relaxed) * dstH;

    if (buf.format == WINDOW_FORMAT_RGBA_8888 || buf.format == WINDOW_FORMAT_RGBX_8888) {
        uint8_t* dst = static_cast<uint8_t*>(buf.bits);
        const int stride = buf.stride * 4;
        for (int y = 0; y < dstH; ++y) {
            uint8_t* row = dst + y * stride;
            for (int x = 0; x < dstW; ++x) {
                row[x * 4 + 0] = 0;
                row[x * 4 + 1] = 0;
                row[x * 4 + 2] = 0;
                row[x * 4 + 3] = 0xFF;
            }
        }
        for (int y = 0; y < dstH; ++y) {
            const float sy = (static_cast<float>(y) + 0.5f - rectY) / rectH;
            if (sy < 0.0f || sy >= 1.0f) continue;
            uint8_t* row = dst + y * stride;
            const uint32_t* srcRow = src + static_cast<size_t>(std::min(static_cast<unsigned>(sy * h), h - 1)) * srcStride;
            for (int x = 0; x < dstW; ++x) {
                const float sx = (static_cast<float>(x) + 0.5f - rectX) / rectW;
                if (sx < 0.0f || sx >= 1.0f) continue;
                const uint32_t px = srcRow[std::min(static_cast<unsigned>(sx * w), w - 1)];
                float effect = 1.0f;
                if ((filter == 1 || filter == 2) && (y & 1)) effect *= filter == 1 ? 0.72f : 0.62f;
                if (filter == 2) {
                    const float nx = (static_cast<float>(x) / dstW) * 2.0f - 1.0f;
                    const float ny = (static_cast<float>(y) / dstH) * 2.0f - 1.0f;
                    effect *= std::clamp(1.0f - 0.16f * (nx * nx + ny * ny), 0.68f, 1.0f);
                }
                if ((filter == 3 || filter == 7 || filter == 9 || filter == 10) && (x % 3 == 1) && (y % 3 == 1)) effect *= 0.72f;
                row[x * 4 + 0] = static_cast<uint8_t>(((px >> 16) & 0xFF) * effect);
                row[x * 4 + 1] = static_cast<uint8_t>(((px >> 8) & 0xFF) * effect);
                row[x * 4 + 2] = static_cast<uint8_t>((px & 0xFF) * effect);
                row[x * 4 + 3] = 0xFF;
            }
        }
    } else if (buf.format == WINDOW_FORMAT_RGB_565) {
        uint16_t* dst = static_cast<uint16_t*>(buf.bits);
        const int stride = buf.stride;
        std::memset(dst, 0, static_cast<size_t>(stride) * dstH * sizeof(uint16_t));
        for (int y = 0; y < dstH; ++y) {
            const float sy = (static_cast<float>(y) + 0.5f - rectY) / rectH;
            if (sy < 0.0f || sy >= 1.0f) continue;
            uint16_t* row = dst + y * stride;
            const uint32_t* srcRow = src + static_cast<size_t>(std::min(static_cast<unsigned>(sy * h), h - 1)) * srcStride;
            for (int x = 0; x < dstW; ++x) {
                const float sx = (static_cast<float>(x) + 0.5f - rectX) / rectW;
                if (sx < 0.0f || sx >= 1.0f) continue;
                const uint32_t px = srcRow[std::min(static_cast<unsigned>(sx * w), w - 1)];
                float effect = 1.0f;
                if ((filter == 1 || filter == 2) && (y & 1)) effect *= filter == 1 ? 0.72f : 0.62f;
                if (filter == 2) {
                    const float nx = (static_cast<float>(x) / dstW) * 2.0f - 1.0f;
                    const float ny = (static_cast<float>(y) / dstH) * 2.0f - 1.0f;
                    effect *= std::clamp(1.0f - 0.16f * (nx * nx + ny * ny), 0.68f, 1.0f);
                }
                if ((filter == 3 || filter == 7 || filter == 9 || filter == 10) && (x % 3 == 1) && (y % 3 == 1)) effect *= 0.72f;
                const uint16_t rr = static_cast<uint16_t>((((px >> 16) & 0xF8) >> 3) * effect);
                const uint16_t gg = static_cast<uint16_t>((((px >> 8) & 0xFC) >> 2) * effect);
                const uint16_t bb = static_cast<uint16_t>(((px & 0xF8) >> 3) * effect);
                row[x] = (rr << 11) | (gg << 5) | bb;
            }
        }
    }
    ANativeWindow_unlockAndPost(s_window);
}
// ---------------------------------------------------------------------------
// 2xBR — Hyllian's 2xBR v3.3a (CPU port based on RetroArch's 2xbr.c)
//
// Copyright (C) 2011, 2014 Hyllian/Jararaca - sergiogdb@gmail.com
// Adapted for ARGB (0xAARRGGBB) pixel format.
//
// The algorithm uses a 5x5 neighborhood with weighted-distance edge detection.
// For each source pixel, the FILTRO macro is called 4 times, each time with
// a rotated neighborhood, to compute the 4 output pixels of the 2x2 block.
// Each call can apply one of four blend modes:
//   LEFT_UP: 224/64 blend (corner)
//   LEFT:    192/64 blend (left edge)
//   UP:      192/64 blend (top edge)
//   DIA:     128 blend (diagonal)
// ---------------------------------------------------------------------------

// ARGB pixel masks (0xAARRGGBB format, little-endian)
static constexpr uint32_t XBR_RED_MASK   = 0x00FF0000;
static constexpr uint32_t XBR_GREEN_MASK = 0x0000FF00;
static constexpr uint32_t XBR_BLUE_MASK  = 0x000000FF;
static constexpr uint32_t XBR_LBMASK     = 0xFEFEFEFE;
static constexpr uint32_t XBR_ALPHA_MASK = 0xFF000000;

// YUV color distance (computes on-the-fly, no lookup table needed)
static inline float xbrDf8(uint32_t A, uint32_t B) {
    int r = abs((int)((A & XBR_RED_MASK)   >> 16) - (int)((B & XBR_RED_MASK)   >> 16));
    int g = abs((int)((A & XBR_GREEN_MASK) >>  8) - (int)((B & XBR_GREEN_MASK) >>  8));
    int b = abs((int)((A & XBR_BLUE_MASK)        ) - (int)((B & XBR_BLUE_MASK)       ));
    float y = fabsf(0.299f*r + 0.587f*g + 0.114f*b);
    float u = fabsf(-0.169f*r - 0.331f*g + 0.500f*b);
    float v = fabsf(0.500f*r - 0.419f*g - 0.081f*b);
    return 48.0f*y + 7.0f*u + 6.0f*v;
}

static inline int xbrEq8(uint32_t A, uint32_t B) {
    int r = abs((int)((A & XBR_RED_MASK)   >> 16) - (int)((B & XBR_RED_MASK)   >> 16));
    int g = abs((int)((A & XBR_GREEN_MASK) >>  8) - (int)((B & XBR_GREEN_MASK) >>  8));
    int b = abs((int)((A & XBR_BLUE_MASK)        ) - (int)((B & XBR_BLUE_MASK)       ));
    float y = fabsf(0.299f*r + 0.587f*g + 0.114f*b);
    float u = fabsf(-0.169f*r - 0.331f*g + 0.500f*b);
    float v = fabsf(0.500f*r - 0.419f*g - 0.081f*b);
    return (y <= 48.0f && u <= 7.0f && v <= 6.0f) ? 1 : 0;
}

// Blend macros adapted for ARGB format
#define XBR_BLEND_128(dst, src) \
    dst = ((src & XBR_LBMASK) >> 1) + ((dst & XBR_LBMASK) >> 1)

#define XBR_BLEND_32(dst, src) \
    dst = ( \
        (XBR_RED_MASK & ((dst & XBR_RED_MASK) + \
            ((((src & XBR_RED_MASK) - (dst & XBR_RED_MASK))) >> 3))) | \
        (XBR_GREEN_MASK & ((dst & XBR_GREEN_MASK) + \
            ((((src & XBR_GREEN_MASK) - (dst & XBR_GREEN_MASK))) >> 3))) | \
        (XBR_BLUE_MASK & ((dst & XBR_BLUE_MASK) + \
            ((((src & XBR_BLUE_MASK) - (dst & XBR_BLUE_MASK))) >> 3))) ) + \
            XBR_ALPHA_MASK

#define XBR_BLEND_64(dst, src) \
    dst = ( \
        (XBR_RED_MASK & ((dst & XBR_RED_MASK) + \
            ((((src & XBR_RED_MASK) - (dst & XBR_RED_MASK))) >> 2))) | \
        (XBR_GREEN_MASK & ((dst & XBR_GREEN_MASK) + \
            ((((src & XBR_GREEN_MASK) - (dst & XBR_GREEN_MASK))) >> 2))) | \
        (XBR_BLUE_MASK & ((dst & XBR_BLUE_MASK) + \
            ((((src & XBR_BLUE_MASK) - (dst & XBR_BLUE_MASK))) >> 2))) ) + \
            XBR_ALPHA_MASK

#define XBR_BLEND_192(dst, src) \
    dst = ( \
        (XBR_RED_MASK & ((dst & XBR_RED_MASK) + \
            ((((src & XBR_RED_MASK) - (dst & XBR_RED_MASK)) * 192) >> 8))) | \
        (XBR_GREEN_MASK & ((dst & XBR_GREEN_MASK) + \
            ((((src & XBR_GREEN_MASK) - (dst & XBR_GREEN_MASK)) * 192) >> 8))) | \
        (XBR_BLUE_MASK & ((dst & XBR_BLUE_MASK) + \
            ((((src & XBR_BLUE_MASK) - (dst & XBR_BLUE_MASK)) * 192) >> 8))) ) + \
            XBR_ALPHA_MASK

#define XBR_BLEND_224(dst, src) \
    dst = ( \
        (XBR_RED_MASK & ((dst & XBR_RED_MASK) + \
            ((((src & XBR_RED_MASK) - (dst & XBR_RED_MASK)) * 224) >> 8))) | \
        (XBR_GREEN_MASK & ((dst & XBR_GREEN_MASK) + \
            ((((src & XBR_GREEN_MASK) - (dst & XBR_GREEN_MASK)) * 224) >> 8))) | \
        (XBR_BLUE_MASK & ((dst & XBR_BLUE_MASK) + \
            ((((src & XBR_BLUE_MASK) - (dst & XBR_BLUE_MASK)) * 224) >> 8))) ) + \
            XBR_ALPHA_MASK

// Four interpolation modes from 2xBR reference
#define XBR_LEFT_UP(N3, N2, N1, px) \
    XBR_BLEND_224(E[N3], px); \
    XBR_BLEND_64(E[N2], px);  \
    E[N1] = E[N2];

#define XBR_LEFT(N3, N2, px) \
    XBR_BLEND_192(E[N3], px); \
    XBR_BLEND_64(E[N2], px);

#define XBR_UP(N3, N1, px) \
    XBR_BLEND_192(E[N3], px); \
    XBR_BLEND_64(E[N1], px);

#define XBR_DIA(N3, px) \
    XBR_BLEND_128(E[N3], px);

// The core 2xBR filter macro — processes one output pixel of the 2x2 block.
// Parameters follow Hyllian's reference: PE=center, _PI=DR, PH=down, PF=right,
// PG=DL, PC=UR, PD=left, PB=up, PA=UL, plus extended neighbors.
// N0-N3 are the 4 output pixel indices (TL, TR, BL, BR).
#define XBR_FILTRO(PE, _PI, PH, PF, PG, PC, PD, PB, PA, \
    G5, C4, G0, D0, C1, B1, F4, I4, H5, I5, A0, A1, N0, N1, N2, N3) \
    ex = (PE != PH && PE != PF); \
    if (ex) { \
        e = (xbrDf8(PE,PC) + xbrDf8(PE,PG) + xbrDf8(_PI,H5) + xbrDf8(_PI,F4)) \
             + (4.0f * xbrDf8(PH,PF)); \
        i = (xbrDf8(PH,PD) + xbrDf8(PH,I5) + xbrDf8(PF,I4) + xbrDf8(PF,PB)) \
             + (4.0f * xbrDf8(PE,_PI)); \
        if ((e < i) && ( \
            (!xbrEq8(PF,PB) && !xbrEq8(PF,PC)) || \
            (!xbrEq8(PH,PD) && !xbrEq8(PH,PG)) || \
            (xbrEq8(PE,_PI) && ((!xbrEq8(PF,F4) && !xbrEq8(PF,I4)) || \
                                (!xbrEq8(PH,H5) && !xbrEq8(PH,I5)))) || \
            xbrEq8(PE,PG) || xbrEq8(PE,PC))) \
        { \
            ke = xbrDf8(PF,PG); \
            ki = xbrDf8(PH,PC); \
            ex2 = (PE != PC && PB != PC); \
            ex3 = (PE != PG && PD != PG); \
            px = (xbrDf8(PE,PF) <= xbrDf8(PE,PH)) ? PF : PH; \
            if ((ke*2 <= ki) && ex3 && (ke >= ki*2) && ex2) { \
                XBR_LEFT_UP(N3, N2, N1, px) \
            } else if ((ke*2 <= ki) && ex3) { \
                XBR_LEFT(N3, N2, px); \
            } else if ((ke >= ki*2) && ex2) { \
                XBR_UP(N3, N1, px); \
            } else { \
                XBR_DIA(N3, px); \
            } \
        } else if (e <= i) { \
            XBR_BLEND_128(E[N3], \
                (xbrDf8(PE,PF) <= xbrDf8(PE,PH)) ? PF : PH); \
        } \
    }

// 2xBR upscale: 256x240 -> 512x480
// Based on RetroArch's twoxbr_generic_xrgb8888, adapted for ARGB format.
static void xbr2xUpscale(const uint32_t* src, unsigned sw, unsigned sh,
                          size_t srcStride, uint32_t* dst) {
    const unsigned dw = sw * 2;
    const unsigned dstStride = dw;  // contiguous output rows

    // Border-clamped pixel fetch
    auto getPx = [&](int x, int y) -> uint32_t {
        if (x < 0) x = 0; else if (x >= (int)sw) x = sw - 1;
        if (y < 0) y = 0; else if (y >= (int)sh) y = sh - 1;
        return src[y * srcStride + x];
    };

    for (unsigned y = 0; y < sh; ++y) {
        for (unsigned x = 0; x < sw; ++x) {
            // 5x5 neighborhood (clamped at borders)
            //        A1 B1 C1
            //     A0  A  B  C  C4
            //     D0  D  E  F  F4
            //     G0  G  H  I  I4
            //        G5 H5 I5
            uint32_t A1=getPx(x-1,y-2), B1=getPx(x,y-2), C1=getPx(x+1,y-2);
            uint32_t A0=getPx(x-2,y-1), PA=getPx(x-1,y-1), PB=getPx(x,y-1), PC=getPx(x+1,y-1), C4=getPx(x+2,y-1);
            uint32_t D0=getPx(x-2,y),   PD=getPx(x-1,y),   PE=getPx(x,y),   PF=getPx(x+1,y),   F4=getPx(x+2,y);
            uint32_t G0=getPx(x-2,y+1), PG=getPx(x-1,y+1), PH=getPx(x,y+1), _PI=getPx(x+1,y+1), I4=getPx(x+2,y+1);
            uint32_t G5=getPx(x-1,y+2), H5=getPx(x,y+2), I5=getPx(x+1,y+2);

            uint32_t E[4];
            float e, i, ke, ki;
            uint32_t ex, ex2, ex3, px;

            // Initialize all 4 output pixels to center color
            E[0] = E[1] = E[2] = E[3] = PE;

            // Call FILTRO 4 times with rotated neighborhoods.
            // Each call modifies E[N3] (and potentially E[N2], E[N1]).
            // The rotation is achieved by reordering the parameters.
            //
            // Call 1: TL pixel (N3=0) — edge in I (DR) direction
            XBR_FILTRO(PE, _PI, PH, PF, PG, PC, PD, PB, PA,
                G5, C4, G0, D0, C1, B1, F4, I4, H5, I5, A0, A1, 0, 1, 2, 3);
            // Call 2: BL pixel (N3=2) — edge in C (UR) direction
            XBR_FILTRO(PE, PC, PF, PB, _PI, PA, PH, PD, PG,
                I4, A1, I5, H5, A0, D0, B1, C1, F4, C4, G5, G0, 2, 0, 3, 1);
            // Call 3: BR pixel (N3=3) — edge in A (UL) direction
            XBR_FILTRO(PE, PA, PB, PD, PC, PG, PF, PH, _PI,
                C1, G0, C4, F4, G5, H5, D0, A0, B1, A1, I4, I5, 3, 2, 1, 0);
            // Call 4: TR pixel (N3=1) — edge in G (DL) direction
            XBR_FILTRO(PE, PG, PD, PH, PA, _PI, PB, PF, PC,
                A0, I5, A1, B1, I4, F4, H5, G5, D0, G0, C1, C4, 1, 3, 0, 2);

            const unsigned x2 = x * 2;
            const unsigned y2 = y * 2;
            dst[y2 * dstStride + x2]       = E[0];
            dst[y2 * dstStride + x2 + 1]  = E[1];
            dst[(y2+1) * dstStride + x2]   = E[2];
            dst[(y2+1) * dstStride + x2+1] = E[3];
        }
    }
}

// 4xBR cascade: two passes of 2xBR (256x240 → 512x480 → 1024x960)
// RetroArch has no native 4xBR filter; cascading two 2xBR passes is the
// standard approach used by many emulator frontends.
static void xbr4xUpscale(const uint32_t* src, unsigned sw, unsigned sh,
                          size_t srcStride, uint32_t* dst) {
    // Pass 1: 256x240 → 512x480
    xbr2xUpscale(src, sw, sh, srcStride, s_xbrMidBuffer);
    // Pass 2: 512x480 → 1024x960
    xbr2xUpscale(s_xbrMidBuffer, sw * 2, sh * 2, sw * 2, dst);
}

static void cb_video(const void* data, unsigned width, unsigned height, size_t pitch) {
    if (!data) return; // duplicate frame / no data this frame

    s_videoW = width;
    s_videoH = height;

    const uint32_t* src = static_cast<const uint32_t*>(data);
    const size_t srcStride = pitch / sizeof(uint32_t);

    // Copy to internal frame buffer (for fallback Bitmap rendering + screenshots)
    {
        std::lock_guard<std::mutex> lk(s_frameMtx);
        const unsigned cw = (width < kNesW) ? width : (unsigned)kNesW;
        const unsigned ch = (height < kNesH) ? height : (unsigned)kNesH;
        std::memset(s_frame, 0, sizeof(s_frame));
        for (unsigned y = 0; y < ch; ++y) {
            const uint32_t* srow = src + y * srcStride;
            uint32_t* drow = s_frame + y * kNesW;
            for (unsigned x = 0; x < cw; ++x) {
                // XRGB8888 (0xXXRRGGBB) -> ARGB (0xFFRRGGBB)
                drow[x] = 0xFF000000u | (srow[x] & 0x00FFFFFFu);
            }
        }
        s_newFrame.store(true, std::memory_order_release);
    }

    // All output paths use GLES2 for final display-size scaling. The legacy
    // XBR/HQX CPU algorithms still produce their original filtered source image,
    // but no longer run a full-resolution CPU blit for 1080p/4K screens.
    const int filter = s_videoFilter.load(std::memory_order_relaxed);
    auto renderGpu = [&](const uint32_t* frame, unsigned fw, unsigned fh,
                         size_t stride, int gpuFilter) {
        std::lock_guard<std::mutex> lk(s_windowMtx);
        video::render(s_window, frame, fw, fh, stride, gpuFilter,
            s_videoLayoutMode.load(std::memory_order_relaxed),
            s_videoZoom.load(std::memory_order_relaxed),
            s_videoOffsetX.load(std::memory_order_relaxed),
            s_videoOffsetY.load(std::memory_order_relaxed));
    };
    if (filter <= 3) {
        renderGpu(src, width, height, srcStride, filter);
        return;
    }
    const bool canUpscale = (width <= kNesW && height <= kNesH);

    if ((filter == 4 || filter == 7) && canUpscale) {
        // XBR / XBR+dot: 2x edge-preserving upscale (256x240 -> 512x480)
        xbr2xUpscale(src, width, height, srcStride, s_xbrBuffer);
        renderGpu(s_xbrBuffer, width * 2, height * 2, width * 2, filter == 7 ? 3 : 0);
    } else if ((filter == 8 || filter == 9) && canUpscale) {
        // 4xBR / 4xBR+dot: cascade two 2xBR passes (256x240 -> 1024x960)
        xbr4xUpscale(src, width, height, srcStride, s_hq4xBuffer);
        renderGpu(s_hq4xBuffer, width * 4, height * 4, width * 4, filter == 9 ? 3 : 0);
    } else if (filter == 5 && canUpscale) {
        // HQ2X: use hqx library (Maxim Stepin's reference implementation)
        hq2x_32_rb(src, (uint32_t)(srcStride * sizeof(uint32_t)),
                   s_xbrBuffer, (uint32_t)(width * 2 * sizeof(uint32_t)),
                   (int)width, (int)height);
        renderGpu(s_xbrBuffer, width * 2, height * 2, width * 2, 0);
    } else if ((filter == 6 || filter == 10) && canUpscale) {
        // HQ4X / HQ4X+dot: use hqx library (Maxim Stepin's reference implementation)
        hq4x_32_rb(src, (uint32_t)(srcStride * sizeof(uint32_t)),
                   s_hq4xBuffer, (uint32_t)(width * 4 * sizeof(uint32_t)),
                   (int)width, (int)height);
        renderGpu(s_hq4xBuffer, width * 4, height * 4, width * 4, filter == 10 ? 3 : 0);
    } else {
        renderGpu(src, width, height, srcStride, 0);
    }
}

static void pushAudio(const int16_t* samples, size_t count) {
    std::lock_guard<std::mutex> lk(s_audioMtx);
    for (size_t i = 0; i < count; ++i) {
        if (s_audioCount >= kAudioCap) {
            // Buffer full: drop the oldest sample (emulation is ahead).
            s_audioRead = (s_audioRead + 1) % kAudioCap;
            s_audioCount--;
        }
        s_audioRing[s_audioWrite] = samples[i];
        s_audioWrite = (s_audioWrite + 1) % kAudioCap;
        s_audioCount++;
    }
}

static void cb_audio_sample(int16_t left, int16_t right) {
    int16_t pair[2] = {left, right};
    pushAudio(pair, 2);
}

static size_t cb_audio_batch(const int16_t* data, size_t frames) {
    pushAudio(data, frames * 2);
    return frames;
}

static void cb_input_poll() { /* state is read on demand */ }

static int16_t cb_input_state(unsigned port, unsigned device,
                              unsigned /*index*/, unsigned id) {
    if (device != RETRO_DEVICE_JOYPAD) return 0;
    const uint16_t bits = (port == 0) ? s_pad1.load(std::memory_order_relaxed)
                                      : (port == 1) ? s_pad2.load(std::memory_order_relaxed)
                                                    : 0;
    switch (id) {
        case RETRO_DEVICE_ID_JOYPAD_A:      return (bits >> 0) & 1;
        case RETRO_DEVICE_ID_JOYPAD_B:      return (bits >> 1) & 1;
        case RETRO_DEVICE_ID_JOYPAD_SELECT: return (bits >> 2) & 1;
        case RETRO_DEVICE_ID_JOYPAD_START:  return (bits >> 3) & 1;
        case RETRO_DEVICE_ID_JOYPAD_UP:     return (bits >> 4) & 1;
        case RETRO_DEVICE_ID_JOYPAD_DOWN:   return (bits >> 5) & 1;
        case RETRO_DEVICE_ID_JOYPAD_LEFT:   return (bits >> 6) & 1;
        case RETRO_DEVICE_ID_JOYPAD_RIGHT:  return (bits >> 7) & 1;
        default: return 0;
    }
}

static void resetAudioRing() {
    std::lock_guard<std::mutex> lk(s_audioMtx);
    s_audioRead = s_audioWrite = 0;
    s_audioCount = 0;
}

// ---------------------------------------------------------------------------
// Interface implementation
// ---------------------------------------------------------------------------
std::string loadFromFile(const std::string& path, int& regionOut) {
    if (s_loaded) unload();

    // Initialize core options before the core starts.
    // Always call initDefaultOptions() to ensure ALL keys exist, but don't
    // overwrite values already set by the user via setCoreOption().
    {
        std::lock_guard<std::mutex> lk(s_optMtx);
        // Save current user-set values
        auto saved = s_options;
        initDefaultOptions();
        // Restore user-set values on top of defaults
        for (auto& [k, v] : saved) {
            s_options[k] = v;
        }
    }
    s_optionsChanged.store(true, std::memory_order_release);

    // CRITICAL: retro_set_environment MUST be called before retro_init().
    // FCEUmm's retro_init() calls the environment callback (e.g. to get the
    // log interface). If environ_cb is still NULL, it dereferences pc 0x0.
    retro_set_environment(cb_environment);
    retro_init();
    retro_set_video_refresh(cb_video);
    retro_set_audio_sample(cb_audio_sample);
    retro_set_audio_sample_batch(cb_audio_batch);
    retro_set_input_poll(cb_input_poll);
    retro_set_input_state(cb_input_state);

    // FCEUmm advertises need_fullpath=true, but also registers a content
    // info override with need_fullpath=false. Always provide BOTH path and
    // data so the core can use whichever mode it prefers — this is
    // especially important for FDS games where the core may need the data
    // buffer directly.
    struct retro_game_info game;
    std::memset(&game, 0, sizeof(game));
    std::vector<uint8_t> romData;

    {
        FILE* f = std::fopen(path.c_str(), "rb");
        if (!f) { retro_deinit(); return "Cannot open ROM file: " + path; }
        std::fseek(f, 0, SEEK_END);
        long sz = std::ftell(f);
        std::fseek(f, 0, SEEK_SET);
        if (sz <= 0) { std::fclose(f); retro_deinit(); return "Empty ROM file"; }
        romData.resize((size_t)sz);
        size_t rd = std::fread(romData.data(), 1, (size_t)sz, f);
        std::fclose(f);
        if (rd != (size_t)sz) { retro_deinit(); return "Cannot read ROM file"; }
        game.path = path.c_str();
        game.data = romData.data();
        game.size = romData.size();
    }

    // Reset FDS state (no auto-insert needed — FDSInit called by PowerNES
    // sets InDisk=0, meaning the disk is already inserted after loading)
    s_isFdsGame.store(false, std::memory_order_relaxed);

    // --- FDS BIOS pre-check ---
    // If this is an FDS game, log the BIOS status but DON'T block loading.
    // The BIOS is auto-extracted from APK assets by NesApp.ensureFdsBios()
    // on startup. If it's still missing, let the core attempt the load and
    // report its own error (which is more accurate than our pre-check).
    {
        std::string ext;
        size_t dot = path.find_last_of('.');
        if (dot != std::string::npos) {
            ext = path.substr(dot);
            std::transform(ext.begin(), ext.end(), ext.begin(),
                           [](unsigned char c) { return std::tolower(c); });
        }
        if (ext == ".fds") {
            std::string biosPath = s_systemDir + "/disksys.rom";
            FILE* biosF = std::fopen(biosPath.c_str(), "rb");
            if (!biosF) {
                LOGW("FDS BIOS not found at: %s — will attempt load anyway", biosPath.c_str());
            } else {
                std::fseek(biosF, 0, SEEK_END);
                long biosSize = std::ftell(biosF);
                std::fclose(biosF);
                LOGI("FDS BIOS found at: %s (%ld bytes)", biosPath.c_str(), biosSize);

                if (biosSize != 8192) {
                    LOGW("FDS BIOS size mismatch: expected 8192, got %ld", biosSize);
                }
            }
            LOGI("Loading FDS game: %s", path.c_str());
        }
    }

    LOGI("About to call retro_load_game for: %s (systemDir=%s)",
         path.c_str(), s_systemDir.c_str());

    if (!retro_load_game(&game)) {
        retro_unload_game();
        retro_deinit();
        LOGE("retro_load_game FAILED for: %s", path.c_str());
        LOGE("Core message: %s", s_coreMessage.c_str());
        // Return the core's own error message if available (e.g. FDS BIOS missing)
        if (!s_coreMessage.empty()) {
            std::string err = s_coreMessage;
            s_coreMessage.clear();
            return err;
        }
        return "FCEUmm rejected the ROM (unsupported mapper or corrupt file)";
    }
    s_loaded = true;
    LOGI("retro_load_game SUCCEEDED for: %s", path.c_str());

    // Detect FDS games by file extension for logging.
    // NOTE: No R button auto-press is needed. The FCEUmm core's retro_load_game
    // calls PowerNES() → FDSInit() which sets InDisk=0 (disk inserted).
    // The FDS BIOS boots automatically and reads the disk. Pressing R would
    // actually EJECT the disk (toggling InDisk from 0 to 255), causing a
    // permanent gray screen.
    {
        std::string ext;
        size_t dot = path.find_last_of('.');
        if (dot != std::string::npos) {
            ext = path.substr(dot);
            std::transform(ext.begin(), ext.end(), ext.begin(),
                           [](unsigned char c) { return std::tolower(c); });
        }
        if (ext == ".fds") {
            s_isFdsGame.store(true, std::memory_order_relaxed);
            LOGI("FDS game detected — disk is auto-inserted by FDSInit, no R press needed");
        }
    }

    retro_set_controller_port_device(0, RETRO_DEVICE_JOYPAD);
    retro_set_controller_port_device(1, RETRO_DEVICE_JOYPAD);

    struct retro_system_av_info av;
    retro_get_system_av_info(&av);
    s_sampleRate = (int)av.timing.sample_rate;
    s_frameRate = av.timing.fps > 1.0 ? av.timing.fps : 60.0988;
    s_region = (av.timing.fps < 55.0) ? 1 : 0;
    regionOut = s_region;
    s_videoW = av.geometry.base_width;
    s_videoH = av.geometry.base_height;

    resetAudioRing();
    s_newFrame.store(false);

    LOGI("ROM loaded: %s  rate=%d  fps=%.2f  region=%d  geom=%ux%u  max=%ux%u",
         path.c_str(), s_sampleRate, av.timing.fps, s_region,
         av.geometry.base_width, av.geometry.base_height,
         av.geometry.max_width, av.geometry.max_height);
    return "";
}

void unload() {
    if (s_loaded) {
        retro_unload_game();
        retro_deinit();
        s_loaded = false;
    }
    s_sampleRate = 0;
    resetAudioRing();
    s_newFrame.store(false);
    s_isFdsGame.store(false, std::memory_order_relaxed);
}

void resetEmulation(bool /*hard*/) {
    if (!s_loaded) return;
    retro_reset();
    // After reset, PowerNES() is called internally by the core, which calls
    // FDSInit() for FDS games, setting InDisk=0 (disk inserted). No manual
    // R button press is needed.
}

// 所有核心调用都必须串行化：stepFrame() 在模拟线程持锁执行 retro_run()，
// 存档/读档/作弊码在主线程调用，不拿同一把锁就会和 retro_run 并发。
static std::mutex s_coreMtx;

void setCheat(unsigned index, bool enabled, const std::string& code) {
    std::lock_guard<std::mutex> lk(s_coreMtx);
    if (!s_loaded) return;
    retro_cheat_set(index, enabled, code.c_str());
}

void resetCheats() {
    std::lock_guard<std::mutex> lk(s_coreMtx);
    if (s_loaded) retro_cheat_reset();
}

void stepFrame() {
    if (!s_loaded) return;
    std::lock_guard<std::mutex> lk(s_coreMtx);
    retro_run();
}

bool copyFramebufferARGB(uint32_t* out, int w, int h) {
    if (!out) return false;
    if (!s_loaded) {
        std::memset(out, 0, (size_t)w * h * sizeof(uint32_t));
        return false;
    }
    std::lock_guard<std::mutex> lk(s_frameMtx);
    const int cw = (w < kNesW) ? w : kNesW;
    const int ch = (h < kNesH) ? h : kNesH;
    for (int y = 0; y < ch; ++y) {
        std::memcpy(out + (size_t)y * w, s_frame + (size_t)y * kNesW,
                    (size_t)cw * sizeof(uint32_t));
    }
    return s_newFrame.exchange(false, std::memory_order_acq_rel);
}

int readAudio(int16_t* out, int maxFrames) {
    if (!out || maxFrames <= 0) return 0;
    const size_t want = (size_t)maxFrames * 2;
    std::lock_guard<std::mutex> lk(s_audioMtx);
    size_t n = (s_audioCount < want) ? s_audioCount : want;
    for (size_t i = 0; i < n; ++i) {
        out[i] = s_audioRing[s_audioRead];
        s_audioRead = (s_audioRead + 1) % kAudioCap;
    }
    s_audioCount -= n;
    for (size_t i = n; i < want; ++i) out[i] = 0; // underrun -> silence
    return (int)(n / 2);
}

int audioSampleRate() { return s_sampleRate; }
double frameRate() { return s_frameRate; }

void setControllerInput(int port, uint8_t bits) {
    if (port == 0)      s_pad1.store(bits, std::memory_order_relaxed);
    else if (port == 1) s_pad2.store(bits, std::memory_order_relaxed);
}

void setPaths(const std::string& systemDir, const std::string& saveDir) {
    s_systemDir = systemDir;
    s_saveDir = saveDir;
}

void applyRegion(int /*region*/) { /* region is auto-detected at load */ }
void applySampleRate(int /*hz*/) { /* fixed by the core */ }
void applySpeed(float /*multiplier*/) { /* fast-forward is handled by the Kotlin loop */ }

void saveStateToPath(int /*slot*/, const std::string& path) {
    if (!s_loaded) return;

    // 序列化本身必须在模拟线程不执行 retro_run 时进行，否则核心内部状态
    // 会一边被写一边被序列化 —— 表现为存档读回来是花的、或者直接崩。
    std::vector<uint8_t> buf;
    {
        std::lock_guard<std::mutex> lk(s_coreMtx);
        if (!s_loaded) return;
        const size_t sz = retro_serialize_size();
        if (sz == 0) { LOGE("retro_serialize_size() == 0"); return; }
        buf.resize(sz);
        if (!retro_serialize(buf.data(), sz)) { LOGE("retro_serialize failed"); return; }
    }

    // 写文件放在锁外，避免卡住模拟线程。
    FILE* f = std::fopen(path.c_str(), "wb");
    if (!f) { LOGE("Cannot open save state for write: %s", path.c_str()); return; }
    const size_t written = std::fwrite(buf.data(), 1, buf.size(), f);
    std::fclose(f);
    if (written != buf.size()) LOGE("Short write on save state: %s", path.c_str());
}

bool loadStateFromPath(int /*slot*/, const std::string& path) {
    if (!s_loaded) return false;

    // 先完整读进内存，再一次加锁反序列化，避免锁内做文件 IO。
    FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) return false;
    std::fseek(f, 0, SEEK_END);
    long sz = std::ftell(f);
    std::fseek(f, 0, SEEK_SET);
    if (sz <= 0) { std::fclose(f); return false; }
    std::vector<uint8_t> buf((size_t)sz);
    size_t rd = std::fread(buf.data(), 1, (size_t)sz, f);
    std::fclose(f);
    if (rd != (size_t)sz) return false;

    std::lock_guard<std::mutex> lk(s_coreMtx);
    if (!s_loaded) return false;
    if (!retro_unserialize(buf.data(), sz)) { LOGE("retro_unserialize failed"); return false; }
    return true;
}

// --- Hardware-accelerated rendering ---------------------------------------

void setSurface(void* nativeWindow) {
    std::lock_guard<std::mutex> lk(s_windowMtx);

    // Release the previous window
    if (s_window) {
        ANativeWindow_release(s_window);
        s_window = nullptr;
    }

    if (nativeWindow) {
        s_window = static_cast<ANativeWindow*>(nativeWindow);
        ANativeWindow_acquire(s_window);

        // Set buffer format to RGBA_8888. Use 0x0 for dimensions so the
        // buffer matches the SurfaceView's actual display size — this lets
        // the blit function scale from NES resolution (256x240) to the
        // display resolution, which is essential for XBR and gives better
        // scanline/CRT/dot filter quality.
        ANativeWindow_setBuffersGeometry(s_window, 0, 0,
                                         WINDOW_FORMAT_RGBA_8888);
        LOGI("Surface attached (buffer geometry = window default)");
    } else {
        LOGI("Surface detached");
    }
}

// --- Core options ----------------------------------------------------------

void setCoreOption(const std::string& key, const std::string& value) {
    {
        std::lock_guard<std::mutex> lk(s_optMtx);
        s_options[key] = value;
    }
    s_optionsChanged.store(true, std::memory_order_release);
    LOGI("Core option set: %s = %s", key.c_str(), value.c_str());
}

// --- Video geometry --------------------------------------------------------

int videoWidth()  { return (int)s_videoW; }
int videoHeight() { return (int)s_videoH; }

void videoAspectRatio(int& num, int& den) {
    // FCEUmm reports aspect_ratio in the AV info struct, but we compute
    // it from the current video dimensions.
    if (s_videoH == 0) {
        num = 4; den = 3;
        return;
    }
    // Common NES aspect ratios:
    // 8:7  = 256:224 (native PAR)
    // 4:3  = standard TV
    // NTSC = ~10:11 PAR -> 256*10/11 : 224 ≈ 4:3
    // We simplify: return the raw pixel ratio
    num = (int)s_videoW;
    den = (int)s_videoH;
    // Reduce by GCD
    int a = num, b = den;
    while (b) { int t = b; b = a % b; a = t; }
    if (a > 0) { num /= a; den /= a; }
}

// --- Video filter ----------------------------------------------------------

void setVideoLayout(int mode, float zoom, float offsetX, float offsetY) {
    s_videoLayoutMode.store(std::clamp(mode, 0, 2), std::memory_order_relaxed);
    s_videoZoom.store(std::clamp(zoom, 0.5f, 2.0f), std::memory_order_relaxed);
    s_videoOffsetX.store(std::clamp(offsetX, -0.5f, 0.5f), std::memory_order_relaxed);
    s_videoOffsetY.store(std::clamp(offsetY, -0.5f, 0.5f), std::memory_order_relaxed);
}

void setVideoFilter(int filter) {
    s_videoFilter.store(filter, std::memory_order_relaxed);
    LOGI("Video filter set: %d (0=none, 1=scanline, 2=crt, 3=dot, 4=xbr, 5=hq2x, 6=hq4x, 7=xbr+dot)", filter);
    // No buffer geometry changes needed. The buffer is always at 0x0 (window
    // default). For XBR (filter 4/7), the 2xBR-lv1 upscale happens in cb_video
    // before blitting — it uses a full 5×5 neighborhood with weighted-distance
    // edge detection to produce smooth, artifact-free pixel art upscaling.
    // For HQ2X (5) and HQ4X (6), the HQX scaler runs in cb_video with YUV
    // pattern detection and cross-diagonal interpolation rules.
    // Scanline, CRT vignette and dot-matrix effects are applied during the
    // final surface blit so they also work on the hardware-accelerated path.
}

} // namespace nescore::rom
