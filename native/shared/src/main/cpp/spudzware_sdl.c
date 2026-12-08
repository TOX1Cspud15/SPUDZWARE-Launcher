/* SPUDZWARE ART/game-JVM SDL integration. Input uses SDL's real state and event ownership. */
#include "spudzware_sdl.h"
#include "pojav/environ/environ.h"
#include <stdatomic.h>
static _Atomic(void*) window;
bool notifyLauncher(JNIEnv* env,int type,const int* actions,int length){
    if(!env||!pojav_environ->bridgeClazz)return false;jmethodID method=(*env)->GetStaticMethodID(env,pojav_environ->bridgeClazz,"notifyLauncher","(I[I)Z");if(!method){(*env)->ExceptionClear(env);return false;}
    jintArray array=(*env)->NewIntArray(env,length);if(!array)return false;(*env)->SetIntArrayRegion(env,array,0,length,actions);bool result=(*env)->CallStaticBooleanMethod(env,pojav_environ->bridgeClazz,method,type,array);
    if((*env)->ExceptionCheck(env)){(*env)->ExceptionClear(env);result=false;}(*env)->DeleteLocalRef(env,array);return result;
}
JNIEXPORT jboolean JNICALL Java_org_lwjgl_glfw_CallbackBridge_nativeNotifyLauncher(JNIEnv* env,jclass cls,jint type,jintArray actions){if(!actions)return false;int count=(*env)->GetArrayLength(env,actions);if(count>16)return false;int values[16];(*env)->GetIntArrayRegion(env,actions,0,count,values);return notifyLauncher(get_attached_env(pojav_environ->dalvikJavaVMPtr),type,values,count);}
JNIEXPORT void JNICALL Java_org_lwjgl_glfw_CallbackBridge_nativeSetCursorShape(JNIEnv* env,jclass cls,jint shape){JNIEnv* art=get_attached_env(pojav_environ->dalvikJavaVMPtr);if(!art)return;jmethodID method=(*art)->GetStaticMethodID(art,pojav_environ->bridgeClazz,"onCursorShapeChanged","(I)V");if(method)(*art)->CallStaticVoidMethod(art,pojav_environ->bridgeClazz,method,shape);if((*art)->ExceptionCheck(art))(*art)->ExceptionClear(art);}
void sdlBridgeSetPrimaryWindow(void* value){atomic_store(&window,value);}
static JNIEnv* ready(void){return atomic_load(&window)?get_attached_env(pojav_environ->dalvikJavaVMPtr):NULL;}
static jmethodID endpoint(JNIEnv* art,const char* name,const char* signature){return (*art)->GetStaticMethodID(art,pojav_environ->bridgeClazz,name,signature);}
static bool done(JNIEnv* art){if((*art)->ExceptionCheck(art))(*art)->ExceptionClear(art);return true;}
bool spudzware_sdl_key(int key,int scan,int action,int mods){JNIEnv* art=ready();if(!art)return false;jmethodID m=endpoint(art,"onSdlKey","(IIII)V");if(m)(*art)->CallStaticVoidMethod(art,pojav_environ->bridgeClazz,m,key,scan,action,mods);return done(art);}
bool spudzware_sdl_cursor(float x,float y){JNIEnv* art=ready();if(!art)return false;jmethodID m=endpoint(art,"onSdlCursor","(FF)V");if(m)(*art)->CallStaticVoidMethod(art,pojav_environ->bridgeClazz,m,x,y);return done(art);}
bool spudzware_sdl_mouse(int button,int action){JNIEnv* art=ready();if(!art)return false;jmethodID m=endpoint(art,"onSdlMouse","(II)V");if(m)(*art)->CallStaticVoidMethod(art,pojav_environ->bridgeClazz,m,button,action);return done(art);}
bool spudzware_sdl_scroll(double x,double y){JNIEnv* art=ready();if(!art)return false;jmethodID m=endpoint(art,"onSdlScroll","(DD)V");if(m)(*art)->CallStaticVoidMethod(art,pojav_environ->bridgeClazz,m,x,y);return done(art);}
bool spudzware_sdl_char(unsigned short value){JNIEnv* art=ready();if(!art)return false;jmethodID m=endpoint(art,"onSdlChar","(C)V");if(m)(*art)->CallStaticVoidMethod(art,pojav_environ->bridgeClazz,m,value);return done(art);}
