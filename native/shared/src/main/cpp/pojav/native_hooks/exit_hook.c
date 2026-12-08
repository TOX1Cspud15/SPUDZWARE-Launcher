//
// Created by maks on 15.01.2025.
//
#include "native_hooks.h"

#include <jni.h>
#include <stdbool.h>
#include <bytehook.h>
#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>
#include "stdio_is.h"
#include "../../startup_trace.h"

#define TAG __FILE_NAME__
#include <log.h>

static _Atomic bool exit_tripped = false;

static int exit_code = 0;

typedef void (*exit_func)(int);
static exit_func final_exit,final__exit,final__Exit;
// Use the exit hook *only* to store the exit code.
static void custom_exit(int code) {
    // Quest is already isolated in :minecraft. Observe before libc teardown, then
    // let the JVM exit normally. Do not pthread_exit from atexit on an ART thread.
    if(spudzware_exit_observer_enabled())spudzware_observe_exit_method(code,"exit");
    else exit_code=code;
    exit_func next=(exit_func)bytehook_get_prev_func((void*)&custom_exit);
    // libc does not return. Pop OUR automatic frame before the final libc call,
    // otherwise a vfork descendant can leave a stale frame in the parent's TLS.
    // Preserve the frame if another proxy still needs to traverse the hook chain.
    if(spudzware_exit_observer_enabled()&&next==final_exit)BYTEHOOK_POP_STACK();
    next(code);
    BYTEHOOK_POP_STACK();
}

static void custom__exit(int code){if(spudzware_exit_observer_enabled())spudzware_observe_exit_method(code,"_exit");exit_func next=(exit_func)bytehook_get_prev_func((void*)&custom__exit);if(next==final__exit)BYTEHOOK_POP_STACK();next(code);BYTEHOOK_POP_STACK();}
static void custom__Exit(int code){if(spudzware_exit_observer_enabled())spudzware_observe_exit_method(code,"_Exit");exit_func next=(exit_func)bytehook_get_prev_func((void*)&custom__Exit);if(next==final__Exit)BYTEHOOK_POP_STACK();next(code);BYTEHOOK_POP_STACK();}

static void custom_atexit() {
    if(exit_tripped) {
        return;
    }
    exit_tripped = true;
    nominal_exit(exit_code, false);
}

static void create_hooks(bytehook_hook_all_t bytehook_hook_all_p) {
    final_exit=(exit_func)dlsym(RTLD_DEFAULT,"exit");final__exit=(exit_func)dlsym(RTLD_DEFAULT,"_exit");final__Exit=(exit_func)dlsym(RTLD_DEFAULT,"_Exit");
    extern void create_sdl_hooks(bytehook_hook_all_t);
    extern void create_sdl_dlopen_hooks(bytehook_hook_all_t);
    const char* generation=getenv("SPUDZWARE_NATIVE_GENERATION");
    const bool diagnostics=spudzware_trace_is_quest();
    if(generation&&strcmp(generation,"ANDROID_LWJGL34")==0&&!(diagnostics&&spudzware_trace_profile()==3)){create_sdl_hooks(bytehook_hook_all_p);create_sdl_dlopen_hooks(bytehook_hook_all_p);}
    if(diagnostics&&spudzware_trace_profile()==2){LOGI("Development isolation: exit/_exit/_Exit hooks omitted; allocator probe and native output remain active");return;}
    bytehook_stub_t stub_exit = bytehook_hook_all_p(NULL, "exit", &custom_exit, NULL, NULL);
    LOGI("Successfully initialized exit hook, stub: %p", stub_exit);
    if(spudzware_exit_observer_enabled()){bytehook_hook_all_p(NULL,"_exit",&custom__exit,NULL,NULL);bytehook_hook_all_p(NULL,"_Exit",&custom__Exit,NULL,NULL);}
    // Only apply chmod hooks on devices where the game directory is in games/PojavLauncher
    // which is below API 29
    if(android_get_device_api_level() < 29) {
        create_chmod_hooks(bytehook_hook_all_p);
    }
}

static bool init_hooks() {
    void* bytehook_handle = dlopen("libbytehook.so", RTLD_NOW);
    if(bytehook_handle == NULL) {
        goto dlerror;
    }

    bytehook_hook_all_t bytehook_hook_all_p;
    int (*bytehook_init_p)(int mode, bool debug);

    bytehook_hook_all_p = dlsym(bytehook_handle, "bytehook_hook_all");
    bytehook_init_p = dlsym(bytehook_handle, "bytehook_init");

    if(bytehook_hook_all_p == NULL || bytehook_init_p == NULL) {
        goto dlerror;
    }
    int bhook_status = bytehook_init_p(BYTEHOOK_MODE_AUTOMATIC, false);
    if(bhook_status == BYTEHOOK_STATUS_CODE_OK) {
        create_hooks(bytehook_hook_all_p);
        return true;
    } else {
        LOGE("bytehook_init failed (%i)", bhook_status);
        dlclose(bytehook_handle);
        return false;
    }

    dlerror:
    if(bytehook_handle != NULL) dlclose(bytehook_handle);
    LOGE("Failed to load hook library: %s", dlerror());
    return false;
}

JNIEXPORT void JNICALL
Java_net_kdt_pojavlaunch_utils_JREUtils_initializeHooks(JNIEnv *env, jclass clazz) {
    bool hooks_ready = init_hooks();
    if(!hooks_ready) {
        LOGE("Failed to initialize native hooks!");
        if(spudzware_exit_observer_enabled()){
            (*env)->ThrowNew(env,(*env)->FindClass(env,"java/io/IOException"),"Quest JVM exit observer could not be initialized.");
            return;
        }
    }
    // Always register atexit, because that's what we will call our exit from.
    // We only use the hook to capture the exit code.
    if(!spudzware_exit_observer_enabled())atexit(custom_atexit);
}
