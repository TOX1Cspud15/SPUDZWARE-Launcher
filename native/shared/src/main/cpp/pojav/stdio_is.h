//
// Created by maks on 15.01.2025.
//

#ifndef POJAVLAUNCHER_STDIO_IS_H
#define POJAVLAUNCHER_STDIO_IS_H

#include <stdbool.h>
#ifdef __cplusplus
extern "C" {
#endif
bool spudzware_exit_observer_enabled(void);
void spudzware_observe_exit(int code);
void spudzware_observe_exit_method(int code,const char* method);

_Noreturn void nominal_exit(int code, bool is_signal);

#ifdef __cplusplus
}
#endif
#endif //POJAVLAUNCHER_STDIO_IS_H
