#include "../../native/quest/src/main/cpp/vr_environment.h"
#include <cassert>
#include <chrono>
#include <fstream>
#include <iostream>
int main(int argc,char**argv){
 const float ranges[]={192,320,512,768};
 for(int q=0;q<3;q++)for(int d=0;d<4;d++){
  auto started=std::chrono::steady_clock::now();auto w=spudzware::buildEnvironment(q,d);
  assert(w.visibleMeters==ranges[d]&&w.farPlane>w.visibleMeters&&w.fogStart<w.fogEnd);
  assert(w.skyCount+w.landCount+w.waterCount+w.cloudCount==int(w.vertices.size()/6));
  assert(w.vertices.size()/18<180000&&w.batches.size()<400);
  assert(w.trees>=32&&w.structures>=7&&w.waterfalls>=1&&w.nearChunks>0&&w.midChunks>0&&w.farChunks>0);
  if(d>=2)assert(w.silhouetteChunks>0);
  std::vector<int> covered(w.landCount);
  for(auto b:w.batches){assert(b.first>=w.skyCount&&b.first+b.count<=w.skyCount+w.landCount&&b.count%3==0&&b.radius>0);for(int i=b.first;i<b.first+b.count;i++)covered[i-w.skyCount]++;}
  for(int c:covered)assert(c==1);
  for(size_t i=0;i<w.vertices.size();i++){assert(std::isfinite(w.vertices[i]));if(i%6>=3)assert(w.vertices[i]>=0&&w.vertices[i]<=1);}
  for(int v=w.skyCount;v<w.skyCount+w.landCount;v+=3){int i=v*6;bool axis=false;for(int a=0;a<3;a++)axis|=w.vertices[i+a]==w.vertices[i+6+a]&&w.vertices[i+a]==w.vertices[i+12+a];assert(axis);}
  float extent=0;for(int v=w.skyCount;v<w.skyCount+w.landCount;v++)extent=std::max(extent,std::max(std::abs(w.vertices[v*6]),std::abs(w.vertices[v*6+2])));assert(extent>w.visibleMeters*.8f);
  auto ms=std::chrono::duration<double,std::milli>(std::chrono::steady_clock::now()-started).count();
  std::cout<<"quality="<<q<<" distance="<<d<<" meters="<<w.visibleMeters<<" farPlane="<<w.farPlane<<" triangles="<<w.vertices.size()/18<<" batches="<<w.batches.size()<<" trees="<<w.trees<<" bytes="<<w.vertices.size()*sizeof(float)<<" hostMs="<<ms<<"\n";
  if(q==1&&d==2&&argc>1){std::ofstream out(argv[1]);out<<"{\"skyCount\":"<<w.skyCount<<",\"landCount\":"<<w.landCount<<",\"waterCount\":"<<w.waterCount<<",\"cloudFirst\":"<<w.cloudFirst<<",\"cloudCount\":"<<w.cloudCount<<",\"farPlane\":"<<w.farPlane<<",\"fogStart\":"<<w.fogStart<<",\"fogEnd\":"<<w.fogEnd<<",\"vertices\":[";for(size_t i=0;i<w.vertices.size();i++){if(i)out<<',';out<<w.vertices[i];}out<<"]}";}
 }
 assert(spudzware::buildEnvironment(1,1).vertices==spudzware::buildEnvironment(1,1).vertices);
 std::array<float,16> identity{{1,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1}};
 assert(spudzware::environmentVisible({0,3,0,0,0,0,.1f},identity));assert(!spudzware::environmentVisible({0,3,0,10,0,0,.1f},identity));
 std::cout<<"PASS 12 quality/distance combinations, partitions, finite axis-aligned mesh, deterministic generation and culling. No device FPS measurement.\n";
}
