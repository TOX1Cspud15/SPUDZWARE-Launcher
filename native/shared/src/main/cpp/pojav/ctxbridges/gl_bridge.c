#include <EGL/egl.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <string.h>
#include <malloc.h>
#include <stdlib.h>
#include <dlfcn.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <time.h>
#include <unistd.h>
#include "../../java_output_capture.h"
#include <environ/environ.h>
#include "gl_bridge.h"
#include "egl_loader.h"
#include "egl_provider_test.h"

#define TAG __FILE_NAME__
#include <log.h>

//
// Created by maks on 17.09.2022.
//

static __thread gl_render_window_t* currentBundle;
static EGLDisplay g_EglDisplay;

// Quest 4048: GLFW supplies a context, while Vivecraft/OpenXR owns presentation.
// Never couple its render loop to an Android window BufferQueue hidden during VR.
// Phone/SDL paths do not enable this setting. No OpenXR result is fabricated.
static atomic_bool questPbuffer;
static atomic_ullong bridgeStarted, bridgeCompleted, bridgeStartedAt, bridgeDuration;
static atomic_uintptr_t bridgeDisplay, bridgeContext, bridgeSurface;
static atomic_int bridgeError;
static atomic_bool bridgeInSwap, bridgeOffscreen;
static unsigned long long monotonic_ms(void) {
    struct timespec now; clock_gettime(CLOCK_MONOTONIC,&now);
    return (unsigned long long)now.tv_sec*1000+now.tv_nsec/1000000;
}
void spudzware_egl_snapshot(char* output,size_t length) {
    bool busy=atomic_load(&bridgeInSwap);unsigned long long started=atomic_load(&bridgeStartedAt);
    snprintf(output,length,"{\"mode\":\"%s\",\"swapStarted\":%llu,\"swapCompleted\":%llu,\"swapInFlight\":%s,\"durationMs\":%llu,\"lastEglError\":%d,\"display\":\"%p\",\"context\":\"%p\",\"surface\":\"%p\",\"physicalVisibilityVerified\":false}",
        atomic_load(&bridgeOffscreen)?"QUEST_PBUFFER":"ANDROID_WINDOW_OR_NOT_INITIALIZED",
        atomic_load(&bridgeStarted),atomic_load(&bridgeCompleted),busy?"true":"false",
        busy?monotonic_ms()-started:atomic_load(&bridgeDuration),atomic_load(&bridgeError),
        (void*)atomic_load(&bridgeDisplay),(void*)atomic_load(&bridgeContext),(void*)atomic_load(&bridgeSurface));
}
static void bridge_event(const char* type,int code,const char* detail) {
    if(questPbuffer)spudzware_runtime_detail(type,code,detail,"quest_glfw_egl");
}

bool gl_init() {
    const char* mode=getenv("SPUDZWARE_QUEST_EGL_PBUFFER");
    questPbuffer=mode&&strcmp(mode,"1")==0;atomic_store(&bridgeOffscreen,questPbuffer);
    bridge_event("EGL_BRIDGE_INIT",0,"owner=MINECRAFT_GLFW; presentation=VIVECRAFT_OPENXR; surface=PBUFFER");
    if(!dlsym_EGL()) return false;
    g_EglDisplay = eglGetDisplay_p(EGL_DEFAULT_DISPLAY);
    if (g_EglDisplay == EGL_NO_DISPLAY) {
        LOGE("%s", "eglGetDisplay_p(EGL_DEFAULT_DISPLAY) returned EGL_NO_DISPLAY");
        return false;
    }
    if (eglInitialize_p(g_EglDisplay, 0, 0) != EGL_TRUE) {
        LOGE("eglInitialize_p() failed: %04x", eglGetError_p());
        return false;
    }
    atomic_store(&bridgeDisplay,(uintptr_t)g_EglDisplay);
    return true;
}

gl_render_window_t* gl_get_current() {
    return currentBundle;
}

static void gl4esi_get_display_dimensions(int* width, int* height) {
    if(currentBundle == NULL) goto zero;
    EGLSurface surface = currentBundle->surface;
    // Fetch dimensions from the EGL surface - the most reliable way
    EGLBoolean result_width = eglQuerySurface_p(g_EglDisplay, surface, EGL_WIDTH, width);
    EGLBoolean result_height = eglQuerySurface_p(g_EglDisplay, surface, EGL_HEIGHT, height);
    if(!result_width || !result_height) goto zero;
    return;

    zero:
    // No idea what to do, but feeding gl4es incorrect or non-initialized dimensions may be
    // a bad idea. Set to zero in case of errors.
    *width = 0;
    *height = 0;
}

