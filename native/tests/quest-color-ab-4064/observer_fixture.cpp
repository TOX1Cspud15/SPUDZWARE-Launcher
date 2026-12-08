#include <iostream>
#include <map>
#include <vector>
#include <cstring>
#define main original_visual_main
#include "../quest-runtime-4041/visual_pipeline_fixture.cpp"
#undef main
#define main original_color_main
namespace color_double {
#include "color_fixture.cpp"
}
#undef main
#include "xr_presentation_diagnostics.h"
namespace {uint64_t colorAbTestNowNs=1000000000;spudzware::ColorAbGl colorAbTestGl=color_double::gl();}
static const XrFrameEndInfo* expected=nullptr;static int endCalls=0;
static XrResult exactEnd(XrSession s,const XrFrameEndInfo* info){assert(s==game&&info==expected);++endCalls;return endResult;}
static XrResult waitPredicted(XrSession s,const XrFrameWaitInfo* i,XrFrameState* out){auto r=fakeWait(s,i,out);out->predictedDisplayTime=123456;return r;}
static int sessionCreates=0,chainCreates=0;
static XrResult countedCreate(XrInstance a,const XrSessionCreateInfo* b,XrSession* c){++sessionCreates;return fakeCreate(a,b,c);}
static XrResult countedChain(XrSession a,const XrSwapchainCreateInfo* b,XrSwapchain* c){++chainCreates;return fakeChain(a,b,c);}
static uint32_t chosenIndex=0;
static XrResult acquireIndex(XrSwapchain,const XrSwapchainImageAcquireInfo*,uint32_t* out){*out=chosenIndex;return XR_SUCCESS;}
int main(int argc,char** argv){
 assert(argc==3);bool enabled=std::string(argv[1])=="enabled";
 if(enabled)setenv("SPUDZWARE_XR_COLOR_AB","1",1);else unsetenv("SPUDZWARE_XR_COLOR_AB");
 unsetenv("SPUDZWARE_XR_KNOWN_COLOR");unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");setenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR",argv[2],1);
 real_xrCreateSession=countedCreate;real_xrCreateSwapchain=countedChain;real_xrEnumerateSwapchainImages=fakeImages;real_xrBeginSession=fakeBegin;
 real_xrWaitFrame=waitPredicted;real_xrBeginFrame=fakeBeginFrame;real_xrLocateViews=fakeLocate;real_xrAcquireSwapchainImage=acquireIndex;
 real_xrWaitSwapchainImage=fakeWaitImage;real_xrReleaseSwapchainImage=fakeRelease;real_xrPollEvent=fakePoll;real_xrEndFrame=exactEnd;
 XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=(EGLDisplay)1;binding.context=(EGLContext)3;binding.config=(EGLConfig)4;
 XrSessionCreateInfo create{XR_TYPE_SESSION_CREATE_INFO};create.next=&binding;XrSession owner=XR_NULL_HANDLE;assert(observe_xrCreateSession((XrInstance)9,&create,&owner)==XR_SUCCESS);
 XrSwapchain chains[2];XrSwapchainCreateInfo shape{XR_TYPE_SWAPCHAIN_CREATE_INFO};shape.width=100;shape.height=110;shape.arraySize=shape.sampleCount=1;shape.format=GL_RGBA8;
 for(int i=0;i<2;i++){assert(observe_xrCreateSwapchain(game,&shape,&chains[i])==XR_SUCCESS);uint32_t count=0;XrSwapchainImageOpenGLESKHR images[2]={{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR},{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR}};assert(observe_xrEnumerateSwapchainImages(chains[i],2,&count,(XrSwapchainImageBaseHeader*)images)==XR_SUCCESS);}
 XrSessionBeginInfo start{XR_TYPE_SESSION_BEGIN_INFO};observe_xrBeginSession(game,&start);XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};observe_xrPollEvent((XrInstance)9,&event);
 XrCompositionLayerProjectionView views[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
 for(int i=0;i<2;i++){views[i].subImage={chains[1-i],{{0,0},{100,110}},0};views[i].pose.orientation.w=1;views[i].fov={-.7f,.7f,.7f,-.7f};}
 XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)1;projection.viewCount=2;projection.views=views;
 const XrCompositionLayerBaseHeader* layers[]={(const XrCompositionLayerBaseHeader*)&projection};
 XrFrameEndInfo info{XR_TYPE_FRAME_END_INFO};info.displayTime=123456;info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;info.layerCount=1;info.layers=layers;expected=&info;
 auto frame=[&](uint64_t ns,uint32_t index){
  colorAbTestNowNs=ns;chosenIndex=index;
  XrFrameWaitInfo wait{XR_TYPE_FRAME_WAIT_INFO};XrFrameState state{XR_TYPE_FRAME_STATE};assert(observe_xrWaitFrame(game,&wait,&state)==XR_SUCCESS);
  XrFrameBeginInfo begin{XR_TYPE_FRAME_BEGIN_INFO};assert(observe_xrBeginFrame(game,&begin)==XR_SUCCESS);
  for(auto chain:chains){uint32_t n=9;XrSwapchainImageAcquireInfo a{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};assert(observe_xrAcquireSwapchainImage(chain,&a,&n)==XR_SUCCESS&&n==index);XrSwapchainImageWaitInfo w{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};w.timeout=XR_INFINITE_DURATION;assert(observe_xrWaitSwapchainImage(chain,&w)==XR_SUCCESS);color_double::pixel={50,70,90,255};XrSwapchainImageReleaseInfo release{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};assert(observe_xrReleaseSwapchainImage(chain,&release)==XR_SUCCESS);}
  auto old=info;auto p=projection;XrCompositionLayerProjectionView oldViews[2];std::memcpy(oldViews,views,sizeof(views));
  assert(observe_xrEndFrame(game,&info)==endResult);assert(!std::memcmp(&old,&info,sizeof(info))&&!std::memcmp(&p,&projection,sizeof(p))&&!std::memcmp(oldViews,views,sizeof(views)));
 };
 frame(1000000000,1);frame(2000000000,0);assert(color_double::clears==0);
 frame(21000000000ULL,1);assert(color_double::clears==(enabled?2:0));
 frame(31000000000ULL,0);assert(color_double::clears==(enabled?2:0));
 frame(51000000000ULL,1);endResult=XR_FRAME_DISCARDED;frame(52000000000ULL,0);
 assert(sessionCreates==1&&chainCreates==2);assert(endCalls==6&&color_double::finishes==(enabled?6:0));color_double::restored();
 spudzware::presentation_shutdown();puts("PASS: same game session and projection pointer/bytes, original results, rotating release indices, colour only in middle phase; no new XR dispatch.");
}
