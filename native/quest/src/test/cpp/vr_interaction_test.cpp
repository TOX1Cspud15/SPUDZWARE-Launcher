#include "../../main/cpp/vr_interaction.h"
#include <cassert>
#include <iostream>
using namespace spudzware;
int main(){std::vector<Rect> buttons{{1,400,200,500,250}};auto center=intersect({0,0,0},{0,0,-1},2.4f,2.8f,1.575f,buttons);assert(center.panel&&center.action==1);assert(!intersect({0,0,0},{0,0,1},2.4f,2.8f,1.575f,buttons).panel);assert(!intersect({8,0,0},{0,0,-1},2.4f,2.8f,1.575f,buttons).panel);assert(!intersect({0,0,-3},{0,0,-1},2.4f,2.8f,1.575f,buttons).panel);assert(!intersect({0,0,0},{NAN,0,-1},2.4f,2.8f,1.575f,buttons).panel);
 Press left,right;assert(left.update(true,true,1,1)==-1);assert(left.held()==1);assert(left.update(true,true,1,1)==-1);assert(left.update(false,true,1,1)==1);assert(left.update(false,true,1,1)==-1); // release once
 left.update(true,true,-1,1);assert(left.update(false,true,1,1)==-1); // miss never falls back to focus
 left.update(true,true,1,1);assert(left.update(false,true,2,1)==-1); // no drag click-through
 left.update(true,true,1,1);left.update(true,false,-1,1);assert(left.update(false,true,1,1)==-1); // tracking loss
 left.update(true,true,1,1);assert(left.update(false,true,1,2)==-1); // page replacement cancels
 left.update(true,true,1,3);right.update(true,true,1,3);assert(left.update(false,true,1,3)==1);assert(right.update(false,true,1,3)==1); // independent hands, frame dispatch deduplicates
 left.update(true,true,1,4);left.cancel();assert(left.update(false,true,1,4)==-1); // session focus loss
 assert(nextFocus({{1,0,0,1,1},{2,0,0,1,1}},1,1)==2);assert(nextFocus({{1,0,0,1,1},{2,0,0,1,1}},1,-1)==2);assert(nextFocus({},1,1)==-1);
 Dispatch dispatch;assert(dispatch.accept({1,2},1000000000LL)==1);assert(dispatch.accept({2},1100000000LL)==-1);assert(dispatch.accept({},1300000000LL)==-1);assert(dispatch.accept({2},1300000000LL)==2);
 std::cout<<"Quest interaction: 19 scenarios passed (geometry, release, cancellation, two hands, focus, cross-target debounce)\n";
}
