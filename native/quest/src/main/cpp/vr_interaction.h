#pragma once
#include <cmath>
#include <cstdint>
#include <vector>
#include <algorithm>
namespace spudzware {
struct Vec3 {float x,y,z;};
struct Rect {int action;float x,y,w,h;};
struct Hit {bool panel=false;float x=0,y=0,distance=0;int action=-1;};
inline Hit intersect(Vec3 origin,Vec3 direction,float distance,float width,float height,const std::vector<Rect>& buttons) {
    Hit hit;
    if(!std::isfinite(origin.x)||!std::isfinite(origin.y)||!std::isfinite(origin.z)||!std::isfinite(direction.x)||!std::isfinite(direction.y)||!std::isfinite(direction.z)||!std::isfinite(distance)||!std::isfinite(width)||!std::isfinite(height)||distance<1.5f||width<=0||height<=0||direction.z>=-.0001f||origin.z<=-distance)return hit;
    float t=(-distance-origin.z)/direction.z;if(t<=0||t>10)return hit;
    float x=origin.x+direction.x*t,y=origin.y+direction.y*t;
    if(std::abs(x)>width*.5f||std::abs(y)>height*.5f)return hit;
    hit.panel=true;hit.distance=t;hit.x=(x/width+.5f)*1280;hit.y=(.5f-y/height)*720;
    // Front-most Java layout only: there are no fallback targets behind the current page.
    for(auto it=buttons.rbegin();it!=buttons.rend();++it)if(hit.x>=it->x&&hit.y>=it->y&&hit.x<it->x+it->w&&hit.y<it->y+it->h){hit.action=it->action;break;}
    return hit;
}
class Press {
    bool down=false,armed=false;int captured=-1;std::uint64_t generation=0;
public:
    int update(bool pressed,bool valid,int hover,std::uint64_t epoch) {
        int result=-1;
        if(!valid||(epoch!=generation&&down))armed=false;
        if(pressed&&!down){captured=valid?hover:-1;generation=epoch;armed=captured>=0;}
        if(!pressed&&down){if(armed&&valid&&epoch==generation&&hover==captured)result=captured;armed=false;captured=-1;}
        down=pressed;return result;
    }
    int held() const {return down&&armed?captured:-1;}
    void cancel(){armed=false;captured=-1;}
    void reset(){cancel();down=false;}
};
inline int nextFocus(const std::vector<Rect>& rects,int focus,int direction){if(rects.empty())return -1;auto it=std::find_if(rects.begin(),rects.end(),[&](const Rect& r){return r.action==focus;});int index=it==rects.end()?0:int(it-rects.begin());return rects[(index+int(rects.size())+(direction<0?-1:1))%rects.size()].action;}
// At most one hand/action per frame, with a cross-target debounce while Java
// replaces the page. A second release cannot click through to the next screen.
class Dispatch {
    std::int64_t last=-1;
public:
    int accept(const std::vector<int>& actions,std::int64_t now){if(actions.empty()||(last>=0&&now-last<200000000LL))return -1;last=now;return actions.front();}
};
}
