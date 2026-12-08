// Production hooks + controller, host XR/GLES doubles. No device result claim.
#define main unused_baseline_visual_main
#include "../quest-runtime-4041/visual_pipeline_fixture.cpp"
#undef main
#include <cstring>
namespace {spudzware::CopyAbGl copyAbTestGl;}
static uint64_t ticks=1000000000ULL;
static uint64_t clockNs(){return ++ticks;}
static int finishes=0,flushes=0,spaceCalls=0;
static void finish(){++finishes;}
static GLenum error(){return GL_NO_ERROR;}
static void readForbidden(GLint,GLint,GLsizei,GLsizei,GLenum,GLenum,void*){assert(false);}
static void twoFbos(GLsizei n,GLuint* out){assert(n==2);out[0]=91;out[1]=92;}
static void flush(){++flushes;}
static uintptr_t originals=100,fresh=1000;
static XrResult createChain(XrSession,const XrSwapchainCreateInfo* info,XrSwapchain* out){*out=(XrSwapchain)(info->usageFlags&XR_SWAPCHAIN_USAGE_TRANSFER_DST_BIT?fresh++:originals++);return XR_SUCCESS;}
static XrResult images(XrSwapchain chain,uint32_t cap,uint32_t* count,XrSwapchainImageBaseHeader* out){*count=2;if(cap){auto* images=(XrSwapchainImageOpenGLESKHR*)out;for(int i=0;i<2;i++)images[i].image=uintptr_t(chain)*10+i;}return XR_SUCCESS;}
static XrResult space(XrSession owner,const XrReferenceSpaceCreateInfo* info,XrSpace* out){assert(owner==game&&info->referenceSpaceType==XR_REFERENCE_SPACE_TYPE_VIEW&&info->poseInReferenceSpace.orientation.w==1);*out=(XrSpace)77;++spaceCalls;return XR_SUCCESS;}
static bool enabled=false,wantQuad=false;
static XrResult desiredResult=XR_SUCCESS;
static const XrFrameEndInfo* originalEnd=nullptr;
static XrResult inspect(XrSession owner,const XrFrameEndInfo* info){
 assert(owner==game&&originalEnd);assert(info->displayTime==originalEnd->displayTime&&info->environmentBlendMode==originalEnd->environmentBlendMode&&info->layerCount==1);
 if(!enabled){assert(info==originalEnd);return desiredResult;}
 assert(info!=originalEnd);auto* layer=info->layers[0];assert(layer->layerFlags==0);
 if(wantQuad){
  assert(layer->type==XR_TYPE_COMPOSITION_LAYER_QUAD);auto* q=(const XrCompositionLayerQuad*)layer;
  assert(q->space==(XrSpace)77&&q->eyeVisibility==XR_EYE_VISIBILITY_BOTH&&q->subImage.swapchain==(XrSwapchain)1000);
  assert(q->subImage.imageRect.extent.width==100&&q->subImage.imageRect.extent.height==100&&!q->subImage.imageArrayIndex);
  assert(q->pose.position.z==-2&&q->pose.orientation.w==1&&q->size.width==.8f&&q->size.height==.8f);
 }else{
  assert(layer->type==XR_TYPE_COMPOSITION_LAYER_PROJECTION);auto* p=(const XrCompositionLayerProjection*)layer;auto* original=(const XrCompositionLayerProjection*)originalEnd->layers[0];assert(p->space==original->space&&p->viewCount==2);
  for(int i=0;i<2;i++){auto expected=original->views[i];expected.subImage.swapchain=(XrSwapchain)uintptr_t(1000+i);assert(!std::memcmp(&expected,&p->views[i],sizeof(expected)));}
 }
 return desiredResult;
}
int main(int argc,char** argv){
 assert(argc==2);std::string mode=argv[1];enabled=mode!="disabled";
 for(auto* name:{"SPUDZWARE_XR_PIXEL_DIAGNOSTICS","SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR","SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR","SPUDZWARE_XR_KNOWN_COLOR","SPUDZWARE_XR_COPY_AB","SPUDZWARE_XR_COPY_COMPLETION_AB","SPUDZWARE_XR_COPY_COMPOSITION_AB"})unsetenv(name);
 if(enabled)setenv("SPUDZWARE_XR_COPY_COMPOSITION_AB","1",1);
 copyAbTestGl={glGetIntegerv,glIsTexture,twoFbos,glBindFramebuffer,glFramebufferTexture2D,glCheckFramebufferStatus,glReadBuffer,glBlitFramebuffer,glDeleteFramebuffers,glIsEnabled,glEnable,glDisable,flush,eglGetCurrentContext,eglGetCurrentDisplay,finish,error,readForbidden,glBindBuffer,glPixelStorei,clockNs};
 real_xrCreateSession=fakeCreate;real_xrCreateSwapchain=createChain;real_xrEnumerateSwapchainImages=images;real_xrCreateReferenceSpace=space;
 real_xrBeginSession=fakeBegin;real_xrWaitFrame=fakeWait;real_xrBeginFrame=fakeBeginFrame;real_xrAcquireSwapchainImage=fakeAcquire;real_xrWaitSwapchainImage=fakeWaitImage;real_xrReleaseSwapchainImage=fakeRelease;real_xrPollEvent=fakePoll;real_xrEndFrame=inspect;
 XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=(EGLDisplay)1;binding.context=(EGLContext)3;binding.config=(EGLConfig)4;
 XrSessionCreateInfo create{XR_TYPE_SESSION_CREATE_INFO};create.next=&binding;XrSession owner;assert(observe_xrCreateSession((XrInstance)9,&create,&owner)==XR_SUCCESS);
 XrSwapchain chains[2];XrSwapchainCreateInfo shape{XR_TYPE_SWAPCHAIN_CREATE_INFO};shape.width=shape.height=100;shape.arraySize=shape.sampleCount=shape.faceCount=shape.mipCount=1;shape.format=GL_RGBA8;shape.usageFlags=XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT;
 for(int i=0;i<2;i++){assert(observe_xrCreateSwapchain(game,&shape,&chains[i])==XR_SUCCESS);uint32_t count=0;XrSwapchainImageOpenGLESKHR images[2]={{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR},{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR}};assert(observe_xrEnumerateSwapchainImages(chains[i],2,&count,(XrSwapchainImageBaseHeader*)images)==XR_SUCCESS);}
 XrSessionBeginInfo beginSession{XR_TYPE_SESSION_BEGIN_INFO};observe_xrBeginSession(game,&beginSession);XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};observe_xrPollEvent((XrInstance)9,&event);
 XrCompositionLayerProjectionView views[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
 for(int i=0;i<2;i++){views[i].subImage={chains[i],{{0,0},{100,100}},0};views[i].pose.orientation.w=1;views[i].fov={-.8f,.7f,.9f,-.6f};}
 XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)19;projection.viewCount=2;projection.views=views;
 const XrCompositionLayerBaseHeader* layers[]={(const XrCompositionLayerBaseHeader*)&projection};XrFrameEndInfo info{XR_TYPE_FRAME_END_INFO};info.layerCount=1;info.layers=layers;info.displayTime=987654321;info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;originalEnd=&info;
 auto prior=info;auto priorProjection=projection;XrCompositionLayerProjectionView priorViews[2];std::memcpy(priorViews,views,sizeof(views));
 auto render=[&](){
  XrFrameWaitInfo wait{XR_TYPE_FRAME_WAIT_INFO};XrFrameState state{XR_TYPE_FRAME_STATE};observe_xrWaitFrame(game,&wait,&state);XrFrameBeginInfo begin{XR_TYPE_FRAME_BEGIN_INFO};observe_xrBeginFrame(game,&begin);
  for(auto chain:chains){uint32_t index=999;XrSwapchainImageAcquireInfo a{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};observe_xrAcquireSwapchainImage(chain,&a,&index);XrSwapchainImageWaitInfo w{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};observe_xrWaitSwapchainImage(chain,&w);XrSwapchainImageReleaseInfo r{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};observe_xrReleaseSwapchainImage(chain,&r);}
  assert(observe_xrEndFrame(game,&info)==desiredResult);
  assert(!std::memcmp(&prior,&info,sizeof(info))&&!std::memcmp(&priorProjection,&projection,sizeof(projection))&&!std::memcmp(priorViews,views,sizeof(views)));
  assert(readFbo==37&&drawFbo==42&&scissor);
 };
 int frames=1;
 if(mode=="quad"||mode=="return-projection"){render();ticks=22000000000ULL;wantQuad=true;++frames;if(mode=="return-projection"){render();ticks=42000000000ULL;wantQuad=false;++frames;}}
 desiredResult=XR_FRAME_DISCARDED;render();
 assert(finishes==(enabled?frames*2:0)&&flushes==finishes&&blits==finishes&&spaceCalls==(enabled?1:0));
 auto snapshot=std::string(spudzware_xr_visual_snapshot());if(enabled){assert(snapshot.find("END_FRAME_NOT_SUCCESS")!=std::string::npos);assert(snapshot.find(mode=="quad"?"HEADLOCKED_QUAD":"STEREO_PROJECTION")!=std::string::npos);}else assert(snapshot.find("\"copyAB\":{\"enabled\":false}")!=std::string::npos);
 puts("PASS production composition observer: exact XR result, layer selection, no readback, constant completion and original structures preserved");
}
