#include "../../quest/src/main/cpp/vr_interaction.h"
#include <cassert>
#include <iostream>
int main(){using namespace spudzware;std::vector<Rect> r={{71000,878,284,306,40},{0,88,525,534,64},{5690,88,458,1096,46},{5607,650,525,534,64}};float width=2.8f,height=1.575f,distance=2.4f;float x=(1000.0f/1280-.5f)*width,y=(.5f-304.0f/720)*height;auto h=intersect({0,0,0},{x/distance,y/distance,-1},distance,width,height,r);assert(h.panel&&h.action==71000);Press p;assert(p.update(true,true,h.action,4)==-1);assert(p.update(false,true,h.action,4)==71000);p.update(true,true,5607,4);assert(p.update(false,true,5607,5)==-1);std::cout<<"PASS: actual Quest ray/trigger emits 71000; page epoch cancels stale confirm\n";}
