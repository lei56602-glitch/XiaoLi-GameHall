// SPDX-License-Identifier: MIT
// GLES2 renderer: upload the native 256x240 frame and let the GPU scale/present it.
#pragma once
#include <android/native_window.h>
#include <cstdint>
#include <cstddef>

namespace nescore::video {
bool render(ANativeWindow* window, const uint32_t* pixels, unsigned width,
            unsigned height, size_t stridePixels, int filter, int layoutMode,
            float zoom, float offsetX, float offsetY);
}
