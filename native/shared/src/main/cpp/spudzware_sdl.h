#pragma once
#include <jni.h>
#include <dlfcn.h>
#include "pojav/utils.h"
#define DECL_DLSYM(name) typedef __typeof__(name)* name##_t; static name##_t name##_p;
#define SET_DLSYM_PTR(handle,name) name##_p=(name##_t)dlsym(handle,#name)
#define TRY_ATTACH_ENV(name,vm,message,failure) JNIEnv* name=get_attached_env(vm); if(name==NULL){ failure; }
#define NOTIF_TYPE_SDL 0
#define ACTION_INIT_LAUNCHER_INTEGRATION 0
bool notifyLauncher(JNIEnv* env,int type,const int* actions,int length);
void sdlBridgeSetPrimaryWindow(void* window);
bool spudzware_sdl_key(int key,int scan,int action,int modifiers);
bool spudzware_sdl_cursor(float x,float y);
bool spudzware_sdl_mouse(int button,int action);
bool spudzware_sdl_scroll(double x,double y);
bool spudzware_sdl_char(unsigned short character);
