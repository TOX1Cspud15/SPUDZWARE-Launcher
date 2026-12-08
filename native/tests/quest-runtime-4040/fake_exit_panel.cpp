#include <atomic>
#include <thread>
#include <chrono>
#include <mutex>
#include <cassert>
namespace {std::mutex gate;std::atomic<bool> stop{false},running{true};int calls=0;std::thread worker([]{while(!stop){std::lock_guard<std::mutex> hold(gate);std::this_thread::sleep_for(std::chrono::milliseconds(1));}running=false;});
struct Teardown {~Teardown(){assert(!running);if(worker.joinable())worker.join();}} teardown;}
extern "C" int shutdown_calls(){return calls;}
extern "C" int spudzware_quest_shutdown_launch_panel(int deadline){assert(deadline==1500);++calls;stop=true;if(worker.joinable())worker.join();return !running?1:0;}
