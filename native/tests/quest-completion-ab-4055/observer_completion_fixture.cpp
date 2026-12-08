// Execute the production observer hooks and actual copy controller together.
#define main unused_baseline_visual_main
#include "../quest-runtime-4041/visual_pipeline_fixture.cpp"
#undef main
#include <chrono>
#include <cstring>
namespace {spudzware::CopyAbGl copyAbTestGl;}
static uintptr_t originals=100,fresh=1000;
static int copyFlushes=0;
static void twoFbos(GLsizei n,GLuint* out){assert(n==2);out[0]=91;out[1]=92;}
static void copyFlush(){++copyFlushes;}
static void completionFinish(){assert(false);} // First A frame must never finish/read.
static GLenum completionError(){return GL_NO_ERROR;}
static void completionRead(GLint,GLint,GLsizei,GLsizei,GLenum,GLenum,void*){assert(false);}

static XrResult createForAb(XrSession,const XrSwapchainCreateInfo* info,XrSwapchain* out){
 bool destination=info->usageFlags&XR_SWAPCHAIN_USAGE_TRANSFER_DST_BIT;
 *out=(XrSwapchain)(destination?fresh++:originals++);return XR_SUCCESS;
}
static XrResult imagesForAb(XrSwapchain chain,uint32_t cap,uint32_t* count,XrSwapchainImageBaseHeader* out){
 *count=2;if(cap){auto* images=(XrSwapchainImageOpenGLESKHR*)out;for(int i=0;i<2;i++)images[i].image=uintptr_t(chain)*10+i;}return XR_SUCCESS;
}
static bool enabledAb=false,called=false;
static const XrFrameEndInfo* originalEnd=nullptr;
static XrResult inspectEnd(XrSession session,const XrFrameEndInfo* info){
 assert(session==game);called=true;
 if(enabledAb){
  assert(info!=originalEnd&&info->displayTime==originalEnd->displayTime&&info->environmentBlendMode==originalEnd->environmentBlendMode);
  auto* layer=(const XrCompositionLayerProjection*)info->layers[0];auto* original=(const XrCompositionLayerProjection*)originalEnd->layers[0];
  assert(layer!=original&&layer->space==original->space&&layer->layerFlags==original->layerFlags);
  for(int i=0;i<2;i++){auto expected=original->views[i];expected.subImage.swapchain=(XrSwapchain)uintptr_t(1000+i);assert(!std::memcmp(&layer->views[i],&expected,sizeof(expected)));}
 }else assert(info==originalEnd);
 return XR_FRAME_DISCARDED;
}
int main(int argc,char** argv){
 assert(argc==2);enabledAb=!std::strcmp(argv[1],"enabled");
 unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");unsetenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR");unsetenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR");unsetenv("SPUDZWARE_XR_KNOWN_COLOR");
 if(enabledAb)setenv("SPUDZWARE_XR_COPY_COMPLETION_AB","1",1);else unsetenv("SPUDZWARE_XR_COPY_COMPLETION_AB");
 copyAbTestGl={glGetIntegerv,glIsTexture,twoFbos,glBindFramebuffer,glFramebufferTexture2D,glCheckFramebufferStatus,glReadBuffer,glBlitFramebuffer,glDeleteFramebuffers,glIsEnabled,glEnable,glDisable,copyFlush,eglGetCurrentContext,eglGetCurrentDisplay,completionFinish,completionError,completionRead,glBindBuffer,glPixelStorei};
 real_xrCreateSession=fakeCreate;real_xrCreateSwapchain=createForAb;real_xrEnumerateSwapchainImages=imagesForAb;
 real_xrBeginSession=fakeBegin;real_xrWaitFrame=fakeWait;real_xrBeginFrame=fakeBeginFrame;
 real_xrAcquireSwapchainImage=fakeAcquire;real_xrWaitSwapchainImage=fakeWaitImage;real_xrReleaseSwapchainImage=fakeRelease;real_xrPollEvent=fakePoll;real_xrEndFrame=inspectEnd;
 XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=(EGLDisplay)1;binding.context=(EGLContext)3;binding.config=(EGLConfig)4;
 XrSessionCreateInfo create{XR_TYPE_SESSION_CREATE_INFO};create.next=&binding;XrSession owner;assert(observe_xrCreateSession((XrInstance)9,&create,&owner)==XR_SUCCESS);
 XrSwapchain chains[2];XrSwapchainCreateInfo shape{XR_TYPE_SWAPCHAIN_CREATE_INFO};shape.width=shape.height=100;shape.arraySize=shape.sampleCount=shape.faceCount=shape.mipCount=1;shape.format=GL_RGBA8;shape.usageFlags=XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT;
 for(int i=0;i<2;i++){
  assert(observe_xrCreateSwapchain(game,&shape,&chains[i])==XR_SUCCESS);uint32_t count=0;
  XrSwapchainImageOpenGLESKHR images[2]={{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR},{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR}};
  assert(observe_xrEnumerateSwapchainImages(chains[i],2,&count,(XrSwapchainImageBaseHeader*)images)==XR_SUCCESS);
 }
 XrSessionBeginInfo beginSession{XR_TYPE_SESSION_BEGIN_INFO};observe_xrBeginSession(game,&beginSession);XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};observe_xrPollEvent((XrInstance)9,&event);
 XrFrameWaitInfo waitFrame{XR_TYPE_FRAME_WAIT_INFO};XrFrameState state{XR_TYPE_FRAME_STATE};observe_xrWaitFrame(game,&waitFrame,&state);
 XrFrameBeginInfo beginFrame{XR_TYPE_FRAME_BEGIN_INFO};observe_xrBeginFrame(game,&beginFrame);
 for(auto chain:chains){uint32_t index=999;XrSwapchainImageAcquireInfo acquire{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};observe_xrAcquireSwapchainImage(chain,&acquire,&index);XrSwapchainImageWaitInfo waitImage{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};observe_xrWaitSwapchainImage(chain,&waitImage);XrSwapchainImageReleaseInfo release{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};observe_xrReleaseSwapchainImage(chain,&release);}
 XrCompositionLayerProjectionView views[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
 for(int i=0;i<2;i++){views[i].subImage={chains[i],{{0,0},{100,100}},0};views[i].pose.orientation.w=1;views[i].fov={-.8f,.7f,.9f,-.6f};}
 XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)19;projection.viewCount=2;projection.views=views;
 const XrCompositionLayerBaseHeader* layers[]={(const XrCompositionLayerBaseHeader*)&projection};
 XrFrameEndInfo info{XR_TYPE_FRAME_END_INFO};info.layerCount=1;info.layers=layers;info.displayTime=987654321;info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;
 auto prior=info;auto priorProjection=projection;XrCompositionLayerProjectionView priorViews[2];std::memcpy(priorViews,views,sizeof(views));
 originalEnd=&info;assert(observe_xrEndFrame(game,&info)==XR_FRAME_DISCARDED&&called);
 assert(!std::memcmp(&info,&prior,sizeof(info))&&!std::memcmp(&projection,&priorProjection,sizeof(projection))&&!std::memcmp(views,priorViews,sizeof(views)));
 assert(readFbo==37&&drawFbo==42&&scissor&&copyFlushes==(enabledAb?2:0)&&blits==(enabledAb?2:0));
 std::string snapshot=spudzware_xr_visual_snapshot();
 if(enabledAb)assert(snapshot.find("END_FRAME_NOT_SUCCESS")!=std::string::npos&&snapshot.find("1000")!=std::string::npos);
 else assert(snapshot.find("\"copyAB\":{\"enabled\":false}")!=std::string::npos);
 puts(enabledAb?"PASS enabled observer: real copy hooks, fresh submission only, exact discarded result, original structures and GL bindings preserved":"PASS disabled observer: original pointer/result, no copy driver calls");
}
