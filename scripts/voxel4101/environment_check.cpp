#include <cassert>
#include <chrono>
#include <fstream>
#include <iostream>
#include <string>
#include <cstring>
#include <filesystem>
#include "vr_environment.h"
#include "vr_player_mesh.h"
#include "vr_home_appearance.h"
#include "reference_environment.h"

void save(const spudzware::Environment& e,const std::filesystem::path& base){
 std::ofstream binary(base.string()+".bin",std::ios::binary);binary.write(reinterpret_cast<const char*>(e.vertices.data()),e.vertices.size()*sizeof(float));
 std::ofstream meta(base.string()+".json");
 meta<<"{\"quality\":"<<e.quality<<",\"distance\":"<<e.distance<<",\"skyCount\":"<<e.skyCount<<",\"landCount\":"<<e.landCount<<",\"waterCount\":"<<e.waterCount<<",\"cloudFirst\":"<<e.cloudFirst<<",\"cloudCount\":"<<e.cloudCount<<",\"fogStart\":"<<e.fogStart<<",\"fogEnd\":"<<e.fogEnd<<",\"farPlane\":"<<e.farPlane<<",\"batches\":[";
 bool comma=false;for(auto b:e.batches){if(comma)meta<<",";comma=true;meta<<"["<<b.first<<","<<b.count<<","<<b.motion<<","<<b.x<<","<<b.y<<","<<b.z<<","<<b.radius<<"]";}meta<<"]}";
}
int main(int argc,char**argv){
 assert(argc==2);std::filesystem::path dir=argv[1];std::ofstream metrics(dir/"GEOMETRY_METRICS.json");metrics<<"[";bool comma=false;
 for(int q=0;q<3;q++)for(int d=0;d<4;d++){
  auto old=reference::buildEnvironment(q,d,false);auto legacy=spudzware::buildEnvironment(q,d,false);
  assert(old.vertices==legacy.vertices&&old.skyCount==legacy.skyCount&&old.landCount==legacy.landCount&&old.waterCount==legacy.waterCount&&old.cloudCount==legacy.cloudCount&&old.batches.size()==legacy.batches.size());
  for(size_t i=0;i<old.batches.size();i++)assert(!std::memcmp(&old.batches[i],&legacy.batches[i],sizeof(spudzware::EnvironmentBatch)));
  if(q==1&&d==1)save(legacy,dir/"legacy");
  auto begin=std::chrono::steady_clock::now();auto e=spudzware::buildEnvironment(q,d,true);auto micros=std::chrono::duration_cast<std::chrono::microseconds>(std::chrono::steady_clock::now()-begin).count();
  assert(e.vertices.size()%18==0);for(float v:e.vertices)assert(std::isfinite(v));
  assert(e.skyCount+e.landCount+e.waterCount+e.cloudCount==e.vertices.size()/6&&e.cloudFirst==e.skyCount+e.landCount+e.waterCount);
  for(size_t k=0;k<e.vertices.size();k+=6){float red=e.vertices[k+3],id=std::floor(red*.5f);assert(id>=1&&id<=16&&red-id*2>=0&&red-id*2<=1);assert(e.vertices[k+4]>=0&&e.vertices[k+4]<=1&&e.vertices[k+5]>=0&&e.vertices[k+5]<=1);}
  for(int k=e.skyCount;k<e.skyCount+e.landCount;k+=3){float id=std::floor(e.vertices[k*6+3]*.5f);for(int j=1;j<3;j++)assert(std::floor(e.vertices[(k+j)*6+3]*.5f)==id);}
  std::array<int,17> materials{};
  for(int k=e.skyCount;k<e.skyCount+e.landCount;k++){
   int id=int(std::floor(e.vertices[k*6+3]*.5f));materials[id]++;
   if(id==8||id==9)assert(std::abs(e.vertices[k*6+1]-std::round(e.vertices[k*6+1]))<.0001f);
  }
  for(int id=1;id<=16;id++)assert(materials[id]>0);
  // Lake strips must be horizontal and have integer, stepped shore edges;
  // only the final six vertices are the retained waterfall run-out rectangle.
  assert(e.waterCount==76*6+6);
  for(int k=e.skyCount+e.landCount;k<e.cloudFirst;k++){
   assert(e.vertices[k*6+1]==-7.f);
   assert(std::floor(e.vertices[k*6])==e.vertices[k*6]&&std::floor(e.vertices[k*6+2])==e.vertices[k*6+2]);
  }
  if(e.vertices.size()/6>size_t(std::array<int,3>{160000,280000,390000}[q]))std::cerr<<"Over budget quality="<<q<<" distance="<<d<<" vertices="<<e.vertices.size()/6<<"\n";
  assert(e.vertices.size()/6<=size_t(std::array<int,3>{160000,280000,390000}[q]));assert(e.batches.size()<180);
  assert(e.trees>10&&e.flowers>20&&e.structures>=5&&e.waterfalls==3&&e.fogEnd>e.fogStart);
  int covered=0;for(auto b:e.batches){assert(b.first==e.skyCount+covered&&b.count%3==0&&b.count>0);covered+=b.count;
   assert(b.motion==0||b.motion==2||b.motion==3||b.motion==4||b.motion==5);
   for(int i=b.first;i<b.first+b.count;i++){float x=e.vertices[i*6]-b.x,y=e.vertices[i*6+1]-b.y,z=e.vertices[i*6+2]-b.z;assert(x*x+y*y+z*z<=b.radius*b.radius+.01f);}
  }assert(covered==e.landCount);
  if(comma)metrics<<",";comma=true;
  metrics<<"{\"quality\":"<<q<<",\"distance\":"<<d<<",\"vertices\":"<<e.vertices.size()/6<<",\"triangles\":"<<e.vertices.size()/18<<",\"batches\":"<<e.batches.size()<<",\"vertexBytes\":"<<e.vertices.size()*4<<",\"hostBuildMicroseconds\":"<<micros<<",\"trees\":"<<e.trees<<",\"flowers\":"<<e.flowers<<",\"waterfalls\":"<<e.waterfalls<<",\"materialKindsPresent\":16,\"integerGrassTerracesAndWaterShore\":true}";
  if(d==1){save(e,dir/("quality"+std::to_string(q)));std::vector<float> points;spudzware::enchantedValleyParticles(points,q,42,true);assert(points.size()==size_t(std::array<int,3>{11,24,38}[q]*6));for(float p:points)assert(std::isfinite(p));std::ofstream out(dir/("particles"+std::to_string(q)+".bin"),std::ios::binary);out.write(reinterpret_cast<const char*>(points.data()),points.size()*4);points.clear();spudzware::enchantedValleyParticles(points,q,42,false);assert(points.empty());}
 }
 metrics<<"]";
 for(int pose=0;pose<3;pose++){auto mesh=spudzware::playerMesh(false,pose);assert(mesh.size()==432);std::ofstream out(dir/("player"+std::to_string(pose)+".bin"),std::ios::binary);out.write(reinterpret_cast<const char*>(mesh.data()),mesh.size()*sizeof(spudzware::PlayerVertex));}
 std::ofstream placements(dir/"PLAYER_PLACEMENTS.json");placements<<"[";bool placed=false;
 for(int side=0;side<2;side++)for(int pose=0;pose<3;pose++){auto p=spudzware::homePlayerPlacement(side,pose,2.8f,2.4f);if(placed)placements<<",";placed=true;placements<<"{\"side\":"<<side<<",\"pose\":"<<pose<<",\"position\":["<<p.x<<","<<p.y<<","<<p.z<<"]}";}placements<<"]";
 for(int side=0;side<2;side++)for(int pose=0;pose<3;pose++)for(float distance:{1.8f,2.4f,3.2f}){auto p=spudzware::homePlayerPlacement(side,pose,2.8f,distance);assert(std::abs(p.x/-p.z)>1.4f/distance);}
 std::cout<<"PASS:12 legacy scene meshes byte-identical;12 valley variants finite/partitioned/bounded; all batches conservatively bound their vertices; bounded effects stop when unfocused; existing avatar/panel margins retained.\n";
}
