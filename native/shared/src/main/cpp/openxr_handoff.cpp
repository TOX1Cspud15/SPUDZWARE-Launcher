#include "openxr_handoff.h"
#include <atomic>
#include <mutex>
#include <unistd.h>
namespace {
std::atomic<spudzware_xr_handoff> registered{nullptr};std::atomic<pid_t> owner{0};
std::mutex& registration=*new std::mutex;
}
extern "C" bool spudzware_register_xr_handoff(spudzware_xr_handoff callback){
 if(!callback)return false;
 std::lock_guard<std::mutex> lock(registration);
 if(registered.load())return owner.load()==getpid()&&registered.load()==callback;
 owner.store(getpid());registered.store(callback);return true;
}
extern "C" int spudzware_release_xr_bootstrap(int timeout_ms){
 auto callback=registered.load();if(!callback||owner.load()!=getpid())return -1;
 if(timeout_ms<1||timeout_ms>5000)return 0;
 return callback(timeout_ms);
}
