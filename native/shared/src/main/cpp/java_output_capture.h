#pragma once
#include <stdbool.h>
#ifdef __cplusplus
extern "C" {
#endif
/* Pure POSIX core. The reader never calls ART/JNI or the embedded JVM. */
typedef void (*spudzware_log_sink)(const char* tag,const char* line);
int spudzware_capture_start(const char* path,const char* exit_path,const char* const* secrets,int count,spudzware_log_sink sink);
bool spudzware_capture_drain(int timeout_ms);
bool spudzware_exit_observer_enabled(void);
void spudzware_observe_exit(int code);
void spudzware_observe_exit_method(int code,const char* method);
void spudzware_runtime_event(const char* type,int code);
void spudzware_runtime_event_from(const char* type,int code,const char* origin);
void spudzware_runtime_detail(const char* type,int code,const char* detail,const char* origin);
#ifdef __cplusplus
}
#endif
