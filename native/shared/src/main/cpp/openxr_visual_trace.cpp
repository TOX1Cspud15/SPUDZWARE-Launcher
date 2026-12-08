// Quest 4035: observe the real game OpenXR pipeline without substituting driver results.
#include <jni.h>
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <android/log.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <chrono>
#include <mutex>
#include <atomic>
#include <map>
#include <vector>
#include <string>
#include <sstream>
#include <cstdlib>
#include <dlfcn.h>
#include <cstring>
#include <algorithm>
#include "openxr_visual_trace.h"
#ifndef SPUDZWARE_VISUAL_HOST_TEST
#include "gl_image_diagnostics.h"
#endif
#include "xr_visual_progress.h"
#include "xr_composition_trace.h"
#if !defined(SPUDZWARE_VISUAL_HOST_TEST) || defined(SPUDZWARE_PRESENTATION_HOST_INTEGRATION)
#include "xr_presentation_diagnostics.h"
#define PRESENT_NOTE(fn, ...) spudzware::presentation_##fn(__VA_ARGS__)
#define PRESENT_BEGIN(api, object) spudzware::presentation_begin(api, object)
#else
#define PRESENT_NOTE(fn, ...) ((void)0)
#define PRESENT_BEGIN(api, object) uint64_t(0)
#endif
#include "java_output_capture.h"
#if (defined(SPUDZWARE_QUEST_COLOR_AB) && !defined(SPUDZWARE_VISUAL_HOST_TEST)) || defined(SPUDZWARE_COLOR_AB_HOST_INTEGRATION)
#include "xr_color_ab.h"
#define COLOR_AB_AVAILABLE 1
#define COLOR_NOTE(fn, ...) do { if(spudzware::color_ab_requested()) spudzware::color_ab().fn(__VA_ARGS__); } while(0)
#else
#define COLOR_NOTE(fn, ...) ((void)0)
#endif
#include "xr_presentation_route_test.h"
#if (defined(SPUDZWARE_QUEST_COPY_AB) && !defined(SPUDZWARE_VISUAL_HOST_TEST)) || defined(SPUDZWARE_COPY_AB_HOST_INTEGRATION)
#include "xr_copy_ab.h"
#define COPY_AB_AVAILABLE 1
#define COPY_AB_NOTE(fn, ...) do { if(spudzware::copy_ab_requested()) spudzware::copy_ab().fn(__VA_ARGS__); } while(0)
#else
#define COPY_AB_NOTE(fn, ...) ((void)0)
#endif
extern "C" void spudzware_openxr_presented(int frames);
namespace {
// Resolve the Android system GLES/EGL libraries explicitly. MobileGlues also
// exports desktop gl* names; ordinary global symbol lookup is not a real-driver
// diagnostic and could accidentally mutate its shadow state.
#ifndef SPUDZWARE_VISUAL_HOST_TEST
static PFNGLGETINTEGERVPROC driver_glGetIntegerv=nullptr;
static PFNGLGETSTRINGPROC driver_glGetString=nullptr;
static PFNGLISTEXTUREPROC driver_glIsTexture=nullptr;
static PFNGLGENFRAMEBUFFERSPROC driver_glGenFramebuffers=nullptr;
static PFNGLBINDFRAMEBUFFERPROC driver_glBindFramebuffer=nullptr;
static PFNGLFRAMEBUFFERTEXTURE2DPROC driver_glFramebufferTexture2D=nullptr;
static PFNGLCHECKFRAMEBUFFERSTATUSPROC driver_glCheckFramebufferStatus=nullptr;
static PFNGLREADBUFFERPROC driver_glReadBuffer=nullptr;
static PFNGLBINDBUFFERPROC driver_glBindBuffer=nullptr;
static PFNGLPIXELSTOREIPROC driver_glPixelStorei=nullptr;
static PFNGLDELETEFRAMEBUFFERSPROC driver_glDeleteFramebuffers=nullptr;
static PFNGLREADPIXELSPROC driver_glReadPixels=nullptr;
static PFNGLFRAMEBUFFERTEXTURELAYERPROC driver_glFramebufferTextureLayer=nullptr;
static PFNGLBLITFRAMEBUFFERPROC driver_glBlitFramebuffer=nullptr;
static PFNGLGENRENDERBUFFERSPROC driver_glGenRenderbuffers=nullptr;
static PFNGLBINDRENDERBUFFERPROC driver_glBindRenderbuffer=nullptr;
static PFNGLRENDERBUFFERSTORAGEPROC driver_glRenderbufferStorage=nullptr;
static PFNGLFRAMEBUFFERRENDERBUFFERPROC driver_glFramebufferRenderbuffer=nullptr;
static PFNGLDELETERENDERBUFFERSPROC driver_glDeleteRenderbuffers=nullptr;
static PFNGLISENABLEDPROC driver_glIsEnabled=nullptr;
static PFNGLENABLEPROC driver_glEnable=nullptr;
static PFNGLDISABLEPROC driver_glDisable=nullptr;
static decltype(&eglGetCurrentContext) driver_eglGetCurrentContext=nullptr;
static decltype(&eglGetCurrentDisplay) driver_eglGetCurrentDisplay=nullptr;
static decltype(&eglGetCurrentSurface) driver_eglGetCurrentSurface=nullptr;
static bool driverReady(){static const bool ready=[](){void* gl=dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL);void* egl=dlopen("libEGL.so",RTLD_NOW|RTLD_LOCAL);if(!gl||!egl)return false;bool ok=true;
driver_glGetIntegerv=reinterpret_cast<PFNGLGETINTEGERVPROC>(dlsym(gl,"glGetIntegerv"));ok=ok&&driver_glGetIntegerv;
driver_glGetString=reinterpret_cast<PFNGLGETSTRINGPROC>(dlsym(gl,"glGetString"));ok=ok&&driver_glGetString;
driver_glIsTexture=reinterpret_cast<PFNGLISTEXTUREPROC>(dlsym(gl,"glIsTexture"));ok=ok&&driver_glIsTexture;
driver_glGenFramebuffers=reinterpret_cast<PFNGLGENFRAMEBUFFERSPROC>(dlsym(gl,"glGenFramebuffers"));ok=ok&&driver_glGenFramebuffers;
driver_glBindFramebuffer=reinterpret_cast<PFNGLBINDFRAMEBUFFERPROC>(dlsym(gl,"glBindFramebuffer"));ok=ok&&driver_glBindFramebuffer;
driver_glFramebufferTexture2D=reinterpret_cast<PFNGLFRAMEBUFFERTEXTURE2DPROC>(dlsym(gl,"glFramebufferTexture2D"));ok=ok&&driver_glFramebufferTexture2D;
driver_glCheckFramebufferStatus=reinterpret_cast<PFNGLCHECKFRAMEBUFFERSTATUSPROC>(dlsym(gl,"glCheckFramebufferStatus"));ok=ok&&driver_glCheckFramebufferStatus;
driver_glReadBuffer=reinterpret_cast<PFNGLREADBUFFERPROC>(dlsym(gl,"glReadBuffer"));ok=ok&&driver_glReadBuffer;
driver_glBindBuffer=reinterpret_cast<PFNGLBINDBUFFERPROC>(dlsym(gl,"glBindBuffer"));ok=ok&&driver_glBindBuffer;
driver_glPixelStorei=reinterpret_cast<PFNGLPIXELSTOREIPROC>(dlsym(gl,"glPixelStorei"));ok=ok&&driver_glPixelStorei;
driver_glDeleteFramebuffers=reinterpret_cast<PFNGLDELETEFRAMEBUFFERSPROC>(dlsym(gl,"glDeleteFramebuffers"));ok=ok&&driver_glDeleteFramebuffers;
driver_glReadPixels=reinterpret_cast<PFNGLREADPIXELSPROC>(dlsym(gl,"glReadPixels"));ok=ok&&driver_glReadPixels;
driver_eglGetCurrentContext=reinterpret_cast<decltype(&eglGetCurrentContext)>(dlsym(egl,"eglGetCurrentContext"));ok=ok&&driver_eglGetCurrentContext;
driver_eglGetCurrentDisplay=reinterpret_cast<decltype(&eglGetCurrentDisplay)>(dlsym(egl,"eglGetCurrentDisplay"));ok=ok&&driver_eglGetCurrentDisplay;
driver_eglGetCurrentSurface=reinterpret_cast<decltype(&eglGetCurrentSurface)>(dlsym(egl,"eglGetCurrentSurface"));ok=ok&&driver_eglGetCurrentSurface;
driver_glFramebufferTextureLayer=reinterpret_cast<PFNGLFRAMEBUFFERTEXTURELAYERPROC>(dlsym(gl,"glFramebufferTextureLayer"));ok=ok&&driver_glFramebufferTextureLayer;
driver_glBlitFramebuffer=reinterpret_cast<PFNGLBLITFRAMEBUFFERPROC>(dlsym(gl,"glBlitFramebuffer"));ok=ok&&driver_glBlitFramebuffer;
driver_glGenRenderbuffers=reinterpret_cast<PFNGLGENRENDERBUFFERSPROC>(dlsym(gl,"glGenRenderbuffers"));ok=ok&&driver_glGenRenderbuffers;
driver_glBindRenderbuffer=reinterpret_cast<PFNGLBINDRENDERBUFFERPROC>(dlsym(gl,"glBindRenderbuffer"));ok=ok&&driver_glBindRenderbuffer;
driver_glRenderbufferStorage=reinterpret_cast<PFNGLRENDERBUFFERSTORAGEPROC>(dlsym(gl,"glRenderbufferStorage"));ok=ok&&driver_glRenderbufferStorage;
driver_glFramebufferRenderbuffer=reinterpret_cast<PFNGLFRAMEBUFFERRENDERBUFFERPROC>(dlsym(gl,"glFramebufferRenderbuffer"));ok=ok&&driver_glFramebufferRenderbuffer;
driver_glDeleteRenderbuffers=reinterpret_cast<PFNGLDELETERENDERBUFFERSPROC>(dlsym(gl,"glDeleteRenderbuffers"));ok=ok&&driver_glDeleteRenderbuffers;
driver_glIsEnabled=reinterpret_cast<PFNGLISENABLEDPROC>(dlsym(gl,"glIsEnabled"));ok=ok&&driver_glIsEnabled;
driver_glEnable=reinterpret_cast<PFNGLENABLEPROC>(dlsym(gl,"glEnable"));ok=ok&&driver_glEnable;
driver_glDisable=reinterpret_cast<PFNGLDISABLEPROC>(dlsym(gl,"glDisable"));ok=ok&&driver_glDisable;
return ok;}();return ready;}
#define glGetIntegerv driver_glGetIntegerv
#define glGetString driver_glGetString
#define glIsTexture driver_glIsTexture
#define glGenFramebuffers driver_glGenFramebuffers
#define glBindFramebuffer driver_glBindFramebuffer
#define glFramebufferTexture2D driver_glFramebufferTexture2D
#define glCheckFramebufferStatus driver_glCheckFramebufferStatus
#define glReadBuffer driver_glReadBuffer
#define glBindBuffer driver_glBindBuffer
#define glPixelStorei driver_glPixelStorei
#define glDeleteFramebuffers driver_glDeleteFramebuffers
#define glReadPixels driver_glReadPixels
#define glFramebufferTextureLayer driver_glFramebufferTextureLayer
#define glBlitFramebuffer driver_glBlitFramebuffer
#define glGenRenderbuffers driver_glGenRenderbuffers
#define glBindRenderbuffer driver_glBindRenderbuffer
#define glRenderbufferStorage driver_glRenderbufferStorage
#define glFramebufferRenderbuffer driver_glFramebufferRenderbuffer
#define glDeleteRenderbuffers driver_glDeleteRenderbuffers
#define glIsEnabled driver_glIsEnabled
#define glEnable driver_glEnable
#define glDisable driver_glDisable
#define eglGetCurrentContext driver_eglGetCurrentContext
#define eglGetCurrentDisplay driver_eglGetCurrentDisplay
#define eglGetCurrentSurface driver_eglGetCurrentSurface
#else
static bool driverReady(){return true;}
#endif

