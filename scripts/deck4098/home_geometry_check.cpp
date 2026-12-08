#include <fstream>
#include <iostream>
#include <cassert>
#include <limits>
#include <cstring>
#include "vr_environment.h"
#include "vr_player_mesh.h"
#include "vr_home_appearance.h"
#include "reference_environment.h"
#include "reference_player_mesh.h"

// Deterministic software preview of the actual launcher mesh, not headset evidence.
struct V{float x,y,z,r,g,b;};
constexpr int W=1280,H=720;
std::vector<float> depth(W*H,1e9f);std::vector<unsigned char> image(W*H*3,0);
void triangle(V a,V b,V c){
 if(a.z>-.05f||b.z>-.05f||c.z>-.05f)return;
 auto project=[](V p){p.x=W*.5f+p.x*540.f/-p.z;p.y=H*.5f-p.y*540.f/-p.z;return p;};a=project(a);b=project(b);c=project(c);
 float den=(b.y-c.y)*(a.x-c.x)+(c.x-b.x)*(a.y-c.y);if(std::abs(den)<.001f)return;
 int minx=std::max(0,int(std::floor(std::min({a.x,b.x,c.x})))),maxx=std::min(W-1,int(std::ceil(std::max({a.x,b.x,c.x}))));
 int miny=std::max(0,int(std::floor(std::min({a.y,b.y,c.y})))),maxy=std::min(H-1,int(std::ceil(std::max({a.y,b.y,c.y}))));
 for(int y=miny;y<=maxy;y++)for(int x=minx;x<=maxx;x++){
  float u=((b.y-c.y)*(x-c.x)+(c.x-b.x)*(y-c.y))/den,v=((c.y-a.y)*(x-c.x)+(a.x-c.x)*(y-c.y))/den,w=1-u-v;if(u<0||v<0||w<0)continue;
  float z=1/(u/-a.z+v/-b.z+w/-c.z);int at=y*W+x;if(z>=depth[at])continue;depth[at]=z;
  float color[3]={u*a.r+v*b.r+w*c.r,u*a.g+v*b.g+w*c.g,u*a.b+v*b.b+w*c.b};
  for(int k=0;k<3;k++)image[at*3+k]=(unsigned char)std::clamp(color[k]*255.f,0.f,255.f);
 }
}
void clipped(V a,V b,V c){
 std::vector<V> polygon{a,b,c},result;
 for(int i=0;i<3;i++){V p=polygon[i],q=polygon[(i+1)%3];bool pin=p.z<=-.1f,qin=q.z<=-.1f;if(pin)result.push_back(p);if(pin!=qin){float t=(-.1f-p.z)/(q.z-p.z);result.push_back({p.x+t*(q.x-p.x),p.y+t*(q.y-p.y),-.1f,p.r+t*(q.r-p.r),p.g+t*(q.g-p.g),p.b+t*(q.b-p.b)});}}
 for(size_t i=1;i+1<result.size();i++)triangle(result[0],result[i],result[i+1]);
}
int main(int argc,char** argv){
 for(int q=0;q<3;q++)for(int d=0;d<4;d++){
  auto a=reference::buildEnvironment(q,d);auto b=spudzware::buildEnvironment(q,d,false);assert(a.vertices==b.vertices);assert(a.skyCount==b.skyCount&&a.landCount==b.landCount&&a.waterCount==b.waterCount&&a.batches.size()==b.batches.size());
  for(size_t i=0;i<a.batches.size();i++)assert(std::memcmp(&a.batches[i],&b.batches[i],sizeof(spudzware::EnvironmentBatch))==0);
  auto scenic=spudzware::buildEnvironment(q,d,true);assert(scenic.vertices.size()<2500000);for(float x:scenic.vertices)assert(std::isfinite(x));
  for(auto batch:scenic.batches)assert(batch.first>=scenic.skyCount&&batch.first+batch.count<=scenic.skyCount+scenic.landCount);
 }
 for(bool slim:{false,true}){
  auto old=referenceplayer::playerMesh(slim);auto base=spudzware::playerMesh(slim);assert(old.size()==base.size());assert(!std::memcmp(old.data(),base.data(),base.size()*sizeof(spudzware::PlayerVertex)));
  for(int pose=0;pose<3;pose++){auto mesh=spudzware::playerMesh(slim,pose);assert(mesh.size()==432);for(auto p:mesh)assert(std::isfinite(p.x)&&std::isfinite(p.y)&&std::isfinite(p.z)&&p.u>=0&&p.u<=1&&p.v>=0&&p.v<=1);}
 }
 for(int side=0;side<2;side++)for(int pose=0;pose<3;pose++)for(float distance:{1.8f,2.4f,3.2f}){auto p=spudzware::homePlayerPlacement(side,pose,2.8f,distance);assert(side==0?p.x<0:p.x>0);assert(std::isfinite(p.y)&&p.z<-.1f);assert(std::abs(p.x/-p.z)>1.4f/distance);}
 auto env=spudzware::buildEnvironment(1,1,true);assert(env.vertices.size()<2500000);for(float x:env.vertices)assert(std::isfinite(x));
 for(size_t i=0;i<env.vertices.size();i+=18){auto v=[&](size_t n){return V{env.vertices[n],env.vertices[n+1],env.vertices[n+2],env.vertices[n+3],env.vertices[n+4],env.vertices[n+5]};};clipped(v(i),v(i+6),v(i+12));}
 if(argc>1){std::ofstream out(argv[1],std::ios::binary);out<<"P6\n"<<W<<" "<<H<<"\n255\n";out.write((char*)image.data(),image.size());}
 std::cout<<"12 original runtime-panel environments byte-identical; 6 skin meshes finite/UV-valid; 6 placements valid; scenic vertices="<<env.vertices.size()/6<<"\n";
}
