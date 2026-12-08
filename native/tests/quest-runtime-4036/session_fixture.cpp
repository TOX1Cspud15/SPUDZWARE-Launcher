#include <cassert>
#include <cstdarg>
#include <future>
#include <atomic>
#include <unistd.h>
#include "spudzware_openxr.cpp"
#include "xr_composition_trace.h"
extern "C" int __android_log_print(int,const char*,const char*,...){return 0;}
extern "C" void spudzware_openxr_event(int,int){}
extern "C" void spudzware_quest_state(int){}
extern "C" void spudzware_runtime_event(const char*,int){}
extern "C" void spudzware_runtime_detail(const char*,int,const char*,const char*){}
extern "C" void spudzware_trace_callsite(const char*,uintptr_t){}
extern "C" int spudzware_release_xr_bootstrap(int){return 1;}
void spudzware_observe_xr_function(const char*,PFN_xrVoidFunction*){}
void spudzware_visual_instance_ready(){}
std::atomic<int> beginnings{0},endings{0},exitRequests{0};
XrSession expected=(XrSession)0x1234;
XrResult XRAPI_CALL fakeBegin(XrSession s,const XrSessionBeginInfo*){assert(s==expected);++beginnings;return XR_SUCCESS;}
XrResult XRAPI_CALL fakeEnd(XrSession s){assert(s==expected);++endings;return XR_SUCCESS;}
XrResult XRAPI_CALL fakeExit(XrSession s){assert(s==expected);++exitRequests;return XR_SUCCESS;}
XrResult XRAPI_CALL fakePoll(XrInstance,XrEventDataBuffer*){return XR_EVENT_UNAVAILABLE;}
int main(){
 beginSession=fakeBegin;endSession=fakeEnd;runtimeSession=expected;requestExit=fakeExit;pollEvent=fakePoll;int pid=getpid();
 XrSessionBeginInfo info{XR_TYPE_SESSION_BEGIN_INFO};
 assert(begin(expected,&info)==XR_SUCCESS);
 // Runtime-owned STOPPING -> READY must resume on the XR thread without a UI
 // Resume click, preserving the same session/JVM and without requesting exit.
 assert(end(expected)==XR_SUCCESS);assert(!suspended);assert(!spudzware_request_xr_resume());
 auto systemResume=std::async(std::launch::async,[&]{return begin(expected,&info);});
 bool automatic=systemResume.wait_for(std::chrono::milliseconds(500))==std::future_status::ready;
 if(!automatic)spudzware_request_xr_resume();
 assert(systemResume.get()==XR_SUCCESS);assert(automatic);assert(exitRequests==0);
 XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};
 for(int i=0;i<20;++i){
  spudzware_request_xr_suspend();assert(poll(XR_NULL_HANDLE,&event)==XR_EVENT_UNAVAILABLE);
  assert(end(expected)==XR_SUCCESS);
  auto resuming=std::async(std::launch::async,[&]{return begin(expected,&info);});
  assert(resuming.wait_for(std::chrono::milliseconds(15))==std::future_status::timeout);
  assert(spudzware_request_xr_resume());assert(resuming.get()==XR_SUCCESS);spudzware_openxr_presented(30);assert(getpid()==pid);assert(runtimeSession==expected);
 }
 spudzware_request_xr_suspend();assert(poll(XR_NULL_HANDLE,&event)==XR_EVENT_UNAVAILABLE);
 assert(end(expected)==XR_SUCCESS);auto quitting=std::async(std::launch::async,[&]{return begin(expected,&info);});spudzware_request_xr_quit();assert(quitting.get()==XR_SUCCESS);assert(!spudzware_request_xr_resume());
 assert(beginnings==23&&endings==22&&exitRequests==21);
 XrCompositionLayerProjectionView views[2]{{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
 views[0].subImage.swapchain=(XrSwapchain)0x777;views[0].subImage.imageRect={{1,2},{100,200}};views[1].subImage=views[0].subImage;views[1].subImage.imageArrayIndex=1;views[0].pose.orientation.w=views[1].pose.orientation.w=1;
 XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)0x456;projection.viewCount=2;projection.views=views;
 const XrCompositionLayerBaseHeader* layers[]={reinterpret_cast<const XrCompositionLayerBaseHeader*>(&projection)};XrFrameEndInfo frame{XR_TYPE_FRAME_END_INFO};frame.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;frame.layerCount=1;frame.layers=layers;
 auto json=spudzware::compositionLayers(expected,&frame);assert(json.find("\"arrayIndex\":1")!=std::string::npos);assert(json.find("\"sourceAlpha\":false")!=std::string::npos);assert(json.find("[1,2,100,200]")!=std::string::npos);
 puts("PASS:system STOPPING/READY resumes without UI;20 explicit retained-handle suspend/resume cycles; same host PID; explicit quit wakes wait; composition serialization unchanged. Fake XR; NOT a headset test.");
}
