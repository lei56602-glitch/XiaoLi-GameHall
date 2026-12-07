// SPDX-License-Identifier: MIT
#include "gles_renderer.h"
#include <EGL/egl.h>
#include <GLES2/gl2.h>
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <vector>

#define GTAG "nescore-gles"
#define GLOGE(...) __android_log_print(ANDROID_LOG_ERROR, GTAG, __VA_ARGS__)
#define GLOGI(...) __android_log_print(ANDROID_LOG_INFO, GTAG, __VA_ARGS__)

namespace nescore::video {
namespace {
struct State {
    ANativeWindow* window = nullptr;
    EGLDisplay display = EGL_NO_DISPLAY;
    EGLSurface surface = EGL_NO_SURFACE;
    EGLContext context = EGL_NO_CONTEXT;
    GLuint program = 0, texture = 0;
    GLint position = -1, texCoord = -1, resolution = -1, rect = -1, filter = -1;
    std::vector<uint32_t> packed;
    unsigned texW = 0, texH = 0;
} s;

const char* kVertex = R"(
attribute vec2 aPosition;
attribute vec2 aTexCoord;
varying vec2 vTexCoord;
void main() { gl_Position = vec4(aPosition, 0.0, 1.0); vTexCoord = aTexCoord; }
)";
const char* kFragment = R"(
precision mediump float;
varying vec2 vTexCoord;
uniform sampler2D uTexture;
uniform vec2 uResolution;
uniform vec4 uRect;
uniform int uFilter;
void main() {
    vec2 p = gl_FragCoord.xy / uResolution;
    vec2 local = (p - uRect.xy) / uRect.zw;
    if (local.x < 0.0 || local.x > 1.0 || local.y < 0.0 || local.y > 1.0) discard;
    vec2 uv = vec2(local.x, 1.0 - local.y);
    vec3 c = texture2D(uTexture, uv).bgr;
    if ((uFilter == 1 || uFilter == 2) && mod(floor(gl_FragCoord.y), 2.0) > 0.5)
        c *= (uFilter == 1 ? 0.72 : 0.62);
    if (uFilter == 2) {
        vec2 v = local * 2.0 - 1.0;
        c *= clamp(1.0 - 0.16 * dot(v, v), 0.68, 1.0);
    }
    if (uFilter == 3 && mod(floor(gl_FragCoord.x), 3.0) == 1.0 &&
        mod(floor(gl_FragCoord.y), 3.0) == 1.0) c *= 0.72;
    gl_FragColor = vec4(c, 1.0);
}
)";

void destroy() {
    if (s.display != EGL_NO_DISPLAY) {
        eglMakeCurrent(s.display, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        if (s.texture) glDeleteTextures(1, &s.texture);
        if (s.program) glDeleteProgram(s.program);
        if (s.surface != EGL_NO_SURFACE) eglDestroySurface(s.display, s.surface);
        if (s.context != EGL_NO_CONTEXT) eglDestroyContext(s.display, s.context);
        eglTerminate(s.display);
    }
    s = State{};
}
GLuint compile(GLenum type, const char* source) {
    GLuint shader = glCreateShader(type);
    glShaderSource(shader, 1, &source, nullptr);
    glCompileShader(shader);
    GLint ok = GL_FALSE;
    glGetShaderiv(shader, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[1024]{}; glGetShaderInfoLog(shader, sizeof(log), nullptr, log);
        GLOGE("Shader compile failed: %s", log); glDeleteShader(shader); return 0;
    }
    return shader;
}
bool initialize(ANativeWindow* window) {
    s.display = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (s.display == EGL_NO_DISPLAY || !eglInitialize(s.display, nullptr, nullptr)) {
        GLOGE("eglInitialize failed"); destroy(); return false;
    }
    const EGLint attrs[] = { EGL_SURFACE_TYPE, EGL_WINDOW_BIT, EGL_RENDERABLE_TYPE,
        EGL_OPENGL_ES2_BIT, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8,
        EGL_ALPHA_SIZE, 8, EGL_NONE };
    EGLConfig config = nullptr; EGLint count = 0;
    if (!eglChooseConfig(s.display, attrs, &config, 1, &count) || count == 0) {
        GLOGE("No EGL window config"); destroy(); return false;
    }
    s.surface = eglCreateWindowSurface(s.display, config, window, nullptr);
    const EGLint ctxAttrs[] = { EGL_CONTEXT_CLIENT_VERSION, 2, EGL_NONE };
    s.context = eglCreateContext(s.display, config, EGL_NO_CONTEXT, ctxAttrs);
    if (s.surface == EGL_NO_SURFACE || s.context == EGL_NO_CONTEXT ||
        !eglMakeCurrent(s.display, s.surface, s.surface, s.context)) {
        GLOGE("EGL window/context setup failed: 0x%x", eglGetError()); destroy(); return false;
    }
    GLuint vs = compile(GL_VERTEX_SHADER, kVertex), fs = compile(GL_FRAGMENT_SHADER, kFragment);
    if (!vs || !fs) { if(vs) glDeleteShader(vs); if(fs) glDeleteShader(fs); destroy(); return false; }
    s.program = glCreateProgram();
    glAttachShader(s.program, vs); glAttachShader(s.program, fs); glLinkProgram(s.program);
    glDeleteShader(vs); glDeleteShader(fs);
    GLint linked = GL_FALSE; glGetProgramiv(s.program, GL_LINK_STATUS, &linked);
    if (!linked) { GLOGE("GLES program link failed"); destroy(); return false; }
    s.position = glGetAttribLocation(s.program, "aPosition");
    s.texCoord = glGetAttribLocation(s.program, "aTexCoord");
    s.resolution = glGetUniformLocation(s.program, "uResolution");
    s.rect = glGetUniformLocation(s.program, "uRect");
    s.filter = glGetUniformLocation(s.program, "uFilter");
    glGenTextures(1, &s.texture); glBindTexture(GL_TEXTURE_2D, s.texture);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    s.window = window;
    eglSwapInterval(s.display, 0); // Kotlin paces to the core's real NTSC/PAL rate.
    GLOGI("GLES2 renderer initialized");
    return true;
}
}

