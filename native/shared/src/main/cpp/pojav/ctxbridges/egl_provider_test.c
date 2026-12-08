/* Quest 4057: opt-in provider/lifecycle witnesses. No image reads or GPU waits. */
#define _GNU_SOURCE
#include "egl_provider_test.h"
#include "../../java_output_capture.h"
#include <jni.h>
#include <GLES3/gl3.h>
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <sys/syscall.h>
#include <pthread.h>
#include <stdatomic.h>

int spudzware_egl_provider_mode(void){
 const char* offscreen=getenv("SPUDZWARE_QUEST_EGL_PBUFFER"),*v=getenv("SPUDZWARE_QUEST_EGL_PROVIDER_TEST");
 if(!offscreen||strcmp(offscreen,"1")||!v)return 0;
 return !strcmp(v,"system")?1:!strcmp(v,"mobileglues")?2:0;
}
void spudzware_egl_provider_note(const char* event,int code,const char* message){
 if(!spudzware_egl_provider_mode())return;
 char detail[900];snprintf(detail,sizeof(detail),"arm=%s pid=%d tid=%ld %s",spudzware_egl_provider_mode()==2?"MOBILEGLUES_EGL":"SYSTEM_EGL",getpid(),syscall(SYS_gettid),message);
 spudzware_runtime_detail(event,code,detail,"quest_egl_provider_test");
}
bool spudzware_egl_provider_origin(const char* api,void* fn){
 if(!spudzware_egl_provider_mode())return true;
 Dl_info info={0};const char* name="unresolved";if(fn&&dladdr(fn,&info)&&info.dli_fname){name=strrchr(info.dli_fname,'/');name=name?name+1:info.dli_fname;}
 bool core=!strcmp(api,"eglCreateContext")||!strcmp(api,"eglMakeCurrent");
 bool ok=fn&&(spudzware_egl_provider_mode()!=2||!core||!strcmp(name,"libmobileglues.so"));
 char text[200];snprintf(text,sizeof(text),"api=%s module=%s resolved=%s accepted=%s",api,name,fn?"true":"false",ok?"true":"false");
 spudzware_egl_provider_note("EGL_PROVIDER_ROUTE",ok?0:-1,text);return ok;
}
static void* driverEgl;
static pthread_once_t driverOnce=PTHREAD_ONCE_INIT;
static void load_driver_egl(void){driverEgl=dlopen("libEGL.so",RTLD_NOW|RTLD_LOCAL);}
static void* driver_egl(void){pthread_once(&driverOnce,load_driver_egl);return driverEgl;}
static void chunks(const char* name,const char* value){
 if(!value){spudzware_egl_provider_note(name,-1,"unavailable");return;}
 size_t length=strnlen(value,32769);if(length>32768){spudzware_egl_provider_note(name,-1,"inventory_exceeds_32768_bytes");return;}
 for(size_t start=0;start<length;start+=500){char text[600];snprintf(text,sizeof(text),"part=%zu bytes=%zu data=%.*s",start/500,length,(int)((length-start)>500?500:length-start),value+start);spudzware_egl_provider_note(name,0,text);}
}
static void inventory(EGLDisplay display){
 static atomic_flag done=ATOMIC_FLAG_INIT;if(atomic_flag_test_and_set(&done))return;void* e=driver_egl(),*g=dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL);if(!e||!g)return;
 const char*(*query)(EGLDisplay,EGLint)=dlsym(e,"eglQueryString");
 const GLubyte*(*get)(GLenum)=dlsym(g,"glGetString");
 if(query){chunks("EGL_PROVIDER_EGL_VERSION",query(display,EGL_VERSION));chunks("EGL_PROVIDER_EGL_EXTENSIONS",query(display,EGL_EXTENSIONS));}
 if(get){chunks("EGL_PROVIDER_GLES_VERSION",(const char*)get(GL_VERSION));chunks("EGL_PROVIDER_GLES_EXTENSIONS",(const char*)get(GL_EXTENSIONS));}
 dlclose(g);
}
void spudzware_egl_provider_created(EGLDisplay d,EGLConfig config,EGLContext context,EGLContext share){
 if(!spudzware_egl_provider_mode())return;void* e=driver_egl();
 EGLBoolean(*attribute)(EGLDisplay,EGLConfig,EGLint,EGLint*)=e?dlsym(e,"eglGetConfigAttrib"):NULL;
 EGLBoolean(*query)(EGLDisplay,EGLContext,EGLint,EGLint*)=e?dlsym(e,"eglQueryContext"):NULL;
 EGLint id=-1,version=-1,api=-1,r=-1,g=-1,b=-1,a=-1,depth=-1;
 if(attribute){attribute(d,config,EGL_CONFIG_ID,&id);attribute(d,config,EGL_RED_SIZE,&r);attribute(d,config,EGL_GREEN_SIZE,&g);attribute(d,config,EGL_BLUE_SIZE,&b);attribute(d,config,EGL_ALPHA_SIZE,&a);attribute(d,config,EGL_DEPTH_SIZE,&depth);}
 if(query&&context){query(d,context,EGL_CONTEXT_CLIENT_VERSION,&version);query(d,context,EGL_CONTEXT_CLIENT_TYPE,&api);}
 char text[400];snprintf(text,sizeof(text),"display=%p config=%p configId=%d context=%p share=%p clientVersion=%d clientApi=%d rgba=%d,%d,%d,%d depth=%d",d,config,id,context,share,version,api,r,g,b,a,depth);
 spudzware_egl_provider_note("EGL_PROVIDER_CONTEXT_CREATED",context?0:-1,text);
}
void spudzware_egl_provider_sample(void){
 if(!spudzware_egl_provider_mode())return;void* e=driver_egl(),*g=dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL);
 void* mg=dlopen("libmobileglues.so",RTLD_NOW|RTLD_LOCAL|RTLD_NOLOAD);if(!e||!g||!mg)return;
 EGLContext(*dc)(void)=dlsym(e,"eglGetCurrentContext"),(*mc)(void)=dlsym(mg,"eglGetCurrentContext");
 EGLDisplay(*dd)(void)=dlsym(e,"eglGetCurrentDisplay"),(*md)(void)=dlsym(mg,"eglGetCurrentDisplay");
 void(*di)(GLenum,GLint*)=dlsym(g,"glGetIntegerv"),(*mi)(GLenum,GLint*)=dlsym(mg,"glGetIntegerv");
 if(dc&&mc&&dd&&md&&di&&mi){GLint dr=-1,dw=-1,mr=-1,mw=-1;di(GL_READ_FRAMEBUFFER_BINDING,&dr);di(GL_DRAW_FRAMEBUFFER_BINDING,&dw);mi(GL_READ_FRAMEBUFFER_BINDING,&mr);mi(GL_DRAW_FRAMEBUFFER_BINDING,&mw);
  char text[500];snprintf(text,sizeof(text),"driverContext=%p providerContext=%p driverDisplay=%p providerDisplay=%p driverFbo=%d,%d providerFbo=%d,%d valuesArePublicQueries_notPrivateContextRecord=true",dc(),mc(),dd(),md(),dr,dw,mr,mw);spudzware_egl_provider_note("EGL_PROVIDER_STATE",0,text);}
 dlclose(mg);dlclose(g);
}
void spudzware_egl_provider_current(EGLDisplay display,EGLSurface surface,EGLContext context,int succeeded){
 if(!spudzware_egl_provider_mode())return;char text[300];EGLint w=-1,h=-1;void* e=driver_egl();EGLBoolean(*query)(EGLDisplay,EGLSurface,EGLint,EGLint*)=e?dlsym(e,"eglQuerySurface"):NULL;
 if(query&&surface){query(display,surface,EGL_WIDTH,&w);query(display,surface,EGL_HEIGHT,&h);}
 snprintf(text,sizeof(text),"display=%p context=%p drawReadSurface=%p pbufferSize=%d,%d success=%s",display,context,surface,w,h,succeeded?"true":"false");spudzware_egl_provider_note("EGL_PROVIDER_MAKE_CURRENT",succeeded?0:-1,text);
 if(succeeded&&context){inventory(display);spudzware_egl_provider_sample();}
}
JNIEXPORT void JNICALL Java_net_spudzware_nativecore_runtime_RuntimeNativeBridge_validateQuestEglProvider(JNIEnv* env,jclass type){
 (void)type;if(!spudzware_egl_provider_mode())return;
 void* mg=dlopen("libmobileglues.so",RTLD_NOW|RTLD_LOCAL|RTLD_NOLOAD);int(*angle)(void)=mg?dlsym(mg,"mg_angle_in_use"):NULL;
 if(!angle||angle()){spudzware_egl_provider_note("EGL_PROVIDER_TEST_REJECTED",-1,"Require the loaded MobileGlues provider with ANGLE disabled; configuration preserved");(*env)->ThrowNew(env,(*env)->FindClass(env,"java/io/IOException"),"EGL provider test requires the existing system-GLES MobileGlues backend (ANGLE off)");}
 else spudzware_egl_provider_note("EGL_PROVIDER_BACKEND",0,"ANGLE=false; provider binary unchanged; no image readback or added completion wait");
 if(mg)dlclose(mg);
}
