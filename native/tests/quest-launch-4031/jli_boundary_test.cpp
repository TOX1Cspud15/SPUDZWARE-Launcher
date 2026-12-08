#include "spudzware_jli_boundary.h"
#include <cassert>
#include <cstdio>
static volatile sig_atomic_t delivered;
static void onSignal(int){delivered=1;}
int main(){
 char** args=spudzware_jli_argv_allocate(3);assert(args);assert(args[3]==nullptr);const char* a="java",*b="-Dtest=literal-[x](y)$",*c="fixture.Main";
 assert(spudzware_jli_argv_set(args,3,0,a)&&spudzware_jli_argv_set(args,3,1,b)&&spudzware_jli_argv_set(args,3,2,c));assert(args[3]==nullptr);assert(!strcmp(args[1],b));assert(args[0]!=a);assert(!spudzware_jli_argv_set(args,3,3,"bad"));assert(!spudzware_jli_argv_set(args,3,1,nullptr));spudzware_jli_argv_free(args,3);
 assert(!spudzware_jli_argv_allocate(0));assert(!spudzware_jli_argv_allocate(4097));args=spudzware_jli_argv_allocate(4);assert(spudzware_jli_argv_set(args,4,0,"partial"));spudzware_jli_argv_free(args,4);
 struct sigaction installed{},after{};installed.sa_handler=onSignal;sigemptyset(&installed.sa_mask);assert(sigaction(SIGUSR1,&installed,nullptr)==0);spudzware_jli_prepare_signals(true);assert(sigaction(SIGUSR1,nullptr,&after)==0&&after.sa_handler==onSignal);raise(SIGUSR1);assert(delivered);
 puts("PASS: production owned argv NULL sentinel, data preservation, invalid/partial cleanup, existing Activity signal handler retained and delivered");
}
