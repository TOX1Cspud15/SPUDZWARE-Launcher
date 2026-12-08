#include "java_output_capture.h"
#include <dlfcn.h>
#include <unistd.h>
#include <sys/wait.h>
#include <cassert>
#include <string>
static void sink(const char*,const char*){}
int main(int argc,char** argv){
 assert(argc==3);std::string dir=argv[1],mode=argv[2];
 assert(spudzware_capture_start((dir+"/runtime.log").c_str(),(dir+"/native-exit.json").c_str(),nullptr,0,sink)==0);
 void* panel=dlopen("libspudzware_quest.so",RTLD_NOW|RTLD_LOCAL);assert(panel);
 auto calls=reinterpret_cast<int(*)()>(dlsym(panel,"shutdown_calls"));assert(calls);
 if(mode=="fork"){
  pid_t child=fork();assert(child>=0);if(child==0){spudzware_observe_exit_method(127,"exit");_exit(127);}int status=0;waitpid(child,&status,0);assert(WEXITSTATUS(status)==127);assert(calls()==0);
 }
 if(mode=="immediate"){
  spudzware_observe_exit_method(1,"_Exit");assert(calls()==0);_exit(0);
 }
 spudzware_observe_exit_method(-1,"exit");assert(calls()==1);
 spudzware_observe_exit_method(-1,"exit");assert(calls()==1);
 // The shared-library destructor asserts the worker stopped before normal exit.
 return 0;
}
