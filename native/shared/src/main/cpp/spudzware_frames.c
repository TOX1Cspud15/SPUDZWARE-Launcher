/* SPUDZWARE original runtime glue, 2026-10-10. Android VM/Activity and real swap notification. */
#include <jni.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <unistd.h>
#include "openxr_handoff.h"
JavaVM* spudzware_android_vm;
jobject spudzware_android_activity;
static jmethodID frame_method;
static jmethodID openxr_method;
static atomic_bool notified=false;
JNIEXPORT void JNICALL Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_bindActivity(JNIEnv* env,jclass cls,jobject activity){
 (*env)->GetJavaVM(env,&spudzware_android_vm);
 if(spudzware_android_activity)(*env)->DeleteGlobalRef(env,spudzware_android_activity);
 spudzware_android_activity=(*env)->NewGlobalRef(env,activity);
 jclass type=(*env)->GetObjectClass(env,activity);
 frame_method=(*env)->GetMethodID(env,type,"onGameFrame","()V");
 openxr_method=(*env)->GetMethodID(env,type,"onOpenXRProgress","(II)V");
 (*env)->DeleteLocalRef(env,type);atomic_store(&notified,false);
}
void spudzware_openxr_event(int flags,int frames){
 if(!spudzware_android_vm||!spudzware_android_activity||!openxr_method)return;
 JNIEnv* env;bool attached=false;
 if((*spudzware_android_vm)->GetEnv(spudzware_android_vm,(void**)&env,JNI_VERSION_1_6)!=JNI_OK){if((*spudzware_android_vm)->AttachCurrentThread(spudzware_android_vm,&env,0)!=JNI_OK)return;attached=true;}
 (*env)->CallVoidMethod(env,spudzware_android_activity,openxr_method,flags,frames);
 if((*env)->ExceptionCheck(env))(*env)->ExceptionClear(env);
 if(attached)(*spudzware_android_vm)->DetachCurrentThread(spudzware_android_vm);
}
void spudzware_game_frame(void){
 if(!spudzware_android_vm||!spudzware_android_activity||!frame_method||atomic_exchange(&notified,true))return;
 JNIEnv* env;bool attached=false;
 if((*spudzware_android_vm)->GetEnv(spudzware_android_vm,(void**)&env,JNI_VERSION_1_6)!=JNI_OK){if((*spudzware_android_vm)->AttachCurrentThread(spudzware_android_vm,&env,0)!=JNI_OK)return;attached=true;}
 (*env)->CallVoidMethod(env,spudzware_android_activity,frame_method);
 if((*env)->ExceptionCheck(env))(*env)->ExceptionClear(env);
 if(attached)(*spudzware_android_vm)->DetachCurrentThread(spudzware_android_vm);
}

JNIEXPORT jboolean JNICALL Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_bindQuestHandoff(JNIEnv* env,jclass cls,jlong address){
 _Static_assert(sizeof(uintptr_t)==sizeof(jlong),"Quest handoff callback must preserve all64 bits");
 return spudzware_register_xr_handoff((spudzware_xr_handoff)(uintptr_t)address)?JNI_TRUE:JNI_FALSE;
}

#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
extern void spudzware_egl_snapshot(char* output,size_t length);
JNIEXPORT jstring JNICALL Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_nativeXrVisualSnapshot(JNIEnv* env,jclass cls){
 char egl[1024];spudzware_egl_snapshot(egl,sizeof(egl));
 const char* root=getenv("POJAV_NATIVEDIR");void* lib=NULL;const char* xr="{}";
 if(root){char path[4096];int n=snprintf(path,sizeof(path),"%s/libspudzware_openxr.so",root);if(n>0&&n<sizeof(path))lib=dlopen(path,RTLD_NOW|RTLD_NOLOAD);}
 if(lib){const char*(*snapshot)(void)=(const char*(*)(void))dlsym(lib,"spudzware_xr_visual_snapshot");if(snapshot)xr=snapshot();}
 // Keep the existing XR root fields and expose EGL progress even before XR loads.
 size_t length=strlen(egl)+strlen(xr)+128;char* combined=malloc(length);
 if(!combined){if(lib)dlclose(lib);return (*env)->NewStringUTF(env,"{}");}
 if(strlen(xr)>2)snprintf(combined,length,"{\"eglBridge\":%s,%s",egl,xr+1);
 // Before the game XR library loads, LaunchSession.visual still needs ownership
 // and schema fields. Otherwise the only early EGL/in-flight snapshot is discarded.
 else snprintf(combined,length,"{\"schema\":1,\"pid\":%d,\"lastSuccessfulMilestone\":\"XR_NOT_INITIALIZED\",\"eglBridge\":%s}",(int)getpid(),egl);
 jstring result=(*env)->NewStringUTF(env,combined);free(combined);if(lib)dlclose(lib);return result;
}

/* ART owns UI changes; no OpenXR/GL calls run on Android's main thread. */
void spudzware_quest_state(int state){
 if(!spudzware_android_vm||!spudzware_android_activity)return;
 JNIEnv* env;bool attached=false;
 if((*spudzware_android_vm)->GetEnv(spudzware_android_vm,(void**)&env,JNI_VERSION_1_6)!=JNI_OK){if((*spudzware_android_vm)->AttachCurrentThread(spudzware_android_vm,&env,0)!=JNI_OK)return;attached=true;}
 jclass type=(*env)->GetObjectClass(env,spudzware_android_activity);
 jmethodID method=(*env)->GetMethodID(env,type,"onQuestXrState","(I)V");
 if(method)(*env)->CallVoidMethod(env,spudzware_android_activity,method,state);
 if((*env)->ExceptionCheck(env))(*env)->ExceptionClear(env);
 (*env)->DeleteLocalRef(env,type);if(attached)(*spudzware_android_vm)->DetachCurrentThread(spudzware_android_vm);
}
static void* game_xr_library(void){
 const char* root=getenv("POJAV_NATIVEDIR");if(!root)return NULL;
 char path[4096];int n=snprintf(path,sizeof(path),"%s/libspudzware_openxr.so",root);if(n<0||n>=sizeof(path))return NULL;
 return dlopen(path,RTLD_NOW|RTLD_NOLOAD);
}
JNIEXPORT jboolean JNICALL Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_resumeQuest(JNIEnv* env,jclass cls){void* lib=game_xr_library();if(!lib)return JNI_FALSE;bool(*resume)(void)=(bool(*)(void))dlsym(lib,"spudzware_request_xr_resume");bool result=resume&&resume();dlclose(lib);return result?JNI_TRUE:JNI_FALSE;}
JNIEXPORT void JNICALL Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_suspendQuest(JNIEnv* env,jclass cls){void* lib=game_xr_library();if(!lib)return;void(*pause)(void)=(void(*)(void))dlsym(lib,"spudzware_request_xr_suspend");if(pause)pause();dlclose(lib);}
JNIEXPORT void JNICALL Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_quitQuest(JNIEnv* env,jclass cls){void* lib=game_xr_library();if(!lib)return;void(*quit)(void)=(void(*)(void))dlsym(lib,"spudzware_request_xr_quit");if(quit)quit();dlclose(lib);}
