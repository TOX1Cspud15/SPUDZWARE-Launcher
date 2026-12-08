/* Included after production gl_bridge.c. Only EGL/Android dependencies are doubled. */
#include <assert.h>
#include <stdio.h>
#include <stdarg.h>
#include "egl_pointers.inc"
static struct pojav_environ_s environment;
struct pojav_environ_s* pojav_environ=&environment;
static int windows,pbuffers,swaps,frames,acquires,releases,config_bits,render_bits;
static bool fail_surface,fail_context,fail_swap;
int __android_log_print(int p,const char* tag,const char* fmt,...){return 0;}
void spudzware_runtime_detail(const char* type,int code,const char* detail,const char* origin){printf("%s %d %s\n",type,code,detail);}
void spudzware_game_frame(void){frames++;}
void ANativeWindow_acquire(ANativeWindow* w){acquires++;}
void ANativeWindow_release(ANativeWindow* w){releases++;}
int32_t ANativeWindow_setBuffersGeometry(ANativeWindow* w,int32_t x,int32_t y,int32_t z){return 0;}
static EGLDisplay display(NativeDisplayType d){return (EGLDisplay)1;}
static EGLBoolean initialize(EGLDisplay d,EGLint*a,EGLint*b){return EGL_TRUE;}
static EGLBoolean choose(EGLDisplay d,const EGLint*a,EGLConfig*c,EGLint size,EGLint*count){for(int i=0;a[i]!=EGL_NONE;i+=2){if(a[i]==EGL_SURFACE_TYPE)config_bits=a[i+1];if(a[i]==EGL_RENDERABLE_TYPE)render_bits=a[i+1];}*count=1;if(c)*c=(EGLConfig)2;return EGL_TRUE;}
static EGLBoolean attrib(EGLDisplay d,EGLConfig c,EGLint a,EGLint*v){*v=1;return EGL_TRUE;}
static EGLBoolean bind(EGLenum e){return EGL_TRUE;}
static EGLContext context(EGLDisplay d,EGLConfig c,EGLContext shared,const EGLint*a){return fail_context?EGL_NO_CONTEXT:(EGLContext)3;}
static EGLSurface window(EGLDisplay d,EGLConfig c,NativeWindowType w,const EGLint*a){windows++;return (EGLSurface)4;}
static EGLSurface pbuffer(EGLDisplay d,EGLConfig c,const EGLint*a){pbuffers++;return fail_surface?EGL_NO_SURFACE:(EGLSurface)5;}
static EGLBoolean current(EGLDisplay d,EGLSurface draw,EGLSurface read,EGLContext c){return c!=EGL_NO_CONTEXT&&draw==EGL_NO_SURFACE?EGL_FALSE:EGL_TRUE;}
static EGLBoolean destroy(EGLDisplay d,EGLSurface s){return EGL_TRUE;}
static EGLBoolean swap(EGLDisplay d,EGLSurface s){swaps++;
#ifdef CHECK_4048_SNAPSHOT
if(s==(EGLSurface)5){char snapshot[1024];spudzware_egl_snapshot(snapshot,sizeof(snapshot));assert(strstr(snapshot,"\"swapInFlight\":true"));assert(strstr(snapshot,"\"physicalVisibilityVerified\":false"));}
#endif
if(getenv("EXPECT_OFFSCREEN")&&s==(EGLSurface)4){fputs("REPRO: Quest render loop entered Android window BufferQueue swap; a hidden consumer can block here.\n",stderr);exit(91);}return fail_swap?EGL_FALSE:EGL_TRUE;}
static EGLint error(void){return EGL_BAD_SURFACE;}
static EGLBoolean query(EGLDisplay d,EGLSurface s,EGLint a,EGLint*v){*v=s==(EGLSurface)5?1:1280;return EGL_TRUE;}
static EGLBoolean interval(EGLDisplay d,EGLint x){return EGL_TRUE;}
bool dlsym_EGL(void){eglGetDisplay_p=display;eglInitialize_p=initialize;eglChooseConfig_p=choose;eglGetConfigAttrib_p=attrib;eglBindAPI_p=bind;eglCreateContext_p=context;eglCreateWindowSurface_p=window;eglCreatePbufferSurface_p=pbuffer;eglMakeCurrent_p=current;eglDestroySurface_p=destroy;eglSwapBuffers_p=swap;eglGetError_p=error;eglQuerySurface_p=query;eglSwapInterval_p=interval;return true;}
int main(int argc,char**argv){
 assert(argc==2);bool quest=strcmp(argv[1],"phone")!=0;
 setenv("POJAV_RENDERER","opengles3",1);setenv("LIBGL_ES","3",1);setenv("SPUDZWARE_QUEST_EGL_PBUFFER",quest?"1":"0",1);if(quest)setenv("EXPECT_OFFSCREEN","1",1);
 environment.pojavWindow=(ANativeWindow*)6;
 fail_surface=!strcmp(argv[1],"quest-surface-failure");fail_context=!strcmp(argv[1],"quest-context-failure");fail_swap=!strcmp(argv[1],"quest-swap-failure");
 assert(gl_init());gl_render_window_t* b=gl_init_context(NULL);
 if(fail_context){assert(!b);assert(swaps==0);puts("controlled context creation failure PASS");return 0;}
 assert(b);gl_make_current(b);
 if(fail_surface){assert(!gl_get_current());assert(windows==0);puts("controlled pbuffer creation failure PASS");return 0;}
 assert(gl_get_current()==b);gl_swap_buffers();
 if(quest){assert(windows==0&&acquires==0&&pbuffers==1);assert(config_bits==EGL_PBUFFER_BIT);assert(render_bits==EGL_OPENGL_ES3_BIT);assert(frames==0);}
 else {assert(windows==1&&acquires==1&&pbuffers==0);assert(frames==1);}
 if(!strcmp(argv[1],"quest-rebind")){
  EGLContext initial=b->context;EGLSurface initial_surface=b->surface;
  for(int i=0;i<50;i++){environment.pojavWindow=i%2?(ANativeWindow*)7:NULL;gl_setup_window();gl_swap_buffers();assert(b->context==initial&&b->surface==initial_surface);}
  assert(windows==0&&pbuffers==1&&releases==0);
 }
 if(fail_swap)assert(frames==0);
#ifdef CHECK_4048_SNAPSHOT
 if(quest){char snapshot[1024];spudzware_egl_snapshot(snapshot,sizeof(snapshot));assert(strstr(snapshot,"\"mode\":\"QUEST_PBUFFER\""));assert(strstr(snapshot,"\"swapInFlight\":false"));assert(atomic_load(&bridgeStarted)==(unsigned long long)swaps);assert(atomic_load(&bridgeCompleted)==(unsigned long long)swaps);assert(atomic_load(&bridgeError)==(fail_swap?EGL_BAD_SURFACE:EGL_SUCCESS));puts(snapshot);}
#endif
 puts("production bridge regression PASS");return 0;
}
