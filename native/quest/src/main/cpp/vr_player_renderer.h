#pragma once
#include "vr_player_mesh.h"
#include "vr_home_appearance.h"
namespace spudzware {
// GL resources belong exclusively to the existing launcher home worker/context.
struct PlayerRenderer {
 GLuint program=0,texture=0,vao=0,vbo=0;GLsizei count=0;uint64_t version=0;int currentPose=-1;
 bool init(){
  const char* vs="#version 300 es\nlayout(location=0) in vec3 p;layout(location=1) in vec2 uv;layout(location=2) in float light;uniform mat4 vp;uniform vec3 offset;uniform float clock;out vec2 tex;out float shade;void main(){float a=-.18+.035*sin(clock*.6);mat2 rot=mat2(cos(a),-sin(a),sin(a),cos(a));vec3 pos=p;pos.xz=rot*pos.xz;pos+=offset;pos.y+=.007*sin(clock*1.2);gl_Position=vp*vec4(pos,1);tex=uv;shade=light;}";
  const char* fs="#version 300 es\nprecision highp float;uniform sampler2D skin;in vec2 tex;in float shade;out vec4 color;void main(){vec4 p=texture(skin,tex);if(p.a<.5)discard;color=vec4(p.rgb*shade,1);}";
  GLuint shaders[2]={glCreateShader(GL_VERTEX_SHADER),glCreateShader(GL_FRAGMENT_SHADER)};
  const char* sources[]={vs,fs};bool ok=true;for(int i=0;i<2;i++){glShaderSource(shaders[i],1,&sources[i],nullptr);glCompileShader(shaders[i]);GLint status=0;glGetShaderiv(shaders[i],GL_COMPILE_STATUS,&status);ok=ok&&status;}
  if(ok){program=glCreateProgram();for(auto s:shaders)glAttachShader(program,s);glLinkProgram(program);GLint status=0;glGetProgramiv(program,GL_LINK_STATUS,&status);ok=status;}
  for(auto s:shaders)if(s)glDeleteShader(s);if(!ok){destroy();return false;}
  glGenTextures(1,&texture);glBindTexture(GL_TEXTURE_2D,texture);glTexStorage2D(GL_TEXTURE_2D,1,GL_RGBA8,64,64);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_NEAREST);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
  glGenVertexArrays(1,&vao);glGenBuffers(1,&vbo);glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,vbo);
  glEnableVertexAttribArray(0);glVertexAttribPointer(0,3,GL_FLOAT,GL_FALSE,sizeof(PlayerVertex),nullptr);
  glEnableVertexAttribArray(1);glVertexAttribPointer(1,2,GL_FLOAT,GL_FALSE,sizeof(PlayerVertex),(void*)(3*sizeof(float)));
  glEnableVertexAttribArray(2);glVertexAttribPointer(2,1,GL_FLOAT,GL_FALSE,sizeof(PlayerVertex),(void*)(5*sizeof(float)));return true;
 }
 void upload(const std::vector<uint8_t>& rgba,bool slim,uint64_t next,int pose){
  pose=std::clamp(pose,0,2);if(!program||rgba.size()!=64*64*4||(version==next&&currentPose==pose))return;
  auto mesh=playerMesh(slim,pose);currentPose=pose;count=mesh.size();glBindVertexArray(vao);glBindBuffer(GL_ARRAY_BUFFER,vbo);glBufferData(GL_ARRAY_BUFFER,mesh.size()*sizeof(PlayerVertex),mesh.data(),GL_STATIC_DRAW);
  glBindTexture(GL_TEXTURE_2D,texture);glTexSubImage2D(GL_TEXTURE_2D,0,0,0,64,64,GL_RGBA,GL_UNSIGNED_BYTE,rgba.data());version=next;
 }
 void draw(const std::array<float,16>& vp,HomePlayerPlacement placement,float clock){
  if(!program||!version||!count)return;glUseProgram(program);glUniformMatrix4fv(glGetUniformLocation(program,"vp"),1,GL_FALSE,vp.data());glUniform3f(glGetUniformLocation(program,"offset"),placement.x,placement.y,placement.z);glUniform1f(glGetUniformLocation(program,"clock"),clock);glActiveTexture(GL_TEXTURE0);glBindTexture(GL_TEXTURE_2D,texture);glUniform1i(glGetUniformLocation(program,"skin"),0);glBindVertexArray(vao);glEnable(GL_DEPTH_TEST);glDrawArrays(GL_TRIANGLES,0,count);
 }
 void destroy(){if(vbo)glDeleteBuffers(1,&vbo);if(vao)glDeleteVertexArrays(1,&vao);if(texture)glDeleteTextures(1,&texture);if(program)glDeleteProgram(program);vbo=vao=texture=program=0;count=0;version=0;}
};
}
