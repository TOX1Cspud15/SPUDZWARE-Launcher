#pragma once
#include <vector>
#include <array>
#include <cmath>
namespace spudzware {
// xyz, UV in top-origin skin coordinates, face lighting. Cuboids use Minecraft skin layout.
struct PlayerVertex {float x,y,z,u,v,light;};
inline std::vector<PlayerVertex> playerMesh(bool slim,int pose=0){
 std::vector<PlayerVertex> out;
 auto box=[&](float x,float y,float z,int w,int h,int d,int tx,int ty,float grow){
  float x0=(x-w*.5f)*.05f-grow,x1=(x+w*.5f)*.05f+grow,y0=y*.05f-grow,y1=(y+h)*.05f+grow,z0=(z-d*.5f)*.05f-grow,z1=(z+d*.5f)*.05f+grow;
  auto face=[&](std::array<std::array<float,3>,4> p,int u,int v,int uw,int vh,float light){
   const int order[]={0,1,2,0,2,3};float uv[4][2]={{float(u),float(v+vh)},{float(u+uw),float(v+vh)},{float(u+uw),float(v)},{float(u),float(v)}};
   for(int i:order)out.push_back({p[i][0],p[i][1],p[i][2],uv[i][0]/64.f,uv[i][1]/64.f,light});
  };
  // Pose only this cuboid about its own hip/shoulder; never change the skin UVs.
  size_t begin=out.size();
  face({{{x0,y0,z1},{x1,y0,z1},{x1,y1,z1},{x0,y1,z1}}},tx+d,ty+d,w,h,1.f);
  face({{{x1,y0,z0},{x0,y0,z0},{x0,y1,z0},{x1,y1,z0}}},tx+2*d+w,ty+d,w,h,.72f);
  face({{{x0,y0,z0},{x0,y0,z1},{x0,y1,z1},{x0,y1,z0}}},tx,ty+d,d,h,.80f);
  face({{{x1,y0,z1},{x1,y0,z0},{x1,y1,z0},{x1,y1,z1}}},tx+d+w,ty+d,d,h,.85f);
  face({{{x0,y1,z1},{x1,y1,z1},{x1,y1,z0},{x0,y1,z0}}},tx+d,ty,w,d,1.08f);
  face({{{x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1}}},tx+d+w,ty,w,d,.65f);
  bool leg=y==-16,armPart=(tx==40||tx==32||tx==48)&&y==-4&&w<=4;
  if(pose==1&&(leg||armPart)){
   float pivot=leg?-.2f:.4f,a=leg?-1.57079633f:-.28f;
   for(size_t i=begin;i<out.size();i++){auto& v=out[i];float dy=v.y-pivot;v.y=pivot+dy*std::cos(a)-v.z*std::sin(a);v.z=dy*std::sin(a)+v.z*std::cos(a);}
  }
 };
 int arm=slim?3:4;float armCenter=4+arm*.5f;
 box(0,8,0,8,8,8,0,0,0);box(0,-4,0,8,12,4,16,16,0);
 box(-armCenter,-4,0,arm,12,4,40,16,0);box(armCenter,-4,0,arm,12,4,32,48,0);
 box(-2,-16,0,4,12,4,0,16,0);box(2,-16,0,4,12,4,16,48,0);
 box(0,8,0,8,8,8,32,0,.022f);box(0,-4,0,8,12,4,16,32,.012f);
 box(-armCenter,-4,0,arm,12,4,40,32,.012f);box(armCenter,-4,0,arm,12,4,48,48,.012f);
 box(-2,-16,0,4,12,4,0,32,.012f);box(2,-16,0,4,12,4,0,48,.012f);
 return out;
}
}
