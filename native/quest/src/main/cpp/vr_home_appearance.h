#pragma once
#include <algorithm>
namespace spudzware {
// Launcher-only placement. Local deck top=-1.4m; rear rail top=-.45m.
struct HomePlayerPlacement {float x,y,z;int pose;};
inline HomePlayerPlacement homePlayerPlacement(int side,int pose,float panelWidth,float distance){
    pose=std::clamp(pose,0,2);float x=(side==0?-1.f:1.f)*(panelWidth*.5f+.55f);
    // Keep the farther fence pose outside the same angular panel edge in both eyes.
    if(pose==2)x*=3.65f/std::clamp(distance,1.8f,3.2f);
    return {x,pose==1?-1.1f:pose==2?.35f:-.6f,pose==2?-3.65f:-distance+.1f,pose};
}
}
