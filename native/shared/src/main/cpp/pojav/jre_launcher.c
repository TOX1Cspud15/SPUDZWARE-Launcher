/*
 * Copyright (c) 2013, Oracle and/or its affiliates. All rights reserved.
 * DO NOT ALTER OR REMOVE COPYRIGHT NOTICES OR THIS FILE HEADER.
 *
 * This code is free software; you can redistribute it and/or modify it
 * under the terms of the GNU General Public License version 2 only, as
 * published by the Free Software Foundation.  Oracle designates this
 * particular file as subject to the "Classpath" exception as provided
 * by Oracle in the LICENSE file that accompanied this code.
 *
 * This code is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or
 * FITNESS FOR A PARTICULAR PURPOSE.  See the GNU General Public License
 * version 2 for more details (a copy is included in the LICENSE file that
 * accompanied this code).
 *
 * You should have received a copy of the GNU General Public License version
 * 2 along with this work; if not, write to the Free Software Foundation,
 * Inc., 51 Franklin St, Fifth Floor, Boston, MA 02110-1301 USA.
 *
 * Please contact Oracle, 500 Oracle Parkway, Redwood Shores, CA 94065 USA
 * or visit www.oracle.com if you need additional information or have any
 * questions.
 */
#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <jni.h>
#include <stdio.h>
#include <stdlib.h>
#include <pthread.h>
#include <unistd.h>
#include <time.h>
// Boardwalk: missing include
#include <string.h>

#include "log.h"
#include "../java_output_capture.h"
#include "../spudzware_jli_boundary.h"
#include "../startup_trace.h"
#include "utils.h"
#include "environ/environ.h"

// Uncomment to try redirect signal handling to JVM
// #define TRY_SIG2JVM

// PojavLancher: fixme: are these wrong?
#define FULL_VERSION "1.8.0-internal"
#define DOT_VERSION "1.8"

static const char* const_progname = "java";
static const char* const_launcher = "openjdk";
static const char** const_jargs = NULL;
static const char** const_appclasspath = NULL;
static const jboolean const_javaw = JNI_FALSE;
static const jboolean const_cpwildcard = JNI_TRUE;
static const jint const_ergo_class = 0; // DEFAULT_POLICY

typedef jint JLI_Launch_func(int argc, char ** argv, /* main argc, argc */
        int jargc, const char** jargv,          /* java args */
        int appclassc, const char** appclassv,  /* app classpath */
        const char* fullversion,                /* full version defined */
        const char* dotversion,                 /* dot version defined */
        const char* pname,                      /* program name */
        const char* lname,                      /* launcher name */
        jboolean javaargs,                      /* JAVA_ARGS */
        jboolean cpwildcard,                    /* classpath wildcard*/
        jboolean javaw,                         /* windows-only javaw */
        jint ergo                               /* ergonomics class policy */
);

struct {
    sigset_t tracked_sigset;
    int pipe[2];
} abort_waiter_data;

_Noreturn extern void nominal_exit(int code, bool is_signal);

_Noreturn static void* abort_waiter_thread(void* extraArg) {
    // Don't allow this thread to receive signals this thread is tracking.
    // We should only receive them externally.
    pthread_sigmask(SIG_BLOCK, &abort_waiter_data.tracked_sigset, NULL);
    int signal;
    // Block for reading the signal ID until it arrives
    read(abort_waiter_data.pipe[0], &signal, sizeof(int));
    // Record pure-native evidence even if ART cannot deliver the failure callback.
    spudzware_runtime_event_from("NATIVE_SIGNAL",signal,__func__);
    nominal_exit(signal, true);
}

_Noreturn static void abort_waiter_handler(int signal) {
    // Write the final signal into the pipe and block forever.
    write(abort_waiter_data.pipe[1], &signal, sizeof(int));
    struct timespec limit = {0, 250000000};
    nanosleep(&limit, NULL);
    _exit(128 + signal); /* SPUDZWARE: bounded crash callback; own process only. */
}

