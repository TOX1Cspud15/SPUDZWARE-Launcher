// Quest4058 opt-in isolation of visual observer work. No GL/EGL calls or images.
#include "xr_presentation_route_test.h"
#include "java_output_capture.h"
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <mutex>
#include <set>
#include <sstream>
#include <string>
#include <unistd.h>
#include <sys/syscall.h>
extern "C" void spudzware_openxr_presented(int);
namespace spudzware {
int presentation_route_mode(){
 static const int mode=[](){
  const char* p=std::getenv("SPUDZWARE_QUEST_EGL_PBUFFER"),*g=std::getenv("SPUDZWARE_NATIVE_GENERATION"),*v=std::getenv("SPUDZWARE_XR_PRESENTATION_ROUTE_TEST");
  if(!p||std::strcmp(p,"1")||!g||std::strcmp(g,"ANDROID_GLFW_LWJGL33")||!v)return 0;
  return !std::strcmp(v,"observed")?1:!std::strcmp(v,"passthrough")?2:0;
 }();return mode;
}
namespace {
uint64_t now(){return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();}
struct State {
 std::mutex gate;std::set<std::string> witnessed;
 XrSession session=XR_NULL_HANDLE;XrSessionState state=XR_SESSION_STATE_UNKNOWN;
 bool running=false,waited=false,begun=false,render=false;uint64_t frame=0,accepted=0,beganAt=0;uint32_t views=0,layers=0;int latest=0,failures=0;
};
State& t=*new State;
#define TARGET(api) std::atomic<PFN_##api> next_##api{nullptr}
TARGET(xrCreateSession);TARGET(xrBeginSession);TARGET(xrEndSession);TARGET(xrDestroySession);TARGET(xrPollEvent);
TARGET(xrWaitFrame);TARGET(xrBeginFrame);TARGET(xrLocateViews);TARGET(xrEndFrame);
#undef TARGET
void event(const char* name,int code,const char* detail){
 char text[850];std::snprintf(text,sizeof(text),"arm=%s pid=%d tid=%ld %s",presentation_route_mode()==2?"PASSTHROUGH":"OBSERVED",getpid(),syscall(SYS_gettid),detail);
 spudzware_runtime_detail(name,code,text,"quest_presentation_route_test");
}
void result(XrResult r){t.latest=r;if(XR_FAILED(r))++t.failures;}
bool stereo(const XrFrameEndInfo* info){
 if(!info||info->layerCount!=1||!info->layers||!info->layers[0]||info->layers[0]->type!=XR_TYPE_COMPOSITION_LAYER_PROJECTION)return false;
 auto* p=reinterpret_cast<const XrCompositionLayerProjection*>(info->layers[0]);
 if(!p->space||p->viewCount!=2||!p->views)return false;
 for(unsigned i=0;i<2;i++){auto& v=p->views[i];auto& x=v.subImage;if(v.type!=XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW||!x.swapchain||x.imageRect.extent.width<=0||x.imageRect.extent.height<=0)return false;}
 auto& a=p->views[0].subImage;auto& b=p->views[1].subImage;
 return a.swapchain!=b.swapchain||a.imageArrayIndex!=b.imageArrayIndex||a.imageRect.offset.x!=b.imageRect.offset.x||a.imageRect.offset.y!=b.imageRect.offset.y;
}
XrResult XRAPI_CALL create(XrInstance i,const XrSessionCreateInfo* info,XrSession* out){
 auto fn=next_xrCreateSession.load();XrResult r=fn?fn(i,info,out):XR_ERROR_FUNCTION_UNSUPPORTED;
 if(r==XR_SUCCESS&&out){std::lock_guard<std::mutex> l(t.gate);t.session=*out;t.state=XR_SESSION_STATE_UNKNOWN;t.running=t.waited=t.begun=t.render=false;t.frame=t.accepted=t.beganAt=0;t.views=t.layers=0;t.failures=0;result(r);}
 return r;
}
XrResult XRAPI_CALL begin(XrSession s,const XrSessionBeginInfo* info){auto fn=next_xrBeginSession.load();XrResult r=fn?fn(s,info):XR_ERROR_FUNCTION_UNSUPPORTED;{std::lock_guard<std::mutex> l(t.gate);result(r);if(s==t.session&&r==XR_SUCCESS){t.running=true;t.beganAt=now();}}return r;}
XrResult XRAPI_CALL end(XrSession s){auto fn=next_xrEndSession.load();XrResult r=fn?fn(s):XR_ERROR_FUNCTION_UNSUPPORTED;{std::lock_guard<std::mutex> l(t.gate);result(r);if(s==t.session&&r==XR_SUCCESS){t.running=t.waited=t.begun=t.render=false;t.accepted=0;t.views=0;}}return r;}
XrResult XRAPI_CALL destroy(XrSession s){auto fn=next_xrDestroySession.load();XrResult r=fn?fn(s):XR_ERROR_FUNCTION_UNSUPPORTED;{std::lock_guard<std::mutex> l(t.gate);result(r);if(s==t.session&&r==XR_SUCCESS){t.running=t.waited=t.begun=t.render=false;t.session=XR_NULL_HANDLE;}}return r;}
XrResult XRAPI_CALL poll(XrInstance i,XrEventDataBuffer* out){
 auto fn=next_xrPollEvent.load();XrResult r=fn?fn(i,out):XR_ERROR_FUNCTION_UNSUPPORTED;
 if(r==XR_SUCCESS&&out&&out->type==XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED){auto* e=reinterpret_cast<XrEventDataSessionStateChanged*>(out);std::lock_guard<std::mutex> l(t.gate);if(e->session==t.session)t.state=e->state;}
 return r;
}
XrResult XRAPI_CALL wait(XrSession s,const XrFrameWaitInfo* info,XrFrameState* out){
 auto fn=next_xrWaitFrame.load();XrResult r=fn?fn(s,info,out):XR_ERROR_FUNCTION_UNSUPPORTED;
 {std::lock_guard<std::mutex> l(t.gate);result(r);if(s==t.session){t.waited=r==XR_SUCCESS&&out;t.begun=false;t.render=t.waited&&out->shouldRender;t.views=0;if(t.waited)++t.frame;}}return r;
}
XrResult XRAPI_CALL beginFrame(XrSession s,const XrFrameBeginInfo* info){auto fn=next_xrBeginFrame.load();XrResult r=fn?fn(s,info):XR_ERROR_FUNCTION_UNSUPPORTED;{std::lock_guard<std::mutex> l(t.gate);result(r);if(s==t.session)t.begun=r==XR_SUCCESS&&t.waited;}return r;}
XrResult XRAPI_CALL locate(XrSession s,const XrViewLocateInfo* info,XrViewState* state,uint32_t cap,uint32_t* count,XrView* views){
 auto fn=next_xrLocateViews.load();XrResult r=fn?fn(s,info,state,cap,count,views):XR_ERROR_FUNCTION_UNSUPPORTED;
 {std::lock_guard<std::mutex> l(t.gate);result(r);if(s==t.session)t.views=r==XR_SUCCESS&&state&&count&&(state->viewStateFlags&XR_VIEW_STATE_ORIENTATION_VALID_BIT)?*count:0;}return r;
}
XrResult XRAPI_CALL endFrame(XrSession s,const XrFrameEndInfo* info){
 auto fn=next_xrEndFrame.load();XrResult r=fn?fn(s,info):XR_ERROR_FUNCTION_UNSUPPORTED;int accepted=0;bool note=false;char detail[450]{};
 {std::lock_guard<std::mutex> l(t.gate);result(r);if(s==t.session){
  t.layers=info?info->layerCount:0;bool visible=t.state==XR_SESSION_STATE_VISIBLE||t.state==XR_SESSION_STATE_FOCUSED;
  if(r==XR_SUCCESS&&t.running&&visible&&t.waited&&t.begun&&t.render&&t.views==2&&stereo(info))accepted=int(++t.accepted);
  note=t.frame<=4||(accepted&&t.accepted%600==0)||XR_FAILED(r);
  std::snprintf(detail,sizeof(detail),"frame=%llu state=%d shouldRender=%s views=%u layerCount=%u acceptedStereoSubmissions=%llu metadataOnly=true imageContextAndPixels=UNMEASURED physicalVisibilityVerified=false",(unsigned long long)t.frame,int(t.state),t.render?"true":"false",t.views,t.layers,(unsigned long long)t.accepted);
  t.waited=t.begun=false;
 }}
 // Exactly the same metadata-only status path in both explicit arms; never a GL query.
 if(accepted)spudzware_openxr_presented(accepted);
 if(note)event("XR_PRESENTATION_ROUTE_SUBMISSION",r,detail);
 return r;
}
}
void presentation_route_wrap(const char* name,PFN_xrVoidFunction* out,PFN_xrVoidFunction loaderPointer){
 if(!presentation_route_mode()||!name||!out||!*out)return;
 PFN_xrVoidFunction downstream=*out;bool common=false;
#define WRAP(api,fn) if(!std::strcmp(name,#api)){next_##api.store(reinterpret_cast<PFN_##api>(*out));*out=reinterpret_cast<PFN_xrVoidFunction>(fn);common=true;}
 WRAP(xrCreateSession,create) else WRAP(xrBeginSession,begin) else WRAP(xrEndSession,end) else WRAP(xrDestroySession,destroy) else WRAP(xrPollEvent,poll)
 else WRAP(xrWaitFrame,wait) else WRAP(xrBeginFrame,beginFrame) else WRAP(xrLocateViews,locate) else WRAP(xrEndFrame,endFrame)
#undef WRAP
 bool first;{std::lock_guard<std::mutex> l(t.gate);first=t.witnessed.size()<64&&t.witnessed.insert(name).second;}
 if(first){Dl_info di{};const char* module="unresolved";if(dladdr(reinterpret_cast<void*>(downstream),&di)&&di.dli_fname){const char* slash=std::strrchr(di.dli_fname,'/');module=slash?slash+1:di.dli_fname;}
  char detail[450];std::snprintf(detail,sizeof(detail),"api=%s downstreamModule=%s downstreamEqualsRealLoaderPointer=%s commonStatusShim=%s observerBypassed=%s argumentsAndResultsForwardedUnchanged=true",name,module,downstream==loaderPointer?"true":"false",common?"true":"false",presentation_route_mode()==2?"true":"false");event("XR_PRESENTATION_ROUTE_DISPATCH",0,detail);}
}
const char* presentation_route_snapshot(){
 thread_local std::string json;std::lock_guard<std::mutex> l(t.gate);std::ostringstream s;
 bool visible=t.state==XR_SESSION_STATE_VISIBLE||t.state==XR_SESSION_STATE_FOCUSED;
 s<<"{\"schema\":1,\"pid\":"<<getpid()<<",\"sampledAtMonotonicMs\":"<<now()<<",\"snapshotClock\":\"CLOCK_MONOTONIC\",\"presentationObserverTest\":\""<<(presentation_route_mode()==2?"passthrough":"observed")<<"\",\"metadataOnly\":true,\"sessionRunning\":"<<(t.running?"true":"false")<<",\"visibleSession\":"<<(visible?"true":"false")<<",\"sessionState\":"<<int(t.state)<<",\"runningForMs\":"<<(t.running&&t.beganAt?now()-t.beganAt:0)<<",\"frame\":"<<t.frame<<",\"acceptedStereoFrames\":"<<t.accepted<<",\"viewCount\":"<<t.views<<",\"layerCount\":"<<t.layers<<",\"latestXrResult\":"<<t.latest<<",\"apiFailures\":"<<t.failures<<",\"contextMatches\":null,\"sourceEyeProvenance\":\"UNMEASURED_PRESENTATION_METADATA_ONLY\",\"physicalVisibilityVerified\":false,\"lastSuccessfulMilestone\":\"XR_ROUTE_METADATA_OBSERVATION\",\"reason\":\"Opt-in presentation route test: accepted submission metadata only; image validity, context and pixels unmeasured\",\"swapchains\":[],\"copyAB\":{\"enabled\":false}}";
 json=s.str();return json.c_str();
}
}
