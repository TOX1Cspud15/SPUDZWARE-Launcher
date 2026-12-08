/* Production C exit hooks, host ByteHook API shim; NOT an Android TLS/device test. */
#include <stdbool.h>
#include <stdlib.h>
#include <unistd.h>
#include <sys/wait.h>
#include <assert.h>
static int pops=0,expected=1;static bool quest=true;static void* selected;
int android_get_device_api_level(void){return 34;}
#include "../../shared/src/main/cpp/pojav/native_hooks/exit_hook.c"
int bytehook_get_mode(void){return BYTEHOOK_MODE_AUTOMATIC;}
void bytehook_pop_stack(void* ignored){(void)ignored;pops++;}
void* bytehook_get_prev_func(void* ignored){(void)ignored;return selected;}
bool spudzware_exit_observer_enabled(void){return quest;}
void spudzware_observe_exit_method(int code,const char* method){(void)code;(void)method;}
int __android_log_print(int priority,const char* tag,const char* format,...){(void)priority;(void)tag;(void)format;return 0;}
static void final(int code){_exit(code==127&&pops==expected?0:125);}
static void other_proxy(int code){if(pops!=0)_exit(124);pops++;final(code);}
int main(void){final_exit=final;final__exit=final;final__Exit=final;
 for(int mode=0;mode<5;mode++){pops=0;quest=mode!=4;expected=mode==4?0:1;selected=mode==3?(void*)other_proxy:(void*)final;pid_t pid=fork();assert(pid>=0);if(!pid){if(mode==1)custom__exit(127);else if(mode==2)custom__Exit(127);else custom_exit(127);_exit(126);}int status=0;assert(waitpid(pid,&status,0)==pid&&WIFEXITED(status)&&WEXITSTATUS(status)==0);}return 0;}
