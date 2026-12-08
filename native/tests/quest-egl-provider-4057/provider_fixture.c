#define _GNU_SOURCE
#include <assert.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <dlfcn.h>
#include <EGL/egl.h>
#include <GLES3/gl3.h>
static int logs,loads,fallback,throws;static const char* module="libmobileglues.so";static const char* missing="";static int loadFail,angleValue;
static void* fake_dlopen(const char*,int);static void* fake_dlsym(void*,const char*);static int fake_dlclose(void*);static int fake_dladdr(const void*,Dl_info*);
#define dlopen fake_dlopen
#define dlsym fake_dlsym
#define dlclose fake_dlclose
#define dladdr fake_dladdr
#include "egl_provider_test.c"
#include "egl_loader.c"
void spudzware_runtime_detail(const char* event,int code,const char* detail,const char* origin){logs++;printf("%s result=%d %s\n",event,code,detail);(void)origin;}
static void stub(void){}
static __eglMustCastToProperFunctionPointerType proc(const char* name){return !strcmp(name,missing)?NULL:(void*)stub;}
static int angle(void){return angleValue;}
static EGLContext ctx(void){return (EGLContext)3;}
static EGLDisplay display(void){return (EGLDisplay)2;}
static EGLBoolean attrib(EGLDisplay d,EGLConfig c,EGLint a,EGLint* v){(void)d;(void)c;*v=a==EGL_CONFIG_ID?4:8;return EGL_TRUE;}
static EGLBoolean query(EGLDisplay d,EGLContext c,EGLint a,EGLint* v){(void)d;(void)c;*v=a==EGL_CONTEXT_CLIENT_TYPE?EGL_OPENGL_ES_API:3;return EGL_TRUE;}
static EGLBoolean surface(EGLDisplay d,EGLSurface s,EGLint a,EGLint* v){(void)d;(void)s;(void)a;*v=1;return EGL_TRUE;}
static const char* string(EGLDisplay d,EGLint a){(void)d;(void)a;return "EGL_TEST_extension";}
static const GLubyte* glstring(GLenum a){(void)a;return (const GLubyte*)"GLES_TEST_extension";}
static void integer(GLenum a,GLint* v){(void)a;*v=0;}
static void* fake_dlopen(const char* p,int flags){(void)p;(void)flags;loads++;return loadFail?NULL:(void*)1;}
static int fake_dlclose(void* p){(void)p;return 0;}
static int fake_dladdr(const void* p,Dl_info* i){(void)p;i->dli_fname=module;return 1;}
static void* fake_dlsym(void* p,const char* n){(void)p;
 if(!strcmp(n,"eglGetProcAddress"))return proc;if(!strcmp(n,"mg_angle_in_use"))return angle;
 if(!strcmp(n,"eglGetCurrentContext"))return ctx;if(!strcmp(n,"eglGetCurrentDisplay"))return display;
 if(!strcmp(n,"eglGetConfigAttrib"))return attrib;if(!strcmp(n,"eglQueryContext"))return query;if(!strcmp(n,"eglQuerySurface"))return surface;
 if(!strcmp(n,"eglQueryString"))return string;if(!strcmp(n,"glGetString"))return glstring;if(!strcmp(n,"glGetIntegerv"))return integer;return NULL;
}
void* loader_dlopen(char* a,char* b,int f){(void)a;(void)b;(void)f;fallback++;return (void*)1;}
static jclass find(JNIEnv* e,const char* n){(void)e;(void)n;return (jclass)1;}
static jint throw(JNIEnv* e,jclass c,const char* text){(void)e;(void)c;(void)text;throws++;return 0;}
int main(int argc,char** argv){
 assert(argc==2);const char* mode=argv[1];setenv("SPUDZWARE_QUEST_EGL_PBUFFER","1",1);setenv("POJAVEXEC_EGL","/managed/libmobileglues.so",1);
 if(!strcmp(mode,"default")){assert(!spudzware_egl_provider_mode());spudzware_egl_provider_sample();assert(!logs&&!loads);assert(dlsym_EGL());assert(fallback==1);}
 else if(!strcmp(mode,"wrong-platform")){setenv("SPUDZWARE_QUEST_EGL_PROVIDER_TEST","mobileglues",1);setenv("SPUDZWARE_QUEST_EGL_PBUFFER","0",1);assert(!spudzware_egl_provider_mode());assert(dlsym_EGL());assert(fallback==1);}
 else{
  setenv("SPUDZWARE_QUEST_EGL_PROVIDER_TEST",!strcmp(mode,"system")?"system":"mobileglues",1);
  if(!strcmp(mode,"system"))module="libEGL.so";
  if(!strcmp(mode,"missing-library"))loadFail=1;
  if(!strcmp(mode,"wrong-origin"))module="libEGL.so";
  if(!strcmp(mode,"missing-pointer"))missing="eglQuerySurface";
  bool good=dlsym_EGL();assert(!fallback);
  if(loadFail||!strcmp(mode,"wrong-origin")||!strcmp(mode,"missing-pointer")){assert(!good);}
  else{assert(good);spudzware_egl_provider_created((void*)2,(void*)4,(void*)3,(void*)9);spudzware_egl_provider_current((void*)2,(void*)5,(void*)3,1);spudzware_egl_provider_current((void*)2,NULL,NULL,1);assert(logs>=25);
   struct JNINativeInterface table={0};table.FindClass=find;table.ThrowNew=throw;JNIEnv env=&table;
   angleValue=!strcmp(mode,"angle");Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_validateQuestEglProvider(&env,NULL);assert(throws==angleValue);
  }
 }
 puts("production EGL provider fixture PASS");return 0;
}
