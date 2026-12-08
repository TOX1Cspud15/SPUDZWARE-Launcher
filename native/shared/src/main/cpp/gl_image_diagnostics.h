#pragma once
#include <stdint.h>
#include <EGL/egl.h>

#ifdef __cplusplus
extern "C" {
#endif
// Parses only bounded, recognized allocation/completion facts; retains no log text.
__attribute__((visibility("default"))) void spudzware_eye_capture_note_line(const char* line);
// Render-thread observation of normal 2D, single-sample images before XR release.
// Chain IDs deliberately carry no inferred left/right label.
void spudzware_eye_capture_release(uint64_t frame, uint64_t chain, uint32_t index,
    uint32_t texture, uint32_t width, uint32_t height,
    EGLDisplay expectedDisplay, EGLContext expectedContext);
#ifdef __cplusplus
}
#endif
