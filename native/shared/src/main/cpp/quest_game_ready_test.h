#pragma once
#include <string.h>
#include "openxr_handoff.h"
/* Original SPUD implementation of the upstream gameReady sequencing idea.
 * setupAndroid precedes the publisher's own mobile initialization delay.
 * No graphics/provider/Activity replacement and no new delay are introduced. */
enum { SPUDZWARE_GAME_READY_DISABLED = 2 };
static inline int spudzware_game_ready_handoff(const char* selection, spudzware_xr_handoff release) {
    if (!selection || strcmp(selection, "1") != 0) return SPUDZWARE_GAME_READY_DISABLED;
    return release ? release(5000) : -1;
}
