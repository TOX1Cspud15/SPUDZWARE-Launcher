#pragma once
#include <openxr/openxr.h>
// Called only for the game's proc table, never the SPUDZWARE bootstrap renderer.
void spudzware_observe_xr_function(const char* name,PFN_xrVoidFunction* function);
void spudzware_visual_instance_ready();
