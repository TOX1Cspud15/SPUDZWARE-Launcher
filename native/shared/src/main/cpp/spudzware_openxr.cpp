// Original SPUDZWARE OpenXR forwarding/observation layer. The Khronos loader is unchanged.
#include <jni.h>
#include <EGL/egl.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <dlfcn.h>
#include <cstdlib>
#include <cstring>
#include <string>
#include <mutex>
#include <unordered_map>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <condition_variable>
#include <sys/syscall.h>
#include <unistd.h>
#include <android/log.h>
#include "startup_trace.h"
#include "openxr_handoff.h"
#include "openxr_visual_trace.h"
#include "java_output_capture.h"
#include "xr_presentation_route_test.h"
extern "C" void spudzware_openxr_event(int flags,int frames);
extern "C" void spudzware_quest_state(int state);
namespace {
std::once_flag loading;
void* loader=nullptr;
PFN_xrGetInstanceProcAddr getProc=nullptr;
std::mutex gate;
XrInstance runtimeInstance=XR_NULL_HANDLE;
XrSession runtimeSession=XR_NULL_HANDLE;
std::unordered_map<XrSpace,int> hands;
int flags=0,frames=0,lastFlags=-1;
std::timed_mutex& releaseGate=*new std::timed_mutex;
std::atomic<bool> panelReleased{false};
std::mutex& resumeGate=*new std::mutex;
std::condition_variable& resumeCondition=*new std::condition_variable;
bool suspended=false,resumeRequested=false,quitting=false,appSuspend=false;
std::atomic<bool> suspendRequested{false};
bool sessionRunning=false;
PFN_xrBeginSession beginSession=nullptr;
PFN_xrEndSession endSession=nullptr;
PFN_xrRequestExitSession requestExit=nullptr;

std::mutex& ownershipGate=*new std::mutex;
XrInstance gameOwnedInstance=XR_NULL_HANDLE;
std::atomic<unsigned> instanceId{0},sessionId{0};std::atomic<bool> gameActive{false};
void diagnostic(const char* type,int result,const char* caller){
 char detail[384];snprintf(detail,sizeof(detail),"owner=%s instanceState=%s instanceId=%u sessionId=%u caller=%s tid=%ld",gameActive.load()?"MINECRAFT_VIVECRAFT":panelReleased.load()?"NONE":"BOOTSTRAP_NOT_RELEASED",gameActive.load()?"ACTIVE":"NO_GAME_INSTANCE",instanceId.load(),sessionId.load(),caller,syscall(SYS_gettid));
 __android_log_print(result<0?ANDROID_LOG_ERROR:ANDROID_LOG_INFO,"SPUDZWARE-OPENXR","%s result=%d pid=%d %s",type,result,getpid(),detail);
 spudzware_runtime_detail(type,result,detail,"spudzware_openxr");
}
// Handoff is required BEFORE loader initialization, not merely xrCreateInstance.
// This lock is never acquired on an Android lifecycle callback, nor held while
// waiting for cleanup under an XR object/state mutex.
bool releasePanel(const char* caller){
 if(panelReleased.load())return true;
 auto deadline=std::chrono::steady_clock::now()+std::chrono::seconds(5);
 std::unique_lock<std::timed_mutex> lock(releaseGate,std::defer_lock);
 if(!lock.try_lock_until(deadline)){diagnostic("OPENXR_HANDOFF_TIMEOUT",XR_ERROR_INITIALIZATION_FAILED,caller);return false;}
 if(panelReleased.load())return true;
 diagnostic("OPENXR_HANDOFF_BEGIN",0,caller);spudzware_trace_callsite("OPENXR_HANDOFF_BEGIN",(uintptr_t)__builtin_return_address(0));
 auto remaining=std::chrono::duration_cast<std::chrono::milliseconds>(deadline-std::chrono::steady_clock::now()).count();
 int released=remaining>0?spudzware_release_xr_bootstrap(int(remaining)):0;bool ready=released==1;
 if(released<0)diagnostic("OPENXR_MISSING_BOOTSTRAP_CALLBACK",XR_ERROR_INITIALIZATION_FAILED,caller);
 if(!ready){diagnostic("OPENXR_HANDOFF_FAILED",XR_ERROR_INITIALIZATION_FAILED,caller);return false;}
 panelReleased.store(true);spudzware_quest_state(1);diagnostic("OPENXR_HANDOFF_COMPLETE",0,caller);return true;
}
void load(){std::call_once(loading,[]{const char* directory=std::getenv("POJAV_NATIVEDIR");if(!directory)return;std::string file=std::string(directory)+"/libopenxr_loader.so";loader=dlopen(file.c_str(),RTLD_NOW|RTLD_LOCAL);if(loader)getProc=reinterpret_cast<PFN_xrGetInstanceProcAddr>(dlsym(loader,"xrGetInstanceProcAddr"));});}
template<class T>T function(XrInstance instance,const char* name){load();PFN_xrVoidFunction address=nullptr;if(!getProc||XR_FAILED(getProc(instance,name,&address)))return nullptr;return reinterpret_cast<T>(address);}
void report(){if(flags!=lastFlags){lastFlags=flags;spudzware_openxr_event(flags,frames);}}
PFN_xrCreateSession createSession=nullptr;
PFN_xrEndFrame endFrame=nullptr;
PFN_xrCreateActionSpace createActionSpace=nullptr;
PFN_xrLocateSpace locateSpace=nullptr;
PFN_xrSyncActions syncActions=nullptr;
PFN_xrDestroySession destroySession=nullptr;
PFN_xrPollEvent pollEvent=nullptr;
XRAPI_ATTR XrResult XRAPI_CALL begin(XrSession session,const XrSessionBeginInfo* info) {
    {std::unique_lock<std::mutex> lock(resumeGate);
     if(suspended){resumeCondition.wait(lock,[]{return resumeRequested||quitting;});resumeRequested=false;}}
    // Execute on the original game XR thread with the original EGL binding.
    XrResult result=beginSession?beginSession(session,info):XR_ERROR_INITIALIZATION_FAILED;
    if(result==XR_SUCCESS){std::lock_guard<std::mutex> lock(gate);sessionRunning=true;spudzware_runtime_event("GAME_RESUMING",0);spudzware_quest_state(3);}
    return result;
}
XRAPI_ATTR XrResult XRAPI_CALL end(XrSession session) {
    XrResult result=endSession?endSession(session):XR_ERROR_INITIALIZATION_FAILED;
    if(result==XR_SUCCESS){
        {std::lock_guard<std::mutex> lock(gate);sessionRunning=false;frames=0;flags&=~2;lastFlags=-1;}
        // A runtime STOPPING/READY cycle (system UI/passthrough) must not
        // become a manual Resume wait. Only an accepted app exit request may.
        bool pause=false;{std::lock_guard<std::mutex> lock(resumeGate);pause=!quitting&&appSuspend;suspended=pause;resumeRequested=false;appSuspend=false;}
        if(pause){spudzware_runtime_event("GAME_SUSPENDED",0);spudzware_quest_state(2);}
        else spudzware_runtime_event("XR_SYSTEM_SESSION_STOPPED",0);
    }
    return result;
}
XRAPI_ATTR XrResult XRAPI_CALL session(XrInstance instance,const XrSessionCreateInfo* info,XrSession* out){
    diagnostic("XR_SESSION_CREATE_BEGIN",0,"xrCreateSession");
    spudzware_trace_callsite("XR_SESSION_CREATE_BEGIN",(uintptr_t)__builtin_return_address(0));
    spudzware_runtime_event("OPENXR_REQUEST",0);
    XrResult result=createSession?createSession(instance,info,out):XR_ERROR_INITIALIZATION_FAILED;
    spudzware_runtime_event("OPENXR_SESSION_RESULT",result);
    if(XR_SUCCEEDED(result)){sessionId.fetch_add(1);diagnostic("XR_SESSION_CREATED",result,"xrCreateSession");spudzware_runtime_event("OPENXR_SESSION",0);}
    if(XR_SUCCEEDED(result)&&info){
        auto enumerate=function<PFN_xrEnumerateEnvironmentBlendModes>(instance,"xrEnumerateEnvironmentBlendModes");
        if(enumerate){XrEnvironmentBlendMode modes[8]{};uint32_t count=0;XrResult r=enumerate(instance,info->systemId,XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO,8,&count,modes);
            std::string detail="primaryStereo supportedBlendModes=";if(XR_SUCCEEDED(r))for(uint32_t i=0;i<count&&i<8;++i)detail+=std::to_string(int(modes[i]))+",";
            spudzware_runtime_detail("XR_SUPPORTED_BLEND_MODES",r,detail.c_str(),"spudzware_openxr");}
    }
    if(XR_SUCCEEDED(result)&&out&&info){requestExit=function<PFN_xrRequestExitSession>(instance,"xrRequestExitSession");bool gles=false;for(auto* p=reinterpret_cast<const XrBaseInStructure*>(info->next);p;p=p->next)if(p->type==XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR){auto* binding=reinterpret_cast<const XrGraphicsBindingOpenGLESAndroidKHR*>(p);gles=binding->display&&binding->config&&binding->context;}
        std::lock_guard<std::mutex> lock(gate);runtimeInstance=instance;runtimeSession=*out;flags=gles?1:0;frames=0;lastFlags=-1;hands.clear();report();}
    return result;
}
XRAPI_ATTR XrResult XRAPI_CALL actionSpace(XrSession session,const XrActionSpaceCreateInfo* info,XrSpace* out){
    XrResult result=createActionSpace?createActionSpace(session,info,out):XR_ERROR_INITIALIZATION_FAILED;
    if(XR_SUCCEEDED(result)&&info&&out){std::lock_guard<std::mutex> lock(gate);if(session==runtimeSession&&hands.size()<256){auto pathToString=function<PFN_xrPathToString>(runtimeInstance,"xrPathToString");char path[128]={};uint32_t count=0;if(pathToString&&XR_SUCCEEDED(pathToString(runtimeInstance,info->subactionPath,sizeof(path),&count,path))){if(!std::strcmp(path,"/user/hand/left"))hands[*out]=4;else if(!std::strcmp(path,"/user/hand/right"))hands[*out]=8;}}}
    return result;
}
XRAPI_ATTR XrResult XRAPI_CALL locate(XrSpace space,XrSpace base,XrTime time,XrSpaceLocation* location){
    XrResult result=locateSpace?locateSpace(space,base,time,location):XR_ERROR_INITIALIZATION_FAILED;
    constexpr XrSpaceLocationFlags required=XR_SPACE_LOCATION_POSITION_VALID_BIT|XR_SPACE_LOCATION_ORIENTATION_VALID_BIT|XR_SPACE_LOCATION_POSITION_TRACKED_BIT|XR_SPACE_LOCATION_ORIENTATION_TRACKED_BIT;
    if(XR_SUCCEEDED(result)&&location&&(location->locationFlags&required)==required){std::lock_guard<std::mutex> lock(gate);auto hand=hands.find(space);if(hand!=hands.end()){flags|=hand->second;report();}}
    return result;
}
XRAPI_ATTR XrResult XRAPI_CALL syncObserved(XrSession session,const XrActionsSyncInfo* info){XrResult result=syncActions?syncActions(session,info):XR_ERROR_INITIALIZATION_FAILED;if(result==XR_SUCCESS){std::lock_guard<std::mutex> lock(gate);if(session==runtimeSession){flags|=16;report();}}return result;}
XRAPI_ATTR XrResult XRAPI_CALL frame(XrSession session,const XrFrameEndInfo* info){
    XrResult result=endFrame?endFrame(session,info):XR_ERROR_INITIALIZATION_FAILED;
    return result;
}
XRAPI_ATTR XrResult XRAPI_CALL poll(XrInstance instance,XrEventDataBuffer* event){
    if(suspendRequested.exchange(false)) {
        XrSession active=XR_NULL_HANDLE;{std::lock_guard<std::mutex> lock(gate);if(sessionRunning)active=runtimeSession;}
        if(active&&requestExit){XrResult r=requestExit(active);if(r==XR_SUCCESS){std::lock_guard<std::mutex> lock(resumeGate);appSuspend=true;}diagnostic("GAME_SUSPENDING",r,"explicit app suspension");spudzware_runtime_event("GAME_SUSPENDING",r);}
    }
    XrResult result=pollEvent?pollEvent(instance,event):XR_ERROR_INITIALIZATION_FAILED;
    if(result==XR_SUCCESS&&event&&event->type==XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED){
        auto* state=reinterpret_cast<XrEventDataSessionStateChanged*>(event);
        if(state->session==runtimeSession){spudzware_runtime_event("OPENXR_FOCUS",state->state);
            if(state->state==XR_SESSION_STATE_LOSS_PENDING||state->state==XR_SESSION_STATE_EXITING){spudzware_runtime_event("GAME_XR_LOST",state->state);spudzware_quest_state(5);}
        }
    }
    return result;
}
XRAPI_ATTR XrResult XRAPI_CALL destroy(XrSession session){diagnostic("XR_SESSION_DESTROY_BEGIN",0,"xrDestroySession");spudzware_trace_callsite("XR_SESSION_DESTROY_BEGIN",(uintptr_t)__builtin_return_address(0));XrResult result=destroySession?destroySession(session):XR_ERROR_INITIALIZATION_FAILED;if(XR_SUCCEEDED(result)){std::lock_guard<std::mutex> lock(gate);if(session==runtimeSession){spudzware_runtime_event("OPENXR_SESSION_ENDED",0);runtimeSession=XR_NULL_HANDLE;flags=0;frames=0;hands.clear();}}diagnostic("XR_SESSION_DESTROY_END",result,"xrDestroySession");return result;}
}
static XrResult XRAPI_CALL gameInstance(const XrInstanceCreateInfo*,XrInstance*);
static XrResult XRAPI_CALL gameLoaderInit(const XrLoaderInitInfoBaseHeaderKHR* info){
 diagnostic("VIVECRAFT_OPENXR_INIT_BEGIN",0,"xrInitializeLoaderKHR");
 spudzware_trace_callsite("VIVECRAFT_OPENXR_INIT_BEGIN",(uintptr_t)__builtin_return_address(0));
 if(!releasePanel("xrInitializeLoaderKHR"))return XR_ERROR_INITIALIZATION_FAILED;
 std::lock_guard<std::mutex> lock(ownershipGate);
 if(gameOwnedInstance!=XR_NULL_HANDLE){diagnostic("OPENXR_DUPLICATE_INIT_REJECTED",XR_ERROR_CALL_ORDER_INVALID,"xrInitializeLoaderKHR active game instance");return XR_ERROR_CALL_ORDER_INVALID;}
 diagnostic("OPENXR_LOADER_INIT_BEGIN",0,"xrInitializeLoaderKHR");
 auto fn=function<PFN_xrInitializeLoaderKHR>(XR_NULL_HANDLE,"xrInitializeLoaderKHR");
 XrResult result=fn?fn(info):XR_ERROR_INITIALIZATION_FAILED;
 diagnostic("OPENXR_LOADER_INIT_END",result,"xrInitializeLoaderKHR");diagnostic("VIVECRAFT_OPENXR_INIT_END",result,"xrInitializeLoaderKHR");return result;
}
static XrResult XRAPI_CALL gameDestroyInstance(XrInstance instance){
 std::lock_guard<std::mutex> lock(ownershipGate);diagnostic("XR_INSTANCE_DESTROY_BEGIN",0,"xrDestroyInstance");spudzware_trace_callsite("XR_INSTANCE_DESTROY_BEGIN",(uintptr_t)__builtin_return_address(0));
 auto fn=function<PFN_xrDestroyInstance>(instance,"xrDestroyInstance");XrResult result=fn?fn(instance):XR_ERROR_INITIALIZATION_FAILED;
 if(XR_SUCCEEDED(result)&&instance==gameOwnedInstance){gameOwnedInstance=XR_NULL_HANDLE;gameActive.store(false);std::lock_guard<std::mutex> state(gate);runtimeInstance=XR_NULL_HANDLE;runtimeSession=XR_NULL_HANDLE;flags=0;frames=0;hands.clear();}
 diagnostic("XR_INSTANCE_DESTROY_END",result,"xrDestroyInstance");return result;
}
extern "C" XRAPI_ATTR XrResult XRAPI_CALL xrGetInstanceProcAddr(XrInstance instance,const char* name,PFN_xrVoidFunction* out){
    if(!name||!out)return XR_ERROR_VALIDATION_FAILURE;
    load();if(!getProc)return XR_ERROR_INITIALIZATION_FAILED;XrResult result=getProc(instance,name,out);if(XR_FAILED(result)||!name||!out||!*out)return result;
    PFN_xrVoidFunction loaderPointer=*out;
    if(!std::strcmp(name,"xrCreateInstance")){*out=reinterpret_cast<PFN_xrVoidFunction>(gameInstance);return result;}
    if(!std::strcmp(name,"xrInitializeLoaderKHR")){*out=reinterpret_cast<PFN_xrVoidFunction>(gameLoaderInit);return result;}
    if(!std::strcmp(name,"xrDestroyInstance")){*out=reinterpret_cast<PFN_xrVoidFunction>(gameDestroyInstance);return result;}
    std::lock_guard<std::mutex> lock(gate);
#define OBSERVE(api,target,wrapper) if(!std::strcmp(name,#api)){target=reinterpret_cast<PFN_##api>(*out);*out=reinterpret_cast<PFN_xrVoidFunction>(wrapper);}
    OBSERVE(xrCreateSession,createSession,session)
    else OBSERVE(xrBeginSession,beginSession,begin)
    else OBSERVE(xrEndSession,endSession,end)
    else if(!std::strcmp(name,"xrRequestExitSession")){requestExit=reinterpret_cast<PFN_xrRequestExitSession>(*out);}
    else OBSERVE(xrPollEvent,pollEvent,poll)
    else OBSERVE(xrCreateActionSpace,createActionSpace,actionSpace)
    else OBSERVE(xrLocateSpace,locateSpace,locate)
    else OBSERVE(xrSyncActions,syncActions,syncObserved)
    else OBSERVE(xrEndFrame,endFrame,frame)
    else OBSERVE(xrDestroySession,destroySession,destroy)
#undef OBSERVE
    if(spudzware::presentation_route_mode()!=2)spudzware_observe_xr_function(name,out);
    spudzware::presentation_route_wrap(name,out,loaderPointer);
    return result;
}
extern "C" XRAPI_ATTR XrResult XRAPI_CALL xrEnumerateInstanceExtensionProperties(const char* layer,uint32_t cap,uint32_t* count,XrExtensionProperties* props){auto fn=function<PFN_xrEnumerateInstanceExtensionProperties>(XR_NULL_HANDLE,"xrEnumerateInstanceExtensionProperties");return fn?fn(layer,cap,count,props):XR_ERROR_INITIALIZATION_FAILED;}
extern "C" XRAPI_ATTR XrResult XRAPI_CALL xrEnumerateApiLayerProperties(uint32_t cap,uint32_t* count,XrApiLayerProperties* props){auto fn=function<PFN_xrEnumerateApiLayerProperties>(XR_NULL_HANDLE,"xrEnumerateApiLayerProperties");return fn?fn(cap,count,props):XR_ERROR_INITIALIZATION_FAILED;}
static XrResult XRAPI_CALL gameInstance(const XrInstanceCreateInfo* info,XrInstance* out){
    if(!info||!out)return XR_ERROR_VALIDATION_FAILURE;
    if(!releasePanel("xrCreateInstance fallback"))return XR_ERROR_INITIALIZATION_FAILED;
    std::lock_guard<std::mutex> lock(ownershipGate);
    if(gameOwnedInstance!=XR_NULL_HANDLE){diagnostic("OPENXR_DUPLICATE_INSTANCE_REJECTED",XR_ERROR_LIMIT_REACHED,"xrCreateInstance");return XR_ERROR_LIMIT_REACHED;}
    diagnostic("XR_INSTANCE_CREATE_BEGIN",0,"xrCreateInstance");spudzware_trace_callsite("XR_INSTANCE_CREATE_BEGIN",(uintptr_t)__builtin_return_address(0));
    auto fn=function<PFN_xrCreateInstance>(XR_NULL_HANDLE,"xrCreateInstance");XrResult result=fn?fn(info,out):XR_ERROR_INITIALIZATION_FAILED;
    if(XR_SUCCEEDED(result)){gameOwnedInstance=*out;gameActive.store(true);instanceId.fetch_add(1);diagnostic("XR_INSTANCE_CREATED",result,"xrCreateInstance");spudzware_visual_instance_ready();}
    spudzware_runtime_event("OPENXR_INSTANCE_RESULT",result);return result;
}
extern "C" XRAPI_ATTR XrResult XRAPI_CALL xrCreateInstance(const XrInstanceCreateInfo* info,XrInstance* out){return gameInstance(info,out);}
extern "C" XRAPI_ATTR XrResult XRAPI_CALL xrInitializeLoaderKHR(const XrLoaderInitInfoBaseHeaderKHR* info){return gameLoaderInit(info);}
extern "C" XRAPI_ATTR XrResult XRAPI_CALL xrDestroyInstance(XrInstance instance){return gameDestroyInstance(instance);}

extern "C" void spudzware_openxr_presented(int count){std::lock_guard<std::mutex> lock(gate);frames=count;if(frames>=30){flags|=2;bool resumed=false;{std::lock_guard<std::mutex> pause(resumeGate);resumed=suspended;suspended=false;}if(resumed){spudzware_runtime_event("GAME_RESUMED",0);spudzware_quest_state(4);}}report();}

extern "C" __attribute__((visibility("default"))) void spudzware_request_xr_suspend(){suspendRequested.store(true);}
extern "C" __attribute__((visibility("default"))) bool spudzware_request_xr_resume(){std::lock_guard<std::mutex> lock(resumeGate);if(!suspended||quitting)return false;resumeRequested=true;resumeCondition.notify_all();return true;}
extern "C" __attribute__((visibility("default"))) void spudzware_request_xr_quit(){std::lock_guard<std::mutex> lock(resumeGate);quitting=true;resumeCondition.notify_all();}