gl_render_window_t* gl_init_context(gl_render_window_t *share) {
    gl_render_window_t* bundle = malloc(sizeof(gl_render_window_t));
    memset(bundle, 0, sizeof(gl_render_window_t));
    EGLint egl_attributes[] = { EGL_BLUE_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_RED_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_DEPTH_SIZE, 24, EGL_SURFACE_TYPE, questPbuffer?EGL_PBUFFER_BIT:EGL_WINDOW_BIT|EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, questPbuffer?EGL_OPENGL_ES3_BIT:EGL_OPENGL_ES2_BIT, EGL_NONE };
    EGLint num_configs = 0;

    if (eglChooseConfig_p(g_EglDisplay, egl_attributes, NULL, 0, &num_configs) != EGL_TRUE) {
        LOGE("eglChooseConfig_p() failed: %04x", eglGetError_p());
        free(bundle);
        return NULL;
    }
    if (num_configs == 0) {
        LOGE("%s", "eglChooseConfig_p() found no matching config");
        free(bundle);
        return NULL;
    }

    // Get the first matching config
    eglChooseConfig_p(g_EglDisplay, egl_attributes, &bundle->config, 1, &num_configs);
    eglGetConfigAttrib_p(g_EglDisplay, bundle->config, EGL_NATIVE_VISUAL_ID, &bundle->format);

    {
        EGLBoolean bindResult;
        if (strncmp(getenv("POJAV_RENDERER"), "opengles3_desktopgl", 19) == 0) {
            printf("EGLBridge: Binding to desktop OpenGL\n");
            bindResult = eglBindAPI_p(EGL_OPENGL_API);
        } else {
            printf("EGLBridge: Binding to OpenGL ES\n");
            bindResult = eglBindAPI_p(EGL_OPENGL_ES_API);
        }
        if (!bindResult) printf("EGLBridge: bind failed: %p\n", eglGetError_p());
    }

    int libgl_es = strtol(getenv("LIBGL_ES"), NULL, 0);
    if(libgl_es < 0 || libgl_es > INT16_MAX) libgl_es = 2;
    const EGLint egl_context_attributes[] = { EGL_CONTEXT_CLIENT_VERSION, libgl_es, EGL_NONE };
    bundle->context = eglCreateContext_p(g_EglDisplay, bundle->config, share == NULL ? EGL_NO_CONTEXT : share->context, egl_context_attributes);
    spudzware_egl_provider_created(g_EglDisplay,bundle->config,bundle->context,share?share->context:EGL_NO_CONTEXT);

    if (bundle->context == EGL_NO_CONTEXT) {
        LOGE("eglCreateContext_p() finished with error: %04x", eglGetError_p());
        free(bundle);
        return NULL;
    }
    return bundle;
}

void gl_swap_surface(gl_render_window_t* bundle) {
    if(bundle->nativeSurface != NULL) {
        ANativeWindow_release(bundle->nativeSurface);
    }
    if(bundle->surface != NULL) eglDestroySurface_p(g_EglDisplay, bundle->surface);
    if(bundle->newNativeSurface != NULL && !questPbuffer) {
        LOGI("Switching to new native surface");
        bundle->nativeSurface = bundle->newNativeSurface;
        bundle->newNativeSurface = NULL;
        ANativeWindow_acquire(bundle->nativeSurface);
        ANativeWindow_setBuffersGeometry(bundle->nativeSurface, 0, 0, bundle->format);
        bundle->surface = eglCreateWindowSurface_p(g_EglDisplay, bundle->config, bundle->nativeSurface, NULL);
    }else{
        LOGI("No new native surface, switching to 1x1 pbuffer");
        bundle->nativeSurface = NULL;
        if(questPbuffer)bundle->newNativeSurface = NULL;
        const EGLint pbuffer_attrs[] = {EGL_WIDTH, 1 , EGL_HEIGHT, 1, EGL_NONE};
        bundle->surface = eglCreatePbufferSurface_p(g_EglDisplay, bundle->config, pbuffer_attrs);
    }
    //eglMakeCurrent_p(g_EglDisplay, bundle->surface, bundle->surface, bundle->context);
}

void gl_make_current(gl_render_window_t* bundle) {

    if(bundle == NULL) {
        if(eglMakeCurrent_p(g_EglDisplay, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT)) {
            spudzware_egl_provider_current(g_EglDisplay,EGL_NO_SURFACE,EGL_NO_CONTEXT,1);
            currentBundle = NULL;
        }
        return;
    }
    bool hasSetMainWindow = false;
    if(pojav_environ->mainWindowBundle == NULL) {
        pojav_environ->mainWindowBundle = (basic_render_window_t*)bundle;
        LOGI("Main window bundle is now %p", pojav_environ->mainWindowBundle);
        pojav_environ->mainWindowBundle->newNativeSurface = questPbuffer?NULL:pojav_environ->pojavWindow;
        hasSetMainWindow = true;
    }
    LOGI("Making current, surface=%p, nativeSurface=%p, newNativeSurface=%p", bundle->surface, bundle->nativeSurface, bundle->newNativeSurface);
    if(bundle->surface == NULL) { //it likely will be on the first run
        gl_swap_surface(bundle);
    }
    if(questPbuffer && bundle->surface==EGL_NO_SURFACE) {
        EGLint error=eglGetError_p();atomic_store(&bridgeError,error);
        bridge_event("EGL_PBUFFER_CREATE_FAILED",error,"No offscreen surface; Android window fallback forbidden");
        return;
    }
    if(eglMakeCurrent_p(g_EglDisplay, bundle->surface, bundle->surface, bundle->context)) {
        spudzware_egl_provider_current(g_EglDisplay,bundle->surface,bundle->context,1);
        currentBundle = bundle;
        atomic_store(&bridgeContext,(uintptr_t)bundle->context);atomic_store(&bridgeSurface,(uintptr_t)bundle->surface);
        bridge_event("EGL_CONTEXT_CURRENT",0,"GLES3 pbuffer current; not proof of Minecraft pixels or headset visibility");
    }else {
        if(hasSetMainWindow) {
            pojav_environ->mainWindowBundle->newNativeSurface = NULL;
            gl_swap_surface((gl_render_window_t*)pojav_environ->mainWindowBundle);
            pojav_environ->mainWindowBundle = NULL;
        }
        spudzware_egl_provider_current(g_EglDisplay,bundle->surface,bundle->context,0);
        LOGE("eglMakeCurrent returned with error: %04x", eglGetError_p());
    }

}