int64_t now(){return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();}
void emit(const char* type,int result,const std::string& detail){
    __android_log_print(result<0?ANDROID_LOG_ERROR:ANDROID_LOG_INFO,"SPUDZWARE-OPENXR","%s result=%d %s",type,result,detail.c_str());
    spudzware_runtime_detail(type,result,detail.c_str(),"spudzware_game_visual");
}
struct Chain {XrSession session=XR_NULL_HANDLE;uint32_t width=0,height=0,array=0,samples=0;int64_t format=0;std::vector<GLuint> images;uint32_t index=0;bool acquired=false,waited=false;std::vector<bool> content;uint64_t releasedFrame=0;unsigned probes=0;std::string probe="not sampled";};
struct Trace {
    std::mutex gate;spudzware::XrVisualProgress progress;
    std::map<XrSwapchain,Chain> chains;std::map<std::string,unsigned> calls;std::map<long,std::string> inFlight;
    std::map<std::string,bool> milestones;
    XrSession session=XR_NULL_HANDLE;XrSessionState sessionState=XR_SESSION_STATE_UNKNOWN;
    EGLDisplay display=EGL_NO_DISPLAY;EGLContext context=EGL_NO_CONTEXT;
    int64_t runningAt=0,updated=0;int latestResult=0;uint32_t layerCount=0;bool contextMatches=false;uint64_t graphicsFrame=0;std::string firstFailure;
    std::string activeLayers="{}",beforeStopLayers="{}",teardownLayers="{}";int compositionState=-1;
    std::string lastApi="none",lastMilestone="NONE",reason="game OpenXR not initialized",graphics="not observed",views="not observed";
};
Trace& t=*new Trace;
std::string quote(const std::string& value){std::string out="\"";for(unsigned char c:value){if(c=='"'||c=='\\')out+='\\';if(c>=32)out+=char(c);else out+=' ';}return out+'"';}
void milestoneLocked(const char* name,const std::string& detail){if(t.milestones[name])return;t.milestones[name]=true;t.lastMilestone=name;emit(name,0,detail);}
struct Call {
    const char* api;bool log;long tid;int64_t start;uint64_t presentationId=0;
    explicit Call(const char* name,uint64_t object=0):api(name),tid(syscall(SYS_gettid)),start(now()){
        presentationId=PRESENT_BEGIN(name,object);
        std::lock_guard<std::mutex> lock(t.gate);unsigned n=++t.calls[name];log=n<=4||n%600==0;t.inFlight[tid]=name;t.updated=start;
        if(log)emit("XR_API_BEGIN",0,std::string(name)+" tid="+std::to_string(tid)+" invocation="+std::to_string(n));
    }
    XrResult done(XrResult result,const std::string& detail=""){
        PRESENT_NOTE(result,presentationId,int(result));
        std::lock_guard<std::mutex> lock(t.gate);t.inFlight.erase(tid);t.lastApi=api;t.latestResult=result;t.updated=now();if(result<0&&t.firstFailure.empty())t.firstFailure=std::string(api)+" result="+std::to_string(result)+" "+detail;
        // Positive OpenXR results (TIMEOUT/FRAME_DISCARDED/SESSION_NOT_FOCUSED)
        // are recorded exactly, never renamed successful frame delivery.
        unsigned occurrences=++t.calls[std::string(api)+" result="+std::to_string(result)];
        if(log||(result!=XR_SUCCESS&&(occurrences<=4||occurrences%600==0)))emit(result<0?"XR_API_FAILURE":result==XR_SUCCESS?"XR_API_SUCCESS":"XR_API_STATUS",result,std::string(api)+" durationMs="+std::to_string(now()-start)+" tid="+std::to_string(tid)+" "+detail);
        return result;
    }
};
std::string graphics(EGLDisplay expectedDisplay,EGLContext expectedContext){
    if(!driverReady())return "SYSTEM_GLES_DIAGNOSTIC_ENTRYPOINTS_UNAVAILABLE";
    EGLDisplay d=eglGetCurrentDisplay();EGLContext c=eglGetCurrentContext();EGLSurface surface=eglGetCurrentSurface(EGL_DRAW);
    std::ostringstream s;s<<"currentDisplay="<<d<<" currentContext="<<c<<" drawSurface="<<surface<<" expectedDisplay="<<expectedDisplay<<" expectedContext="<<expectedContext;
    if(c!=EGL_NO_CONTEXT){GLint fbo=0,vp[4]={};glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING,&fbo);glGetIntegerv(GL_VIEWPORT,vp);const GLubyte* renderer=glGetString(GL_RENDERER);const GLubyte* version=glGetString(GL_VERSION);s<<" drawFbo="<<fbo<<" viewport="<<vp[0]<<","<<vp[1]<<","<<vp[2]<<","<<vp[3]<<" realGlesRenderer="<<(renderer?(const char*)renderer:"unknown")<<" realGlesVersion="<<(version?(const char*)version:"unknown");}
    return s.str();
}
// Development probe only: inspect an acquired/waited real XR image BEFORE release.
// Bounded to 64 samples per swapchain; preserve read FBO/PBO and all pack state.
// No glGetError (would consume the application's error), no writes to game textures,
// no driver calls on the watchdog/lifecycle thread. Nonblack samples are pixel
// evidence, not a claim that the complete menu is visible to a person.
void probe(Chain& c,EGLDisplay expectedDisplay,EGLContext expectedContext,uint64_t frame,std::string& sampledGraphics){
    if(!c.waited||c.index>=c.images.size()||c.probes>=64)return;
    if(c.probes>=32&&frame%120!=0)return;
    ++c.probes;sampledGraphics=graphics(expectedDisplay,expectedContext);
    if(!driverReady()||eglGetCurrentContext()!=expectedContext||eglGetCurrentDisplay()!=expectedDisplay||expectedContext==EGL_NO_CONTEXT){c.probe="EGL_CONTEXT_MISMATCH";return;}
    if(c.array<1||c.array>2||c.samples<1){c.probe="UNSUPPORTED_IMAGE_SHAPE";return;}
    if(c.samples>1){GLint major=0,minor=0;glGetIntegerv(GL_MAJOR_VERSION,&major);glGetIntegerv(GL_MINOR_VERSION,&minor);if(major<3||(major==3&&minor<(c.array>1?2:1))){c.probe="UNSAMPLED_MULTISAMPLE_GLES_CAPABILITY";return;}}
    // Matching resolve format/bounds; at most 16 MiB transient diagnostic storage.
    if(c.samples>1&&(uint64_t(c.width)*c.height>4*1024*1024||(c.format!=GL_RGBA8&&c.format!=GL_SRGB8_ALPHA8))){c.probe="UNSAMPLED_MULTISAMPLE_FORMAT";return;}
    GLuint texture=c.images[c.index];if(!glIsTexture(texture)){c.probe="XR_IMAGE_NOT_A_REAL_GLES_TEXTURE id="+std::to_string(texture);return;}
    GLint read=0,draw=0,rbo=0,pbo=0,align=0,row=0,rows=0,pixels=0;
    glGetIntegerv(GL_READ_FRAMEBUFFER_BINDING,&read);glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING,&draw);glGetIntegerv(GL_RENDERBUFFER_BINDING,&rbo);glGetIntegerv(GL_PIXEL_PACK_BUFFER_BINDING,&pbo);glGetIntegerv(GL_PACK_ALIGNMENT,&align);glGetIntegerv(GL_PACK_ROW_LENGTH,&row);glGetIntegerv(GL_PACK_SKIP_ROWS,&rows);glGetIntegerv(GL_PACK_SKIP_PIXELS,&pixels);
    bool scissor=glIsEnabled(GL_SCISSOR_TEST);GLuint fbo=0,resolve=0,color=0;glGenFramebuffers(1,&fbo);
    if(c.samples>1){glGenFramebuffers(1,&resolve);glGenRenderbuffers(1,&color);glBindRenderbuffer(GL_RENDERBUFFER,color);glRenderbufferStorage(GL_RENDERBUFFER,c.format,c.width,c.height);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,resolve);glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_RENDERBUFFER,color);}
    glBindBuffer(GL_PIXEL_PACK_BUFFER,0);glPixelStorei(GL_PACK_ALIGNMENT,1);glPixelStorei(GL_PACK_ROW_LENGTH,0);glPixelStorei(GL_PACK_SKIP_ROWS,0);glPixelStorei(GL_PACK_SKIP_PIXELS,0);
    c.content.assign(c.array,false);std::ostringstream detail;
    for(uint32_t layer=0;layer<c.array;layer++){
        glBindFramebuffer(GL_READ_FRAMEBUFFER,fbo);if(c.array>1)glFramebufferTextureLayer(GL_READ_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,texture,0,layer);else glFramebufferTexture2D(GL_READ_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,c.samples>1?0x9100:GL_TEXTURE_2D,texture,0);
        GLenum status=glCheckFramebufferStatus(GL_READ_FRAMEBUFFER);bool nonblack=false;uint32_t hash=2166136261u;bool complete=status==GL_FRAMEBUFFER_COMPLETE&&(c.samples==1||glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE);
        if(complete){glReadBuffer(GL_COLOR_ATTACHMENT0);if(c.samples>1){glDisable(GL_SCISSOR_TEST);glBlitFramebuffer(0,0,c.width,c.height,0,0,c.width,c.height,GL_COLOR_BUFFER_BIT,GL_NEAREST);glBindFramebuffer(GL_READ_FRAMEBUFFER,resolve);glReadBuffer(GL_COLOR_ATTACHMENT0);}const int positions[5][2]={{2,2},{1,1},{3,1},{1,3},{3,3}};for(auto& pos:positions){int x=std::min(c.width-1,c.width*pos[0]/4),y=std::min(c.height-1,c.height*pos[1]/4);unsigned char rgba[4]={};glReadPixels(x,y,1,1,GL_RGBA,GL_UNSIGNED_BYTE,rgba);nonblack|=rgba[0]>3||rgba[1]>3||rgba[2]>3;for(unsigned char byte:rgba){hash^=byte;hash*=16777619u;}}}
        c.content[layer]=complete&&nonblack;detail<<" layer="<<layer<<" fboStatus="<<status<<" sampled="<<complete<<" nonblack="<<nonblack<<" sampleHash="<<hash;
    }
    glBindFramebuffer(GL_READ_FRAMEBUFFER,read);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);glBindRenderbuffer(GL_RENDERBUFFER,rbo);if(scissor)glEnable(GL_SCISSOR_TEST);else glDisable(GL_SCISSOR_TEST);glBindBuffer(GL_PIXEL_PACK_BUFFER,pbo);glPixelStorei(GL_PACK_ALIGNMENT,align);glPixelStorei(GL_PACK_ROW_LENGTH,row);glPixelStorei(GL_PACK_SKIP_ROWS,rows);glPixelStorei(GL_PACK_SKIP_PIXELS,pixels);glDeleteFramebuffers(1,&fbo);if(resolve)glDeleteFramebuffers(1,&resolve);if(color)glDeleteRenderbuffers(1,&color);
    c.probe="texture="+std::to_string(texture)+" image="+std::to_string(c.index)+" frame="+std::to_string(frame)+detail.str();emit("XR_IMAGE_PIXEL_PROBE",0,c.probe+" "+sampledGraphics);
}
// Opt-in compositor test in the SAME acquired game eye images; disabled by default.
#ifndef SPUDZWARE_VISUAL_HOST_TEST
void knownColor(Chain& c, bool left){
 const char* enabled=std::getenv("SPUDZWARE_XR_KNOWN_COLOR");if(!enabled||std::strcmp(enabled,"1")||!c.waited||c.array!=1||c.samples!=1||c.index>=c.images.size()||!driverReady())return;
 static void* gl=dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL);
 static auto clearColor=reinterpret_cast<PFNGLCLEARCOLORPROC>(dlsym(gl,"glClearColor"));static auto clear=reinterpret_cast<PFNGLCLEARPROC>(dlsym(gl,"glClear"));static auto enabledState=reinterpret_cast<PFNGLISENABLEDPROC>(dlsym(gl,"glIsEnabled"));static auto enable=reinterpret_cast<PFNGLENABLEPROC>(dlsym(gl,"glEnable"));static auto disable=reinterpret_cast<PFNGLDISABLEPROC>(dlsym(gl,"glDisable"));static auto colorMask=reinterpret_cast<PFNGLCOLORMASKPROC>(dlsym(gl,"glColorMask"));static auto getBool=reinterpret_cast<PFNGLGETBOOLEANVPROC>(dlsym(gl,"glGetBooleanv"));static auto getFloat=reinterpret_cast<PFNGLGETFLOATVPROC>(dlsym(gl,"glGetFloatv"));
 if(!clearColor||!clear||!enabledState||!enable||!disable||!colorMask||!getBool||!getFloat)return;
 GLint draw=0;glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING,&draw);GLfloat color[4];GLboolean mask[4];getFloat(GL_COLOR_CLEAR_VALUE,color);getBool(GL_COLOR_WRITEMASK,mask);bool scissor=enabledState(GL_SCISSOR_TEST);
 GLuint fbo=0;glGenFramebuffers(1,&fbo);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,c.images[c.index],0);
 if(glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE){disable(GL_SCISSOR_TEST);colorMask(GL_TRUE,GL_TRUE,GL_TRUE,GL_TRUE);clearColor(left?1.f:0.f,left?0.f:1.f,left?1.f:0.f,1.f);clear(GL_COLOR_BUFFER_BIT);}
 clearColor(color[0],color[1],color[2],color[3]);colorMask(mask[0],mask[1],mask[2],mask[3]);if(scissor)enable(GL_SCISSOR_TEST);else disable(GL_SCISSOR_TEST);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,draw);glDeleteFramebuffers(1,&fbo);
}
#endif
#define REAL(api) PFN_##api real_##api=nullptr
REAL(xrGetSystem);REAL(xrCreateSession);REAL(xrDestroySession);REAL(xrCreateReferenceSpace);REAL(xrEnumerateViewConfigurationViews);REAL(xrCreateSwapchain);REAL(xrDestroySwapchain);REAL(xrEnumerateSwapchainImages);REAL(xrBeginSession);REAL(xrEndSession);REAL(xrPollEvent);REAL(xrWaitFrame);REAL(xrBeginFrame);REAL(xrLocateViews);REAL(xrAcquireSwapchainImage);REAL(xrWaitSwapchainImage);REAL(xrReleaseSwapchainImage);REAL(xrEndFrame);
#undef REAL
#ifdef COPY_AB_AVAILABLE
static spudzware::CopyAbGl copyAbGl(){
#ifndef SPUDZWARE_VISUAL_HOST_TEST
 if(!driverReady())return {};
 static void* gles=dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL);
 static auto flush=reinterpret_cast<PFNGLFLUSHPROC>(dlsym(gles,"glFlush"));
 static auto finish=reinterpret_cast<PFNGLFINISHPROC>(dlsym(gles,"glFinish"));
 static auto error=reinterpret_cast<PFNGLGETERRORPROC>(dlsym(gles,"glGetError"));
 return {driver_glGetIntegerv,driver_glIsTexture,driver_glGenFramebuffers,driver_glBindFramebuffer,
  driver_glFramebufferTexture2D,driver_glCheckFramebufferStatus,driver_glReadBuffer,driver_glBlitFramebuffer,
  driver_glDeleteFramebuffers,driver_glIsEnabled,driver_glEnable,driver_glDisable,flush,
  driver_eglGetCurrentContext,driver_eglGetCurrentDisplay,
  finish,error,
  driver_glReadPixels,driver_glBindBuffer,driver_glPixelStorei};
