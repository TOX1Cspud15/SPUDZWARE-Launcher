#include "java_output_capture.h"
#include <cassert>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <sys/wait.h>
#include <unistd.h>
static void sink(const char*,const char*){}
int main(int argc,char** argv){assert(argc==2);std::string directory=argv[1],log=directory+"/runtime.log",journal=directory+"/native-exit.json";FILE* file=fopen(log.c_str(),"w");assert(file);fclose(file);assert(spudzware_capture_start(log.c_str(),journal.c_str(),nullptr,0,sink)==0);
 pid_t child=fork();assert(child>=0);if(child==0){spudzware_observe_exit_method(127,"_exit");_exit(127);}int status=0;assert(waitpid(child,&status,0)==child&&WIFEXITED(status)&&WEXITSTATUS(status)==127);assert(access(journal.c_str(),F_OK)!=0);
 puts("HOST FIXTURE: Java/Fabric continues after child127");assert(spudzware_capture_drain(1000));spudzware_runtime_event("MINECRAFT_STARTED",0);spudzware_observe_exit_method(0,"exit");assert(access(journal.c_str(),F_OK)==0);return 0;}
