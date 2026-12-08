// Controlled native forwarding fixture. No headset or OpenXR runtime is simulated as verified.
#include <jni.h>
#include <EGL/egl.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <cstring>
static XrResult result=XR_SUCCESS;
static XrSpaceLocationFlags tracking=15;
extern "C" void fakeResult(int r){result=XrResult(r);}
extern "C" void fakeTracking(unsigned long long r){tracking=r;}
static XrResult XRAPI_CALL createSession(XrInstance,const XrSessionCreateInfo*,XrSession* out){if(result==XR_SUCCESS)*out=reinterpret_cast<XrSession>(99);return result;}
static XrResult XRAPI_CALL endFrame(XrSession,const XrFrameEndInfo*){return result;}
static XrResult XRAPI_CALL actionSpace(XrSession,const XrActionSpaceCreateInfo* info,XrSpace* out){if(result==XR_SUCCESS)*out=reinterpret_cast<XrSpace>(info->subactionPath);return result;}
static XrResult XRAPI_CALL locateSpace(XrSpace,XrSpace,XrTime,XrSpaceLocation* out){if(result==XR_SUCCESS)out->locationFlags=tracking;return result;}
static XrResult XRAPI_CALL syncActions(XrSession,const XrActionsSyncInfo*){return result;}
static XrResult XRAPI_CALL destroySession(XrSession){return result;}
static XrResult XRAPI_CALL pathToString(XrInstance,XrPath path,uint32_t cap,uint32_t* count,char* out){const char* name=path==1?"/user/hand/left":path==2?"/user/hand/right":"/other";*count=std::strlen(name)+1;if(cap<*count)return XR_ERROR_SIZE_INSUFFICIENT;std::strcpy(out,name);return result;}
static XrResult XRAPI_CALL enumerate(const char*,uint32_t,uint32_t* count,XrExtensionProperties*){if(count)*count=0;return result;}
extern "C" XRAPI_ATTR XrResult XRAPI_CALL xrGetInstanceProcAddr(XrInstance,const char* name,PFN_xrVoidFunction* out){
 if(!name||!out)return XR_ERROR_VALIDATION_FAILURE;
#define RETURN(api,fn) if(!std::strcmp(name,#api)){*out=reinterpret_cast<PFN_xrVoidFunction>(fn);return XR_SUCCESS;}
 RETURN(xrCreateSession,createSession) RETURN(xrEndFrame,endFrame) RETURN(xrCreateActionSpace,actionSpace) RETURN(xrLocateSpace,locateSpace) RETURN(xrSyncActions,syncActions) RETURN(xrDestroySession,destroySession) RETURN(xrPathToString,pathToString) RETURN(xrEnumerateInstanceExtensionProperties,enumerate)
#undef RETURN
 *out=nullptr;return XR_ERROR_FUNCTION_UNSUPPORTED;
}
