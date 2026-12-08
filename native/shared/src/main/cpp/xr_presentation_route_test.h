#pragma once
#include <openxr/openxr.h>
namespace spudzware {
#ifdef SPUDZWARE_QUEST_PRESENTATION_ROUTE_TEST
int presentation_route_mode();
void presentation_route_wrap(const char*,PFN_xrVoidFunction*,PFN_xrVoidFunction);
const char* presentation_route_snapshot();
#else
inline int presentation_route_mode(){return 0;}
inline void presentation_route_wrap(const char*,PFN_xrVoidFunction*,PFN_xrVoidFunction){}
inline const char* presentation_route_snapshot(){return "{}";}
#endif
}
