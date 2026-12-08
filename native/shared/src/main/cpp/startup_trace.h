#pragma once
#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>
#ifdef __cplusplus
extern "C" {
#endif
/* Development-only, process-local, bounded recorder. Never installed as a signal handler. */
int spudzware_trace_open(const char* directory,int profile);
bool spudzware_trace_active(void);
void spudzware_trace_allocation(void* pointer,size_t bytes,uintptr_t caller);
int spudzware_trace_before(const char* operation,const void* pointer,size_t bytes,uintptr_t caller);
void spudzware_trace_after(int slot,const void* released);
void spudzware_trace_stop(void);
void spudzware_trace_snapshot(void);
void spudzware_trace_callsite(const char* phase,uintptr_t caller);
int spudzware_trace_profile(void);
bool spudzware_trace_is_quest(void);
int spudzware_trace_install(void);
#ifdef __cplusplus
}
#endif