extern void spudzware_game_frame(void);
void gl_swap_buffers() {
    if(currentBundle == NULL) return;
    if(questPbuffer) {
        unsigned long long sequence=atomic_fetch_add(&bridgeStarted,1)+1,start=monotonic_ms();
        atomic_store(&bridgeStartedAt,start);atomic_store(&bridgeInSwap,true);
        bool sample=sequence<=4||sequence%600==0;
        if(sample)spudzware_egl_provider_sample();
        if(sample)bridge_event("EGL_PBUFFER_SWAP_BEGIN",0,"owner=MINECRAFT_GLFW; no Android window consumer");
        EGLBoolean result=eglSwapBuffers_p(g_EglDisplay,currentBundle->surface);
        EGLint error=result?EGL_SUCCESS:eglGetError_p();
        atomic_store(&bridgeError,error);atomic_store(&bridgeDuration,monotonic_ms()-start);
        atomic_store(&bridgeInSwap,false);atomic_fetch_add(&bridgeCompleted,1);
        if(sample)bridge_event(result?"EGL_PBUFFER_SWAP_END":"EGL_PBUFFER_SWAP_FAILED",error,"A pbuffer swap is NOT an XR frame or physical visibility evidence");
        // Only observed Vivecraft stereo XR submissions may advance Quest frame state.
        return;
    }
    if(currentBundle->state == STATE_RENDERER_NEW_WINDOW) {
        eglMakeCurrent_p(g_EglDisplay, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT); //detach everything to destroy the old EGLSurface
        gl_swap_surface(currentBundle);
        eglMakeCurrent_p(g_EglDisplay, currentBundle->surface, currentBundle->surface, currentBundle->context);
        currentBundle->state = STATE_RENDERER_ALIVE;
    }
    if(currentBundle->surface != NULL)
        if(eglSwapBuffers_p(g_EglDisplay, currentBundle->surface)) { spudzware_game_frame(); }
        else if(eglGetError_p() == EGL_BAD_SURFACE) {
            eglMakeCurrent_p(g_EglDisplay, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
            currentBundle->newNativeSurface = NULL;
            gl_swap_surface(currentBundle);
            eglMakeCurrent_p(g_EglDisplay, currentBundle->surface, currentBundle->surface, currentBundle->context);
            LOGI("The window has died, awaiting window change");
    }

}

void gl_setup_window() {
    if(questPbuffer)return; // Android pause/surface replacement cannot replace the game context surface.
    if(pojav_environ->mainWindowBundle != NULL) {
        LOGI("Main window bundle is not NULL, changing state");
        pojav_environ->mainWindowBundle->state = STATE_RENDERER_NEW_WINDOW;
        pojav_environ->mainWindowBundle->newNativeSurface = questPbuffer?NULL:pojav_environ->pojavWindow;
    }
}

void gl_swap_interval(int swapInterval) {
    if(pojav_environ->force_vsync) swapInterval = 1;

    eglSwapInterval_p(g_EglDisplay, swapInterval);
}

JNIEXPORT void JNICALL
Java_org_lwjgl_opengl_PojavRendererInit_nativeInitGl4esInternals(JNIEnv *env, jclass clazz,
                                                            jobject function_provider) {
    LOGI("GL4ES internals initializing...");
    jclass funcProviderClass = (*env)->GetObjectClass(env, function_provider);
    jmethodID method_getFunctionAddress = (*env)->GetMethodID(env, funcProviderClass, "getFunctionAddress", "(Ljava/lang/CharSequence;)J");
#define GETSYM(N) ((*env)->CallLongMethod(env, function_provider, method_getFunctionAddress, (*env)->NewStringUTF(env, N)));

    void (*set_getmainfbsize)(void (*new_getMainFBSize)(int* width, int* height)) = (void*)GETSYM("set_getmainfbsize");
    if(set_getmainfbsize != NULL) {
        LOGI("GL4ES internals initialized dimension callback");
        set_getmainfbsize(gl4esi_get_display_dimensions);
    }

#undef GETSYM
}
