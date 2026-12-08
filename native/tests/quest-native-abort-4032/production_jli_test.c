/* HOST fixture includes the production jre_launcher.c, not a rewritten launch.
 * Android log is stubbed. It is NOT an Android/Quest acceptance test. */
#include <assert.h>
#include <fcntl.h>
#include <sys/syscall.h>
#include <sys/stat.h>
#include "pojav/jre_launcher.c"
static int evidence_fd;
static void platform_abort(int signal){(void)signal;static const char evidence[]="ORIGINAL_PLATFORM_HANDLER_CALLED\n";write(evidence_fd,evidence,sizeof(evidence)-1);}
int __android_log_print(int priority,const char* tag,const char* format,...){(void)priority;(void)tag;(void)format;return 0;}
int __android_log_write(int priority,const char* tag,const char* text){(void)priority;(void)tag;(void)text;return 0;}
char** convert_to_char_array(JNIEnv* env,jobjectArray args){(void)env;(void)args;return NULL;}
void free_char_array(JNIEnv* env,jobjectArray args,const char** values){(void)env;(void)args;(void)values;}
_Noreturn void nominal_exit(int code,bool is_signal){(void)code;(void)is_signal;assert(!"Quest must never enter the legacy abort waiter");_Exit(99);}
static void sink(const char* tag,const char* text){(void)tag;if(strstr(text,"JLI_LAUNCH_ENTER")){struct sigaction action;assert(!sigaction(SIGABRT,NULL,&action));assert(action.sa_handler==platform_abort);static const char evidence[]="PLATFORM_HANDLER_RETAINED_BEFORE_REAL_JLI_CALL\n";assert(write(evidence_fd,evidence,sizeof(evidence)-1)==sizeof(evidence)-1);}}
int main(int count,char** values){assert(count==4);_Static_assert(sizeof(void*)==8,"Fixture requires 64-bit pointers");char log[4096],journal[4096],evidence[4096];snprintf(log,sizeof(log),"%s/runtime.log",values[1]);snprintf(journal,sizeof(journal),"%s/native-exit.json",values[1]);snprintf(evidence,sizeof(evidence),"%s/platform-handler.txt",values[1]);int file=open(log,O_WRONLY|O_CREAT|O_TRUNC,0600);assert(file>=0);close(file);evidence_fd=open(evidence,O_WRONLY|O_CREAT|O_APPEND,0600);assert(evidence_fd>=0);assert(!spudzware_capture_start(log,journal,NULL,0,sink));setenv("SPUDZWARE_JLI_LIBRARY",values[2],1);struct sigaction action={0};action.sa_handler=platform_abort;sigemptyset(&action.sa_mask);assert(!sigaction(SIGABRT,&action,NULL));
 char** args=spudzware_jli_argv_allocate(63);assert(args&&args[63]==NULL);for(int i=0;i<63;i++){char value[256];snprintf(value,sizeof(value),i==0?"java":"-Dspudzware.fixture.%d=literal-[x](y)$",i);assert(spudzware_jli_argv_set(args,63,i,value));}
 if(!strcmp(values[3],"real-invalid-option")){free(args[1]);args[1]=strdup("-XX:SPUDZWARE_THIS_OPTION_DOES_NOT_EXIST=1");}
 bool entered=false;int code=launchJVM(63,args,&entered);assert(entered);spudzware_jli_argv_free(args,63);assert(spudzware_capture_drain(1000));return code;
}
