/* SPUDZWARE original implementation of the Quest Vivecraft mobile VLoader ABI. */
#include <jni.h>
#include <stdint.h>
#include <EGL/egl.h>
#ifdef SPUDZWARE_QUEST_GAME_READY_TEST
#include <stdlib.h>
#include <android/log.h>
#include "quest_game_ready_test.h"
#include "java_output_capture.h"
#endif
extern JavaVM* spudzware_android_vm;
extern jobject spudzware_android_activity;
#define RESULT(name,value) JNIEXPORT jlong JNICALL Java_org_vivecraft_util_VLoader_##name(JNIEnv* env,jclass type){return (jlong)(uintptr_t)(value);}
RESULT(getDalvikVM,spudzware_android_vm)
RESULT(getDalvikActivity,spudzware_android_activity)
RESULT(getEGLContext,eglGetCurrentContext())
RESULT(getEGLDisplay,eglGetCurrentDisplay())
JNIEXPORT jlong JNICALL Java_org_vivecraft_util_VLoader_getEGLConfig(JNIEnv* env,jclass type){
 EGLDisplay display=eglGetCurrentDisplay();EGLContext context=eglGetCurrentContext();EGLint id=0,count=0;EGLConfig config=0;
 if(display==EGL_NO_DISPLAY||context==EGL_NO_CONTEXT||!eglQueryContext(display,context,EGL_CONFIG_ID,&id))return 0;
 const EGLint attributes[]={EGL_CONFIG_ID,id,EGL_NONE};
 if(!eglChooseConfig(display,attributes,&config,1,&count)||count!=1)return 0;
 return (jlong)(uintptr_t)config;
}
JNIEXPORT void JNICALL Java_org_vivecraft_util_VLoader_setupAndroid(JNIEnv* env,jclass type){
 if(!spudzware_android_vm||!spudzware_android_activity){jclass error=(*env)->FindClass(env,"java/lang/IllegalStateException");(*env)->ThrowNew(env,error,"SPUDZWARE Android Activity/VM not bound");return;}
#ifdef SPUDZWARE_QUEST_GAME_READY_TEST
 const char* selected=getenv("SPUDZWARE_QUEST_GAME_READY_TEST");
 if(selected&&strcmp(selected,"1")==0){
  const char* detail="caller=VLoader.setupAndroid phase=BEFORE_PUBLISHER_MOBILE_DELAY existingBootstrapCleanup=true rendererUnchanged=true";
  __android_log_write(ANDROID_LOG_INFO,"SPUDZWARE-OPENXR","QUEST_GAME_READY_HANDOFF_BEGIN");
  spudzware_runtime_detail("QUEST_GAME_READY_HANDOFF_BEGIN",0,detail,"spudzware_vloader");
  int result=spudzware_game_ready_handoff(selected,spudzware_release_xr_bootstrap);
  __android_log_print(result==1?ANDROID_LOG_INFO:ANDROID_LOG_ERROR,"SPUDZWARE-OPENXR","QUEST_GAME_READY_HANDOFF_END releaseResult=%d",result);
  spudzware_runtime_detail("QUEST_GAME_READY_HANDOFF_END",result,detail,"spudzware_vloader");
  if(result!=1){jclass error=(*env)->FindClass(env,"java/lang/IllegalStateException");(*env)->ThrowNew(env,error,"Quest game-ready test could not release bootstrap XR; game XR initialization blocked");return;}
 }
#endif
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm,void* reserved){return JNI_VERSION_1_6;}
