#include <jni.h>
#include <EGL/egl.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <cassert>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <cstdlib>
#include <dlfcn.h>
#include <unistd.h>
#include <sys/wait.h>
#include <string>
#include "java_output_capture.h"
#include "openxr_handoff.h"
extern "C" int __android_log_print(int,const char*,const char*,...){return 0;}
extern "C" void spudzware_openxr_event(int,int){}
extern "C" void spudzware_quest_state(int){}
extern "C" void spudzware_runtime_event(const char*,int){}
extern "C" void spudzware_runtime_detail(const char* type,int code,const char* detail,const char*){printf("%s result=%d %s\n",type,code,detail);}
extern "C" void spudzware_trace_callsite(const char*,uintptr_t){}
int main(int argc,char** argv){assert(argc==3);std::string dir=argv[1],mode=argv[2];setenv("POJAV_NATIVEDIR",dir.c_str(),1);void* loader=dlopen((dir+"/libopenxr_loader.so").c_str(),RTLD_NOW|RTLD_LOCAL);assert(loader);void* panel=dlopen((dir+"/libspudzware_quest.so").c_str(),RTLD_NOW|RTLD_LOCAL);assert(panel);
 auto callback=(spudzware_xr_handoff)dlsym(panel,"spudzware_quest_handoff_launch_panel");if(mode!="missing-symbol")assert(spudzware_register_xr_handoff(callback));
 if(mode=="normal"){pid_t child=fork();assert(child>=0);if(!child)_exit(spudzware_release_xr_bootstrap(50)==-1?0:1);int status=0;assert(waitpid(child,&status,0)==child&&WIFEXITED(status)&&WEXITSTATUS(status)==0);}
 auto raw=(PFN_xrGetInstanceProcAddr)dlsym(loader,"xrGetInstanceProcAddr");auto count=(int(*)(int))dlsym(loader,"fixture_count");auto set=(void(*)(int,int))dlsym(loader,"fixture_set");PFN_xrVoidFunction value=nullptr;assert(raw(XR_NULL_HANDLE,"xrInitializeLoaderKHR",&value)==XR_SUCCESS);auto old=(PFN_xrInitializeLoaderKHR)value;XrLoaderInitInfoAndroidKHR androidInit{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};auto* init=reinterpret_cast<const XrLoaderInitInfoBaseHeaderKHR*>(&androidInit);assert(old(init)==XR_ERROR_INITIALIZATION_FAILED); // exact prior overlap condition
 assert(xrGetInstanceProcAddr(XR_NULL_HANDLE,"xrInitializeLoaderKHR",&value)==XR_SUCCESS);auto initialize=(PFN_xrInitializeLoaderKHR)value;
 if(mode=="missing-symbol"){assert(initialize(init)==XR_ERROR_INITIALIZATION_FAILED);assert(count(1)==0&&count(2)==0);return 0;}
 if(mode=="release-failure"){set(0,1);assert(initialize(init)==XR_ERROR_INITIALIZATION_FAILED);assert(count(1)==0&&count(2)==0);set(0,0);}
 if(mode!="direct-create"){assert(initialize(init)==XR_SUCCESS);assert(count(1)==1);}
 XrInstanceCreateInfo info{XR_TYPE_INSTANCE_CREATE_INFO};XrInstance instance=XR_NULL_HANDLE;assert(xrGetInstanceProcAddr(XR_NULL_HANDLE,"xrCreateInstance",&value)==XR_SUCCESS);assert(((PFN_xrCreateInstance)value)(&info,&instance)==XR_SUCCESS);assert(count(2)==1&&instance!=XR_NULL_HANDLE);assert(count(0)==(mode=="release-failure"?2:1));
 assert(initialize(init)==XR_ERROR_CALL_ORDER_INVALID);assert(count(1)==(mode=="direct-create"?0:1));assert(((PFN_xrCreateInstance)value)(&info,&instance)==XR_ERROR_LIMIT_REACHED);assert(count(2)==1);
 assert(xrGetInstanceProcAddr(instance,"xrDestroyInstance",&value)==XR_SUCCESS);auto destroy=(PFN_xrDestroyInstance)value;
 if(mode=="destroy-failure"){set(1,1);assert(destroy(instance)==XR_ERROR_RUNTIME_FAILURE);assert(initialize(init)==XR_ERROR_CALL_ORDER_INVALID);set(1,0);}
 assert(destroy(instance)==XR_SUCCESS);assert(initialize(init)==XR_SUCCESS);assert(xrGetInstanceProcAddr(XR_NULL_HANDLE,nullptr,&value)==XR_ERROR_VALIDATION_FAILURE);return 0;}

void spudzware_observe_xr_function(const char*,PFN_xrVoidFunction*){} // graphics observer is exercised separately in quest-runtime-4035
void spudzware_visual_instance_ready(){}
