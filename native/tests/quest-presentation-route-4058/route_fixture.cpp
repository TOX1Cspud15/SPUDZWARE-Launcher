// Actual ownership forwarder + actual route shim, with explicit XR/observer doubles.
// No GL/EGL functions are linked: a graphics call in these B callbacks fails linking.
#include <jni.h>
#include <EGL/egl.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include "xr_presentation_route_test.h"
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <map>
#include <string>
static int observed=0,progressFrames=0,observerCalls=0,bootstrap=0,loaderInit=0,notes=0,endCalls=0;
static int questStates=0;static bool permit=true,render=true;static unsigned viewCount=2;
static XrSessionState focus=XR_SESSION_STATE_FOCUSED;static XrResult endResult=XR_SUCCESS;
static XrInstance instance=(XrInstance)11;static XrSession game=(XrSession)22;
static const XrFrameEndInfo* expected=nullptr;
static std::map<std::string,int> calls;
extern "C" int __android_log_print(int,const char*,const char*,...){return 0;}
extern "C" void spudzware_runtime_event(const char*,int){}
extern "C" void spudzware_runtime_detail(const char*,int,const char*,const char*){++notes;}
extern "C" void spudzware_trace_callsite(const char*,uintptr_t){}
extern "C" int spudzware_release_xr_bootstrap(int timeout){assert(timeout>0&&timeout<=5000);++bootstrap;return permit?1:0;}
extern "C" void spudzware_quest_state(int){++questStates;}
extern "C" void spudzware_openxr_event(int flags,int frames){observed=flags;progressFrames=frames;}
void spudzware_visual_instance_ready(){}
void spudzware_observe_xr_function(const char*,PFN_xrVoidFunction*){++observerCalls;}
static XrResult XRAPI_CALL init(const XrLoaderInitInfoBaseHeaderKHR*){++loaderInit;return XR_SUCCESS;}
static XrResult XRAPI_CALL createInstance(const XrInstanceCreateInfo*,XrInstance* out){*out=instance;return XR_SUCCESS;}
static XrResult XRAPI_CALL destroyInstance(XrInstance i){assert(i==instance);return XR_SUCCESS;}
static XrResult XRAPI_CALL create(XrInstance i,const XrSessionCreateInfo* in,XrSession* out){assert(i==instance&&in);*out=game;calls["create"]++;return XR_SUCCESS;}
static XrResult XRAPI_CALL begin(XrSession s,const XrSessionBeginInfo* in){assert(s==game&&in);calls["begin"]++;return XR_SUCCESS;}
static XrResult XRAPI_CALL end(XrSession s){assert(s==game);calls["end"]++;return XR_SUCCESS;}
static XrResult XRAPI_CALL destroy(XrSession s){assert(s==game);calls["destroy"]++;return XR_SUCCESS;}
static XrResult XRAPI_CALL request(XrSession s){assert(s==game);return XR_SUCCESS;}
static XrResult XRAPI_CALL poll(XrInstance i,XrEventDataBuffer* out){assert(i==instance);auto* e=(XrEventDataSessionStateChanged*)out;e->type=XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED;e->session=game;e->state=focus;return XR_SUCCESS;}
static XrResult XRAPI_CALL wait(XrSession s,const XrFrameWaitInfo* in,XrFrameState* out){assert(s==game&&in&&out);calls["wait"]++;out->shouldRender=render;out->predictedDisplayTime=123456789;return XR_SUCCESS;}
static XrResult XRAPI_CALL beginFrame(XrSession s,const XrFrameBeginInfo* in){assert(s==game&&in);calls["beginFrame"]++;return XR_SUCCESS;}
static XrResult XRAPI_CALL locate(XrSession s,const XrViewLocateInfo* in,XrViewState* out,uint32_t cap,uint32_t* count,XrView* views){assert(s==game&&in&&cap==2&&views);calls["locate"]++;out->viewStateFlags=XR_VIEW_STATE_ORIENTATION_VALID_BIT;*count=viewCount;return XR_SUCCESS;}
static XrResult XRAPI_CALL endFrame(XrSession s,const XrFrameEndInfo* info){assert(s==game&&info==expected);++endCalls;return endResult;}
static XrResult XRAPI_CALL chain(XrSession s,const XrSwapchainCreateInfo* in,XrSwapchain* out){assert(s==game&&in);*out=(XrSwapchain)30;return XR_SUCCESS;}
static XrResult XRAPI_CALL images(XrSwapchain s,uint32_t cap,uint32_t* count,XrSwapchainImageBaseHeader* out){assert(s==(XrSwapchain)30);*count=1;if(cap)((XrSwapchainImageOpenGLESKHR*)out)->image=2138;return XR_SUCCESS;}
static XrResult XRAPI_CALL acquire(XrSwapchain s,const XrSwapchainImageAcquireInfo* in,uint32_t* out){assert(s==(XrSwapchain)30&&in);*out=0;return XR_SUCCESS;}
static XrResult XRAPI_CALL waitImage(XrSwapchain s,const XrSwapchainImageWaitInfo* in){assert(s==(XrSwapchain)30&&in&&in->timeout==100);return XR_SUCCESS;}
static XrResult XRAPI_CALL release(XrSwapchain s,const XrSwapchainImageReleaseInfo* in){assert(s==(XrSwapchain)30&&in);return XR_SUCCESS;}
static XrResult XRAPI_CALL destroyChain(XrSwapchain s){assert(s==(XrSwapchain)30);return XR_SUCCESS;}
static XrResult XRAPI_CALL blends(XrInstance,XrSystemId,XrViewConfigurationType,uint32_t,uint32_t* count,XrEnvironmentBlendMode* out){*count=1;*out=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;return XR_SUCCESS;}
static XrResult XRAPI_CALL space(XrSession s,const XrActionSpaceCreateInfo* in,XrSpace* out){assert(s==game);*out=(XrSpace)in->subactionPath;return XR_SUCCESS;}
static XrResult XRAPI_CALL pose(XrSpace,XrSpace,XrTime,XrSpaceLocation* out){out->locationFlags=15;return XR_SUCCESS;}
static XrResult XRAPI_CALL sync(XrSession s,const XrActionsSyncInfo*){assert(s==game);return XR_SUCCESS;}
static XrResult XRAPI_CALL path(XrInstance,XrPath p,uint32_t,uint32_t* count,char* out){const char* n=p==1?"/user/hand/left":"/user/hand/right";*count=std::strlen(n)+1;std::strcpy(out,n);return XR_SUCCESS;}
static XrResult XRAPI_CALL fakeProc(XrInstance,const char* name,PFN_xrVoidFunction* out){
#define API(n,f) if(!std::strcmp(name,#n)){*out=(PFN_xrVoidFunction)f;return XR_SUCCESS;}
 API(xrInitializeLoaderKHR,init) API(xrCreateInstance,createInstance) API(xrDestroyInstance,destroyInstance)
 API(xrCreateSession,create) API(xrBeginSession,begin) API(xrEndSession,end) API(xrDestroySession,destroy) API(xrRequestExitSession,request) API(xrPollEvent,poll)
 API(xrWaitFrame,wait) API(xrBeginFrame,beginFrame) API(xrLocateViews,locate) API(xrEndFrame,endFrame)
 API(xrCreateSwapchain,chain) API(xrEnumerateSwapchainImages,images) API(xrAcquireSwapchainImage,acquire) API(xrWaitSwapchainImage,waitImage) API(xrReleaseSwapchainImage,release) API(xrDestroySwapchain,destroyChain)
 API(xrEnumerateEnvironmentBlendModes,blends) API(xrCreateActionSpace,space) API(xrLocateSpace,pose) API(xrSyncActions,sync) API(xrPathToString,path)
#undef API
 *out=nullptr;return XR_ERROR_FUNCTION_UNSUPPORTED;
}
extern "C" void* __wrap_dlopen(const char*,int){return (void*)1;}
extern "C" void* __wrap_dlsym(void*,const char* name){return !std::strcmp(name,"xrGetInstanceProcAddr")?(void*)fakeProc:nullptr;}
template<class T>T get(const char* name){PFN_xrVoidFunction p=nullptr;assert(xrGetInstanceProcAddr(instance,name,&p)==XR_SUCCESS&&p);return (T)p;}
int main(int argc,char** argv){
 assert(argc==3);std::string arm=argv[1],scenario=argv[2];setenv("POJAV_NATIVEDIR","/controlled",1);setenv("SPUDZWARE_QUEST_EGL_PBUFFER","1",1);setenv("SPUDZWARE_NATIVE_GENERATION","ANDROID_GLFW_LWJGL33",1);
 if(arm!="off")setenv("SPUDZWARE_XR_PRESENTATION_ROUTE_TEST",arm.c_str(),1);
 if(scenario=="wrong-platform")setenv("SPUDZWARE_QUEST_EGL_PBUFFER","0",1);
 int mode=spudzware::presentation_route_mode();assert(mode==(arm=="off"||scenario=="wrong-platform"?0:arm=="observed"?1:2));
 if(scenario=="frozen"){setenv("SPUDZWARE_XR_PRESENTATION_ROUTE_TEST","observed",1);assert(spudzware::presentation_route_mode()==mode);}
 auto initialize=get<PFN_xrInitializeLoaderKHR>("xrInitializeLoaderKHR");
 if(scenario=="ownership-failure"){permit=false;assert(initialize(nullptr)==XR_ERROR_INITIALIZATION_FAILED&&bootstrap==1&&loaderInit==0);puts("PASS ownership gate");return 0;}
 assert(initialize(nullptr)==XR_SUCCESS&&bootstrap==1&&loaderInit==1);
 XrInstance created;XrInstanceCreateInfo ci{XR_TYPE_INSTANCE_CREATE_INFO};assert(get<PFN_xrCreateInstance>("xrCreateInstance")(&ci,&created)==XR_SUCCESS&&created==instance&&bootstrap==1);
 XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=(EGLDisplay)1;binding.config=(EGLConfig)2;binding.context=(EGLContext)3;
 XrSessionCreateInfo si{XR_TYPE_SESSION_CREATE_INFO};si.next=&binding;XrSession s;assert(get<PFN_xrCreateSession>("xrCreateSession")(instance,&si,&s)==XR_SUCCESS&&s==game);
 XrSessionBeginInfo bi{XR_TYPE_SESSION_BEGIN_INFO};assert(get<PFN_xrBeginSession>("xrBeginSession")(s,&bi)==XR_SUCCESS);
 if(scenario=="hidden")focus=XR_SESSION_STATE_SYNCHRONIZED;
 XrEventDataBuffer ev{XR_TYPE_EVENT_DATA_BUFFER};assert(get<PFN_xrPollEvent>("xrPollEvent")(instance,&ev)==XR_SUCCESS);
 // B image callbacks must be exactly the real-loader pointers, not another observer.
 for(const char* name:{"xrCreateSwapchain","xrEnumerateSwapchainImages","xrAcquireSwapchainImage","xrWaitSwapchainImage","xrReleaseSwapchainImage","xrDestroySwapchain"}){PFN_xrVoidFunction raw=nullptr,got=nullptr;fakeProc(instance,name,&raw);assert(xrGetInstanceProcAddr(instance,name,&got)==XR_SUCCESS);if(mode==2)assert(got==raw);}
 XrSwapchainCreateInfo shape{XR_TYPE_SWAPCHAIN_CREATE_INFO};XrSwapchain sc;assert(get<PFN_xrCreateSwapchain>("xrCreateSwapchain")(s,&shape,&sc)==XR_SUCCESS);
 uint32_t count=0;XrSwapchainImageOpenGLESKHR img{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR};assert(get<PFN_xrEnumerateSwapchainImages>("xrEnumerateSwapchainImages")(sc,1,&count,(XrSwapchainImageBaseHeader*)&img)==XR_SUCCESS&&img.image==2138);
 XrSwapchainImageAcquireInfo ai{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};uint32_t index=9;assert(get<PFN_xrAcquireSwapchainImage>("xrAcquireSwapchainImage")(sc,&ai,&index)==XR_SUCCESS&&index==0);
 XrSwapchainImageWaitInfo wi{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};wi.timeout=100;assert(get<PFN_xrWaitSwapchainImage>("xrWaitSwapchainImage")(sc,&wi)==XR_SUCCESS);
 XrSwapchainImageReleaseInfo ri{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};assert(get<PFN_xrReleaseSwapchainImage>("xrReleaseSwapchainImage")(sc,&ri)==XR_SUCCESS);
 XrCompositionLayerProjectionView v[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};for(int i=0;i<2;i++)v[i].subImage={(XrSwapchain)(uintptr_t)(30+i),{{0,0},{100,100}},0};
 XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)28;projection.views=v;projection.viewCount=2;
 const XrCompositionLayerBaseHeader* layers[]={(XrCompositionLayerBaseHeader*)&projection};XrFrameEndInfo info{XR_TYPE_FRAME_END_INFO};info.displayTime=123456789;info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;info.layerCount=1;info.layers=layers;int extra=57;info.next=&extra;
 expected=&info;auto before=info,ignore=info;auto beforeProjection=projection;XrCompositionLayerProjectionView beforeViews[2];std::memcpy(beforeViews,v,sizeof(v));(void)ignore;
 if(scenario=="no-render")render=false;if(scenario=="mono")viewCount=1;if(scenario=="alias")v[1].subImage=v[0].subImage;if(scenario=="failed-end")endResult=XR_ERROR_RUNTIME_FAILURE;if(scenario=="discarded")endResult=XR_FRAME_DISCARDED;
 auto waitFn=get<PFN_xrWaitFrame>("xrWaitFrame");auto beginFn=get<PFN_xrBeginFrame>("xrBeginFrame");auto locateFn=get<PFN_xrLocateViews>("xrLocateViews");auto endFn=get<PFN_xrEndFrame>("xrEndFrame");
 for(int f=0;f<35;f++){XrFrameWaitInfo fw{XR_TYPE_FRAME_WAIT_INFO};XrFrameState fs{XR_TYPE_FRAME_STATE};assert(waitFn(s,&fw,&fs)==XR_SUCCESS&&fs.predictedDisplayTime==123456789);XrFrameBeginInfo fb{XR_TYPE_FRAME_BEGIN_INFO};assert(beginFn(s,&fb)==XR_SUCCESS);XrViewLocateInfo vl{XR_TYPE_VIEW_LOCATE_INFO};XrViewState vs{XR_TYPE_VIEW_STATE};XrView vv[2];uint32_t n;assert(locateFn(s,&vl,&vs,2,&n,vv)==XR_SUCCESS);assert(endFn(s,&info)==endResult);}
 assert(endCalls==35&&calls["wait"]==35&&calls["beginFrame"]==35&&calls["locate"]==35);
 assert(!std::memcmp(&before,&info,sizeof(info))&&!std::memcmp(&beforeProjection,&projection,sizeof(projection)));
 if(scenario!="alias")assert(!std::memcmp(beforeViews,v,sizeof(v)));
 bool qualifies=mode&&scenario!="hidden"&&scenario!="no-render"&&scenario!="mono"&&scenario!="alias"&&scenario!="failed-end"&&scenario!="discarded";
 assert(progressFrames==(qualifies?30:0)); // UI callback is emitted at the existing flag transition.
 if(mode==2)assert(observerCalls==0);else assert(observerCalls>0);
 if(mode){std::string snapshot=spudzware::presentation_route_snapshot();assert(snapshot.find("\"physicalVisibilityVerified\":false")!=std::string::npos&&snapshot.find("\"contextMatches\":null")!=std::string::npos);assert(snapshot.find(std::string("\"acceptedStereoFrames\":")+(qualifies?"35":"0"))!=std::string::npos);}
 if(scenario=="actions"){
  for(int hand=1;hand<=2;hand++){XrActionSpaceCreateInfo a{XR_TYPE_ACTION_SPACE_CREATE_INFO};a.subactionPath=hand;XrSpace x;assert(get<PFN_xrCreateActionSpace>("xrCreateActionSpace")(s,&a,&x)==XR_SUCCESS);XrSpaceLocation p{XR_TYPE_SPACE_LOCATION};assert(get<PFN_xrLocateSpace>("xrLocateSpace")(x,(XrSpace)28,123,&p)==XR_SUCCESS&&p.locationFlags==15);}
  XrActionsSyncInfo a{XR_TYPE_ACTIONS_SYNC_INFO};assert(get<PFN_xrSyncActions>("xrSyncActions")(s,&a)==XR_SUCCESS&&(observed&28)==28);
 }
 PFN_xrVoidFunction unknown=(PFN_xrVoidFunction)1;assert(xrGetInstanceProcAddr(instance,"xrNoSuchFunction",&unknown)==XR_ERROR_FUNCTION_UNSUPPORTED&&!unknown);
 assert(get<PFN_xrEndSession>("xrEndSession")(s)==XR_SUCCESS);assert(get<PFN_xrDestroySwapchain>("xrDestroySwapchain")(sc)==XR_SUCCESS);assert(get<PFN_xrDestroySession>("xrDestroySession")(s)==XR_SUCCESS);assert(get<PFN_xrDestroyInstance>("xrDestroyInstance")(instance)==XR_SUCCESS);
 assert(calls["create"]==1&&calls["begin"]==1&&calls["end"]==1&&calls["destroy"]==1&&questStates>=2);
 printf("PASS arm=%s scenario=%s route=%d exactFrames=%d observerResolutions=%d qualifiedStatus=%s (CPU/XR doubles only)\n",arm.c_str(),scenario.c_str(),mode,endCalls,observerCalls,qualifies?"true":"false");
}
