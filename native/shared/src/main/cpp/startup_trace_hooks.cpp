#include "startup_trace.h"
#include <bytehook.h>
#include <android/log.h>
#include <jni.h>
#include <cerrno>
#include <cstdio>
#include <cstdlib>
#include <cstring>

namespace {
thread_local unsigned depth=0;
struct Guard{bool outer;Guard():outer(depth++==0&&spudzware_trace_active()){}~Guard(){depth--;}};
bool allowed(const char* path,void*){
 const char* name=strrchr(path,'/');name=name?name+1:path;
 const char* names[]={"libjli.so","libjvm.so","libjava.so","libverify.so","libnet.so","libnio.so","libzip.so","libjimage.so","libawt.so","libawt_headless.so","libfontmanager.so","libfreetype.so","libpojavexec.so","libexithook.so","libspudzware_quest.so","libspudzware_openxr.so","libvloader.so","libmobileglues.so","libopenal.so","libSDL3.so","libc++_shared.so"};
 for(const char* value:names)if(!strcmp(name,value))return true;return false;
}
void* trace_malloc(size_t size){Guard guard;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();void* value=BYTEHOOK_CALL_PREV(trace_malloc,size);int error=errno;if(guard.outer)spudzware_trace_allocation(value,size,caller);BYTEHOOK_POP_STACK();errno=error;return value;}
void* trace_calloc(size_t count,size_t size){Guard guard;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();void* value=BYTEHOOK_CALL_PREV(trace_calloc,count,size);int error=errno;if(guard.outer)spudzware_trace_allocation(value,size&&count>SIZE_MAX/size?SIZE_MAX:count*size,caller);BYTEHOOK_POP_STACK();errno=error;return value;}
void trace_free(void* pointer){Guard guard;int error=errno;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();int slot=guard.outer?spudzware_trace_before("free",pointer,0,caller):-1;errno=error;BYTEHOOK_CALL_PREV(trace_free,pointer);error=errno;if(guard.outer)spudzware_trace_after(slot,pointer);BYTEHOOK_POP_STACK();errno=error;}
void* trace_realloc(void* pointer,size_t size){Guard guard;int error=errno;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();int slot=guard.outer?spudzware_trace_before("realloc",pointer,size,caller):-1;errno=error;void* value=BYTEHOOK_CALL_PREV(trace_realloc,pointer,size);error=errno;if(guard.outer){spudzware_trace_after(slot,value||size==0?pointer:nullptr);if(value)spudzware_trace_allocation(value,size,caller);}BYTEHOOK_POP_STACK();errno=error;return value;}
size_t trace_usable(const void* pointer){Guard guard;int error=errno;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();int slot=guard.outer?spudzware_trace_before("malloc_usable_size",pointer,0,caller):-1;errno=error;size_t value=BYTEHOOK_CALL_PREV(trace_usable,pointer);error=errno;if(guard.outer)spudzware_trace_after(slot,nullptr);BYTEHOOK_POP_STACK();errno=error;return value;}
char* trace_strdup(const char* text){Guard guard;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();char* value=BYTEHOOK_CALL_PREV(trace_strdup,text);int error=errno;if(guard.outer)spudzware_trace_allocation(value,0,caller);BYTEHOOK_POP_STACK();errno=error;return value;}
char* trace_strndup(const char* text,size_t size){Guard guard;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();char* value=BYTEHOOK_CALL_PREV(trace_strndup,text,size);int error=errno;if(guard.outer)spudzware_trace_allocation(value,0,caller);BYTEHOOK_POP_STACK();errno=error;return value;}
void* trace_memalign(size_t align,size_t size){Guard guard;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();void* value=BYTEHOOK_CALL_PREV(trace_memalign,align,size);int error=errno;if(guard.outer)spudzware_trace_allocation(value,size,caller);BYTEHOOK_POP_STACK();errno=error;return value;}
void* trace_aligned(size_t align,size_t size){Guard guard;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();void* value=BYTEHOOK_CALL_PREV(trace_aligned,align,size);int error=errno;if(guard.outer)spudzware_trace_allocation(value,size,caller);BYTEHOOK_POP_STACK();errno=error;return value;}
int trace_posix(void** output,size_t align,size_t size){Guard guard;uintptr_t caller=(uintptr_t)BYTEHOOK_RETURN_ADDRESS();int result=BYTEHOOK_CALL_PREV(trace_posix,output,align,size);int error=errno;if(guard.outer&&!result)spudzware_trace_allocation(*output,size,caller);BYTEHOOK_POP_STACK();errno=error;return result;}
void hooked(bytehook_stub_t,int status,const char* caller,const char* symbol,void*,void*,void*){
 if(status!=BYTEHOOK_STATUS_CODE_ORIG_ADDR)__android_log_print(status==BYTEHOOK_STATUS_CODE_OK?ANDROID_LOG_INFO:ANDROID_LOG_WARN,"SPUDZWARE-ALLOCATOR-HOOK","symbol=%s caller=%s status=%d",symbol,caller?caller:"pending",status);
}
}
extern "C" int spudzware_trace_install(){
 if(spudzware_trace_profile()==4)return 0;
 int status=bytehook_init(BYTEHOOK_MODE_AUTOMATIC,false);if(status!=BYTEHOOK_STATUS_CODE_OK)return status;
 struct Hook{const char* name;void* proxy;};const Hook hooks[]={{"malloc",(void*)trace_malloc},{"calloc",(void*)trace_calloc},{"free",(void*)trace_free},{"realloc",(void*)trace_realloc},{"malloc_usable_size",(void*)trace_usable},{"strdup",(void*)trace_strdup},{"strndup",(void*)trace_strndup},{"memalign",(void*)trace_memalign},{"aligned_alloc",(void*)trace_aligned},{"posix_memalign",(void*)trace_posix}};
 for(const auto& hook:hooks)if(!bytehook_hook_partial(allowed,nullptr,nullptr,hook.name,hook.proxy,hooked,nullptr))return -1;
 return 0;
}
extern "C" JNIEXPORT jint JNICALL Java_net_spudzware_nativecore_runtime_QuestNativeDiagnostics_nativePrepare(JNIEnv* env,jclass,jstring directory,jint profile){
 const char* path=env->GetStringUTFChars(directory,nullptr);if(!path)return ENOMEM;int result=profile<0||profile>4?EINVAL:spudzware_trace_open(path,profile);env->ReleaseStringUTFChars(directory,path);
 if(!result)result=spudzware_trace_install();if(result)spudzware_trace_stop();return result;
}
