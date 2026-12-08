#pragma once
#include <stdbool.h>
#ifdef __cplusplus
extern "C" {
#endif
typedef int (*spudzware_xr_handoff)(int timeout_ms);
/* Registered by ART in :minecraft before bootstrap start, retained process-wide. */
bool spudzware_register_xr_handoff(spudzware_xr_handoff callback);
/* -1 = no callback for this process, 0 = release failed, 1 = actual release. */
int spudzware_release_xr_bootstrap(int timeout_ms);
#ifdef __cplusplus
}
#endif
