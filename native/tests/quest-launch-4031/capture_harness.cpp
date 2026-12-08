/* Linux/JDK host regression of the exact POSIX capture core. This is not an
 * ARM64/Quest/ByteHook acceptance test. Each fixture owns an isolated process. */
#include "java_output_capture.h"
#include "spudzware_jli_boundary.h"
#include <sys/syscall.h>
#include <cassert>
#include <cstdlib>
#include <cstring>
#include <dlfcn.h>
#include <fcntl.h>
#include <string>
#include <unistd.h>
static int tags;
static void put(int fd,const char* text){size_t length=strlen(text);while(length){ssize_t n=write(fd,text,length);assert(n>0);text+=n;length-=n;}}
static void sink(const char* tag,const char* text){std::string line=std::string(tag)+": "+text+"\n";assert(write(tags,line.data(),line.size())==(ssize_t)line.size());}
extern "C" [[noreturn]] void exit(int code) noexcept {spudzware_observe_exit(code);auto original=(void(*)(int))dlsym(RTLD_NEXT,"exit");original(code);__builtin_unreachable();}
using Jli=int(*)(int,char**,int,const char**,int,const char**,const char*,const char*,const char*,const char*,unsigned char,unsigned char,unsigned char,int);
int main(int argc,char** argv){assert(argc>=3);std::string dir=argv[2];std::string log=dir+"/runtime.log",journal=dir+"/native-exit.json",tagfile=dir+"/tags.log";
 tags=open(tagfile.c_str(),O_WRONLY|O_CREAT|O_APPEND,0600);assert(tags>=0);int fd=open(log.c_str(),O_WRONLY|O_CREAT|O_TRUNC,0600);assert(fd>=0);close(fd);
 if(!strcmp(argv[1],"failure")){assert(spudzware_capture_start("/missing-spudzware-fixture/runtime.log",journal.c_str(),nullptr,0,sink)!=0);assert(!spudzware_exit_observer_enabled());put(1,"original stdout remains open\n");return 0;}
 const char* secrets[]={"literal-[secret](x)$\\","split-private-secret"};assert(spudzware_capture_start(log.c_str(),journal.c_str(),secrets,2,sink)==0);assert(spudzware_exit_observer_enabled());assert(spudzware_capture_start(log.c_str(),journal.c_str(),nullptr,0,sink)!=0);
 if(!strcmp(argv[1],"stdio")){
  put(1,"OUT first literal-[secret](x)$\\\n");
  put(2,"Exception in thread main java.lang.IllegalStateException: split-pri");
  put(2,"vate-secret\nCaused by: java.lang.ClassNotFoundException: fixture.Main\n");
  const char* unicode="Quest \xf0\x9f\x8e\xae \xe6\x8e\xa7\xe5\x88\xb6";write(1,unicode,8);write(1,unicode+8,strlen(unicode)-8);put(1,"\n");
  put(2,"Authorization: Bearer dont-leak\n{\"refresh_token\":\"also-private\"}\n");
  std::string oversized(70000,'x');write(1,oversized.data(),oversized.size());put(1,"\n");
  assert(spudzware_capture_drain(1000));
  // A successful barrier must publish output while the process remains alive.
  int input=open(log.c_str(),O_RDONLY);char data[8192]{};int n=read(input,data,sizeof(data)-1);close(input);assert(n>0&&strstr(data,"ClassNotFoundException")&&strstr(data,"[REDACTED]"));
  put(2,"java.lang.UnsatisfiedLinkError: final line without newline");exit(1);
 }
 assert(argc==5);std::string home=argv[3],classes=argv[4];
 auto lib=dlopen((home+"/lib/libjli.so").c_str(),RTLD_NOW|RTLD_GLOBAL);assert(lib);auto launch=(Jli)dlsym(lib,"JLI_Launch");assert(launch);
 if(!strcmp(argv[1],"direct-_exit")){put(2,"java.lang.IllegalStateException: direct halt fixture\n");spudzware_observe_exit_method(23,"_exit");syscall(SYS_exit_group,23);__builtin_unreachable();}
 if(!strcmp(argv[1],"first-error-persist")){put(2,"java.lang.ClassNotFoundException: retained.FirstError\n");for(int i=0;i<10000;i++)put(1,"Lifecycle context is not an exception. Fixture output keeps flowing.\n");exit(1);}
 const char* main=!strcmp(argv[1],"success")?"HealthyFixture":!strcmp(argv[1],"missing-main")?"missing.fixture.Main":"CaptureFixture";
 const char* original[]={"java","-cp",classes.c_str(),main};char** args=spudzware_jli_argv_allocate(4);assert(args&&args[4]==nullptr);for(int i=0;i<4;i++)assert(spudzware_jli_argv_set(args,4,i,original[i]));
 if(!strcmp(argv[1],"invalid-option")){free(args[1]);args[1]=strdup("-XX:SPUDZWARE_THIS_OPTION_DOES_NOT_EXIST=1");}
 spudzware_jli_prepare_signals(true);spudzware_runtime_event("JLI_ARGUMENTS_READY",4);spudzware_runtime_event("JLI_LIBRARY_LOADED",0);spudzware_runtime_event("JLI_ENTRY_RESOLVED",0);put(1,"Native stdout pre-JLI probe\n");put(2,"Native stderr pre-JLI probe\n");assert(spudzware_capture_drain(750));spudzware_runtime_event("JVM_OUTPUT_ACTIVE",0);spudzware_runtime_event("JLI_LAUNCH_ENTER",0);
 int code=launch(4,args,0,nullptr,0,nullptr,"17","17","java","java",0,1,0,0);spudzware_runtime_event("JLI_LAUNCH_RETURN",code);spudzware_jli_argv_free(args,4);
 // A real JLI return is separately observable. Some host JDKs exit from JLI.
 sink("HOST-JLI-RETURN",std::to_string(code).c_str());exit(code);
}
