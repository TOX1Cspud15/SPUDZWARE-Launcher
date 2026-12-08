#include "xr_color_ab.h"
#include <cassert>
#include <cstring>
#include <iostream>
#include <vector>
using namespace spudzware;
static GLint draw=42,readF=37,pbo=83,align=8,row=19,rows=2,px=3,readBuf=GL_BACK;
static GLfloat clr[4]={.1f,.2f,.3f,.4f};static GLboolean maskV[4]={0,1,0,1};static bool scissor=true,incomplete=false,badPixels=false;
static EGLContext ctx=(EGLContext)3;static GLuint attached=0;static int clears=0,finishes=0,reads=0,gens=0,deletes=0;
static GLenum errorValue=0;static std::array<uint8_t,4> pixel={50,70,90,255};
static void integer(GLenum n,GLint* v){switch(n){case GL_DRAW_FRAMEBUFFER_BINDING:*v=draw;break;case GL_READ_FRAMEBUFFER_BINDING:*v=readF;break;case GL_PIXEL_PACK_BUFFER_BINDING:*v=pbo;break;case GL_PACK_ALIGNMENT:*v=align;break;case GL_PACK_ROW_LENGTH:*v=row;break;case GL_PACK_SKIP_ROWS:*v=rows;break;case GL_PACK_SKIP_PIXELS:*v=px;break;case GL_READ_BUFFER:*v=readBuf;break;default:assert(false);}}
static void boolean(GLenum n,GLboolean* v){assert(n==GL_COLOR_WRITEMASK);std::memcpy(v,maskV,sizeof(maskV));}
static void floating(GLenum n,GLfloat* v){assert(n==GL_COLOR_CLEAR_VALUE);std::memcpy(v,clr,sizeof(clr));}
static GLboolean enabled(GLenum n){assert(n==GL_SCISSOR_TEST);return scissor;}
static void enable(GLenum){scissor=true;}static void disable(GLenum){scissor=false;}
static void mask(GLboolean a,GLboolean b,GLboolean c,GLboolean d){maskV[0]=a;maskV[1]=b;maskV[2]=c;maskV[3]=d;}
static void color(GLfloat a,GLfloat b,GLfloat c,GLfloat d){clr[0]=a;clr[1]=b;clr[2]=c;clr[3]=d;}
static void clear(GLbitfield n){assert(n==GL_COLOR_BUFFER_BIT&&!scissor&&maskV[0]&&maskV[1]&&maskV[2]&&maskV[3]);++clears;for(int i=0;i<4;i++)pixel[i]=uint8_t(clr[i]*255+.5f);}
static void gen(GLsizei,GLuint* p){*p=91;++gens;}
static void bind(GLenum n,GLuint p){if(n!=GL_DRAW_FRAMEBUFFER)readF=p;if(n!=GL_READ_FRAMEBUFFER)draw=p;}
static void attach(GLenum,GLenum,GLenum,GLuint p,GLint){attached=p;}
static GLenum status(GLenum){return incomplete?GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT:GL_FRAMEBUFFER_COMPLETE;}
static void erase(GLsizei,const GLuint*){++deletes;}
static void readBuffer(GLenum n){readBuf=n;}static void buffer(GLenum,GLuint n){pbo=n;}
static void store(GLenum n,GLint v){switch(n){case GL_PACK_ALIGNMENT:align=v;break;case GL_PACK_ROW_LENGTH:row=v;break;case GL_PACK_SKIP_ROWS:rows=v;break;case GL_PACK_SKIP_PIXELS:px=v;break;default:assert(false);}}
static void read(GLint,GLint,GLsizei w,GLsizei h,GLenum,GLenum,void* out){assert(w==1&&h==1&&pbo==0&&align==1&&!row&&!rows&&!px);++reads;std::memcpy(out,badPixels?std::array<uint8_t,4>{0,0,0,0}.data():pixel.data(),4);}
static void finish(){++finishes;}static GLenum error(){auto r=errorValue;errorValue=0;return r;}
static EGLDisplay display(){return (EGLDisplay)1;}static EGLContext context(){return ctx;}
static ColorAbGl gl(){return {integer,boolean,floating,enabled,enable,disable,mask,color,clear,gen,bind,attach,status,erase,readBuffer,buffer,store,read,finish,error,display,context};}
static void restored(){assert(draw==42&&readF==37&&pbo==83&&align==8&&row==19&&rows==2&&px==3&&readBuf==GL_BACK&&scissor);assert(clr[0]==.1f&&clr[1]==.2f&&clr[2]==.3f&&clr[3]==.4f);assert(!maskV[0]&&maskV[1]&&!maskV[2]&&maskV[3]);assert(gens==deletes);}
struct Fixture {
 ColorProjectionAb ab;XrSession game=(XrSession)7;
 XrCompositionLayerProjectionView views[2]{};XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};
 const XrCompositionLayerBaseHeader* layers[1]{};XrFrameEndInfo info{XR_TYPE_FRAME_END_INFO};
 Fixture(){ab.session(game,(EGLDisplay)1,ctx,gl());ab.state(game,XR_SESSION_STATE_FOCUSED);projection.space=(XrSpace)1;projection.viewCount=2;projection.views=views;layers[0]=(const XrCompositionLayerBaseHeader*)&projection;info.layers=layers;info.layerCount=1;info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;info.displayTime=123;
  // Deliberately reverse numeric order: eye0 must follow projection, not map sorting.
  for(int i=0;i<2;i++){views[i].type=XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW;views[i].subImage.swapchain=(XrSwapchain)(uintptr_t)(i?30:31);views[i].subImage.imageRect={{0,0},{100,110}};views[i].pose.orientation.w=1;}
 }
 void frame(uint64_t ns,XrResult releaseResult=XR_SUCCESS,XrResult endResult=XR_SUCCESS,bool waited=true){
  XrFrameState state{XR_TYPE_FRAME_STATE};state.shouldRender=XR_TRUE;state.predictedDisplayTime=info.displayTime;ab.frame(game,XR_SUCCESS,&state,ns);ab.begin(XR_SUCCESS);
  for(int i=0;i<2;i++){pixel={50,70,90,255};ColorAbImage image;image.session=game;image.chain=views[i].subImage.swapchain;image.index=2;image.texture=100+i;image.width=100;image.height=110;image.array=image.samples=1;image.format=GL_SRGB8_ALPHA8;image.acquired=true;image.waited=waited;ab.beforeRelease(image);ab.released(image.chain,releaseResult);}
  auto prior=info;auto proj=projection;auto v0=views[0],v1=views[1];ab.beforeEnd(game,&info,ns);ab.submitted(endResult);
  assert(!std::memcmp(&prior,&info,sizeof(info))&&!std::memcmp(&proj,&projection,sizeof(projection))&&!std::memcmp(&v0,&views[0],sizeof(v0))&&!std::memcmp(&v1,&views[1],sizeof(v1)));restored();
 }
};
int main(int argc,char** argv){assert(argc==2);std::string mode=argv[1];
 if(mode=="env-off"||mode=="env-on"||mode=="env-invalid"){unsetenv("SPUDZWARE_XR_COLOR_AB");if(mode!="env-off")setenv("SPUDZWARE_XR_COLOR_AB",mode=="env-on"?"1":"true",1);assert(color_ab_requested()==(mode=="env-on"));std::cout<<"PASS\n";return 0;}
 Fixture f;f.frame(1000000000);assert(!clears&&!finishes);f.ab.event();
 if(mode=="flow"){
  f.frame(2000000000);assert(clears==0&&finishes==2&&reads==2);f.ab.event();
  f.frame(21000000000ULL);assert(clears==2&&finishes==4&&reads==4);auto b=f.ab.event();assert(b.find("projectionMatchedThisFrame\":true")!=std::string::npos);assert(b.find("B_SOLID_COLOR")!=std::string::npos&&b.find("[153,0,153,255]")!=std::string::npos&&b.find("[0,153,0,255]")!=std::string::npos);
  f.frame(31000000000ULL);assert(clears==2&&finishes==6&&reads==6);f.ab.event();
  f.frame(51000000000ULL);assert(clears==2&&finishes==6);auto s=f.ab.event();assert(s.find("DONE_RETURN_BASELINE")!=std::string::npos);std::cout<<s<<'\n';return 0;
 }
 if(mode=="focus-loss")f.ab.state(f.game,XR_SESSION_STATE_VISIBLE);
 else if(mode=="wrong-context"){ctx=(EGLContext)4;f.frame(2000000000);}
 else if(mode=="incomplete"){incomplete=true;f.frame(2000000000);}
 else if(mode=="preexisting-gl-error"){errorValue=GL_INVALID_OPERATION;f.frame(2000000000);}
 else if(mode=="release-failure")f.frame(2000000000,XR_ERROR_RUNTIME_FAILURE);
 else if(mode=="end-discarded")f.frame(2000000000,XR_SUCCESS,XR_FRAME_DISCARDED);
 else if(mode=="unwaited")f.frame(2000000000,XR_SUCCESS,XR_SUCCESS,false);
 else if(mode=="layout-changed"){f.projection.layerFlags=XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;f.frame(2000000000);}
 else if(mode=="bad-color"){f.frame(2000000000);f.ab.event();badPixels=true;f.frame(21000000000ULL);}
 else if(mode=="phase-skipped")f.frame(32000000000ULL);
 else if(mode=="session-replaced")f.ab.session((XrSession)8,(EGLDisplay)1,ctx,gl());
 else assert(false);
 auto s=f.ab.event();assert(s.find("ABORTED")!=std::string::npos);std::cout<<s<<'\n';
}
