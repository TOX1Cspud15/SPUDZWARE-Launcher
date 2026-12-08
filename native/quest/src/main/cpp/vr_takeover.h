#pragma once
#include <mutex>
#include <algorithm>
#include <cstdint>
namespace spudzware {
// Only a real game-loader request starts this transition. Time is monotonic;
// no sleep, UI-thread wait, task change, or general Java-startup timer.
class TakeoverFade {
    mutable std::mutex gate;
    bool requested=false, acknowledged=false, black=false;
    int64_t began=0;
public:
    void reset(){std::lock_guard<std::mutex> l(gate);requested=acknowledged=black=false;began=0;}
    void request(){std::lock_guard<std::mutex> l(gate);requested=true;}
    bool pending() const {std::lock_guard<std::mutex> l(gate);return requested;}
    bool ready() const {std::lock_guard<std::mutex> l(gate);return acknowledged;}
    void acknowledge(){std::lock_guard<std::mutex> l(gate);if(requested)acknowledged=true;}
    // The first frame after the ENTERING bitmap was submitted starts the fade.
    float opacity(int64_t milliseconds){std::lock_guard<std::mutex> l(gate);if(!acknowledged)return 1.f;if(!began)began=milliseconds;return 1.f-std::clamp(float(milliseconds-began)/500.f,0.f,1.f);}
    bool blackSubmitted(float opacity,bool rendered,bool endSucceeded){std::lock_guard<std::mutex> l(gate);if(acknowledged&&opacity<=0.f&&rendered&&endSucceeded)black=true;return black;}
};
}
