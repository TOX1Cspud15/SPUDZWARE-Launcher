#pragma once
#include <chrono>
#include <condition_variable>
#include <mutex>

namespace spudzware {
/** One callback-owner transfer, applied between frames by the existing XR worker.
 * A rejected/timed-out caller retains its payload; only accepted payloads change owner.
 */
template<class T> class PanelAdoption {
    enum class State { Idle, Pending, Accepted, Refused };
    mutable std::mutex gate;
    std::condition_variable changed;
    State state=State::Idle;
    T payload{};
public:
    void reset(){std::lock_guard<std::mutex> lock(gate);if(state==State::Pending)return;state=State::Idle;payload=T{};}
    bool request(T value,int timeoutMs){
        if(value==T{}||timeoutMs<1||timeoutMs>5000)return false;
        std::unique_lock<std::mutex> lock(gate);
        if(state!=State::Idle)return false;
        payload=value;state=State::Pending;
        if(!changed.wait_for(lock,std::chrono::milliseconds(timeoutMs),[this]{return state!=State::Pending;})){
            state=State::Refused;payload=T{};
        }
        return state==State::Accepted;
    }
    template<class Accept> bool apply(Accept accept){
        std::lock_guard<std::mutex> lock(gate);
        if(state!=State::Pending)return false;
        const bool accepted=accept(payload);
        payload=T{};state=accepted?State::Accepted:State::Refused;changed.notify_all();
        return accepted;
    }
    void refuse(){std::lock_guard<std::mutex> lock(gate);if(state==State::Pending){state=State::Refused;payload=T{};changed.notify_all();}}
};
}
