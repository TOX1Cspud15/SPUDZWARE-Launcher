#pragma once
#include <stdbool.h>
#include <stdlib.h>
#include <string.h>
#include <signal.h>
/* Owned, NULL-terminated argv. JLI and libc may inspect argv[argc]. No credential logging. */
static inline char** spudzware_jli_argv_allocate(int count){return count>0&&count<=4096?(char**)calloc((size_t)count+1,sizeof(char*)):NULL;}
static inline bool spudzware_jli_argv_set(char** values,int count,int index,const char* value){if(!values||!value||index<0||index>=count)return false;values[index]=strdup(value);return values[index]!=NULL;}
static inline void spudzware_jli_argv_free(char** values,int count){if(values){for(int i=0;i<count;i++)free(values[i]);free(values);}}
static inline void spudzware_jli_prepare_signals(bool quest){
 /* ART and the Activity/OpenXR threads are still live in :minecraft. Never erase
  * their handlers. HotSpot's own signal installation/chaining remains responsible
  * for its handlers; a blanket process-wide reset is not a JVM-thread operation. */
 if(quest)return;
 struct sigaction clean;memset(&clean,0,sizeof(clean));
 for(int id=SIGHUP;id<NSIG;id++){clean.sa_handler=id==SIGSEGV?SIG_IGN:SIG_DFL;sigaction(id,&clean,NULL);}
}
