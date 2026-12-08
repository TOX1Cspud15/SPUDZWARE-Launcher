#include "../../main/cpp/vr_environment.h"
#include <cassert>
#include <fstream>
#include <iostream>
int main(int argc,char**argv){
 auto a=spudzware::buildEnvironment(),b=spudzware::buildEnvironment();assert(a.vertices==b.vertices);
 size_t previous=0;
 for(int q=0;q<3;q++){auto world=spudzware::buildEnvironment(q);assert(world.vertices.size()%18==0);assert(world.skyCount>0&&world.landCount>0&&world.waterCount>6&&world.cloudCount>0);assert(world.skyCount+world.landCount+world.waterCount+world.cloudCount==int(world.vertices.size()/6));assert(world.vertices.size()/18<60000);assert(world.vertices.size()>previous);previous=world.vertices.size();assert(world.trees>=12&&world.structures>=7&&world.waterfalls==1);assert(world.batches.size()<64);
  for(size_t i=0;i<world.vertices.size();i++){assert(std::isfinite(world.vertices[i]));if(i%6>=3)assert(world.vertices[i]>=0&&world.vertices[i]<=1);}
  std::vector<int> covered(world.landCount,0);for(const auto& range:world.batches){assert(range.first>=world.skyCount&&range.first+range.count<=world.skyCount+world.landCount&&range.count%3==0&&range.radius>0);for(int i=range.first;i<range.first+range.count;i++)covered[i-world.skyCount]++;}for(int count:covered)assert(count==1);
  for(int v=world.skyCount;v<world.skyCount+world.landCount;v+=3){int i=v*6;bool axis=false;for(int d=0;d<3;d++)axis|=world.vertices[i+d]==world.vertices[i+6+d]&&world.vertices[i+d]==world.vertices[i+12+d];assert(axis);}
  std::cout<<"quality="<<q<<" triangles="<<world.vertices.size()/18<<" batches="<<world.batches.size()<<" trees="<<world.trees<<" structures="<<world.structures<<" flowers="<<world.flowers<<" vertexBytes="<<world.vertices.size()*sizeof(float)<<"\n";
 }
 std::array<float,16> identity{{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1}};assert(spudzware::environmentVisible({0,3,0,0,0,0,.1f},identity));assert(!spudzware::environmentVisible({0,3,0,10,0,0,.1f},identity));
 std::cout<<"PASS: deterministic finite voxel world; complete non-overlapping batched partitions; exposed axis-aligned faces; quality geometry budgets; per-eye frustum test. Device FPS not measured.\n";
 if(argc>1){std::ofstream out(argv[1]);out<<"{\"farPlane\":"<<a.farPlane<<",\"fogStart\":"<<a.fogStart<<",\"fogEnd\":"<<a.fogEnd<<",\"skyCount\":"<<a.skyCount<<",\"landCount\":"<<a.landCount<<",\"waterCount\":"<<a.waterCount<<",\"cloudFirst\":"<<a.cloudFirst<<",\"cloudCount\":"<<a.cloudCount<<",\"vertices\":[";for(size_t i=0;i<a.vertices.size();i++){if(i)out<<',';out<<a.vertices[i];}out<<"]}";}
}