static void abort_waiter_setup() {
    // Only abort on SIGABRT as the JVM either emits SIGABRT or SIGKILL (which we can't catch)
    // when a fatal crash occurs. Still, keep expandability if we would want to add more
    // user-friendly fatal signals in the future.
    const static int tracked_signals[] = {SIGABRT};
    const static int ntracked = (sizeof(tracked_signals) / sizeof(tracked_signals[0]));
    struct sigaction sigactions[ntracked];
    memset(sigactions, 0, sizeof(sigactions));
    sigemptyset(&abort_waiter_data.tracked_sigset);
    for(size_t i = 0; i < ntracked; i++) {
        sigaddset(&abort_waiter_data.tracked_sigset, tracked_signals[i]);
        sigactions[i].sa_handler = abort_waiter_handler;
    }
    if(pipe(abort_waiter_data.pipe) != 0) {
        printf("Failed to set up aborter pipe: %s\n", strerror(errno));
        return;
    }
    pthread_t waiter_thread; int result;
    if((result = pthread_create(&waiter_thread, NULL, abort_waiter_thread, NULL)) != 0) {
        printf("Failed to start up waiter thread: %s", strerror(result));
        for(int i = 0; i < 2; i++) close(abort_waiter_data.pipe[i]);
        return;
    }
    // Only set the sigactions *after* we have already set up the pipe and the thread.
    for(size_t i = 0; i < ntracked; i++) {
        if(sigaction(tracked_signals[i], &sigactions[i], NULL) != 0) {
            // Not returning here because we may have set some handlers successfully.
            // Some handling is better than no handling.
            printf("Failed to set signal hander for signal %i: %s", i, strerror(errno));
        }
    }
}

static jint launchJVM(int margc, char** margv, bool* entered) {
   *entered=false;
   const bool quest=spudzware_exit_observer_enabled();
   const char* selected=quest?getenv("SPUDZWARE_JLI_LIBRARY"):NULL;
   void* libjli = dlopen(selected&&*selected?selected:"libjli.so", (quest?RTLD_NOW:RTLD_LAZY) | RTLD_GLOBAL);
   spudzware_jli_prepare_signals(quest);
   if(quest)__android_log_write(ANDROID_LOG_INFO,"SPUDZWARE-JLI","Preserving ART/Activity signal handlers during embedded JVM startup");
   // The legacy observer consumes SIGABRT and calls _exit(128+signal). On Quest
   // that hides the original crashing thread from Android debuggerd and turns a
   // native crash into REASON_EXIT_SELF. Keep the platform handler untouched:
   // it owns the abort message, original-thread unwind and native tombstone.
   // Do not unwind, allocate, call ART or hook libc from a signal handler.
   if (!quest) abort_waiter_setup();
   else __android_log_write(ANDROID_LOG_INFO,"SPUDZWARE-JLI","Quest SIGABRT remains owned by Android debuggerd; no abort waiter or synthetic _exit");

   // Boardwalk: silence
   // LOGD("JLI lib = %x", (int)libjli);
   if (NULL == libjli) {
       const char* reason=dlerror();LOGE("JLI lib = NULL: %s",reason);fprintf(stderr,"Error: JLI native library could not be loaded: %s\n",reason?reason:"unknown loader error");spudzware_runtime_event_from("JLI_LOADER_FAILURE",-1,__func__);
       return -1;
   }
   LOGD("Found JLI lib");
   spudzware_runtime_event_from("JLI_LIBRARY_LOADED",0,__func__);

   JLI_Launch_func *pJLI_Launch =
          (JLI_Launch_func *)dlsym(libjli, "JLI_Launch");
    // Boardwalk: silence
    // LOGD("JLI_Launch = 0x%x", *(int*)&pJLI_Launch);

   if (NULL == pJLI_Launch) {
       LOGE("JLI_Launch = NULL");fprintf(stderr,"Error: JLI_Launch symbol is missing from the loaded Java runtime\n");spudzware_runtime_event_from("JLI_LOADER_FAILURE",-1,__func__);
       return -1;
   }

   spudzware_runtime_event_from("JLI_ENTRY_RESOLVED",0,__func__);
   LOGD("Calling JLI_Launch");
   if(spudzware_exit_observer_enabled()){
       // Log structure/addresses only, never argument contents or credentials.
       // Every string was strdup-owned before JNI chars were released; none is
       // freed until the synchronous JLI call actually returns.
       size_t bytes=0;
       for(int i=0;i<margc;i++){
           if(!margv[i]){fprintf(stderr,"Error: NULL JVM argument at index %d\n",i);return -1;}
           size_t length=strlen(margv[i]);bytes+=length+1;
           __android_log_print(ANDROID_LOG_INFO,"SPUDZWARE-JLI","argv[%d] address=%p bytes=%zu owned=true",i,(void*)margv[i],length+1);
           fprintf(stderr,"JLI argv[%d] address=%p bytes=%zu owned=true\n",i,(void*)margv[i],length+1);
       }
       if(margv[margc]!=NULL){fprintf(stderr,"Error: JVM argument terminator is not NULL\n");return -1;}
       fprintf(stderr,"JLI argv audit: argc=%d slots=%d strings=%d bytes=%zu sentinel=NULL lifetime=through-JLI-return\n",margc,margc+1,margc,bytes);
       if(spudzware_trace_is_quest()&&spudzware_trace_profile()==1){
           spudzware_runtime_event_from("JVM_OUTPUT_ISOLATED",1,__func__);
           __android_log_write(ANDROID_LOG_WARN,"SPUDZWARE-JLI","Development isolation: stdout/stderr tee disabled; other diagnostics retained");
       }else{
       fprintf(stdout,"SPUDZWARE Java stdout capture active before JLI_Launch\n");
       fprintf(stderr,"SPUDZWARE Java stderr capture active before JLI_Launch\n");
       if(!spudzware_capture_drain(750)){fprintf(stderr,"Error: Java fd1/fd2 capture did not acknowledge both pre-JLI probes\n");spudzware_runtime_event_from("JLI_CAPTURE_FAILURE",0,__func__);return -1;}
       spudzware_runtime_event_from("JVM_OUTPUT_ACTIVE",0,__func__);
       }
       spudzware_trace_snapshot();
       spudzware_runtime_event_from("JLI_LAUNCH_ENTER",0,__func__);
       __android_log_print(ANDROID_LOG_INFO,"SPUDZWARE-JLI","JLI_LAUNCH_ENTER pid=%d argc=%d",getpid(),margc);
   }

   *entered=true;
   jint result = pJLI_Launch(margc, margv,
                   0, NULL, // sizeof(const_jargs) / sizeof(char *), const_jargs,
                   0, NULL, // sizeof(const_appclasspath) / sizeof(char *), const_appclasspath,
                   FULL_VERSION,
                   DOT_VERSION,
                   *margv, // (const_progname != NULL) ? const_progname : *margv,
                   *margv, // (const_launcher != NULL) ? const_launcher : *margv,
                   (const_jargs != NULL) ? JNI_TRUE : JNI_FALSE,
                   const_cpwildcard, const_javaw, const_ergo_class);
   spudzware_trace_stop();
   spudzware_runtime_event_from("JLI_LAUNCH_RETURN",result,__func__);
   fflush(stdout); fflush(stderr);
   __android_log_print(ANDROID_LOG_INFO,"SPUDZWARE-JVM","JLI_Launch returned rc=%d",result);
   return result;
/*
   return pJLI_Launch(argc, argv, 
       0, NULL, 0, NULL, FULL_VERSION,
       DOT_VERSION, *margv, *margv, // "java", "openjdk",
       JNI_FALSE, JNI_TRUE, JNI_FALSE, 0);
*/
}

