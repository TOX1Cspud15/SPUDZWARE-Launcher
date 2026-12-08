#include "vr_launch_handoff.h"
#include <cassert>
#include <thread>
#include <future>
#include <chrono>
int main(){
 spudzware::PanelCompletion completion;assert(completion.waitFor(1));
 completion.started();auto began=std::chrono::steady_clock::now();assert(!completion.waitFor(10));assert(std::chrono::steady_clock::now()-began<std::chrono::seconds(1));
 std::promise<void> release;auto gate=release.get_future();std::thread cleanup([&]{gate.wait();completion.completed();});
 assert(!completion.waitFor(10));release.set_value();assert(completion.waitFor(1000));cleanup.join();
 completion.completed();assert(completion.waitFor(1));
 completion.started();assert(!completion.waitFor(1));completion.completed();assert(completion.waitFor(1));
}