#else
 extern spudzware::CopyAbGl copyAbTestGl;
 return copyAbTestGl;
#endif
}
static void copyAbLog(){if(spudzware::copy_ab_requested()){
 auto value=spudzware::copy_ab().event();if(value.empty())return;
 if(!spudzware::copy_completion_requested()&&!spudzware::copy_composition_requested()){emit("XR_COPY_AB",0,value);return;}
 // Runtime details are capped at 900 characters and Android log entries at
 // about 4 KiB. Preserve the complete numeric record in bounded joinable pieces.
 static std::atomic<uint64_t> record{0};const uint64_t id=++record;const size_t size=600,total=(value.size()+size-1)/size;
 for(size_t i=0;i<total;i++)emit(spudzware::copy_composition_requested()?"XR_COMPOSITION_METADATA":"XR_COMPLETION_METADATA",0,"record="+std::to_string(id)+" part="+std::to_string(i)+" total="+std::to_string(total)+" jsonFragment="+value.substr(i*size,size));
}}
#else
static void copyAbLog(){}
#endif
#ifdef COLOR_AB_AVAILABLE
static uint64_t colorAbNow(){
#ifdef SPUDZWARE_COLOR_AB_HOST_INTEGRATION
 extern uint64_t colorAbTestNowNs;return colorAbTestNowNs;
#else
 return std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
#endif
}
static spudzware::ColorAbGl colorAbGl(){
#ifdef SPUDZWARE_COLOR_AB_HOST_INTEGRATION
 extern spudzware::ColorAbGl colorAbTestGl;return colorAbTestGl;
#else
 if(!driverReady())return {};
 static void* lib=dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL);spudzware::ColorAbGl g;
 #define COLOR_GL(field, api) g.field=reinterpret_cast<decltype(g.field)>(dlsym(lib,#api))
 COLOR_GL(integer,glGetIntegerv);COLOR_GL(boolean,glGetBooleanv);COLOR_GL(floating,glGetFloatv);COLOR_GL(enabled,glIsEnabled);
 COLOR_GL(enable,glEnable);COLOR_GL(disable,glDisable);COLOR_GL(mask,glColorMask);COLOR_GL(clearColor,glClearColor);COLOR_GL(clear,glClear);
 COLOR_GL(gen,glGenFramebuffers);COLOR_GL(bind,glBindFramebuffer);COLOR_GL(attach,glFramebufferTexture2D);COLOR_GL(status,glCheckFramebufferStatus);COLOR_GL(erase,glDeleteFramebuffers);
 COLOR_GL(readBuffer,glReadBuffer);COLOR_GL(buffer,glBindBuffer);COLOR_GL(pixelStore,glPixelStorei);COLOR_GL(read,glReadPixels);COLOR_GL(finish,glFinish);COLOR_GL(error,glGetError);
 #undef COLOR_GL
 g.display=driver_eglGetCurrentDisplay;g.context=driver_eglGetCurrentContext;return g;
