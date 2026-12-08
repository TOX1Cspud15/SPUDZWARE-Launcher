#pragma once
// Original SPUDZWARE, opt-in Quest experiment. No Vivecraft/QuestCraft code copied.
#include <jni.h>
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <array>
#include <cstdint>
#include <mutex>
#include <string>

namespace spudzware {
struct CopyAbGl {
 PFNGLGETINTEGERVPROC getInteger=nullptr;
 PFNGLISTEXTUREPROC isTexture=nullptr;
 PFNGLGENFRAMEBUFFERSPROC genFbo=nullptr;
 PFNGLBINDFRAMEBUFFERPROC bindFbo=nullptr;
 PFNGLFRAMEBUFFERTEXTURE2DPROC attach=nullptr;
 PFNGLCHECKFRAMEBUFFERSTATUSPROC fboStatus=nullptr;
 PFNGLREADBUFFERPROC readBuffer=nullptr;
 PFNGLBLITFRAMEBUFFERPROC blit=nullptr;
 PFNGLDELETEFRAMEBUFFERSPROC deleteFbo=nullptr;
 PFNGLISENABLEDPROC isEnabled=nullptr;
 PFNGLENABLEPROC enable=nullptr;
 PFNGLDISABLEPROC disable=nullptr;
 PFNGLFLUSHPROC flush=nullptr;
 EGLContext (*currentContext)()=nullptr;
 EGLDisplay (*currentDisplay)()=nullptr;
 // Used only by the separately opted-in 4055 completion experiment.
 PFNGLFINISHPROC finish=nullptr;
 PFNGLGETERRORPROC getError=nullptr;
 PFNGLREADPIXELSPROC readPixels=nullptr;
 PFNGLBINDBUFFERPROC bindBuffer=nullptr;
 PFNGLPIXELSTOREIPROC pixelStore=nullptr;
 uint64_t (*clockNs)()=nullptr; // Optional deterministic host clock.
 bool complete() const;
};
}
#include "xr_copy_completion.h"
namespace spudzware {
struct CopyAbXr {
 PFN_xrCreateSwapchain create=nullptr;
 PFN_xrEnumerateSwapchainImages enumerate=nullptr;
 PFN_xrAcquireSwapchainImage acquire=nullptr;
 PFN_xrWaitSwapchainImage wait=nullptr;
 PFN_xrReleaseSwapchainImage release=nullptr;
 PFN_xrCreateReferenceSpace createSpace=nullptr; // 4056 composition mode only.
 bool complete() const {return create&&enumerate&&acquire&&wait&&release;}
};
// Caller owns this object until the synchronous real xrEndFrame returns.
struct CopyAbSelection {
 XrFrameEndInfo end{};
 XrCompositionLayerProjection projection{};
 XrCompositionLayerQuad quad{};
 std::array<XrCompositionLayerProjectionView,2> views{};
 std::array<const XrCompositionLayerBaseHeader*,1> layers{};
 bool fresh=false;
 bool isQuad=false;
};
class CopyAb {
public:
 explicit CopyAb(bool enabled,bool completion=false,bool composition=false):enabled_(enabled),completion_(completion||composition),composition_(composition){}
 void session(XrSession,EGLDisplay,EGLContext,const CopyAbGl&);
 const XrSwapchainCreateInfo* sourceInfo(XrSession,const XrSwapchainCreateInfo*,XrSwapchainCreateInfo&);
 void created(XrSession,const XrSwapchainCreateInfo*,XrResult,XrSwapchain);
 void enumerated(XrSwapchain,XrResult,uint32_t,uint32_t,const XrSwapchainImageBaseHeader*);
 void state(XrSession,XrSessionState);
 void frame(XrSession,XrResult,const XrFrameState*);
 void acquired(XrSwapchain,XrResult,uint32_t);
 void waited(XrSwapchain,XrResult);
 void beforeRelease(XrSwapchain,const CopyAbXr&);
 void released(XrSwapchain,XrResult);
 const XrFrameEndInfo* select(XrSession,const XrFrameEndInfo*,uint64_t,CopyAbSelection&);
 void submitted(XrResult,uint64_t durationNs=0);
 void destroying(XrSwapchain);
 void sessionDestroyed(XrSession,XrResult);
 std::string snapshot() const;
 std::string event();
private:
 struct Eye {
  XrSwapchain original=XR_NULL_HANDLE,fresh=XR_NULL_HANDLE;
  XrSwapchainCreateInfo shape{};
  std::array<GLuint,64> images{},freshImages{};
  uint32_t count=0,freshCount=0,index=0,freshIndex=0;
  bool acquired=false,waited=false;
  uint64_t copiedFrame=0,releasedFrame=0,copies=0;
 };
 Eye* eye(XrSwapchain);
 bool context() const;
 bool createFresh(Eye&,const CopyAbXr&);
 bool copy(Eye&,uint32_t);
 bool completionFrame();
 std::string snapshotLocked() const;
 void fail(const char*,XrResult=XR_SUCCESS);
 void phase(const char*);
 mutable std::mutex mutex_;
 bool enabled_=false,aborted_=false,finished_=false,shouldRender_=false,started_=false;
 XrSession session_=XR_NULL_HANDLE;
 EGLDisplay display_=EGL_NO_DISPLAY;
 EGLContext context_=EGL_NO_CONTEXT;
 CopyAbGl gl_{};
 std::array<Eye,2> eyes_{};
 size_t count_=0;
 XrSessionState state_=XR_SESSION_STATE_UNKNOWN;
 uint64_t frame_=0,startNs_=0,revision_=0,reported_=0,submittedA_=0,submittedB_=0;
 const char* phase_="OFF";
 const char* failure_="NONE";
 XrResult failureResult_=XR_SUCCESS;
 bool selectedFresh_=false;
 bool completion_=false;
 bool composition_=false,selectedQuad_=false;
 XrSpace viewSpace_=XR_NULL_HANDLE;
 uint64_t selectionFrame_=0,lastSubmittedFrame_=0,quadOriginalChain_=0,quadFreshChain_=0;
 uint32_t quadImageIndex_=0;
 GLuint quadTexture_=0;
 XrResult lastSubmittedResult_=XR_SUCCESS;
 const char* lastSubmissionKind_="NONE";
 XrCompositionLayerQuad lastQuad_{};
 uint64_t phaseFrame_=0;
 CopyCompletionProbe completionProbe_{};
};
bool copy_ab_requested();
bool copy_completion_requested();
bool copy_composition_requested();
CopyAb& copy_ab();
}
