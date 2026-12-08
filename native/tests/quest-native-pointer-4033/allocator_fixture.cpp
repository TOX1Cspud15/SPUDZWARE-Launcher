#include "startup_trace.h"
#include <cassert>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <thread>
#include <vector>
#include <signal.h>
#include <unistd.h>
__attribute__((noinline)) void* allocation_owner(){return malloc(96);}
__attribute__((noinline)) int deallocation_owner(void* value){return spudzware_trace_before("free",value,0,(uintptr_t)&deallocation_owner);}
int main(int argc,char** argv){
 assert(argc==3);const char* mode=argv[2];assert(spudzware_trace_open(argv[1],!strcmp(mode,"disabled")?4:0)==0);
 struct sigaction platform{};assert(sigaction(SIGABRT,nullptr,&platform)==0);assert(platform.sa_handler==SIG_DFL);
 if(!strcmp(mode,"disabled")){assert(!spudzware_trace_active());assert(spudzware_trace_before("free",(void*)1,0,0)==-1);return 0;}
 spudzware_trace_snapshot();
 if(!strcmp(mode,"tag-observation")){
  // Synthetic integers exercise correlation only. Neither is dereferenced or
  // passed to free/delete/realloc. This is NOT a simulated Android tombstone.
  uintptr_t tagged=UINT64_C(0xb4000078adb380e0),lost=UINT64_C(0x78adb380e0);
  spudzware_trace_allocation((void*)tagged,48,(uintptr_t)&allocation_owner);
  int slot=deallocation_owner((void*)lost);assert(slot>=0);return 0;
 }
 if(!strcmp(mode,"abort")){void* pointer=allocation_owner();int slot=deallocation_owner(pointer);assert(slot>=0);abort();}
 if(!strcmp(mode,"protected-slot")){
  void* retained=allocation_owner();assert(deallocation_owner(retained)>=0);
  for(int i=0;i<1000;i++){void* p=allocation_owner();spudzware_trace_allocation(p,96,(uintptr_t)&allocation_owner);int slot=deallocation_owner(p);assert(slot>=0);free(p);spudzware_trace_after(slot,p);}
  free(retained);return 0;
 }
 assert(!strcmp(mode,"concurrent"));std::vector<std::thread> threads;
 for(int t=0;t<8;t++)threads.emplace_back([]{for(int i=0;i<150;i++){
  void* pointer=allocation_owner();assert(pointer);spudzware_trace_allocation(pointer,96,(uintptr_t)&allocation_owner);
  int slot=spudzware_trace_before("realloc",pointer,160,(uintptr_t)&deallocation_owner);assert(slot>=0);
  void* replacement=realloc(pointer,160);assert(replacement);spudzware_trace_after(slot,pointer);spudzware_trace_allocation(replacement,160,(uintptr_t)&allocation_owner);
  slot=deallocation_owner(replacement);assert(slot>=0);free(replacement);spudzware_trace_after(slot,replacement);
 }});for(auto& thread:threads)thread.join();spudzware_trace_stop();assert(!spudzware_trace_active());assert(spudzware_trace_before("free",(void*)1,0,0)==-1);return 0;
}
