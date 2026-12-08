#include "vr_panel_adoption.h"
#include <atomic>
#include <cassert>
#include <future>
#include <iostream>
#include <thread>
using spudzware::PanelAdoption;
using namespace std::chrono_literals;
template<class Predicate> void eventually(Predicate ready){
    auto deadline=std::chrono::steady_clock::now()+1s;
    while(!ready()){assert(std::chrono::steady_clock::now()<deadline);std::this_thread::sleep_for(1ms);}
}
int main(){
    {PanelAdoption<int> q;int adopted=0;auto result=std::async(std::launch::async,[&]{return q.request(7,1000);});
     eventually([&]{return q.apply([&](int value){adopted=value;return true;});});assert(result.get()&&adopted==7);
     assert(!q.apply([](int){assert(false);return true;}));assert(!q.request(8,10));}
    {PanelAdoption<int> q;assert(!q.request(4,5));assert(!q.apply([](int){assert(false);return true;}));}
    {PanelAdoption<int> q;std::atomic<bool> seen{false};auto result=std::async(std::launch::async,[&]{return q.request(9,1000);});
     eventually([&]{q.apply([&](int value){assert(value==9);seen=true;return false;});return seen.load();});assert(!result.get());}
    {PanelAdoption<int> q;auto result=std::async(std::launch::async,[&]{return q.request(10,1000);});
     eventually([&]{q.refuse();return result.wait_for(0ms)==std::future_status::ready;});assert(!result.get());
     assert(!q.apply([](int){assert(false);return true;}));}
    {PanelAdoption<int> q;assert(!q.request(0,10));assert(!q.request(1,0));assert(!q.request(1,5001));q.reset();
     auto result=std::async(std::launch::async,[&]{return q.request(11,1000);});eventually([&]{return q.apply([](int value){return value==11;});});assert(result.get());}
    {PanelAdoption<int> q;std::atomic<int> delivered{0};auto result=std::async(std::launch::async,[&]{return q.request(12,1000);});
     eventually([&]{return q.apply([&](int value){delivered=value;assert(!result.valid()||result.wait_for(0ms)!=std::future_status::ready);return true;});});
     assert(result.get());assert(delivered==12);assert(!q.request(13,10));}
    {PanelAdoption<int> q;assert(!q.request(14,2));q.reset();auto result=std::async(std::launch::async,[&]{return q.request(15,1000);});
     eventually([&]{return q.apply([](int value){return value==15;});});assert(result.get());}
    std::cout<<"PASS: 7 production adoption-queue cases; accepted payloads transfer once, refused/timeouts never apply later\n";
}
