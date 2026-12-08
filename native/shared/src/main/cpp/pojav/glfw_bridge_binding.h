/* SPUDZWARE: checked deferred GLFW binding for the Android LWJGL3.4 ABI.
 * Lifecycle reference: ZalithLauncher2 d2b65457a1fb94641f2ca488b1af5265ccb4c552.
 * Resolve with the calling thread's JNIEnv after System.loadLibrary returns. */
#ifndef SPUDZWARE_GLFW_BRIDGE_BINDING_H
#define SPUDZWARE_GLFW_BRIDGE_BINDING_H
#include <jni.h>
#include <string.h>
typedef struct {
 jclass type;
 jmethodID window_attrib,window_size,monitor_size;
 jbyte *keys,*buttons;
} SpudzwareGlfwBinding;
static inline int spudzware_defer_glfw(const char* generation){return generation&&strcmp(generation,"ANDROID_LWJGL34")==0;}
static inline jboolean spudzware_resolve_glfw(JNIEnv* env,jclass type,SpudzwareGlfwBinding* out){
 if(!env||!type||!out||(*env)->ExceptionCheck(env))return JNI_FALSE;
 SpudzwareGlfwBinding pending={0};jobject keys=NULL,buttons=NULL;
 pending.window_attrib=(*env)->GetStaticMethodID(env,type,"glfwSetWindowAttrib","(JII)V");
 if(!pending.window_attrib||(*env)->ExceptionCheck(env))goto failed;
 pending.window_size=(*env)->GetStaticMethodID(env,type,"internalWindowSizeChanged","(J)V");
 if(!pending.window_size||(*env)->ExceptionCheck(env))goto failed;
 pending.monitor_size=(*env)->GetStaticMethodID(env,type,"internalChangeMonitorSize","(II)V");
 if(!pending.monitor_size||(*env)->ExceptionCheck(env))goto failed;
 jfieldID keyField=(*env)->GetStaticFieldID(env,type,"keyDownBuffer","Ljava/nio/ByteBuffer;");
 if(!keyField||(*env)->ExceptionCheck(env))goto failed;
 jfieldID buttonField=(*env)->GetStaticFieldID(env,type,"mouseDownBuffer","Ljava/nio/ByteBuffer;");
 if(!buttonField||(*env)->ExceptionCheck(env))goto failed;
 keys=(*env)->GetStaticObjectField(env,type,keyField);
 if(!keys||(*env)->ExceptionCheck(env))goto failed;
 buttons=(*env)->GetStaticObjectField(env,type,buttonField);
 if(!buttons||(*env)->ExceptionCheck(env))goto failed;
 pending.keys=(*env)->GetDirectBufferAddress(env,keys);
 if(!pending.keys||(*env)->ExceptionCheck(env)||(*env)->GetDirectBufferCapacity(env,keys)<=0)goto failed;
 pending.buttons=(*env)->GetDirectBufferAddress(env,buttons);
 if(!pending.buttons||(*env)->ExceptionCheck(env)||(*env)->GetDirectBufferCapacity(env,buttons)<=0)goto failed;
 pending.type=(*env)->NewGlobalRef(env,type);
 if(!pending.type||(*env)->ExceptionCheck(env))goto failed;
 (*env)->DeleteLocalRef(env,keys);(*env)->DeleteLocalRef(env,buttons);*out=pending;return JNI_TRUE;
failed:
 if(keys)(*env)->DeleteLocalRef(env,keys);if(buttons)(*env)->DeleteLocalRef(env,buttons);
 if(pending.type)(*env)->DeleteGlobalRef(env,pending.type);
 return JNI_FALSE;
}
#endif
