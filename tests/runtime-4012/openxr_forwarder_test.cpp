#include <jni.h>
#include <EGL/egl.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <dlfcn.h>
#include <cassert>
#include <cstdlib>
#include <iostream>
static int observed=0,frames=0;
extern "C" void spudzware_openxr_event(int flags,int count){observed=flags;frames=count;}
template<class T>T get(XrInstance instance,const char* name){PFN_xrVoidFunction address=nullptr;assert(xrGetInstanceProcAddr(instance,name,&address)==XR_SUCCESS);assert(address);return reinterpret_cast<T>(address);}
int main(int argc,char**argv){
 assert(argc==2);setenv("POJAV_NATIVEDIR",argv[1],1);
 void* loader=dlopen((std::string(argv[1])+"/libopenxr_loader.so").c_str(),RTLD_NOW);assert(loader);
 auto result=reinterpret_cast<void(*)(int)>(dlsym(loader,"fakeResult"));auto tracking=reinterpret_cast<void(*)(unsigned long long)>(dlsym(loader,"fakeTracking"));assert(result&&tracking);
 XrInstance instance=reinterpret_cast<XrInstance>(42);XrSession session=XR_NULL_HANDLE;
 auto create=get<PFN_xrCreateSession>(instance,"xrCreateSession");auto end=get<PFN_xrEndFrame>(instance,"xrEndFrame");auto space=get<PFN_xrCreateActionSpace>(instance,"xrCreateActionSpace");auto locate=get<PFN_xrLocateSpace>(instance,"xrLocateSpace");auto sync=get<PFN_xrSyncActions>(instance,"xrSyncActions");auto destroy=get<PFN_xrDestroySession>(instance,"xrDestroySession");
 XrSessionCreateInfo info{XR_TYPE_SESSION_CREATE_INFO};assert(create(instance,&info,&session)==XR_SUCCESS);assert(observed==0);
 XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=reinterpret_cast<EGLDisplay>(1);binding.config=reinterpret_cast<EGLConfig>(2);binding.context=reinterpret_cast<EGLContext>(3);info.next=&binding;
 assert(create(instance,&info,&session)==XR_SUCCESS&&observed==1);
 XrCompositionLayerProjectionView views[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.views=views;projection.viewCount=1;const XrCompositionLayerBaseHeader* layers[]={reinterpret_cast<XrCompositionLayerBaseHeader*>(&projection)};XrFrameEndInfo frame{XR_TYPE_FRAME_END_INFO};frame.layerCount=1;frame.layers=layers;
 for(int i=0;i<40;i++)assert(end(session,&frame)==XR_SUCCESS);assert(observed==1&&frames==0);
 projection.viewCount=2;for(int i=0;i<29;i++)assert(end(session,&frame)==XR_SUCCESS);assert(observed==1);assert(end(session,&frame)==XR_SUCCESS&&observed==3&&frames==30);
 XrActionSpaceCreateInfo action{XR_TYPE_ACTION_SPACE_CREATE_INFO};XrSpace left,right;action.subactionPath=1;assert(space(session,&action,&left)==XR_SUCCESS);action.subactionPath=2;assert(space(session,&action,&right)==XR_SUCCESS);XrSpaceLocation location{XR_TYPE_SPACE_LOCATION};
 tracking(3);assert(locate(left,XR_NULL_HANDLE,0,&location)==XR_SUCCESS&&observed==3);
 tracking(15);assert(locate(left,XR_NULL_HANDLE,0,&location)==XR_SUCCESS&&observed==7);assert(locate(right,XR_NULL_HANDLE,0,&location)==XR_SUCCESS&&observed==15);
 XrActionsSyncInfo actions{XR_TYPE_ACTIONS_SYNC_INFO};assert(sync(session,&actions)==XR_SUCCESS&&observed==31&&frames==30);
 result(XR_ERROR_RUNTIME_FAILURE);assert(end(session,&frame)==XR_ERROR_RUNTIME_FAILURE&&frames==30);assert(sync(session,&actions)==XR_ERROR_RUNTIME_FAILURE);result(XR_SUCCESS);
 PFN_xrVoidFunction unknown=reinterpret_cast<PFN_xrVoidFunction>(1);assert(xrGetInstanceProcAddr(instance,"xrNoSuchFunction",&unknown)==XR_ERROR_FUNCTION_UNSUPPORTED&&unknown==nullptr);
 assert(destroy(session)==XR_SUCCESS);assert(create(instance,&info,&session)==XR_SUCCESS&&observed==1&&frames==0);assert(locate(left,XR_NULL_HANDLE,0,&location)==XR_SUCCESS&&observed==1);
 std::cout<<"PASS: actual forwarding source preserves success/failure and unknown-function semantics; mono frames, partial tracking and destroyed-session spaces cannot certify VR; 30 stereo frames + both tracked hands + action sync are required. Controlled host fixture, no physical headset.\n";
}
