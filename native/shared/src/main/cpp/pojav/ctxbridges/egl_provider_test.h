#pragma once
#include <stdbool.h>
#include <EGL/egl.h>
#ifdef SPUDZWARE_QUEST_EGL_PROVIDER_TEST
int spudzware_egl_provider_mode(void);
bool spudzware_egl_provider_origin(const char*,void*);
void spudzware_egl_provider_note(const char*,int,const char*);
void spudzware_egl_provider_created(EGLDisplay,EGLConfig,EGLContext,EGLContext);
void spudzware_egl_provider_current(EGLDisplay,EGLSurface,EGLContext,int);
void spudzware_egl_provider_sample(void);
#else
static inline int spudzware_egl_provider_mode(void){return 0;}
static inline bool spudzware_egl_provider_origin(const char* a,void* b){(void)a;(void)b;return true;}
static inline void spudzware_egl_provider_note(const char*a,int b,const char*c){(void)a;(void)b;(void)c;}
static inline void spudzware_egl_provider_created(EGLDisplay a,EGLConfig b,EGLContext c,EGLContext d){(void)a;(void)b;(void)c;(void)d;}
static inline void spudzware_egl_provider_current(EGLDisplay a,EGLSurface b,EGLContext c,int d){(void)a;(void)b;(void)c;(void)d;}
static inline void spudzware_egl_provider_sample(void){}
#endif