bool render(ANativeWindow* window, const uint32_t* pixels, unsigned width,
            unsigned height, size_t stridePixels, int filter, int layoutMode,
            float zoom, float offsetX, float offsetY) {
    if (!window) { if (s.display != EGL_NO_DISPLAY) destroy(); return false; }
    if (!pixels || !width || !height) return false;
    if (s.window != window || s.display == EGL_NO_DISPLAY) {
        if (s.display != EGL_NO_DISPLAY) destroy();
        if (!initialize(window)) return false;
    }
    if (!eglMakeCurrent(s.display, s.surface, s.surface, s.context)) {
        GLOGE("eglMakeCurrent failed: 0x%x", eglGetError()); destroy(); return false;
    }
    const EGLint dw = ANativeWindow_getWidth(window), dh = ANativeWindow_getHeight(window);
    if (dw <= 0 || dh <= 0) return false;
    const float aspect = 4.0f / 3.0f, viewAspect = float(dw) / float(dh);
    float rw = float(dw), rh = float(dh);
    if (layoutMode != 1) {
        if (layoutMode == 2) {
            if (viewAspect > aspect) rh = rw / aspect; else rw = rh * aspect;
        } else {
            if (viewAspect > aspect) rw = rh * aspect; else rh = rw / aspect;
        }
    }
    zoom = std::clamp(zoom, 0.5f, 2.0f); rw *= zoom; rh *= zoom;
    const float rx = (float(dw) - rw) * 0.5f + offsetX * dw;
    const float top = (float(dh) - rh) * 0.5f + offsetY * dh;
    const float bottom = float(dh) - top - rh;
    const float rect[4] = { rx / dw, bottom / dh, rw / dw, rh / dh };

    glViewport(0, 0, dw, dh);
    glClearColor(0.f, 0.f, 0.f, 1.f); glClear(GL_COLOR_BUFFER_BIT);
    glUseProgram(s.program);
    glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, s.texture);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 1);
    const uint32_t* upload = pixels;
    if (stridePixels != width) {
        s.packed.resize(size_t(width) * height);
        for (unsigned y=0; y<height; ++y)
            std::copy(pixels + size_t(y)*stridePixels, pixels + size_t(y)*stridePixels + width,
                      s.packed.begin() + size_t(y)*width);
        upload = s.packed.data();
    }
    if (s.texW != width || s.texH != height) {
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, upload);
        s.texW = width; s.texH = height;
    } else glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, width, height, GL_RGBA, GL_UNSIGNED_BYTE, upload);

    const GLfloat vertices[] = { -1,-1, 0,0,  1,-1, 1,0,  -1,1, 0,1,  1,1, 1,1 };
    glEnableVertexAttribArray(s.position); glEnableVertexAttribArray(s.texCoord);
    glVertexAttribPointer(s.position, 2, GL_FLOAT, GL_FALSE, 4*sizeof(GLfloat), vertices);
    glVertexAttribPointer(s.texCoord, 2, GL_FLOAT, GL_FALSE, 4*sizeof(GLfloat), vertices+2);
    glUniform2f(s.resolution, float(dw), float(dh));
    glUniform4fv(s.rect, 1, rect); glUniform1i(s.filter, filter);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    glDisableVertexAttribArray(s.position); glDisableVertexAttribArray(s.texCoord);
    if (!eglSwapBuffers(s.display, s.surface)) {
        GLOGE("eglSwapBuffers failed: 0x%x", eglGetError()); destroy(); return false;
    }
    return true;
}
}