/*
 * Class:     com_oracle_dalvik_VMLauncher
 * Method:    launchJVM
 * Signature: ([Ljava/lang/String;)I
 */
JNIEXPORT jint JNICALL Java_com_oracle_dalvik_VMLauncher_launchJVM(JNIEnv *env, jclass clazz, jobjectArray argsArray) {

   jint res = 0;

    if (argsArray == NULL) {
        LOGE("Args array null, returning");
        //handle error
        return 0;
    }

    int argc = (*env)->GetArrayLength(env, argsArray);
    const bool quest=spudzware_exit_observer_enabled();
    char **argv=NULL;
    if(quest){
        argv=spudzware_jli_argv_allocate(argc);
        if(!argv){(*env)->ThrowNew(env,(*env)->FindClass(env,"java/io/IOException"),"Invalid or unavailable native JVM argument array");return -1;}
        for(int i=0;i<argc;i++){
            jstring row=(*env)->GetObjectArrayElement(env,argsArray,i);
            const char* value=row?(*env)->GetStringUTFChars(env,row,NULL):NULL;
            bool copied=value&&spudzware_jli_argv_set(argv,argc,i,value);
            if(value)(*env)->ReleaseStringUTFChars(env,row,value);
            if(row)(*env)->DeleteLocalRef(env,row);
            if(!copied||(*env)->ExceptionCheck(env)){spudzware_jli_argv_free(argv,argc);if(!(*env)->ExceptionCheck(env))(*env)->ThrowNew(env,(*env)->FindClass(env,"java/io/IOException"),"Missing or unavailable JVM argument");return -1;}
        }
        spudzware_runtime_event_from("JLI_ARGUMENTS_READY",argc,__func__);
    }else argv=convert_to_char_array(env,argsArray);
    bool entered=false;res=launchJVM(argc,argv,&entered);
    if(quest)spudzware_jli_argv_free(argv,argc);else free_char_array(env,argsArray,argv);
    if(quest&&!entered){(*env)->ThrowNew(env,(*env)->FindClass(env,"java/io/IOException"),"JLI initialization failed before JVM entry; inspect the native initialization error and capture probes");return -1;}

    return res;
}
