// Host execution of production observers. XR/GLES below are explicit test doubles,
// not headset results. Verify pass-through, frame qualification and GL state restoration.
#include <cassert>
#include <cstdarg>
#include <cstdio>
#include <vector>
#include <string>
#include "openxr_visual_trace.cpp"
static int notifications=0;static EGLContext current=(EGLContext)3;
static bool pixelsNonblack=true,rightNonblack=true,scissor=true;static GLint drawFbo=42,renderbuffer=62,attachedLayer=0;static int blits=0;static GLint readFbo=37,pbo=83,alignment=8,rowLength=19,skipRows=2,skipPixels=3;
extern "C" int __android_log_print(int,const char*,const char*,...){return 0;}
extern "C" void spudzware_runtime_detail(const char*,int,const char*,const char*){}
extern "C" void spudzware_openxr_presented(int value){notifications=value;}
extern "C" EGLDisplay eglGetCurrentDisplay(){return (EGLDisplay)1;}
extern "C" EGLContext eglGetCurrentContext(){return current;}
extern "C" EGLSurface eglGetCurrentSurface(EGLint){return (EGLSurface)2;}
extern "C" void glGetIntegerv(GLenum name,GLint* out){switch(name){case GL_MAJOR_VERSION:*out=3;break;case GL_MINOR_VERSION:*out=2;break;case GL_DRAW_FRAMEBUFFER_BINDING:*out=drawFbo;break;case GL_RENDERBUFFER_BINDING:*out=renderbuffer;break;case GL_READ_FRAMEBUFFER_BINDING:*out=readFbo;break;case GL_PIXEL_PACK_BUFFER_BINDING:*out=pbo;break;case GL_PACK_ALIGNMENT:*out=alignment;break;case GL_PACK_ROW_LENGTH:*out=rowLength;break;case GL_PACK_SKIP_ROWS:*out=skipRows;break;case GL_PACK_SKIP_PIXELS:*out=skipPixels;break;case GL_VIEWPORT:out[0]=out[1]=0;out[2]=out[3]=100;break;default:*out=0;}}
extern "C" const GLubyte* glGetString(GLenum){return (const GLubyte*)"FAKE TEST GLES";}
extern "C" GLboolean glIsTexture(GLuint id){return id>=100;}
extern "C" void glGenFramebuffers(GLsizei,GLuint* id){*id=91;}
extern "C" void glBindFramebuffer(GLenum target,GLuint id){if(target!=GL_DRAW_FRAMEBUFFER)readFbo=id;if(target!=GL_READ_FRAMEBUFFER)drawFbo=id;}
extern "C" void glFramebufferTexture2D(GLenum,GLenum,GLenum,GLuint,GLint){attachedLayer=0;}
extern "C" void glFramebufferTextureLayer(GLenum,GLenum,GLuint,GLint,GLint layer){attachedLayer=layer;}
extern "C" void glBlitFramebuffer(GLint,GLint,GLint,GLint,GLint,GLint,GLint,GLint,GLbitfield,GLenum){++blits;}
extern "C" void glGenRenderbuffers(GLsizei,GLuint* id){*id=72;}
extern "C" void glBindRenderbuffer(GLenum,GLuint id){renderbuffer=id;}
extern "C" void glRenderbufferStorage(GLenum,GLenum,GLsizei,GLsizei){}
extern "C" void glFramebufferRenderbuffer(GLenum,GLenum,GLenum,GLuint){}
extern "C" void glDeleteRenderbuffers(GLsizei,const GLuint*){}
extern "C" GLboolean glIsEnabled(GLenum){return scissor;}
extern "C" void glEnable(GLenum){scissor=true;}
extern "C" void glDisable(GLenum){scissor=false;}
extern "C" GLenum glCheckFramebufferStatus(GLenum){return GL_FRAMEBUFFER_COMPLETE;}
extern "C" void glReadBuffer(GLenum){}
extern "C" void glBindBuffer(GLenum,GLuint id){pbo=id;}
extern "C" void glPixelStorei(GLenum name,GLint v){switch(name){case GL_PACK_ALIGNMENT:alignment=v;break;case GL_PACK_ROW_LENGTH:rowLength=v;break;case GL_PACK_SKIP_ROWS:skipRows=v;break;case GL_PACK_SKIP_PIXELS:skipPixels=v;break;}}
extern "C" void glDeleteFramebuffers(GLsizei,const GLuint*){}
extern "C" void glReadPixels(GLint,GLint,GLsizei,GLsizei,GLenum,GLenum,void* data){auto p=(unsigned char*)data;p[0]=pixelsNonblack&&(attachedLayer==0||rightNonblack)?55:0;p[1]=p[2]=0;p[3]=255;}
static XrSession game=(XrSession)7;static uintptr_t nextChain=100;static XrResult endResult=XR_SUCCESS;static bool shouldRender=true;
XrResult fakeCreate(XrInstance,const XrSessionCreateInfo*,XrSession* out){*out=game;return XR_SUCCESS;}
XrResult fakeChain(XrSession,const XrSwapchainCreateInfo*,XrSwapchain* out){*out=(XrSwapchain)nextChain++;return XR_SUCCESS;}
XrResult fakeImages(XrSwapchain chain,uint32_t cap,uint32_t* count,XrSwapchainImageBaseHeader* images){*count=2;if(cap){auto p=(XrSwapchainImageOpenGLESKHR*)images;p[0].image=(GLuint)(uintptr_t)chain;p[1].image=p[0].image+2;}return XR_SUCCESS;}
XrResult fakeBegin(XrSession,const XrSessionBeginInfo*){return XR_SUCCESS;}
XrResult fakeWait(XrSession,const XrFrameWaitInfo*,XrFrameState* out){out->shouldRender=shouldRender;return XR_SUCCESS;}
XrResult fakeBeginFrame(XrSession,const XrFrameBeginInfo*){return XR_SUCCESS;}
XrResult fakeLocate(XrSession,const XrViewLocateInfo*,XrViewState* state,uint32_t,uint32_t* count,XrView*){state->viewStateFlags=XR_VIEW_STATE_ORIENTATION_VALID_BIT;*count=2;return XR_SUCCESS;}
XrResult fakeAcquire(XrSwapchain,const XrSwapchainImageAcquireInfo*,uint32_t* index){*index=0;return XR_SUCCESS;}
XrResult fakeWaitImage(XrSwapchain,const XrSwapchainImageWaitInfo*){return XR_SUCCESS;}
XrResult fakeRelease(XrSwapchain,const XrSwapchainImageReleaseInfo*){return XR_SUCCESS;}
XrResult fakeEnd(XrSession,const XrFrameEndInfo*){return endResult;}
XrResult fakePoll(XrInstance,XrEventDataBuffer* e){auto s=(XrEventDataSessionStateChanged*)e;s->type=XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED;s->session=game;s->state=XR_SESSION_STATE_FOCUSED;return XR_SUCCESS;}
int main(){
 setenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS","1",1);
 real_xrCreateSession=fakeCreate;real_xrCreateSwapchain=fakeChain;real_xrEnumerateSwapchainImages=fakeImages;real_xrBeginSession=fakeBegin;real_xrWaitFrame=fakeWait;real_xrBeginFrame=fakeBeginFrame;real_xrLocateViews=fakeLocate;real_xrAcquireSwapchainImage=fakeAcquire;real_xrWaitSwapchainImage=fakeWaitImage;real_xrReleaseSwapchainImage=fakeRelease;real_xrEndFrame=fakeEnd;real_xrPollEvent=fakePoll;
 XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=(EGLDisplay)1;binding.context=(EGLContext)3;binding.config=(EGLConfig)4;XrSessionCreateInfo create{XR_TYPE_SESSION_CREATE_INFO};create.next=&binding;XrSession out;assert(observe_xrCreateSession((XrInstance)9,&create,&out)==XR_SUCCESS);
 XrSwapchain chains[2];XrSwapchainCreateInfo chainInfo{XR_TYPE_SWAPCHAIN_CREATE_INFO};chainInfo.width=chainInfo.height=100;chainInfo.arraySize=chainInfo.sampleCount=1;
 for(int i=0;i<2;i++){assert(observe_xrCreateSwapchain(game,&chainInfo,&chains[i])==XR_SUCCESS);uint32_t count=0;XrSwapchainImageOpenGLESKHR images[2]={{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR},{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR}};observe_xrEnumerateSwapchainImages(chains[i],2,&count,(XrSwapchainImageBaseHeader*)images);}
 XrSessionBeginInfo start{XR_TYPE_SESSION_BEGIN_INFO};observe_xrBeginSession(game,&start);XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};observe_xrPollEvent((XrInstance)9,&event);
 XrCompositionLayerProjectionView eyes[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};for(int i=0;i<2;i++){eyes[i].subImage.swapchain=chains[i];eyes[i].subImage.imageRect={{0,0},{100,100}};}
 XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)1;projection.viewCount=2;projection.views=eyes;const XrCompositionLayerBaseHeader* layers[]={(XrCompositionLayerBaseHeader*)&projection};XrFrameEndInfo end{XR_TYPE_FRAME_END_INFO};end.layerCount=1;end.layers=layers;
 auto frame=[&](bool releaseRight=true){XrFrameWaitInfo w{XR_TYPE_FRAME_WAIT_INFO};XrFrameState state{XR_TYPE_FRAME_STATE};observe_xrWaitFrame(game,&w,&state);XrFrameBeginInfo b{XR_TYPE_FRAME_BEGIN_INFO};observe_xrBeginFrame(game,&b);XrViewLocateInfo l{XR_TYPE_VIEW_LOCATE_INFO};XrViewState vs{XR_TYPE_VIEW_STATE};uint32_t count=0;XrView views[2]={{XR_TYPE_VIEW},{XR_TYPE_VIEW}};observe_xrLocateViews(game,&l,&vs,2,&count,views);for(int i=0;i<2;i++){XrSwapchainImageAcquireInfo a{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};uint32_t index;observe_xrAcquireSwapchainImage(chains[i],&a,&index);XrSwapchainImageWaitInfo wait{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};observe_xrWaitSwapchainImage(chains[i],&wait);if(i==0||releaseRight){XrSwapchainImageReleaseInfo release{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};observe_xrReleaseSwapchainImage(chains[i],&release);}}return observe_xrEndFrame(game,&end);};
 pixelsNonblack=false;frame();assert(notifications==0);assert(readFbo==37&&pbo==83&&alignment==8&&rowLength==19&&skipRows==2&&skipPixels==3);
 pixelsNonblack=true;shouldRender=false;frame();assert(notifications==0);shouldRender=true;
 t.progress.visible=false;frame();assert(notifications==0);t.progress.visible=true;
 end.layerCount=0;frame();assert(notifications==0);end.layerCount=1;
 frame(false);assert(notifications==0);
 current=(EGLContext)99;frame();assert(notifications==0);current=(EGLContext)3;
 eyes[1].subImage.imageRect.extent.width=101;frame();assert(notifications==0);eyes[1].subImage.imageRect.extent.width=100;
 eyes[1].subImage.swapchain=chains[0];frame();assert(notifications==0);eyes[1].subImage.swapchain=chains[1];
 endResult=XR_ERROR_RUNTIME_FAILURE;assert(frame()==XR_ERROR_RUNTIME_FAILURE);assert(notifications==0);endResult=XR_SUCCESS;
 endResult=XR_FRAME_DISCARDED;assert(frame()==XR_FRAME_DISCARDED);assert(notifications==0);endResult=XR_SUCCESS;
 frame();assert(notifications==1);assert(std::string(spudzware_xr_visual_snapshot()).find("XR_FIRST_PRESENTED_FRAME")!=std::string::npos);
 // Diagnostic metadata must identify image properties without certifying source/physical pixels.
 std::string metadata=spudzware_xr_visual_snapshot();
 assert(metadata.find("\"sampleCount\":1")!=std::string::npos&&metadata.find("\"arraySize\":1")!=std::string::npos);
 assert(metadata.find("\"textureId\":100")!=std::string::npos&&metadata.find("\"format\":0")!=std::string::npos);
 assert(metadata.find("\"snapshotClock\":\"CLOCK_MONOTONIC\"")!=std::string::npos);
 assert(metadata.find("UNVERIFIED_XR_IMAGE_SAMPLES_ONLY")!=std::string::npos&&metadata.find("\"physicalVisibilityVerified\":false")!=std::string::npos);
 // A currently-blocked API is observable without waiting for that driver call.
 {Call call("xrWaitFrame fixture-stall");assert(std::string(spudzware_xr_visual_snapshot()).find("fixture-stall")!=std::string::npos);call.done(XR_TIMEOUT_EXPIRED);}
 Chain array;array.width=array.height=100;array.array=2;array.samples=1;array.images={500};array.index=0;array.waited=true;std::string sample;
 rightNonblack=false;probe(array,(EGLDisplay)1,(EGLContext)3,1,sample);assert(array.content.size()==2&&array.content[0]&&!array.content[1]);
 rightNonblack=true;probe(array,(EGLDisplay)1,(EGLContext)3,2,sample);assert(array.content[0]&&array.content[1]);
 array.samples=4;array.format=GL_RGBA8;probe(array,(EGLDisplay)1,(EGLContext)3,3,sample);assert(blits==2&&array.content[0]&&array.content[1]);
 assert(readFbo==37&&drawFbo==42&&renderbuffer==62&&scissor&&pbo==83&&alignment==8&&rowLength==19&&skipRows==2&&skipPixels==3);
 setenv("SPUDZWARE_XR_KNOWN_COLOR","1",1);int previous=notifications;frame();assert(notifications==previous);unsetenv("SPUDZWARE_XR_KNOWN_COLOR");
 puts("PASS 4041: independent array layers, MSAA resolve, GL state restoration, no synthetic game frames. Host doubles only.");
 puts(spudzware_xr_visual_snapshot());puts("PASS: production observers reject black/hidden/empty/unreleased/wrong-context/outside-rect/same-eye/failed/discarded frames; accept valid stereo; preserve GL state; expose in-flight call.");
}
