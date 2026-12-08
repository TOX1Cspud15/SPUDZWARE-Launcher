#include <jni.h>
#include <EGL/egl.h>
#include <GLES3/gl3.h>
#include <openxr/openxr.h>
#include <openxr/openxr_platform.h>
#include <android/log.h>
#include <atomic>
#include <thread>
#include <mutex>
#include <vector>
#include <array>
#include <cmath>
#include <cstring>
#include <string>
#include <stdexcept>
#include <set>
#include <future>
#include <condition_variable>
#include <chrono>
#include <climits>
#include <unistd.h>
#include <sys/syscall.h>
#include <dlfcn.h>
#include "vr_interaction.h"
#include "vr_environment.h"
#include "vr_valley_shaders.h"
#include "vr_living_panorama.h"
#include "vr_launch_handoff.h"
#include "vr_takeover.h"
#include "vr_panel_adoption.h"
#include "vr_player_renderer.h"

namespace {
JavaVM* vm=nullptr; jobject activity=nullptr; bool workerStarted=false;
// Keep the original Android XR binding alive; only callback dispatch changes at a frame boundary.
jobject callbackActivity=nullptr;spudzware::PanelAdoption<jobject>& adoption=*new spudzware::PanelAdoption<jobject>;
std::atomic<bool> stop{false};std::mutex& pixelsGate=*new std::mutex;
// Reused process-lifetime coordination has no atexit destructor racing the JVM exit.
std::mutex& threadGate=*new std::mutex;spudzware::PanelCompletion& completion=*new spudzware::PanelCompletion;
std::atomic<bool> launchPanel{false},transferred{false},xrReleased{true};
spudzware::TakeoverFade& fade=*new spudzware::TakeoverFade;
int64_t monotonicMs(){return std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();}
void xrLog(const char* phase,XrResult result){
 char detail[256];snprintf(detail,sizeof(detail),"owner=%s instanceId=bootstrap1 resourcesReleased=%s tid=%ld",launchPanel.load()?"RUNTIME_LAUNCH_PANEL":"LAUNCHER_HOME",xrReleased.load()?"true":"false",syscall(SYS_gettid));
 __android_log_print(XR_FAILED(result)?ANDROID_LOG_ERROR:ANDROID_LOG_INFO,"SPUDZWARE-OPENXR","%s result=%d pid=%d %s",phase,int(result),getpid(),detail);
 // The launcher process may not have a configured Java capture. Never load a new
 // JVM/bridge just for logs. In :minecraft, tee to the already-loaded recorder.
 void* core=dlopen("libpojavexec.so",RTLD_NOW|RTLD_NOLOAD);
 if(core){auto write=reinterpret_cast<void(*)(const char*,int,const char*,const char*)>(dlsym(core,"spudzware_runtime_detail"));if(write)write(phase,int(result),detail,"spudzware_panel");if(std::strstr(phase,"BEGIN")){auto stack=reinterpret_cast<void(*)(const char*,uintptr_t)>(dlsym(core,"spudzware_trace_callsite"));if(stack)stack(phase,(uintptr_t)__builtin_return_address(0));}dlclose(core);}
}
// Only the lifecycle worker/game OpenXR caller waits here, never an Android callback.
bool stopPanel(int timeoutMs,bool handoff){
    if(handoff&&!launchPanel.load())return true;
    if(handoff){transferred=true;fade.request();}else stop=true;
    if(!completion.waitFor(timeoutMs)){stop=true;return false;}
    std::lock_guard<std::mutex> guard(threadGate);workerStarted=false;return xrReleased.load();
}
constexpr int PANEL_W=1280,PANEL_H=720;
std::vector<uint8_t>& pixels=*new std::vector<uint8_t>(PANEL_W*PANEL_H*4,0);bool dirty=true;
std::vector<uint8_t>& playerPixels=*new std::vector<uint8_t>;uint64_t playerVersion=0;bool playerSlim=false;
std::vector<spudzware::Rect>& buttons=*new std::vector<spudzware::Rect>; uint64_t layoutEpoch=1;float uiScale=1,uiDistance=2.4f;int pointerHand=0,graphics=1,worldDistance=1,characterSide=1,characterPose=0;bool haptics=true;
// Cosmetic home state; never read by the game or launch-panel lifecycle.
std::atomic<int> homeTimePreset{1};
std::atomic<bool> controllerCheck{false};
struct Layout {std::vector<spudzware::Rect> buttons;uint64_t epoch;float scale,distance;int hand,graphics,worldDistance;bool haptics;int characterSide,characterPose;};
Layout layout(){std::lock_guard<std::mutex> guard(pixelsGate);return {buttons,layoutEpoch,uiScale,uiDistance,pointerHand,graphics,worldDistance,haptics,characterSide,characterPose};}
XrInstance instance=XR_NULL_HANDLE;std::atomic<XrSession> session{XR_NULL_HANDLE};std::atomic<bool> running{false};std::mutex& sessionMutex=*new std::mutex;
void checked(XrResult result,const char* operation,int line){if(XR_FAILED(result))throw std::runtime_error(std::string("OpenXR panel operation ")+operation+" failed result="+std::to_string(result)+" line="+std::to_string(line));}
#define check(value) checked(value,#value,__LINE__)
void java(const char* method,const char* text,int value=INT_MIN){JNIEnv* env=nullptr;if(vm->AttachCurrentThread(&env,nullptr)!=JNI_OK)return;jobject receiver=callbackActivity?callbackActivity:activity;jclass klass=env->GetObjectClass(receiver);jmethodID id=env->GetMethodID(klass,method,value==INT_MIN?"(Ljava/lang/String;)V":"(I)V");if(id){if(value==INT_MIN){jstring s=env->NewStringUTF(text);env->CallVoidMethod(receiver,id,s);env->DeleteLocalRef(s);}else env->CallVoidMethod(receiver,id,value);}if(env->ExceptionCheck()){env->ExceptionClear();}env->DeleteLocalRef(klass);}
void javaVoid(const char* method){JNIEnv* env=nullptr;if(vm->AttachCurrentThread(&env,nullptr)!=JNI_OK)return;jobject receiver=callbackActivity?callbackActivity:activity;jclass klass=env->GetObjectClass(receiver);jmethodID id=env->GetMethodID(klass,method,"()V");if(id)env->CallVoidMethod(receiver,id);if(env->ExceptionCheck())env->ExceptionClear();env->DeleteLocalRef(klass);}
XrPath path(const char* value){XrPath p;check(xrStringToPath(instance,value,&p));return p;}
XrVector3f rotate(XrQuaternionf q,XrVector3f v){XrVector3f t{2*(q.y*v.z-q.z*v.y),2*(q.z*v.x-q.x*v.z),2*(q.x*v.y-q.y*v.x)};return{v.x+q.w*t.x+q.y*t.z-q.z*t.y,v.y+q.w*t.y+q.z*t.x-q.x*t.z,v.z+q.w*t.z+q.x*t.y-q.y*t.x};}
struct Chain{XrSwapchain handle=XR_NULL_HANDLE;int width=0,height=0;GLuint depth=0;std::vector<XrSwapchainImageOpenGLESKHR> images;};
Chain chain(int w,int h){Chain c;c.width=w;c.height=h;XrSwapchainCreateInfo info{XR_TYPE_SWAPCHAIN_CREATE_INFO};info.usageFlags=XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT;info.format=GL_RGBA8;info.sampleCount=1;info.width=w;info.height=h;info.faceCount=1;info.arraySize=1;info.mipCount=1;check(xrCreateSwapchain(session,&info,&c.handle));uint32_t count=0;check(xrEnumerateSwapchainImages(c.handle,0,&count,nullptr));c.images.resize(count,{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR});check(xrEnumerateSwapchainImages(c.handle,count,&count,reinterpret_cast<XrSwapchainImageBaseHeader*>(c.images.data())));return c;}
uint32_t acquire(Chain& c){uint32_t index;XrSwapchainImageAcquireInfo a{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};check(xrAcquireSwapchainImage(c.handle,&a,&index));XrSwapchainImageWaitInfo w{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};w.timeout=2000000000LL;check(xrWaitSwapchainImage(c.handle,&w));return index;}
void release(Chain& c){glFlush();XrSwapchainImageReleaseInfo info{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};check(xrReleaseSwapchainImage(c.handle,&info));}
GLuint shader(GLenum type,const char* source){GLuint value=glCreateShader(type);glShaderSource(value,1,&source,nullptr);glCompileShader(value);GLint ok;glGetShaderiv(value,GL_COMPILE_STATUS,&ok);if(!ok)throw std::runtime_error("VR renderer shader failed.");return value;}
std::array<float,16> vp(const XrView& v,float farPlane){float left=std::tan(v.fov.angleLeft),right=std::tan(v.fov.angleRight),up=std::tan(v.fov.angleUp),down=std::tan(v.fov.angleDown);std::array<float,16> p{};p[0]=2/(right-left);p[5]=2/(up-down);p[8]=(right+left)/(right-left);p[9]=(up+down)/(up-down);const float nearPlane=.05f;p[10]=-(farPlane+nearPlane)/(farPlane-nearPlane);p[11]=-1;p[14]=-2*farPlane*nearPlane/(farPlane-nearPlane);
    XrQuaternionf inv{-v.pose.orientation.x,-v.pose.orientation.y,-v.pose.orientation.z,v.pose.orientation.w};XrVector3f x=rotate(inv,{1,0,0}),y=rotate(inv,{0,1,0}),z=rotate(inv,{0,0,1}),t=rotate(inv,{-v.pose.position.x,-v.pose.position.y,-v.pose.position.z});std::array<float,16> view{x.x,x.y,x.z,0,y.x,y.y,y.z,0,z.x,z.y,z.z,0,t.x,t.y,t.z,1},result{};for(int col=0;col<4;col++)for(int row=0;row<4;row++)for(int k=0;k<4;k++)result[col*4+row]+=p[k*4+row]*view[col*4+k];return result;}
void run(){JNIEnv* env=nullptr;if(vm->AttachCurrentThread(&env,nullptr)!=JNI_OK){__android_log_write(ANDROID_LOG_ERROR,"SPUDZWARE-OPENXR","Launch-panel ART attach failed");return;}EGLDisplay display=EGL_NO_DISPLAY;EGLContext context=EGL_NO_CONTEXT;EGLSurface surface=EGL_NO_SURFACE;XrSpace local=XR_NULL_HANDLE;XrActionSet actions=XR_NULL_HANDLE;XrAction aim=XR_NULL_HANDLE,select=XR_NULL_HANDLE,stick=XR_NULL_HANDLE,menu=XR_NULL_HANDLE,confirm=XR_NULL_HANDLE,vibrate=XR_NULL_HANDLE;std::array<XrSpace,2> handSpaces{};std::array<XrPath,2> hands{};Chain panel;std::array<Chain,2> eyes;GLuint fbo=0,readFbo=0,upload=0,program=0,fadeProgram=0,vao=0,vbo=0,environmentVao=0,environmentVbo=0;spudzware::PlayerRenderer player;spudzware::LivingPanorama panorama;
    try{
        xrLog("OPENXR_LOADER_INIT_BEGIN",XR_SUCCESS);PFN_xrInitializeLoaderKHR init=nullptr;check(xrGetInstanceProcAddr(XR_NULL_HANDLE,"xrInitializeLoaderKHR",reinterpret_cast<PFN_xrVoidFunction*>(&init)));XrLoaderInitInfoAndroidKHR loader{XR_TYPE_LOADER_INIT_INFO_ANDROID_KHR};loader.applicationVM=vm;loader.applicationContext=activity;check(init(reinterpret_cast<XrLoaderInitInfoBaseHeaderKHR*>(&loader)));xrLog("OPENXR_LOADER_INIT_END",XR_SUCCESS);
        const char* extensions[]={XR_KHR_ANDROID_CREATE_INSTANCE_EXTENSION_NAME,XR_KHR_OPENGL_ES_ENABLE_EXTENSION_NAME};XrInstanceCreateInfoAndroidKHR android{XR_TYPE_INSTANCE_CREATE_INFO_ANDROID_KHR};android.applicationVM=vm;android.applicationActivity=activity;XrInstanceCreateInfo create{XR_TYPE_INSTANCE_CREATE_INFO};create.next=&android;std::strcpy(create.applicationInfo.applicationName,"SPUDZWARE VR Home");create.applicationInfo.applicationVersion=4006;create.applicationInfo.apiVersion=XR_API_VERSION_1_0;create.enabledExtensionCount=2;create.enabledExtensionNames=extensions;xrLog("XR_INSTANCE_CREATE_BEGIN",XR_SUCCESS);check(xrCreateInstance(&create,&instance));xrReleased=false;xrLog("XR_INSTANCE_CREATED",XR_SUCCESS);
        XrSystemGetInfo systemInfo{XR_TYPE_SYSTEM_GET_INFO};systemInfo.formFactor=XR_FORM_FACTOR_HEAD_MOUNTED_DISPLAY;XrSystemId system;check(xrGetSystem(instance,&systemInfo,&system));PFN_xrGetOpenGLESGraphicsRequirementsKHR requirements=nullptr;check(xrGetInstanceProcAddr(instance,"xrGetOpenGLESGraphicsRequirementsKHR",reinterpret_cast<PFN_xrVoidFunction*>(&requirements)));XrGraphicsRequirementsOpenGLESKHR req{XR_TYPE_GRAPHICS_REQUIREMENTS_OPENGL_ES_KHR};check(requirements(instance,system,&req));
        display=eglGetDisplay(EGL_DEFAULT_DISPLAY);if(!eglInitialize(display,nullptr,nullptr))throw std::runtime_error("VR EGL unavailable.");EGLint attr[]={EGL_SURFACE_TYPE,EGL_PBUFFER_BIT,EGL_RENDERABLE_TYPE,EGL_OPENGL_ES3_BIT,EGL_RED_SIZE,8,EGL_GREEN_SIZE,8,EGL_BLUE_SIZE,8,EGL_NONE};EGLConfig config;EGLint count;eglChooseConfig(display,attr,&config,1,&count);if(!count)throw std::runtime_error("VR graphics context unavailable.");EGLint ca[]={EGL_CONTEXT_CLIENT_VERSION,3,EGL_NONE};context=eglCreateContext(display,config,EGL_NO_CONTEXT,ca);EGLint pa[]={EGL_WIDTH,16,EGL_HEIGHT,16,EGL_NONE};surface=eglCreatePbufferSurface(display,config,pa);if(!eglMakeCurrent(display,surface,surface,context))throw std::runtime_error("VR graphics context unavailable.");
        XrGraphicsBindingOpenGLESAndroidKHR binding{XR_TYPE_GRAPHICS_BINDING_OPENGL_ES_ANDROID_KHR};binding.display=display;binding.config=config;binding.context=context;XrSessionCreateInfo si{XR_TYPE_SESSION_CREATE_INFO};si.next=&binding;si.systemId=system;XrSession created=XR_NULL_HANDLE;check(xrCreateSession(instance,&si,&created));{std::lock_guard<std::mutex> lock(sessionMutex);session=created;}xrLog("XR_SESSION_CREATED",XR_SUCCESS);XrReferenceSpaceCreateInfo space{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};space.referenceSpaceType=XR_REFERENCE_SPACE_TYPE_LOCAL;space.poseInReferenceSpace.orientation.w=1;check(xrCreateReferenceSpace(session,&space,&local));
        XrActionSetCreateInfo ai{XR_TYPE_ACTION_SET_CREATE_INFO};std::strcpy(ai.actionSetName,"spudzware_home");std::strcpy(ai.localizedActionSetName,"SPUDZWARE Home");check(xrCreateActionSet(instance,&ai,&actions));hands={path("/user/hand/left"),path("/user/hand/right")};
        auto action=[&](const char* name,XrActionType type){XrActionCreateInfo a{XR_TYPE_ACTION_CREATE_INFO};std::strcpy(a.actionName,name);std::strcpy(a.localizedActionName,name);a.actionType=type;a.countSubactionPaths=2;a.subactionPaths=hands.data();XrAction value;check(xrCreateAction(actions,&a,&value));return value;};aim=action("aim",XR_ACTION_TYPE_POSE_INPUT);select=action("select",XR_ACTION_TYPE_FLOAT_INPUT);stick=action("navigation",XR_ACTION_TYPE_VECTOR2F_INPUT);menu=action("back",XR_ACTION_TYPE_BOOLEAN_INPUT);confirm=action("confirm",XR_ACTION_TYPE_BOOLEAN_INPUT);vibrate=action("feedback",XR_ACTION_TYPE_VIBRATION_OUTPUT);
        XrActionSuggestedBinding bindings[]={{aim,path("/user/hand/left/input/aim/pose")},{aim,path("/user/hand/right/input/aim/pose")},{select,path("/user/hand/left/input/trigger/value")},{select,path("/user/hand/right/input/trigger/value")},{stick,path("/user/hand/left/input/thumbstick")},{stick,path("/user/hand/right/input/thumbstick")},{menu,path("/user/hand/left/input/menu/click")},{menu,path("/user/hand/left/input/y/click")},{menu,path("/user/hand/right/input/b/click")},{confirm,path("/user/hand/left/input/x/click")},{confirm,path("/user/hand/right/input/a/click")},{vibrate,path("/user/hand/left/output/haptic")},{vibrate,path("/user/hand/right/output/haptic")}};
        XrInteractionProfileSuggestedBinding suggested{XR_TYPE_INTERACTION_PROFILE_SUGGESTED_BINDING};suggested.interactionProfile=path("/interaction_profiles/oculus/touch_controller");suggested.countSuggestedBindings=sizeof(bindings)/sizeof(bindings[0]);suggested.suggestedBindings=bindings;check(xrSuggestInteractionProfileBindings(instance,&suggested));XrSessionActionSetsAttachInfo attach{XR_TYPE_SESSION_ACTION_SETS_ATTACH_INFO};attach.countActionSets=1;attach.actionSets=&actions;check(xrAttachSessionActionSets(session,&attach));for(int i=0;i<2;i++){XrActionSpaceCreateInfo a{XR_TYPE_ACTION_SPACE_CREATE_INFO};a.action=aim;a.subactionPath=hands[i];a.poseInActionSpace.orientation.w=1;check(xrCreateActionSpace(session,&a,&handSpaces[i]));}
        uint32_t countViews=0;check(xrEnumerateViewConfigurationViews(instance,system,XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO,0,&countViews,nullptr));if(countViews!=2)throw std::runtime_error("A stereo VR runtime is required.");std::array<XrViewConfigurationView,2> viewsConfig{{{XR_TYPE_VIEW_CONFIGURATION_VIEW},{XR_TYPE_VIEW_CONFIGURATION_VIEW}}};check(xrEnumerateViewConfigurationViews(instance,system,XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO,2,&countViews,viewsConfig.data()));for(int i=0;i<2;i++){eyes[i]=chain(viewsConfig[i].recommendedImageRectWidth,viewsConfig[i].recommendedImageRectHeight);glGenRenderbuffers(1,&eyes[i].depth);glBindRenderbuffer(GL_RENDERBUFFER,eyes[i].depth);glRenderbufferStorage(GL_RENDERBUFFER,GL_DEPTH_COMPONENT24,eyes[i].width,eyes[i].height);}panel=chain(PANEL_W,PANEL_H);glGenFramebuffers(1,&fbo);glGenFramebuffers(1,&readFbo);glGenTextures(1,&upload);glBindTexture(GL_TEXTURE_2D,upload);glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,PANEL_W,PANEL_H);
        GLuint vs=shader(GL_VERTEX_SHADER,spudzware::environmentVertex(!launchPanel.load()));
        GLuint fs=shader(GL_FRAGMENT_SHADER,spudzware::environmentFragment(!launchPanel.load()));
        program=glCreateProgram();glAttachShader(program,vs);glAttachShader(program,fs);glLinkProgram(program);glDeleteShader(vs);glDeleteShader(fs);GLint linked;glGetProgramiv(program,GL_LINK_STATUS,&linked);if(!linked)throw std::runtime_error("VR renderer program failed.");
        GLuint fadeVs=shader(GL_VERTEX_SHADER,"#version 300 es\nvoid main(){vec2 p=vec2(float((gl_VertexID<<1)&2),float(gl_VertexID&2));gl_Position=vec4(p*2.-1.,0.,1.);}");
        GLuint fadeFs=shader(GL_FRAGMENT_SHADER,"#version 300 es\nprecision mediump float;uniform float amount;out vec4 color;void main(){color=vec4(0.,0.,0.,amount);}");
        fadeProgram=glCreateProgram();glAttachShader(fadeProgram,fadeVs);glAttachShader(fadeProgram,fadeFs);glLinkProgram(fadeProgram);glDeleteShader(fadeVs);glDeleteShader(fadeFs);glGetProgramiv(fadeProgram,GL_LINK_STATUS,&linked);if(!linked)throw std::runtime_error("VR transition shader failed");
        auto fadeTarget=[&](float opacity,int w,int h){if(opacity>=1.f)return;glViewport(0,0,w,h);glDisable(GL_DEPTH_TEST);glDisable(GL_SCISSOR_TEST);glEnable(GL_BLEND);glBlendFunc(GL_SRC_ALPHA,GL_ONE_MINUS_SRC_ALPHA);glUseProgram(fadeProgram);glUniform1f(glGetUniformLocation(fadeProgram,"amount"),1.f-opacity);glBindVertexArray(vao);glDrawArrays(GL_TRIANGLES,0,3);glDisable(GL_BLEND);};
        glGenVertexArrays(1,&vao);glGenBuffers(1,&vbo);glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,vbo);glEnableVertexAttribArray(0);glVertexAttribPointer(0,3,GL_FLOAT,GL_FALSE,6*sizeof(float),nullptr);glEnableVertexAttribArray(1);glVertexAttribPointer(1,3,GL_FLOAT,GL_FALSE,6*sizeof(float),reinterpret_cast<void*>(3*sizeof(float)));
        if(!panorama.init(env,activity))__android_log_write(ANDROID_LOG_WARN,"SPUDZWARE-SCENE","Panorama unavailable; retaining original procedural sky");
        auto initialLayout=layout();auto environment=spudzware::buildEnvironment(initialLayout.graphics,initialLayout.worldDistance,!launchPanel.load());std::future<spudzware::Environment> nextEnvironment;int pendingQuality=initialLayout.graphics,pendingDistance=initialLayout.worldDistance;
        glGenVertexArrays(1,&environmentVao);glGenBuffers(1,&environmentVbo);glBindVertexArray(environmentVao);glBindBuffer(GL_ARRAY_BUFFER,environmentVbo);
        glBufferData(GL_ARRAY_BUFFER,environment.vertices.size()*sizeof(float),environment.vertices.data(),GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);glVertexAttribPointer(0,3,GL_FLOAT,GL_FALSE,6*sizeof(float),nullptr);glEnableVertexAttribArray(1);glVertexAttribPointer(1,3,GL_FLOAT,GL_FALSE,6*sizeof(float),reinterpret_cast<void*>(3*sizeof(float)));
        auto point=[](std::vector<float>& mesh,float x,float y,float z,float r,float g,float b){float v[]={x,y,z,r,g,b};mesh.insert(mesh.end(),v,v+6);};
        std::array<spudzware::Press,2> triggers,confirms;std::array<int,2> hover{{-1,-1}};std::array<bool,2> triggerDown{{false,false}};
        int focused=-1;bool keyboardFocus=false,sessionFocused=false;XrTime lastNav=0;spudzware::Dispatch dispatch;
        auto pulse=[&](int hand,float amplitude){XrHapticActionInfo info{XR_TYPE_HAPTIC_ACTION_INFO};info.action=vibrate;info.subactionPath=hands[hand];XrHapticVibration effect{XR_TYPE_HAPTIC_VIBRATION};effect.amplitude=amplitude;effect.duration=12000000;effect.frequency=XR_FREQUENCY_UNSPECIFIED;xrApplyHapticFeedback(session,&info,reinterpret_cast<const XrHapticBaseHeader*>(&effect));};
        java("onVrStatus",launchPanel?"SPUDZWARE runtime-owned launch panel ready":"OpenXR stereo launcher initialized; headset acceptance pending");
        if(!launchPanel&&!player.init())__android_log_write(ANDROID_LOG_WARN,"SPUDZWARE-CHARACTER","Optional launcher character shader unavailable");
        bool takeoverNotified=false,exitRequested=false;int64_t exitDeadline=0;
        int lastControllerState=-1;
        int64_t lastControllerReport=0;
        while(!stop){
            if(adoption.apply([&](jobject next){
                if(stop.load()||launchPanel.load()||fade.pending()||xrReleased.load()||instance==XR_NULL_HANDLE||session==XR_NULL_HANDLE)return false;
                callbackActivity=next;launchPanel=true;
                // No xrCreate*, xrDestroy*, EGL operation or surface lifecycle change here.
                return true;
            })){
                xrLog("XR_LOADING_PANEL_ADOPTED_KEEP_SESSION",XR_SUCCESS);
                __android_log_print(ANDROID_LOG_INFO,"SPUDZWARE-OPENXR","Retained loading panel instance=%p session=%p pid=%d",reinterpret_cast<void*>(instance),reinterpret_cast<void*>(session.load()),getpid());
            }
            if(launchPanel&&fade.pending()&&!takeoverNotified){takeoverNotified=true;xrLog("XR_TAKEOVER_REQUEST",XR_SUCCESS);javaVoid("onVrTakeoverRequested");}
            if(exitRequested&&monotonicMs()>exitDeadline){xrLog("XR_BOOTSTRAP_STOPPING_DEADLINE",XR_TIMEOUT_EXPIRED);break;}
            XrEventDataBuffer event{XR_TYPE_EVENT_DATA_BUFFER};
            while(xrPollEvent(instance,&event)==XR_SUCCESS){
                if(event.type==XR_TYPE_EVENT_DATA_SESSION_STATE_CHANGED){auto changed=reinterpret_cast<XrEventDataSessionStateChanged*>(&event);sessionFocused=changed->state==XR_SESSION_STATE_FOCUSED;java("onVrFocusChanged",nullptr,sessionFocused?1:0);
                    if(!sessionFocused)for(int i=0;i<2;i++){triggers[i].cancel();confirms[i].cancel();hover[i]=-1;}
                    if(changed->state==XR_SESSION_STATE_READY){XrSessionBeginInfo start{XR_TYPE_SESSION_BEGIN_INFO};start.primaryViewConfigurationType=XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;check(xrBeginSession(session,&start));running=true;}
                    if(changed->state==XR_SESSION_STATE_STOPPING){xrLog("XR_BOOTSTRAP_END_SESSION_BEGIN",XR_SUCCESS);check(xrEndSession(session));running=false;xrLog("XR_BOOTSTRAP_END_SESSION_SUCCESS",XR_SUCCESS);if(exitRequested)stop=true;}
                    if(changed->state==XR_SESSION_STATE_EXITING||changed->state==XR_SESSION_STATE_LOSS_PENDING)stop=true;
                }event={XR_TYPE_EVENT_DATA_BUFFER};
            }
            if(stop)break;
            if(launchPanel&&fade.ready()&&!running){xrLog("XR_FADE_NO_RUNNING_PANEL",XR_SUCCESS);break;}
            if(!running){std::this_thread::sleep_for(std::chrono::milliseconds(10));continue;}
            XrFrameWaitInfo wait{XR_TYPE_FRAME_WAIT_INFO};XrFrameState frame{XR_TYPE_FRAME_STATE};check(xrWaitFrame(session,&wait,&frame));XrFrameBeginInfo begin{XR_TYPE_FRAME_BEGIN_INFO};check(xrBeginFrame(session,&begin));
            std::array<XrView,2> views{{{XR_TYPE_VIEW},{XR_TYPE_VIEW}}};XrViewLocateInfo locate{XR_TYPE_VIEW_LOCATE_INFO};locate.viewConfigurationType=XR_VIEW_CONFIGURATION_TYPE_PRIMARY_STEREO;locate.displayTime=frame.predictedDisplayTime;locate.space=local;XrViewState viewState{XR_TYPE_VIEW_STATE};check(xrLocateViews(session,&locate,&viewState,2,&countViews,views.data()));
            Layout current=layout();float panelWidth=2.8f*current.scale,panelHeight=panelWidth*PANEL_H/PANEL_W;
            bool hasFocus=std::any_of(current.buttons.begin(),current.buttons.end(),[&](const spudzware::Rect& r){return r.action==focused;});if(!hasFocus){focused=current.buttons.empty()?-1:current.buttons.front().action;keyboardFocus=false;}
            XrActiveActionSet active{actions,XR_NULL_PATH};XrActionsSyncInfo sync{XR_TYPE_ACTIONS_SYNC_INFO};sync.countActiveActionSets=1;sync.activeActionSets=&active;XrResult synced=xrSyncActions(session,&sync);
            bool checking=controllerCheck.load()&&!launchPanel.load();
            int64_t now=monotonicMs();
            if(checking && now-lastControllerReport>=100){
                lastControllerReport=now;
                int state=0;
                if(synced==XR_SUCCESS&&sessionFocused)for(int i=0;i<2;i++){
                    XrActionStateGetInfo get{XR_TYPE_ACTION_STATE_GET_INFO};
                    get.subactionPath=hands[i];
                    int bits=0;
                    get.action=aim;
                    XrActionStatePose pose{XR_TYPE_ACTION_STATE_POSE};
                    if(XR_SUCCEEDED(xrGetActionStatePose(session,&get,&pose))&&pose.isActive){
                        XrSpaceLocation tracking{XR_TYPE_SPACE_LOCATION};
                        auto tracked=XR_SPACE_LOCATION_ORIENTATION_TRACKED_BIT|XR_SPACE_LOCATION_POSITION_TRACKED_BIT;
                        if(XR_SUCCEEDED(xrLocateSpace(handSpaces[i],local,frame.predictedDisplayTime,&tracking))
                           &&(tracking.locationFlags&tracked)==tracked)bits|=1;
                    }
                    get.action=select;
                    XrActionStateFloat trigger{XR_TYPE_ACTION_STATE_FLOAT};
                    if(XR_SUCCEEDED(xrGetActionStateFloat(session,&get,&trigger))&&trigger.isActive)
                        bits|=2|(trigger.currentState>.2f?4:0);
                    get.action=stick;
                    XrActionStateVector2f nav{XR_TYPE_ACTION_STATE_VECTOR2F};
                    if(XR_SUCCEEDED(xrGetActionStateVector2f(session,&get,&nav))&&nav.isActive)
                        bits|=8|(std::hypot(nav.currentState.x,nav.currentState.y)>.2f?16:0);
                    get.action=confirm;
                    XrActionStateBoolean accept{XR_TYPE_ACTION_STATE_BOOLEAN};
                    if(XR_SUCCEEDED(xrGetActionStateBoolean(session,&get,&accept))&&accept.isActive)
                        bits|=32|(accept.currentState?64:0);
                    get.action=menu;
                    XrActionStateBoolean back{XR_TYPE_ACTION_STATE_BOOLEAN};
                    if(XR_SUCCEEDED(xrGetActionStateBoolean(session,&get,&back))&&back.isActive)
                        bits|=128|(back.currentState?256:0);
                    state|=bits<<(i*9);
                }
                if(sessionFocused)state|=1<<18;
                if(state!=lastControllerState){
                    lastControllerState=state;
                    java("onControllerCheck",nullptr,state);
                }
            }else if(!checking)lastControllerState=-1;
            std::vector<float> rays,particles;std::array<spudzware::Hit,2> hits;std::set<int> activate;bool backThisFrame=false;
            for(int i=0;i<2;i++){
                bool enabled=current.hand==0||current.hand==i+1,valid=false;int hit=-1;XrActionStateGetInfo get{XR_TYPE_ACTION_STATE_GET_INFO};get.subactionPath=hands[i];
                if(synced==XR_SUCCESS&&sessionFocused&&enabled){
                    get.action=aim;XrActionStatePose pose{XR_TYPE_ACTION_STATE_POSE};check(xrGetActionStatePose(session,&get,&pose));
                    if(pose.isActive){XrSpaceLocation location{XR_TYPE_SPACE_LOCATION};check(xrLocateSpace(handSpaces[i],local,frame.predictedDisplayTime,&location));valid=(location.locationFlags&(XR_SPACE_LOCATION_POSITION_VALID_BIT|XR_SPACE_LOCATION_ORIENTATION_VALID_BIT))==(XR_SPACE_LOCATION_POSITION_VALID_BIT|XR_SPACE_LOCATION_ORIENTATION_VALID_BIT);
                        if(valid){auto o=location.pose.position,d=rotate(location.pose.orientation,{0,0,-1});hits[i]=spudzware::intersect({o.x,o.y,o.z},{d.x,d.y,d.z},current.distance,panelWidth,panelHeight,current.buttons);hit=hits[i].action;float length=hits[i].panel?hits[i].distance:2.8f;float r=i==0?.58f:.80f,b=.96f;
                            point(rays,o.x,o.y,o.z,r,.38f,b);point(rays,o.x+d.x*length,o.y+d.y*length,o.z+d.z*length,r,.38f,b);
                        }
                    }
                    if(hit>=0&&hit!=hover[i]){java("onVrFeedback",nullptr,0);if(current.haptics)pulse(i,.12f);}hover[i]=hit;
                    get.action=stick;XrActionStateVector2f nav{XR_TYPE_ACTION_STATE_VECTOR2F};check(xrGetActionStateVector2f(session,&get,&nav));
                    if(!checking&&nav.isActive&&frame.predictedDisplayTime-lastNav>250000000LL){if(std::abs(nav.currentState.y)>.65f){java("onVrScroll",nullptr,nav.currentState.y<0?1:-1);lastNav=frame.predictedDisplayTime;}else if(std::abs(nav.currentState.x)>.65f){focused=spudzware::nextFocus(current.buttons,focused,nav.currentState.x<0?-1:1);keyboardFocus=true;lastNav=frame.predictedDisplayTime;if(current.haptics)pulse(i,.10f);}}
                    get.action=select;XrActionStateFloat trigger{XR_TYPE_ACTION_STATE_FLOAT};check(xrGetActionStateFloat(session,&get,&trigger));bool down=trigger.isActive&&trigger.currentState>(triggerDown[i]?.45f:.65f);triggerDown[i]=down;int action=triggers[i].update(down,valid&&trigger.isActive,hit,current.epoch);if(action>=0)activate.insert(action);
                    get.action=confirm;XrActionStateBoolean confirmState{XR_TYPE_ACTION_STATE_BOOLEAN};check(xrGetActionStateBoolean(session,&get,&confirmState));int confirmed=confirms[i].update(confirmState.isActive&&confirmState.currentState,valid&&confirmState.isActive,keyboardFocus?focused:hit,current.epoch);if(confirmed>=0)activate.insert(confirmed);
                    get.action=menu;XrActionStateBoolean back{XR_TYPE_ACTION_STATE_BOOLEAN};check(xrGetActionStateBoolean(session,&get,&back));if(back.isActive&&back.changedSinceLastSync&&back.currentState)backThisFrame=true;
                }else{triggers[i].cancel();confirms[i].cancel();hover[i]=-1;triggerDown[i]=false;}
            }
            if(!checking&&backThisFrame){activate.clear();for(int i=0;i<2;i++){triggers[i].cancel();confirms[i].cancel();}javaVoid("onVrBack");}
            int action=dispatch.accept(std::vector<int>(activate.begin(),activate.end()),frame.predictedDisplayTime);
            if(action>=0){for(int i=0;i<2;i++){triggers[i].cancel();confirms[i].cancel();}java("onVrAction",nullptr,action);if(current.haptics)for(int i=0;i<2;i++)if(hits[i].action==action)pulse(i,.30f);}
            if(!launchPanel){spudzware::enchantedValleyParticles(particles,current.graphics,float(frame.predictedDisplayTime%1000000000000LL)/1000000000.f,sessionFocused&&frame.shouldRender);}else if(current.graphics>0){float time=float(frame.predictedDisplayTime%100000000000LL)/1000000000.f;for(int i=0;i<(current.graphics==2?32:16);i++){float phase=i*2.399f;point(particles,4*std::sin(phase),-1.2f+1.4f*std::sin(time*.18f+phase),-4-((i*7)%15),.88f,.64f,.24f);}}
            if(nextEnvironment.valid()&&nextEnvironment.wait_for(std::chrono::seconds(0))==std::future_status::ready){environment=nextEnvironment.get();glBindBuffer(GL_ARRAY_BUFFER,environmentVbo);glBufferData(GL_ARRAY_BUFFER,environment.vertices.size()*sizeof(float),environment.vertices.data(),GL_STATIC_DRAW);}
            if(!nextEnvironment.valid()&&(current.graphics!=environment.quality||current.worldDistance!=environment.distance)){pendingQuality=current.graphics;pendingDistance=current.worldDistance;nextEnvironment=std::async(std::launch::async,[pendingQuality,pendingDistance,cherryDeck=!launchPanel.load()]{return spudzware::buildEnvironment(pendingQuality,pendingDistance,cherryDeck);});}
            if(launchPanel&&current.graphics>0){float time=float(frame.predictedDisplayTime%1000000000000LL)/1000000000.f;for(int i=0;i<10;i++)point(particles,-26.5f+.35f*std::sin(time*.1f+i),2.f+float(i)*.35f+std::fmod(time*.08f,2.f),-36.f+.2f*std::cos(time*.12f+i),.53f,.51f,.48f);}
            std::array<XrCompositionLayerProjectionView,2> projected{{{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}}};XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=local;projection.viewCount=2;projection.views=projected.data();
            XrCompositionLayerQuad quad{XR_TYPE_COMPOSITION_LAYER_QUAD};quad.layerFlags=XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT|XR_COMPOSITION_LAYER_UNPREMULTIPLIED_ALPHA_BIT;quad.space=local;quad.eyeVisibility=XR_EYE_VISIBILITY_BOTH;quad.pose.orientation.w=1;quad.pose.position.z=-current.distance;quad.size={panelWidth,panelHeight};quad.subImage.swapchain=panel.handle;quad.subImage.imageRect={{0,0},{PANEL_W,PANEL_H}};
            float opacity=launchPanel?fade.opacity(monotonicMs()):1.f;
            if(!launchPanel){std::lock_guard<std::mutex> lock(pixelsGate);player.upload(playerPixels,playerSlim,playerVersion,current.characterPose);}
            bool render=frame.shouldRender&&(viewState.viewStateFlags&XR_VIEW_STATE_ORIENTATION_VALID_BIT);
            if(render){
                for(int eye=0;eye<2;eye++){auto& c=eyes[eye];auto index=acquire(c);glBindFramebuffer(GL_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,c.images[index].image,0);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,c.depth);glViewport(0,0,c.width,c.height);glClearColor(.42f,.62f,.78f,1);glClear(GL_COLOR_BUFFER_BIT|GL_DEPTH_BUFFER_BIT);glEnable(GL_DEPTH_TEST);glUseProgram(program);auto matrix=vp(views[eye],environment.farPlane);glUniformMatrix4fv(glGetUniformLocation(program,"vp"),1,GL_FALSE,matrix.data());glUniform3f(glGetUniformLocation(program,"eye"),views[eye].pose.position.x,views[eye].pose.position.y,views[eye].pose.position.z);glUniform1f(glGetUniformLocation(program,"clock"),float(frame.predictedDisplayTime%1000000000000LL)/1000000000.f);glUniform1f(glGetUniformLocation(program,"homeScene"),launchPanel?0.f:1.f);glUniform1f(glGetUniformLocation(program,"timePreset"),launchPanel?1.f:float(homeTimePreset.load(std::memory_order_relaxed)));glUniform1f(glGetUniformLocation(program,"effectQuality"),float(current.graphics));glUniform1f(glGetUniformLocation(program,"fogStart"),environment.fogStart);glUniform1f(glGetUniformLocation(program,"fogEnd"),environment.fogEnd);
                    glBindVertexArray(environmentVao);glDisable(GL_DEPTH_TEST);glUniform1f(glGetUniformLocation(program,"fogAmount"),0);glUniform1f(glGetUniformLocation(program,"water"),0);glUniform1f(glGetUniformLocation(program,"motion"),0);glUniform1f(glGetUniformLocation(program,"blockDetail"),0);if(!panorama.draw(matrix,views[eye].pose.position.x,views[eye].pose.position.y,views[eye].pose.position.z,environment.skyCount,float(frame.predictedDisplayTime%1000000000000LL)/1000000000.f,launchPanel?1.f:float(homeTimePreset.load(std::memory_order_relaxed))))glDrawArrays(GL_TRIANGLES,0,environment.skyCount);
                    glEnable(GL_DEPTH_TEST);glUniform1f(glGetUniformLocation(program,"fogAmount"),1);glUniform1f(glGetUniformLocation(program,"blockDetail"),1);for(const auto& batch:environment.batches)if(spudzware::environmentVisible(batch,matrix)){glUniform1f(glGetUniformLocation(program,"motion"),float(batch.motion));glDrawArrays(GL_TRIANGLES,batch.first,batch.count);}glUniform1f(glGetUniformLocation(program,"motion"),0);glUniform1f(glGetUniformLocation(program,"blockDetail"),0);
                    glUniform1f(glGetUniformLocation(program,"water"),1);glDrawArrays(GL_TRIANGLES,environment.skyCount+environment.landCount,environment.waterCount);glUniform1f(glGetUniformLocation(program,"water"),0);glUniform1f(glGetUniformLocation(program,"motion"),1);glDrawArrays(GL_TRIANGLES,environment.cloudFirst,environment.cloudCount);glUniform1f(glGetUniformLocation(program,"motion"),0);
                    glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,vbo);
                    auto drawMesh=[&](const std::vector<float>& mesh,GLenum mode){if(mesh.empty())return;glBufferData(GL_ARRAY_BUFFER,mesh.size()*sizeof(float),mesh.data(),GL_STREAM_DRAW);glDrawArrays(mode,0,mesh.size()/6);};drawMesh(particles,GL_POINTS);glUniform1f(glGetUniformLocation(program,"fogAmount"),0);drawMesh(rays,GL_LINES);if(!launchPanel)player.draw(matrix,spudzware::homePlayerPlacement(current.characterSide,current.characterPose,panelWidth,current.distance),float(frame.predictedDisplayTime%1000000000000LL)/1000000000.f);glDisable(GL_DEPTH_TEST);glFramebufferRenderbuffer(GL_FRAMEBUFFER,GL_DEPTH_ATTACHMENT,GL_RENDERBUFFER,0);fadeTarget(opacity,c.width,c.height);release(c);projected[eye].pose=views[eye].pose;projected[eye].fov=views[eye].fov;projected[eye].subImage.swapchain=c.handle;projected[eye].subImage.imageRect={{0,0},{c.width,c.height}};
                }
                {std::lock_guard<std::mutex> lock(pixelsGate);if(dirty){glBindTexture(GL_TEXTURE_2D,upload);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,PANEL_W,PANEL_H,GL_RGBA,GL_UNSIGNED_BYTE,pixels.data());dirty=false;}}
                auto index=acquire(panel);glBindFramebuffer(GL_READ_FRAMEBUFFER,readFbo);glFramebufferTexture2D(GL_READ_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,upload,0);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,panel.images[index].image,0);glBlitFramebuffer(0,0,PANEL_W,PANEL_H,0,0,PANEL_W,PANEL_H,GL_COLOR_BUFFER_BIT,GL_NEAREST);glBindFramebuffer(GL_FRAMEBUFFER,fbo);glEnable(GL_SCISSOR_TEST);
                auto mark=[&](const spudzware::Rect& r,bool held){auto stripe=[&](int x,int y,int w,int h){glScissor(x,PANEL_H-y-h,w,h);glClearColor(held?.50f:.78f,held?.25f:.56f,1,1);glClear(GL_COLOR_BUFFER_BIT);};int x=int(r.x),y=int(r.y),w=int(r.w),h=int(r.h);if(held){glBindFramebuffer(GL_READ_FRAMEBUFFER,readFbo);glBindFramebuffer(GL_DRAW_FRAMEBUFFER,fbo);glScissor(x,PANEL_H-y-h,w,h);glBlitFramebuffer(x,PANEL_H-y-h,x+w,PANEL_H-y,x+2,PANEL_H-y-h-2,x+w+2,PANEL_H-y-2,GL_COLOR_BUFFER_BIT,GL_NEAREST);glBindFramebuffer(GL_FRAMEBUFFER,fbo);}stripe(x+12,y+3,w-24,held?5:3);stripe(x+12,y+h-5,w-24,3);stripe(x+3,y+12,3,h-24);stripe(x+w-6,y+12,3,h-24);};
                for(const auto& r:current.buttons){bool held=false,highlight=keyboardFocus&&r.action==focused;for(int i=0;i<2;i++){highlight=highlight||hover[i]==r.action;held=held||triggers[i].held()==r.action||confirms[i].held()==r.action;}if(highlight||held)mark(r,held);}
                for(int i=0;i<2;i++)if(hits[i].panel){int x=int(hits[i].x),y=int(hits[i].y);glClearColor(hits[i].action>=0?.72f:.86f,hits[i].action>=0?.94f:.72f,1,1);auto point=[&](int dx,int dy,int w,int h){glScissor(std::max(0,x+dx),std::max(0,PANEL_H-y+dy),w,h);glClear(GL_COLOR_BUFFER_BIT);};point(-9,-9,18,2);point(-9,7,18,2);point(-9,-7,2,14);point(7,-7,2,14);point(-1,-1,2,2);}glDisable(GL_SCISSOR_TEST);fadeTarget(opacity,PANEL_W,PANEL_H);release(panel);
            }
            const XrCompositionLayerBaseHeader* layers[]={reinterpret_cast<XrCompositionLayerBaseHeader*>(&projection),reinterpret_cast<XrCompositionLayerBaseHeader*>(&quad)};XrFrameEndInfo end{XR_TYPE_FRAME_END_INFO};end.displayTime=frame.predictedDisplayTime;end.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;end.layerCount=render?2:0;end.layers=render?layers:nullptr;check(xrEndFrame(session,&end));
            if(launchPanel&&fade.ready()&&(fade.blackSubmitted(opacity,render,true)||!frame.shouldRender)&&!exitRequested){
                xrLog(frame.shouldRender?"XR_FADE_BLACK_SUBMITTED":"XR_FADE_PANEL_NOT_VISIBLE",XR_SUCCESS);xrLog("LAUNCHER_RELEASING_XR",XR_SUCCESS);
                XrResult requested=xrRequestExitSession(session);xrLog("XR_BOOTSTRAP_REQUEST_EXIT",requested);check(requested);exitRequested=true;exitDeadline=monotonicMs()+1500;
            }
        }
    }catch(const std::exception& error){java("onVrStatus",error.what());}xrLog("XR_BOOTSTRAP_JNI_CALLBACK_BEGIN",XR_SUCCESS);java("onVrFocusChanged",nullptr,0);xrLog("XR_BOOTSTRAP_JNI_CALLBACK_END",XR_SUCCESS);
    std::lock_guard<std::mutex> cleanupLock(sessionMutex);if(session!=XR_NULL_HANDLE){if(running)xrRequestExitSession(session);for(auto& c:eyes){if(c.handle)xrDestroySwapchain(c.handle);if(c.depth)glDeleteRenderbuffers(1,&c.depth);}if(panel.handle)xrDestroySwapchain(panel.handle);for(auto s:handSpaces)if(s)xrDestroySpace(s);if(local)xrDestroySpace(local);xrLog("XR_SESSION_DESTROY_BEGIN",XR_SUCCESS);XrResult destroyedSession=xrDestroySession(session);xrLog("XR_SESSION_DESTROY_END",destroyedSession);if(XR_SUCCEEDED(destroyedSession)){session=XR_NULL_HANDLE;running=false;}}if(actions)xrDestroyActionSet(actions);if(instance){xrLog("XR_INSTANCE_DESTROY_BEGIN",XR_SUCCESS);XrResult destroyedInstance=xrDestroyInstance(instance);if(XR_SUCCEEDED(destroyedInstance)){instance=XR_NULL_HANDLE;session=XR_NULL_HANDLE;running=false;}xrReleased=instance==XR_NULL_HANDLE&&session==XR_NULL_HANDLE;xrLog("XR_INSTANCE_DESTROY_END",destroyedInstance);}if(context!=EGL_NO_CONTEXT){panorama.destroy();player.destroy();glDeleteBuffers(1,&vbo);glDeleteVertexArrays(1,&vao);glDeleteBuffers(1,&environmentVbo);glDeleteVertexArrays(1,&environmentVao);glDeleteProgram(program);glDeleteProgram(fadeProgram);glDeleteTextures(1,&upload);glDeleteFramebuffers(1,&fbo);glDeleteFramebuffers(1,&readFbo);eglMakeCurrent(display,EGL_NO_SURFACE,EGL_NO_SURFACE,EGL_NO_CONTEXT);eglDestroyContext(display,context);}if(surface!=EGL_NO_SURFACE)eglDestroySurface(display,surface);if(display!=EGL_NO_DISPLAY&&!transferred.load())eglTerminate(display);if(xrReleased.load()){xrLog("XR_BOOTSTRAP_OWNERSHIP_NONE_instance0_session0_swapchains0_layers0_loopStopped",XR_SUCCESS);fade.reset();}
    adoption.refuse();if(callbackActivity){env->DeleteGlobalRef(callbackActivity);callbackActivity=nullptr;}
    if(activity){env->DeleteGlobalRef(activity);activity=nullptr;}vm->DetachCurrentThread();
}
}
static void startPanel(JNIEnv* env,jobject self,bool progress){
    std::lock_guard<std::mutex> lock(threadGate);if(workerStarted)return;workerStarted=true;
    env->GetJavaVM(&vm);activity=env->NewGlobalRef(self);stop=false;fade.reset();launchPanel=progress;transferred=false;xrReleased=instance==XR_NULL_HANDLE&&session==XR_NULL_HANDLE;
    adoption.reset();completion.started();
    // No joinable global thread destructor may turn a normal JVM exit into std::terminate.
    std::thread([]{try{run();}catch(const std::exception& error){__android_log_write(ANDROID_LOG_ERROR,"SPUDZWARE-OPENXR",error.what());}completion.completed();}).detach();
}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeStart(JNIEnv* env,jobject self){startPanel(env,self,false);}
// Called on the serialized home lifecycle worker before dispatch, without stopping XR.
extern "C" JNIEXPORT jboolean JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeRetainLoading(JNIEnv* env,jobject owner){
    std::lock_guard<std::mutex> guard(threadGate);
    std::lock_guard<std::mutex> resources(sessionMutex);
    bool retained=workerStarted&&!stop.load()&&!launchPanel.load()&&!xrReleased.load()&&activity&&env->IsSameObject(activity,owner);
    if(retained)xrLog("XR_LOADING_PANEL_RETAINED_BEFORE_ACTIVITY",XR_SUCCESS);
    return retained?JNI_TRUE:JNI_FALSE;
}
// Bounded wait only on RuntimeGameActivity's worker. The existing XR thread consumes the request.
extern "C" JNIEXPORT jboolean JNICALL Java_net_spudzware_launcher_quest_QuestLaunchVr_adoptHome(JNIEnv* env,jclass,jobject owner){
    JavaVM* requestedVm=nullptr;if(!owner||env->GetJavaVM(&requestedVm)!=JNI_OK)return JNI_FALSE;
    {std::lock_guard<std::mutex> guard(threadGate);if(requestedVm!=vm||!workerStarted||stop.load()||launchPanel.load()||xrReleased.load())return JNI_FALSE;}
    jclass type=env->GetObjectClass(owner);jmethodID callback=env->GetMethodID(type,"onVrTakeoverRequested","()V");env->DeleteLocalRef(type);
    if(!callback||env->ExceptionCheck()){env->ExceptionClear();return JNI_FALSE;}
    jobject reference=env->NewGlobalRef(owner);if(!reference)return JNI_FALSE;
    bool accepted=adoption.request(reference,5000);if(!accepted){env->DeleteGlobalRef(reference);xrLog("XR_LOADING_PANEL_ADOPTION_REFUSED",XR_ERROR_INITIALIZATION_FAILED);}
    return accepted?JNI_TRUE:JNI_FALSE;
}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeStop(JNIEnv* env,jobject){
    if(!stopPanel(5000,false))env->ThrowNew(env->FindClass("java/io/IOException"),"SPUDZWARE OpenXR panel shutdown exceeded5 seconds; Minecraft handoff was not attempted.");
}
// Pure native handoff called before the game's xrCreateInstance, never via ART/JNI.
extern "C" __attribute__((visibility("default"))) int spudzware_quest_handoff_launch_panel(int timeoutMs){
    __android_log_print(ANDROID_LOG_INFO,"SPUDZWARE-OPENXR","Game requested launch-panel release pid=%d",getpid());
    bool ready=stopPanel(std::clamp(timeoutMs,1,5000),true);
    __android_log_print(ready?ANDROID_LOG_INFO:ANDROID_LOG_ERROR,"SPUDZWARE-OPENXR","Launch-panel release %s",ready?"COMPLETE":"TIMEOUT");return ready?1:0;
}
// A pre-XR Java failure can exit while this bootstrap is still rendering.
// Stop on its owning worker before libc runs the OpenXR loader's destructors.
// This is process-exit cleanup, so it never requests the presentation fade.
extern "C" __attribute__((visibility("default"))) int spudzware_quest_shutdown_launch_panel(int timeoutMs){
    return stopPanel(std::clamp(timeoutMs,1,5000),false)?1:0;
}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestLaunchVr_nativeStart(JNIEnv* env,jclass,jobject owner){startPanel(env,owner,true);}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestLaunchVr_stop(JNIEnv* env,jclass){if(!stopPanel(5000,false))env->ThrowNew(env->FindClass("java/io/IOException"),"Launch panel cleanup deadline exceeded");}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativePanel(JNIEnv* env,jobject,jintArray array){if(env->GetArrayLength(array)!=PANEL_W*PANEL_H)return;jint* values=env->GetIntArrayElements(array,nullptr);if(!values)return;{std::lock_guard<std::mutex> lock(pixelsGate);for(int y=0;y<PANEL_H;y++)for(int x=0;x<PANEL_W;x++){uint32_t argb=values[y*PANEL_W+x];int at=((PANEL_H-1-y)*PANEL_W+x)*4;pixels[at]=(argb>>16)&255;pixels[at+1]=(argb>>8)&255;pixels[at+2]=argb&255;pixels[at+3]=argb>>24;}dirty=true;}env->ReleaseIntArrayElements(array,values,JNI_ABORT);}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeLayout(JNIEnv* env,jobject,jintArray array,jint epoch,jfloat scale,jfloat distance,jint hand,jboolean feedback,jint quality,jint drawDistance){int size=env->GetArrayLength(array);if(size%5||size>320||!std::isfinite(scale)||!std::isfinite(distance))return;jint* data=env->GetIntArrayElements(array,nullptr);if(!data)return;std::vector<spudzware::Rect> next;for(int i=0;i<size;i+=5){if(data[i]<0||data[i+1]<0||data[i+2]<0||data[i+3]<24||data[i+4]<24||data[i+1]+data[i+3]>PANEL_W||data[i+2]+data[i+4]>PANEL_H)continue;next.push_back({data[i],float(data[i+1]),float(data[i+2]),float(data[i+3]),float(data[i+4])});}env->ReleaseIntArrayElements(array,data,JNI_ABORT);std::lock_guard<std::mutex> lock(pixelsGate);buttons=std::move(next);layoutEpoch=uint32_t(epoch);uiScale=std::clamp(float(scale),.75f,1.25f);uiDistance=std::clamp(float(distance),1.8f,3.2f);pointerHand=std::clamp(int(hand),0,2);haptics=feedback;graphics=std::clamp(int(quality),0,2);worldDistance=std::clamp(int(drawDistance),0,3);}

extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestLaunchVr_panel(JNIEnv* env,jclass,jintArray data){Java_net_spudzware_launcher_quest_QuestActivity_nativePanel(env,nullptr,data);}
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestLaunchVr_layout(JNIEnv* env,jclass,jintArray data,jint epoch){Java_net_spudzware_launcher_quest_QuestActivity_nativeLayout(env,nullptr,data,epoch,1.0f,2.4f,0,true,1,1);}

extern "C" JNIEXPORT jlong JNICALL Java_net_spudzware_launcher_quest_QuestLaunchVr_handoffCallback(JNIEnv*,jclass){
 static_assert(sizeof(uintptr_t)==sizeof(jlong),"Quest callback pointer requires64 bits");
 return (jlong)(uintptr_t)&spudzware_quest_handoff_launch_panel;
}

extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestLaunchVr_beginFade(JNIEnv*,jclass){fade.acknowledge();xrLog("LAUNCHER_FADING",XR_SUCCESS);}

extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeAvatar(JNIEnv* env,jobject,jintArray array,jboolean slim){
 if(!array||env->GetArrayLength(array)!=4096)return;std::array<jint,4096> argb{};env->GetIntArrayRegion(array,0,4096,argb.data());if(env->ExceptionCheck())return;
 std::lock_guard<std::mutex> lock(pixelsGate);playerPixels.resize(4096*4);for(size_t i=0;i<4096;i++){uint32_t p=argb[i];playerPixels[i*4]=(p>>16)&255;playerPixels[i*4+1]=(p>>8)&255;playerPixels[i*4+2]=p&255;playerPixels[i*4+3]=p>>24;}playerSlim=slim;++playerVersion;
}

// Appearance state is consumed only by the existing launcher character draw.
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeAppearance(JNIEnv*,jobject,jint side,jint pose){
 if(launchPanel.load())return;std::lock_guard<std::mutex> lock(pixelsGate);characterSide=std::clamp(int(side),0,1);characterPose=std::clamp(int(pose),0,2);
}

// A home-only uniform update. No surface, scene rebuild or lifecycle request.
extern "C" JNIEXPORT void JNICALL Java_net_spudzware_launcher_quest_QuestActivity_nativeEnvironmentTime(JNIEnv*,jobject,jint preset){
 if(launchPanel.load())return;homeTimePreset.store(preset>=0&&preset<=2?int(preset):1,std::memory_order_relaxed);
}

extern "C" JNIEXPORT void JNICALL
Java_net_spudzware_launcher_quest_QuestActivity_nativeControllerCheck(JNIEnv*,jobject,jboolean enabled){
    controllerCheck.store(enabled==JNI_TRUE);
}
