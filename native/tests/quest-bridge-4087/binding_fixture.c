#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <string.h>
#include "glfw_bridge_binding.h"
static int step,failAt,pending,globalCount,localDeletes,classLookups,hooks,registered;
static char keyMemory[512],buttonMemory[16];
static jboolean JNICALL exception(JNIEnv* e){return pending?JNI_TRUE:JNI_FALSE;}
static int next(void){step++;if(step==failAt){pending=1;return 0;}return 1;}
static jmethodID JNICALL method(JNIEnv* e,jclass c,const char* n,const char* s){assert(c);if(!next())return NULL;return (jmethodID)(uintptr_t)(step+20);}
static jfieldID JNICALL field(JNIEnv* e,jclass c,const char* n,const char* s){assert(c);if(!next())return NULL;return (jfieldID)(uintptr_t)(strcmp(n,"keyDownBuffer")==0?1:2);}
static jobject JNICALL object(JNIEnv* e,jclass c,jfieldID f){assert(c&&f);if(!next())return NULL;return (jobject)f;}
static void* JNICALL address(JNIEnv* e,jobject o){assert(o);if(!next())return NULL;return (uintptr_t)o==1?keyMemory:buttonMemory;}
static jlong JNICALL capacity(JNIEnv* e,jobject o){assert(o);if(!next())return -1;return (uintptr_t)o==1?512:16;}
static jobject JNICALL global(JNIEnv* e,jobject o){assert(o);if(!next())return NULL;globalCount++;return o;}
static void JNICALL delLocal(JNIEnv* e,jobject o){assert(o);localDeletes++;}
static void JNICALL delGlobal(JNIEnv* e,jobject o){assert(o);globalCount--;}
static jclass JNICALL find(JNIEnv* e,const char* name){assert(name);classLookups++;return (jclass)(uintptr_t)11;}
static const struct JNINativeInterface_ table={.ExceptionCheck=exception,.GetStaticMethodID=method,.GetStaticFieldID=field,.GetStaticObjectField=object,.GetDirectBufferAddress=address,.GetDirectBufferCapacity=capacity,.NewGlobalRef=global,.DeleteLocalRef=delLocal,.DeleteGlobalRef=delGlobal,.FindClass=find};
static JNIEnv envValue=&table;
static jint JNICALL getEnv(JavaVM* vm,void** out,jint version){*(JNIEnv**)out=&envValue;return JNI_OK;}
static const struct JNIInvokeInterface_ vmTable={.GetEnv=getEnv};
static JavaVM artValue=&vmTable,gameValue=&vmTable;
struct Environment {
 JavaVM* dalvikJavaVMPtr;JavaVM* runtimeJavaVMPtr;jclass bridgeClazz,vmGlfwClass;
 jmethodID method_accessAndroidClipboard,method_onGrabStateChanged,method_onDirectInputEnable;
 jmethodID method_glftSetWindowAttrib,method_internalWindowSizeChanged,method_internalChangeMonitorSize;
 jbyte* keyDownBuffer;jbyte* mouseDownBuffer;jboolean isUseStackQueueCall,isGrabbing;
};
static struct Environment storage;static struct Environment* pojav_environ=&storage;
#define LOGI(...) ((void)0)
static void hookExec(JNIEnv* e){hooks++;}
static void installLwjglDlopenHook(JNIEnv* e){hooks++;}
static void installEMUIIteratorMititgation(JNIEnv* e){hooks++;}
static void registerFunctions(JNIEnv* e){registered++;}
/* ACTUAL_JNI_ONLOAD is inserted from the production input_bridge_v3.c by the runner. */
#define __attribute__(x) /* Android compiler annotation only */
#include "actual_onload.inc"
static void reset(void){step=0;failAt=0;pending=0;globalCount=0;localDeletes=0;classLookups=0;hooks=0;registered=0;memset(&storage,0,sizeof(storage));}
int main(void){
 int cases=0;SpudzwareGlfwBinding result,before;
 reset();memset(&result,0,sizeof(result));assert(spudzware_resolve_glfw(&envValue,(jclass)(uintptr_t)11,&result));assert(step==12);assert(result.type&&result.keys==(jbyte*)keyMemory&&result.buttons==(jbyte*)buttonMemory);assert(globalCount==1&&localDeletes==2&&classLookups==0);cases++;
 for(int fail=1;fail<=12;fail++){reset();failAt=fail;memset(&result,0xa5,sizeof(result));before=result;assert(!spudzware_resolve_glfw(&envValue,(jclass)(uintptr_t)11,&result));assert(!memcmp(&before,&result,sizeof(result)));assert(step==fail&&pending&&globalCount==0&&classLookups==0);cases++;}
 reset();memset(&result,0xa5,sizeof(result));before=result;assert(!spudzware_resolve_glfw(NULL,(jclass)(uintptr_t)11,&result));assert(!spudzware_resolve_glfw(&envValue,NULL,&result));assert(!memcmp(&before,&result,sizeof(result))&&step==0);cases++;
 reset();pending=1;assert(!spudzware_resolve_glfw(&envValue,(jclass)(uintptr_t)11,&result));assert(step==0);cases++;
 reset();storage.dalvikJavaVMPtr=&artValue;_putenv_s("SPUDZWARE_NATIVE_GENERATION","ANDROID_LWJGL34");assert(JNI_OnLoad(&gameValue,NULL)==JNI_VERSION_1_4);assert(storage.runtimeJavaVMPtr==&gameValue&&classLookups==0&&storage.vmGlfwClass==NULL&&hooks==3);cases++;
 reset();storage.dalvikJavaVMPtr=&artValue;_putenv_s("SPUDZWARE_NATIVE_GENERATION","ANDROID_GLFW_LWJGL33");assert(JNI_OnLoad(&gameValue,NULL)==JNI_VERSION_1_4);assert(storage.runtimeJavaVMPtr==&gameValue&&classLookups==1&&storage.vmGlfwClass&&storage.keyDownBuffer==(jbyte*)keyMemory&&hooks==3);cases++;
 reset();_putenv_s("SPUDZWARE_NATIVE_GENERATION","");assert(JNI_OnLoad(&artValue,NULL)==JNI_VERSION_1_4);assert(storage.dalvikJavaVMPtr==&artValue&&registered==1&&classLookups==1&&hooks==0);cases++;
 assert(!spudzware_defer_glfw(NULL)&&!spudzware_defer_glfw("ANDROID_GLFW_LWJGL33")&&spudzware_defer_glfw("ANDROID_LWJGL34"));cases++;
 printf("PASS %d native binding/loading cases; no device/JVM execution; actual production helper and JNI_OnLoad\n",cases);return 0;
}
