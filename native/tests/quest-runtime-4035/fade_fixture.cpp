#include "vr_takeover.h"
#include <cassert>
#include <cstdio>
int main(){spudzware::TakeoverFade fade;assert(fade.opacity(100)==1);fade.request();assert(fade.pending());assert(fade.opacity(3000)==1);assert(!fade.blackSubmitted(0,true,true));fade.acknowledge();assert(fade.ready());assert(fade.opacity(4000)==1);assert(fade.opacity(4250)==.5f);assert(fade.opacity(4500)==0);assert(!fade.blackSubmitted(0,false,true));assert(!fade.blackSubmitted(0,true,false));assert(fade.blackSubmitted(0,true,true));fade.reset();assert(!fade.ready()&&!fade.pending()&&fade.opacity(10000)==1);puts("PASS: request/visible-bitmap ack/500ms interpolation/actual black submission/reset; no sleep.");}