#endif
}
static void colorAbLog(){if(!spudzware::color_ab_requested())return;auto value=spudzware::color_ab().event();if(value.empty())return;
 static uint64_t record=0;uint64_t id=++record;size_t total=(value.size()+599)/600;
 for(size_t i=0;i<total;i++)emit("XR_COLOR_AB",0,"record="+std::to_string(id)+" part="+std::to_string(i)+" total="+std::to_string(total)+" jsonFragment="+value.substr(i*600,600));
}
#else
static void colorAbLog(){}
#endif
XrResult XRAPI_CALL observe_xrGetSystem(XrInstance i,const XrSystemGetInfo* info,XrSystemId* out){Call c("xrGetSystem",uint64_t(uintptr_t(i)));return c.done(real_xrGetSystem(i,info,out));}
XrResult XRAPI_CALL observe_xrCreateSession(XrInstance i,const XrSessionCreateInfo* info,XrSession* out){Call c("xrCreateSession",uint64_t(uintptr_t(i)));XrResult r=real_xrCreateSession(i,info,out);if(r==XR_SUCCESS&&out){std::lock_guard<std::mutex> l(t.gate);t.session=*out;t.progress={};t.runningAt=0;t.chains.clear();t.milestones.clear();for(auto* p=reinterpret_cast<const XrBaseInStructure*>(info->next);p;p=p->next)if(p->type==XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR){auto* b=reinterpret_cast<const XrGraphicsBindingOpenGLESAndroidKHR*>(p);t.display=b->display;t.context=b->context;}t.graphics=graphics(t.display,t.context);milestoneLocked("XR_SESSION_READY",t.graphics);COPY_AB_NOTE(session,*out,t.display,t.context,copyAbGl());COLOR_NOTE(session,*out,t.display,t.context,colorAbGl());}copyAbLog();return c.done(r);}
XrResult XRAPI_CALL observe_xrDestroySession(XrSession s){Call c("xrDestroySession",uint64_t(uintptr_t(s)));XrResult r=real_xrDestroySession(s);COPY_AB_NOTE(sessionDestroyed,s,r);if(r==XR_SUCCESS)COLOR_NOTE(destroyed,s);colorAbLog();copyAbLog();if(r==XR_SUCCESS){std::lock_guard<std::mutex> l(t.gate);t.progress.sessionRunning=false;t.progress.visible=false;t.session=XR_NULL_HANDLE;t.reason="game session destroyed";}return c.done(r);}
XrResult XRAPI_CALL observe_xrCreateReferenceSpace(XrSession s,const XrReferenceSpaceCreateInfo* info,XrSpace* out){Call c("xrCreateReferenceSpace",uint64_t(uintptr_t(s)));return c.done(real_xrCreateReferenceSpace(s,info,out),"type="+std::to_string(info?info->referenceSpaceType:0));}
XrResult XRAPI_CALL observe_xrEnumerateViewConfigurationViews(XrInstance i,XrSystemId system,XrViewConfigurationType type,uint32_t cap,uint32_t* count,XrViewConfigurationView* views){Call c("xrEnumerateViewConfigurationViews",uint64_t(uintptr_t(i)));XrResult r=real_xrEnumerateViewConfigurationViews(i,system,type,cap,count,views);std::string detail="count="+std::to_string(count?*count:0);if(r==XR_SUCCESS&&views&&count){for(uint32_t j=0;j<std::min(cap,*count);j++)detail+=" eye"+std::to_string(j)+"="+std::to_string(views[j].recommendedImageRectWidth)+"x"+std::to_string(views[j].recommendedImageRectHeight);std::lock_guard<std::mutex> l(t.gate);t.views=detail;}return c.done(r,detail);}
XrResult XRAPI_CALL observe_xrCreateSwapchain(XrSession s,const XrSwapchainCreateInfo* info,XrSwapchain* out){Call c("xrCreateSwapchain",uint64_t(uintptr_t(s)));const XrSwapchainCreateInfo* used=info;
#ifdef COPY_AB_AVAILABLE
XrSwapchainCreateInfo adjusted{};if(spudzware::copy_ab_requested())used=spudzware::copy_ab().sourceInfo(s,info,adjusted);
#endif
XrResult r=real_xrCreateSwapchain(s,used,out);COPY_AB_NOTE(created,s,used,r,(out&&XR_SUCCEEDED(r))?*out:XR_NULL_HANDLE);copyAbLog();PRESENT_NOTE(create_swapchain,c.presentationId,s,r,used,(out&&XR_SUCCEEDED(r))?*out:XR_NULL_HANDLE);std::string detail=info?"size="+std::to_string(info->width)+"x"+std::to_string(info->height)+" format="+std::to_string(info->format)+" array="+std::to_string(info->arraySize)+" samples="+std::to_string(info->sampleCount):"null create info";if(r==XR_SUCCESS&&out&&info){std::lock_guard<std::mutex> l(t.gate);Chain chain;chain.session=s;chain.width=info->width;chain.height=info->height;chain.array=info->arraySize;chain.samples=info->sampleCount;chain.format=info->format;t.chains[*out]=chain;}return c.done(r,detail);}
XrResult XRAPI_CALL observe_xrDestroySwapchain(XrSwapchain s){Call c("xrDestroySwapchain",uint64_t(uintptr_t(s)));COPY_AB_NOTE(destroying,s);copyAbLog();XrResult r=real_xrDestroySwapchain(s);PRESENT_NOTE(destroy_swapchain,c.presentationId,s,r);if(r==XR_SUCCESS){std::lock_guard<std::mutex> l(t.gate);t.chains.erase(s);}return c.done(r);}
XrResult XRAPI_CALL observe_xrEnumerateSwapchainImages(XrSwapchain s,uint32_t cap,uint32_t* count,XrSwapchainImageBaseHeader* out){Call c("xrEnumerateSwapchainImages",uint64_t(uintptr_t(s)));XrResult r=real_xrEnumerateSwapchainImages(s,cap,count,out);COPY_AB_NOTE(enumerated,s,r,cap,(count&&XR_SUCCEEDED(r))?*count:0,out);copyAbLog();PRESENT_NOTE(enumerate_images,c.presentationId,s,r,cap,(count&&XR_SUCCEEDED(r))?*count:0,out);if(r==XR_SUCCESS&&out&&cap&&count){std::lock_guard<std::mutex> l(t.gate);auto it=t.chains.find(s);if(it!=t.chains.end()&&out->type==XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR){auto* images=reinterpret_cast<XrSwapchainImageOpenGLESKHR*>(out);it->second.images.clear();for(uint32_t j=0;j<std::min(cap,*count);j++)it->second.images.push_back(images[j].image);size_t ready=0;for(auto& entry:t.chains)if(!entry.second.images.empty())++ready;if(ready>=2)milestoneLocked("XR_SWAPCHAINS_READY","two game swapchains have enumerated images");}}return c.done(r,"images="+std::to_string(count?*count:0));}
XrResult XRAPI_CALL observe_xrBeginSession(XrSession s,const XrSessionBeginInfo* info){Call c("xrBeginSession",uint64_t(uintptr_t(s)));XrResult r=real_xrBeginSession(s,info);if(r==XR_SUCCESS){std::lock_guard<std::mutex> l(t.gate);t.progress.sessionRunning=true;t.runningAt=now();milestoneLocked("XR_SESSION_RUNNING","xrBeginSession returned XR_SUCCESS; visibility is separate");}return c.done(r);}
XrResult XRAPI_CALL observe_xrEndSession(XrSession s){Call c("xrEndSession",uint64_t(uintptr_t(s)));{std::lock_guard<std::mutex> l(t.gate);t.beforeStopLayers=t.activeLayers;emit("XR_COMPOSITION_BEFORE_STOP",0,t.beforeStopLayers);}XrResult r=real_xrEndSession(s);if(r==XR_SUCCESS){std::lock_guard<std::mutex> l(t.gate);t.progress.sessionRunning=false;t.progress.visible=false;}return c.done(r);}
XrResult XRAPI_CALL observe_xrPollEvent(XrInstance i,XrEventDataBuffer* event){XrResult r=real_xrPollEvent(i,event);if(r==XR_SUCCESS&&event&&event->type==XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED){auto* e=reinterpret_cast<XrEventDataSessionStateChanged*>(event);std::lock_guard<std::mutex> l(t.gate);if(e->session==t.session){COPY_AB_NOTE(state,e->session,e->state);COLOR_NOTE(state,e->session,e->state);colorAbLog();PRESENT_NOTE(session_state,e->session,e->state);t.sessionState=e->state;t.progress.visible=e->state==XR_SESSION_STATE_VISIBLE||e->state==XR_SESSION_STATE_FOCUSED;emit("XR_SESSION_STATE",e->state,"actual game session state; no process exit inferred");}}return r;}
XrResult XRAPI_CALL observe_xrWaitFrame(XrSession s,const XrFrameWaitInfo* info,XrFrameState* out){Call c("xrWaitFrame",uint64_t(uintptr_t(s)));XrResult r=real_xrWaitFrame(s,info,out);COPY_AB_NOTE(frame,s,r,out);COLOR_NOTE(frame,s,r,out,colorAbNow());colorAbLog();copyAbLog();PRESENT_NOTE(wait_frame,c.presentationId,s,r,out);{std::lock_guard<std::mutex> l(t.gate);t.progress.wait(r==XR_SUCCESS,r==XR_SUCCESS&&out&&out->shouldRender);if(r==XR_SUCCESS)milestoneLocked("XR_FIRST_WAIT_FRAME",out&&out->shouldRender?"shouldRender=true":"shouldRender=false");}return c.done(r,out?"shouldRender="+std::to_string(out->shouldRender):"");}
XrResult XRAPI_CALL observe_xrBeginFrame(XrSession s,const XrFrameBeginInfo* info){Call c("xrBeginFrame",uint64_t(uintptr_t(s)));XrResult r=real_xrBeginFrame(s,info);COLOR_NOTE(begin,r);colorAbLog();{std::lock_guard<std::mutex> l(t.gate);t.progress.begin(r==XR_SUCCESS);if(r==XR_SUCCESS)milestoneLocked("XR_FIRST_BEGIN_FRAME","real game frame began");}return c.done(r);}
XrResult XRAPI_CALL observe_xrLocateViews(XrSession s,const XrViewLocateInfo* info,XrViewState* state,uint32_t cap,uint32_t* count,XrView* views){Call c("xrLocateViews",uint64_t(uintptr_t(s)));XrResult r=real_xrLocateViews(s,info,state,cap,count,views);PRESENT_NOTE(locate_views,c.presentationId,s,info,r,state,cap,(count&&XR_SUCCEEDED(r))?*count:0,views);{std::lock_guard<std::mutex> l(t.gate);t.progress.stereoViews=r==XR_SUCCESS&&state&&(state->viewStateFlags&XR_VIEW_STATE_ORIENTATION_VALID_BIT)&&count?*count:0;}return c.done(r,"views="+std::to_string(count?*count:0)+" viewFlags="+std::to_string(state?state->viewStateFlags:0));}
XrResult XRAPI_CALL observe_xrAcquireSwapchainImage(XrSwapchain s,const XrSwapchainImageAcquireInfo* info,uint32_t* index){Call c("xrAcquireSwapchainImage",uint64_t(uintptr_t(s)));XrResult r=real_xrAcquireSwapchainImage(s,info,index);COPY_AB_NOTE(acquired,s,r,(index&&XR_SUCCEEDED(r))?*index:0);copyAbLog();PRESENT_NOTE(acquire,c.presentationId,s,r,(index&&XR_SUCCEEDED(r))?*index:0);if(r==XR_SUCCESS&&index){std::lock_guard<std::mutex> l(t.gate);auto it=t.chains.find(s);if(it!=t.chains.end()){if(it->second.acquired)COLOR_NOTE(invalidate,"MULTIPLE_PENDING_IMAGES_UNSUPPORTED");it->second.index=*index;it->second.acquired=true;it->second.waited=false;it->second.releasedFrame=0;it->second.content.assign(it->second.array,false);}}return c.done(r,"index="+std::to_string(index?*index:0));}
XrResult XRAPI_CALL observe_xrWaitSwapchainImage(XrSwapchain s,const XrSwapchainImageWaitInfo* info){Call c("xrWaitSwapchainImage",uint64_t(uintptr_t(s)));XrResult r=real_xrWaitSwapchainImage(s,info);COPY_AB_NOTE(waited,s,r);copyAbLog();PRESENT_NOTE(wait_image,c.presentationId,s,info?info->timeout:0,r);{std::lock_guard<std::mutex> l(t.gate);auto it=t.chains.find(s);if(it!=t.chains.end())it->second.waited=r==XR_SUCCESS&&it->second.acquired;}return c.done(r,"timeoutNs="+std::to_string(info?info->timeout:0));}
XrResult XRAPI_CALL observe_xrReleaseSwapchainImage(XrSwapchain s,const XrSwapchainImageReleaseInfo* info){Call c("xrReleaseSwapchainImage",uint64_t(uintptr_t(s)));
#ifndef SPUDZWARE_VISUAL_HOST_TEST
 {static auto flush=[]()->void(*)(){void* lib=dlopen("libmobileglues.so",RTLD_NOW|RTLD_NOLOAD);return lib?reinterpret_cast<void(*)()>(dlsym(lib,"glFlush")):nullptr;}();
  bool matching=false;{std::lock_guard<std::mutex> l(t.gate);matching=driverReady()&&t.context!=EGL_NO_CONTEXT&&eglGetCurrentContext()==t.context&&eglGetCurrentDisplay()==t.display;}
  if(matching){if(flush)flush();static auto submit=reinterpret_cast<PFNGLFLUSHPROC>(dlsym(dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL),"glFlush"));if(submit)submit();}}
