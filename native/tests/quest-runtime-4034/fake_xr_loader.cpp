// Host API fixture, NOT a Meta runtime or headset trace.
#include <jni.h>
#include <EGL/egl.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <cstring>
static bool active=true,denyRelease=false,denyDestroy=false;static int releases=0,inits=0,creates=0;
extern "C" int fixture_release(int){releases++;if(denyRelease)return 0;active=false;return 1;}
extern "C" int fixture_count(int which){return which==0?releases:which==1?inits:creates;}
extern "C" void fixture_set(int which,int value){if(which==0)denyRelease=value;else denyDestroy=value;}
static XrResult XRAPI_CALL initialize(const XrLoaderInitInfoBaseHeaderKHR*){if(active)return XR_ERROR_INITIALIZATION_FAILED;inits++;return XR_SUCCESS;}
static XrResult XRAPI_CALL create(const XrInstanceCreateInfo*,XrInstance* out){if(active)return XR_ERROR_LIMIT_REACHED;active=true;creates++;*out=(XrInstance)(uintptr_t)1;return XR_SUCCESS;}
static XrResult XRAPI_CALL destroy(XrInstance){if(denyDestroy)return XR_ERROR_RUNTIME_FAILURE;active=false;return XR_SUCCESS;}
extern "C" XrResult XRAPI_CALL xrGetInstanceProcAddr(XrInstance,const char* name,PFN_xrVoidFunction* out){if(!name||!out)return XR_ERROR_VALIDATION_FAILURE;
 if(!strcmp(name,"xrInitializeLoaderKHR"))*out=(PFN_xrVoidFunction)initialize;else if(!strcmp(name,"xrCreateInstance"))*out=(PFN_xrVoidFunction)create;else if(!strcmp(name,"xrDestroyInstance"))*out=(PFN_xrVoidFunction)destroy;else return XR_ERROR_FUNCTION_UNSUPPORTED;return XR_SUCCESS;}
