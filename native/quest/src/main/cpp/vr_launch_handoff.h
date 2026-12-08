#pragma once
#include <mutex>
#include <condition_variable>
#include <chrono>
namespace spudzware {
/** Completion is signalled only after all panel resources and JNI references are released. */
class PanelCompletion {
    std::mutex mutex;std::condition_variable changed;bool done=true;
public:
    void started(){std::lock_guard<std::mutex> lock(mutex);done=false;}
    void completed(){{std::lock_guard<std::mutex> lock(mutex);done=true;}changed.notify_all();}
    bool waitFor(int milliseconds){std::unique_lock<std::mutex> lock(mutex);return changed.wait_for(lock,std::chrono::milliseconds(milliseconds),[this]{return done;});}
};
}
