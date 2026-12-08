/* PojavLauncher LGPL-3.0 stdio/exit ABI. SPUDZWARE modifications, 2026-10-10:
 * Redaction happens on complete Java-side lines before disk; no raw-file logging.
 * No process-group termination or busy loops; exits notify only the game Activity. */
#include <jni.h>
#include <stdbool.h>
#include <unistd.h>
#include <pthread.h>
#include <stdio.h>
#include <stdlib.h>
#include <errno.h>
#include <string.h>
#include "environ/environ.h"
#include "stdio_is.h"
static jobject exit_context,log_listener;
static jclass exit_class;
static jmethodID exit_method,log_method;
static JavaVM* android_vm;
static int log_pipe[2];
static void* logger_thread(void* unused){JNIEnv* env;if((*android_vm)->AttachCurrentThread(android_vm,&env,0)!=JNI_OK)return 0;char buffer[4096];ssize_t count;
 while((count=read(log_pipe[0],buffer,sizeof(buffer)-1))>0){buffer[count]=0;if(log_listener){jstring text=(*env)->NewStringUTF(env,buffer);if(text){(*env)->CallVoidMethod(env,log_listener,log_method,text);(*env)->DeleteLocalRef(env,text);}if((*env)->ExceptionCheck(env))(*env)->ExceptionClear(env);}}
 (*android_vm)->DetachCurrentThread(android_vm);return 0;}
JNIEXPORT void JNICALL Java_net_kdt_pojavlaunch_Logger_setLogListener(JNIEnv* env,jclass type,jobject listener){if(log_listener)(*env)->DeleteGlobalRef(env,log_listener);log_listener=listener?(*env)->NewGlobalRef(env,listener):0;if(listener){jclass cls=(*env)->GetObjectClass(env,listener);log_method=(*env)->GetMethodID(env,cls,"onEventLogged","(Ljava/lang/String;)V");(*env)->DeleteLocalRef(env,cls);}}
/* Fail before JLI if capture cannot be started; never leave redirected pipes without a reader. */
static bool logger_started;
JNIEXPORT void JNICALL Java_net_kdt_pojavlaunch_Logger_begin(JNIEnv* env,jclass type,jstring unused){
 if(logger_started)return;
 (*env)->GetJavaVM(env,&android_vm);
 int saved_out=dup(STDOUT_FILENO),saved_err=dup(STDERR_FILENO);pthread_t thread;int error=0;
 if(saved_out<0||saved_err<0||pipe(log_pipe)!=0)goto failed;
 setvbuf(stdout,0,_IOLBF,0);setvbuf(stderr,0,_IONBF,0);
 if(dup2(log_pipe[1],STDOUT_FILENO)<0||dup2(log_pipe[1],STDERR_FILENO)<0){error=errno;close(log_pipe[0]);close(log_pipe[1]);goto failed;}
 if((error=pthread_create(&thread,0,logger_thread,0))!=0){close(log_pipe[0]);close(log_pipe[1]);goto failed;}
 pthread_detach(thread);close(log_pipe[1]);close(saved_out);close(saved_err);logger_started=true;return;
failed:
 if(saved_out>=0){dup2(saved_out,STDOUT_FILENO);close(saved_out);}if(saved_err>=0){dup2(saved_err,STDERR_FILENO);close(saved_err);}
 {char message[128];snprintf(message,sizeof(message),"JVM stdout/stderr capture unavailable (error %d)",error?error:errno);jclass failure=(*env)->FindClass(env,"java/io/IOException");(*env)->ThrowNew(env,failure,message);}
}

JNIEXPORT void JNICALL Java_net_kdt_pojavlaunch_Logger_appendToLog(JNIEnv* env,jclass type,jstring text){if(log_listener)(*env)->CallVoidMethod(env,log_listener,log_method,text);}
JNIEXPORT void JNICALL Java_net_kdt_pojavlaunch_utils_JREUtils_setupExitMethod(JNIEnv* env,jclass type,jobject context){(*env)->GetJavaVM(env,&android_vm);exit_context=(*env)->NewGlobalRef(env,context);exit_class=(*env)->NewGlobalRef(env,(*env)->FindClass(env,"net/kdt/pojavlaunch/ExitActivity"));exit_method=(*env)->GetStaticMethodID(env,exit_class,"showExitMessage","(Landroid/content/Context;IZ)V");}
_Noreturn void nominal_exit(int code,bool signal){JNIEnv* env;if(!android_vm||(*android_vm)->AttachCurrentThread(android_vm,&env,0)!=JNI_OK)_exit(code?code:1);if(exit_context&&exit_class&&exit_method)(*env)->CallStaticVoidMethod(env,exit_class,exit_method,exit_context,code,signal);if((*env)->ExceptionCheck(env))(*env)->ExceptionClear(env);pthread_exit(0);}

