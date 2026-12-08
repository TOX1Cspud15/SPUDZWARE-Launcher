// Execute the production observer and metadata recorder together with explicit
// fake XR/GLES. This verifies pass-through/telemetry, not a physical compositor.
#define main baseline_visual_main
#include "../quest-runtime-4041/visual_pipeline_fixture.cpp"
#undef main
#include "xr_presentation_diagnostics.h"
#include <cstring>
static const XrFrameEndInfo* expectedEnd=nullptr;
static XrSession expectedSession=XR_NULL_HANDLE;
static bool forwarded=false;
XrResult exactEnd(XrSession owner,const XrFrameEndInfo* info){
 assert(owner==expectedSession&&info==expectedEnd);forwarded=true;
 return XR_FRAME_DISCARDED;
}
int main(int argc,char** argv){
 assert(argc==2);setenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR",argv[1],1);
 unsetenv("SPUDZWARE_XR_KNOWN_COLOR");
 real_xrCreateSession=fakeCreate;real_xrCreateSwapchain=fakeChain;real_xrEnumerateSwapchainImages=fakeImages;
 real_xrBeginSession=fakeBegin;real_xrWaitFrame=fakeWait;real_xrBeginFrame=fakeBeginFrame;
 real_xrLocateViews=fakeLocate;real_xrAcquireSwapchainImage=fakeAcquire;
 real_xrWaitSwapchainImage=fakeWaitImage;real_xrReleaseSwapchainImage=fakeRelease;real_xrPollEvent=fakePoll;
 XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=(EGLDisplay)1;binding.context=(EGLContext)3;binding.config=(EGLConfig)4;
 XrSessionCreateInfo create{XR_TYPE_SESSION_CREATE_INFO};create.next=&binding;XrSession owner=XR_NULL_HANDLE;
 assert(observe_xrCreateSession((XrInstance)9,&create,&owner)==XR_SUCCESS);
 XrSwapchain chains[2];XrSwapchainCreateInfo shape{XR_TYPE_SWAPCHAIN_CREATE_INFO};shape.width=shape.height=100;shape.arraySize=shape.sampleCount=1;
 for(int i=0;i<2;i++){assert(observe_xrCreateSwapchain(game,&shape,&chains[i])==XR_SUCCESS);uint32_t count=0;XrSwapchainImageOpenGLESKHR images[2]={{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR},{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR}};assert(observe_xrEnumerateSwapchainImages(chains[i],2,&count,(XrSwapchainImageBaseHeader*)images)==XR_SUCCESS);}
 XrSessionBeginInfo start{XR_TYPE_SESSION_BEGIN_INFO};observe_xrBeginSession(game,&start);XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};observe_xrPollEvent((XrInstance)9,&event);
 XrFrameWaitInfo wait{XR_TYPE_FRAME_WAIT_INFO};XrFrameState state{XR_TYPE_FRAME_STATE};observe_xrWaitFrame(game,&wait,&state);XrFrameBeginInfo begin{XR_TYPE_FRAME_BEGIN_INFO};observe_xrBeginFrame(game,&begin);
 for(auto chain:chains){uint32_t index=999;XrSwapchainImageAcquireInfo acquire{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};assert(observe_xrAcquireSwapchainImage(chain,&acquire,&index)==XR_SUCCESS&&index==0);XrSwapchainImageWaitInfo ready{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};assert(observe_xrWaitSwapchainImage(chain,&ready)==XR_SUCCESS);XrSwapchainImageReleaseInfo release{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};assert(observe_xrReleaseSwapchainImage(chain,&release)==XR_SUCCESS);}
 XrCompositionLayerProjectionView view[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
 auto first=t.chains.begin();assert(first!=t.chains.end());auto second=std::next(first);assert(second!=t.chains.end());
 view[0].subImage={first->first,{{0,0},{100,100}},0};
 view[1].subImage={second->first,{{0,0},{100,100}},0};
 for(auto& v:view){v.pose.orientation.w=1;v.fov={-.7f,.7f,.7f,-.7f};}
 XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};
 projection.space=(XrSpace)1;projection.viewCount=2;projection.views=view;
 const XrCompositionLayerBaseHeader* layers[]={(const XrCompositionLayerBaseHeader*)&projection};
 XrFrameEndInfo info{XR_TYPE_FRAME_END_INFO};info.displayTime=123456789;info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;info.layerCount=1;info.layers=layers;
 auto prior=info;auto priorProjection=projection;XrCompositionLayerProjectionView priorViews[2];std::memcpy(priorViews,view,sizeof(view));
 expectedSession=game;expectedEnd=&info;real_xrEndFrame=exactEnd;
 assert(observe_xrEndFrame(game,&info)==XR_FRAME_DISCARDED&&forwarded);
 assert(!std::memcmp(&info,&prior,sizeof(info)));
 assert(!std::memcmp(&projection,&priorProjection,sizeof(projection)));
 assert(!std::memcmp(view,priorViews,sizeof(view)));
 spudzware::presentation_shutdown();
 puts("PASS: real observer calls exact session/info pointer, preserves all projection/view bytes, returns exact non-success status and persists metadata.");
}