#endif
 {
 Chain copy;EGLDisplay display=EGL_NO_DISPLAY;EGLContext context=EGL_NO_CONTEXT;uint64_t frame=0;bool sample=false;
 {std::lock_guard<std::mutex> l(t.gate);auto it=t.chains.find(s);if(it!=t.chains.end()&&std::getenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS")){copy=it->second;display=t.display;context=t.context;frame=t.progress.frame;sample=true;}}
 #ifndef SPUDZWARE_VISUAL_HOST_TEST
 if(sample&&copy.waited&&copy.array==1&&copy.samples==1&&copy.index<copy.images.size())
  spudzware_eye_capture_release(frame,uint64_t(s),copy.index,copy.images[copy.index],copy.width,copy.height,display,context);
 if(sample&&driverReady()&&eglGetCurrentContext()==context&&eglGetCurrentDisplay()==display){bool left=false;{std::lock_guard<std::mutex> l(t.gate);left=!t.chains.empty()&&t.chains.begin()->first==s;}knownColor(copy,left);}
#endif
 if(sample){std::string observed;probe(copy,display,context,frame,observed);std::lock_guard<std::mutex> l(t.gate);auto it=t.chains.find(s);if(it!=t.chains.end()&&it->second.index==copy.index){it->second.content=copy.content;it->second.probes=copy.probes;it->second.probe=copy.probe;}if(!observed.empty()){t.graphics=observed;t.graphicsFrame=frame;}}
  }
#ifdef COPY_AB_AVAILABLE
 if(spudzware::copy_ab_requested()){
  spudzware::CopyAbXr dispatch{real_xrCreateSwapchain,real_xrEnumerateSwapchainImages,real_xrAcquireSwapchainImage,real_xrWaitSwapchainImage,real_xrReleaseSwapchainImage,real_xrCreateReferenceSpace};
  spudzware::copy_ab().beforeRelease(s,dispatch);copyAbLog();
 }
#endif
 #ifdef COLOR_AB_AVAILABLE
 if(spudzware::color_ab_requested()){
  spudzware::ColorAbImage image;{std::lock_guard<std::mutex> l(t.gate);auto it=t.chains.find(s);if(it!=t.chains.end()){auto& v=it->second;image.session=v.session;image.chain=s;image.index=v.index;image.texture=v.index<v.images.size()?v.images[v.index]:0;image.width=v.width;image.height=v.height;image.array=v.array;image.samples=v.samples;image.format=v.format;image.acquired=v.acquired;image.waited=v.waited;}}
  spudzware::color_ab().beforeRelease(image);colorAbLog();
 }
#endif
 PRESENT_NOTE(release_entry,c.presentationId,s);XrResult r=real_xrReleaseSwapchainImage(s,info);COLOR_NOTE(released,s,r);colorAbLog();COPY_AB_NOTE(released,s,r);copyAbLog();PRESENT_NOTE(release,c.presentationId,s,r);if(r==XR_SUCCESS){std::lock_guard<std::mutex> l(t.gate);auto it=t.chains.find(s);if(it!=t.chains.end()){it->second.releasedFrame=it->second.waited?t.progress.frame:0;it->second.acquired=false;it->second.waited=false;}}return c.done(r);}
bool validEye(const XrSwapchainSubImage& image,bool* content){auto it=t.chains.find(image.swapchain);if(it==t.chains.end())return false;auto& c=it->second;*content=image.imageArrayIndex<c.content.size()&&c.content[image.imageArrayIndex];const auto& r=image.imageRect;return c.session==t.session&&!c.acquired&&c.releasedFrame==t.progress.frame&&c.releasedFrame>0&&c.index<c.images.size()&&image.imageArrayIndex<c.array&&r.offset.x>=0&&r.offset.y>=0&&r.extent.width>0&&r.extent.height>0&&int64_t(r.offset.x)+r.extent.width<=c.width&&int64_t(r.offset.y)+r.extent.height<=c.height;}
XrResult XRAPI_CALL observe_xrEndFrame(XrSession s,const XrFrameEndInfo* info){
    Call call("xrEndFrame",uint64_t(uintptr_t(s)));
    const XrFrameEndInfo* submittedInfo=info;
#ifdef COPY_AB_AVAILABLE
    spudzware::CopyAbSelection selection;
    if(spudzware::copy_ab_requested()){
      uint64_t ns=std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
      submittedInfo=spudzware::copy_ab().select(s,info,ns,selection);copyAbLog();
    }
#endif
    COLOR_NOTE(beforeEnd,s,submittedInfo,colorAbNow());colorAbLog();
    PRESENT_NOTE(end_frame_entry,call.presentationId,s,submittedInfo);
    std::string composition=spudzware::compositionLayers(s,submittedInfo);
    {std::lock_guard<std::mutex> l(t.gate);t.activeLayers=composition;if(t.sessionState==XR_SESSION_STATE_STOPPING||t.sessionState==XR_SESSION_STATE_EXITING)t.teardownLayers=composition;if(t.compositionState!=int(t.sessionState)||t.progress.frame<=4){emit("XR_COMPOSITION_LAYERS",0,composition);t.compositionState=int(t.sessionState);}}
    bool valid=false,left=false,right=false,matching=false;
    {std::lock_guard<std::mutex> l(t.gate);t.layerCount=info?info->layerCount:0;matching=driverReady()&&t.context!=EGL_NO_CONTEXT&&eglGetCurrentContext()==t.context&&eglGetCurrentDisplay()==t.display;t.contextMatches=matching;
      if(info&&info->layers)for(uint32_t j=0;j<info->layerCount;j++){auto* layer=info->layers[j];if(layer&&layer->type==XR_TYPE_COMPOSITION_LAYER_PROJECTION){auto* p=reinterpret_cast<const XrCompositionLayerProjection*>(layer);if(p->space!=XR_NULL_HANDLE&&p->viewCount==2&&p->views){bool a=validEye(p->views[0].subImage,&left),b=validEye(p->views[1].subImage,&right);valid=a&&b&&(p->views[0].subImage.swapchain!=p->views[1].subImage.swapchain||p->views[0].subImage.imageArrayIndex!=p->views[1].subImage.imageArrayIndex||p->views[0].subImage.imageRect.offset.x!=p->views[1].subImage.imageRect.offset.x||p->views[0].subImage.imageRect.offset.y!=p->views[1].subImage.imageRect.offset.y);if(valid&&std::getenv("SPUDZWARE_XR_KNOWN_COLOR")==nullptr){if(left)milestoneLocked("XR_FIRST_LEFT_EYE_RENDER","nonblack real GLES swapchain pixel samples; submitted as left eye; not physical headset verification");if(right)milestoneLocked("XR_FIRST_RIGHT_EYE_RENDER","nonblack real GLES swapchain pixel samples; submitted as right eye; not physical headset verification");}}}}
    }
    uint64_t completionSubmitBegin=0;
#ifdef COPY_AB_AVAILABLE
    if(spudzware::copy_completion_requested()||spudzware::copy_composition_requested())completionSubmitBegin=spudzware::CopyCompletionProbe::now(copyAbGl());
#endif
    XrResult r=real_xrEndFrame(s,submittedInfo);COLOR_NOTE(submitted,r);colorAbLog();
#ifdef COPY_AB_AVAILABLE
    if(spudzware::copy_ab_requested())spudzware::copy_ab().submitted(r,completionSubmitBegin?spudzware::CopyCompletionProbe::now(copyAbGl())-completionSubmitBegin:0);
#else
    (void)completionSubmitBegin;
#endif
    copyAbLog();int accepted=0;
    {std::lock_guard<std::mutex> l(t.gate);if(r==XR_SUCCESS)milestoneLocked("XR_FIRST_END_FRAME","xrEndFrame accepted; layers="+std::to_string(t.layerCount));
      // Production observation can establish submission, but cannot assert rendered pixels.
      bool diagnostic=std::getenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS")!=nullptr;
      if(t.progress.end(r==XR_SUCCESS,valid,matching,(!diagnostic||(left&&right))&&std::getenv("SPUDZWARE_XR_KNOWN_COLOR")==nullptr)){accepted=int(t.progress.accepted);milestoneLocked("XR_FIRST_PRESENTED_FRAME",diagnostic?"VISIBLE/FOCUSED; shouldRender; valid two-eye images with sampled content; compositor accepted (headset acceptance still required)":"compositor accepted valid visible-session stereo submission; pixel probe disabled");t.reason="stereo frames accepted by compositor; physical visibility not tested";}
      else t.reason="frame not qualified: result="+std::to_string(r)+" running="+std::to_string(t.progress.sessionRunning)+" visible="+std::to_string(t.progress.visible)+" shouldRender="+std::to_string(t.progress.shouldRender)+" validReleasedStereoImages="+std::to_string(valid)+" matchingEGLContext="+std::to_string(matching)+" sampledLeft="+std::to_string(left)+" sampledRight="+std::to_string(right);
    }
    if(accepted&&!spudzware::presentation_route_mode())spudzware_openxr_presented(accepted);return call.done(r);
}
}
void spudzware_visual_instance_ready(){std::lock_guard<std::mutex> l(t.gate);milestoneLocked("XR_INSTANCE_READY","game xrCreateInstance returned XR_SUCCESS");}
void spudzware_observe_xr_function(const char* name,PFN_xrVoidFunction* out){
#define WRAP(api) if(!std::strcmp(name,#api)){real_##api=reinterpret_cast<PFN_##api>(*out);*out=reinterpret_cast<PFN_xrVoidFunction>(observe_##api);return;}
 WRAP(xrGetSystem) WRAP(xrCreateSession) WRAP(xrDestroySession) WRAP(xrCreateReferenceSpace) WRAP(xrEnumerateViewConfigurationViews) WRAP(xrCreateSwapchain) WRAP(xrDestroySwapchain) WRAP(xrEnumerateSwapchainImages) WRAP(xrBeginSession) WRAP(xrEndSession) WRAP(xrPollEvent) WRAP(xrWaitFrame) WRAP(xrBeginFrame) WRAP(xrLocateViews) WRAP(xrAcquireSwapchainImage) WRAP(xrWaitSwapchainImage) WRAP(xrReleaseSwapchainImage) WRAP(xrEndFrame)
#undef WRAP
}
extern "C" __attribute__((visibility("default"))) const char* spudzware_xr_visual_snapshot(){
 if(spudzware::presentation_route_mode())return spudzware::presentation_route_snapshot();
 thread_local std::string json;std::lock_guard<std::mutex> l(t.gate);std::ostringstream s;
 s<<"{\"schema\":1,\"pid\":"<<getpid()<<",\"sampledAtMonotonicMs\":"<<now()<<",\"sessionRunning\":"<<(t.progress.sessionRunning?"true":"false")<<",\"visibleSession\":"<<(t.progress.visible?"true":"false")<<",\"sessionState\":"<<int(t.sessionState)<<",\"runningForMs\":"<<(t.runningAt?now()-t.runningAt:0)<<",\"frame\":"<<t.progress.frame<<",\"acceptedStereoFrames\":"<<t.progress.accepted<<",\"viewCount\":"<<t.progress.stereoViews<<",\"layerCount\":"<<t.layerCount<<",\"latestXrResult\":"<<t.latestResult<<",\"firstApiFailure\":"<<quote(t.firstFailure)<<",\"contextMatches\":"<<(t.contextMatches?"true":"false")<<",\"graphicsSampleFrame\":"<<t.graphicsFrame<<",\"lastApi\":"<<quote(t.lastApi)<<",\"lastSuccessfulMilestone\":"<<quote(t.lastMilestone)<<",\"reason\":"<<quote(t.reason)<<",\"graphics\":"<<quote(t.graphics)<<",\"viewConfiguration\":"<<quote(t.views)<<",\"callsInFlight\":[";
 bool comma=false;for(auto& e:t.inFlight){if(comma)s<<',';comma=true;s<<quote(std::to_string(e.first)+":"+e.second);}s<<"],\"swapchains\":[";comma=false;
 for(auto& e:t.chains){if(comma)s<<',';comma=true;auto& c=e.second;s<<"{\"width\":"<<c.width<<",\"height\":"<<c.height<<",\"format\":"<<c.format<<",\"sampleCount\":"<<c.samples<<",\"arraySize\":"<<c.array<<",\"images\":"<<c.images.size()<<",\"index\":"<<c.index<<",\"textureId\":"<<(c.index<c.images.size()?c.images[c.index]:0)<<",\"acquired\":"<<(c.acquired?"true":"false")<<",\"waited\":"<<(c.waited?"true":"false")<<",\"releasedFrame\":"<<c.releasedFrame<<",\"pixelProbe\":"<<quote(c.probe)<<'}';}

#ifdef COPY_AB_AVAILABLE
 s<<"],\"copyAB\":"<<(spudzware::copy_ab_requested()?spudzware::copy_ab().snapshot():"{\"enabled\":false}");
#else
 s<<"],\"copyAB\":{\"enabled\":false}";
#endif
 s<<",\"snapshotClock\":\"CLOCK_MONOTONIC\",\"sourceEyeProvenance\":\"UNVERIFIED_XR_IMAGE_SAMPLES_ONLY\",\"physicalVisibilityVerified\":false,\"activeComposition\":"<<t.activeLayers<<",\"beforeStopComposition\":"<<t.beforeStopLayers<<",\"teardownComposition\":"<<t.teardownLayers<<"}";json=s.str();return json.c_str();
}
