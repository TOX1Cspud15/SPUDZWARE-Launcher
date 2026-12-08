#pragma once
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <openxr/openxr.h>
#include <array>
#include <cstdint>
#include <map>
#include <string>

namespace spudzware {
struct ColorAbGl {
 decltype(&glGetIntegerv) integer=nullptr; decltype(&glGetBooleanv) boolean=nullptr;
 decltype(&glGetFloatv) floating=nullptr; decltype(&glIsEnabled) enabled=nullptr;
 decltype(&glEnable) enable=nullptr; decltype(&glDisable) disable=nullptr;
 decltype(&glColorMask) mask=nullptr; decltype(&glClearColor) clearColor=nullptr;
 decltype(&glClear) clear=nullptr; decltype(&glGenFramebuffers) gen=nullptr;
 decltype(&glBindFramebuffer) bind=nullptr; decltype(&glFramebufferTexture2D) attach=nullptr;
 decltype(&glCheckFramebufferStatus) status=nullptr; decltype(&glDeleteFramebuffers) erase=nullptr;
 decltype(&glReadBuffer) readBuffer=nullptr; decltype(&glBindBuffer) buffer=nullptr;
 decltype(&glPixelStorei) pixelStore=nullptr; decltype(&glReadPixels) read=nullptr;
 decltype(&glFinish) finish=nullptr; decltype(&glGetError) error=nullptr;
 decltype(&eglGetCurrentDisplay) display=nullptr; decltype(&eglGetCurrentContext) context=nullptr;
};
struct ColorAbImage {
 XrSession session=XR_NULL_HANDLE; XrSwapchain chain=XR_NULL_HANDLE;
 uint32_t index=0,texture=0,width=0,height=0,array=0,samples=0; int64_t format=0;
 bool acquired=false,waited=false;
};
// No XR dispatch table: this controller cannot create or replace any XR object or call.
class ColorProjectionAb {
public:
 void session(XrSession,EGLDisplay,EGLContext,ColorAbGl);
 void state(XrSession,XrSessionState);
 void frame(XrSession,XrResult,const XrFrameState*,uint64_t monotonicNs);
 void begin(XrResult);
 void beforeRelease(const ColorAbImage&);
 void released(XrSwapchain,XrResult);
 void beforeEnd(XrSession,const XrFrameEndInfo*,uint64_t monotonicNs);
 void submitted(XrResult);
 void destroyed(XrSession);
 void invalidate(const char* reason){fail(reason);}
 std::string event();
private:
 struct Sample {ColorAbImage image;uint64_t frame=0;bool released=false,handled=false;int phase=-1;std::array<uint8_t,4> rgba{};bool sampled=false;uint64_t completionNs=0;};
 void fail(const char*);void note();bool gpu(Sample&,int eye);bool sameShape(const XrFrameEndInfo*,bool learn);
 XrSession session_=XR_NULL_HANDLE;EGLDisplay display_=EGL_NO_DISPLAY;EGLContext context_=EGL_NO_CONTEXT;ColorAbGl gl_{};
 XrSessionState state_=XR_SESSION_STATE_UNKNOWN;uint64_t frame_=0,ns_=0,start_=0,pendingNs_=0;
 XrTime predictedDisplayTime_=0;
 bool started_=false,aborted_=false,done_=false,shouldRender_=false,begun_=false,pending_=false;
 int phase_=-1;const char* reason_="WAITING_FOR_VALID_GAME_PROJECTION";
 GLenum priorError_=GL_NO_ERROR,operationError_=GL_NO_ERROR;
 bool projectionMatched_=false,hasEndResult_=false;
 uint32_t actualLayerCount_=0;XrEnvironmentBlendMode actualBlend_=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
 XrCompositionLayerFlags actualFlags_=0;XrSpace actualSpace_=XR_NULL_HANDLE;XrTime submittedDisplayTime_=0;XrResult lastEndResult_=XR_SUCCESS;
 std::map<XrSwapchain,Sample> samples_;std::array<XrSwapchain,2> chains_{};
 std::array<XrSwapchainSubImage,2> sub_{};XrSpace space_=XR_NULL_HANDLE;XrCompositionLayerFlags flags_=0;XrEnvironmentBlendMode blend_=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
 std::array<uint64_t,3> accepted_{};std::array<int,2> sampledPhase_{{-9,-9}};std::string event_;
};
bool color_ab_requested();
ColorProjectionAb& color_ab();
}
