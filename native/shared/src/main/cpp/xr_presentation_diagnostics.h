#pragma once
#include <openxr/openxr.h>
#include <cstdint>

// Opt-in metadata recorder. Never calls OpenXR, EGL, GL, or JNI; never changes
// application arguments/results. All inputs are copied during the call.
namespace spudzware {
bool presentation_prepare() noexcept;
uint64_t presentation_begin(const char* internalApi, uint64_t object=0) noexcept;
void presentation_result(uint64_t call, int result) noexcept;
void presentation_wait_frame(uint64_t call, XrSession session, XrResult result,
                             const XrFrameState* state) noexcept;
void presentation_locate_views(uint64_t call, XrSession session,
    const XrViewLocateInfo* request, XrResult result, const XrViewState* state,
    uint32_t capacity, uint32_t count, const XrView* views) noexcept;
void presentation_create_swapchain(uint64_t call, XrSession session, XrResult result,
    const XrSwapchainCreateInfo* info, XrSwapchain chain) noexcept;
void presentation_destroy_swapchain(uint64_t call, XrSwapchain chain, XrResult result) noexcept;
void presentation_enumerate_images(uint64_t call, XrSwapchain chain, XrResult result,
    uint32_t capacity, uint32_t count, const XrSwapchainImageBaseHeader* images) noexcept;
void presentation_acquire(uint64_t call, XrSwapchain chain, XrResult result, uint32_t index) noexcept;
void presentation_wait_image(uint64_t call, XrSwapchain chain, XrDuration timeout, XrResult result) noexcept;
void presentation_release_entry(uint64_t call, XrSwapchain chain) noexcept;
void presentation_release(uint64_t call, XrSwapchain chain, XrResult result) noexcept;
void presentation_end_frame_entry(uint64_t call, XrSession session, const XrFrameEndInfo* info) noexcept;
void presentation_session_state(XrSession session, XrSessionState state) noexcept;
void presentation_marker(const char* internalMarker) noexcept;
// Existing GL diagnostics may annotate an actual completed readback with the
// same chain/index/frame. Calling this alone does not establish pixel contents.
void presentation_capture(uint64_t frame, XrSwapchain chain, uint32_t index,
                          uint32_t texture, const char* internalStatus) noexcept;
// Optional orderly drain; never call from inside an XR callback/observer lock.
// Runtime death can preclude this. The writer checkpoints the rolling tail.
void presentation_shutdown() noexcept;
}
