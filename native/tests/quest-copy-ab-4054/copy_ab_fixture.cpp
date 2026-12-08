// Execute the production controller with deterministic XR/GLES doubles.
#include "xr_copy_ab.h"
#include <cassert>
#include <cstring>
#include <iostream>
#include <map>
#include <vector>
using namespace spudzware;
static EGLContext current=(EGLContext)3;
static EGLDisplay display=(EGLDisplay)1;
static GLint readFbo=37,drawFbo=42;
static bool scissor=true,incomplete=false;
static int blits=0,flushes=0,releaseCalls=0,acquireCalls=0,waitCalls=0;
static uintptr_t nextChain=100;
static GLuint nextFbo=500;
static XrResult acquireResult=XR_SUCCESS,waitResult=XR_SUCCESS,releaseResult=XR_SUCCESS;
static uint32_t freshCount=3;
static std::map<GLuint,int> pixels;
static std::map<GLuint,GLuint> attachments;
static std::map<uintptr_t,int> chainAcquires;
static std::vector<std::string> operations;
static std::vector<XrSwapchainCreateInfo> createdShapes;
static void reset(){
 current=(EGLContext)3;display=(EGLDisplay)1;readFbo=37;drawFbo=42;scissor=true;incomplete=false;
 blits=flushes=releaseCalls=acquireCalls=waitCalls=0;nextChain=100;nextFbo=500;freshCount=3;
 acquireResult=waitResult=releaseResult=XR_SUCCESS;pixels.clear();attachments.clear();chainAcquires.clear();operations.clear();createdShapes.clear();
}
static void integer(GLenum name,GLint* out){assert(name==GL_READ_FRAMEBUFFER_BINDING||name==GL_DRAW_FRAMEBUFFER_BINDING);*out=name==GL_READ_FRAMEBUFFER_BINDING?readFbo:drawFbo;}
static GLboolean texture(GLuint id){return pixels.count(id)?GL_TRUE:GL_FALSE;}
static void gen(GLsizei n,GLuint* out){for(int i=0;i<n;i++)out[i]=nextFbo++;}
static void bind(GLenum target,GLuint id){if(target==GL_READ_FRAMEBUFFER)readFbo=id;else{assert(target==GL_DRAW_FRAMEBUFFER);drawFbo=id;}}
static void attach(GLenum target,GLenum attachment,GLenum kind,GLuint id,GLint level){assert(attachment==GL_COLOR_ATTACHMENT0&&kind==GL_TEXTURE_2D&&level==0);attachments[target==GL_READ_FRAMEBUFFER?readFbo:drawFbo]=id;}
static GLenum status(GLenum){return incomplete?GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT:GL_FRAMEBUFFER_COMPLETE;}
static void readBuffer(GLenum name){assert(name==GL_COLOR_ATTACHMENT0&&readFbo>=500);}
static void blit(GLint x,GLint y,GLint w,GLint h,GLint dx,GLint dy,GLint dw,GLint dh,GLbitfield bits,GLenum filter){
 assert(!x&&!y&&!dx&&!dy&&w==100&&h==110&&dw==w&&dh==h&&bits==GL_COLOR_BUFFER_BIT&&filter==GL_NEAREST&&!scissor);
 assert(attachments[readFbo]!=attachments[drawFbo]);pixels[attachments[drawFbo]]=pixels[attachments[readFbo]];++blits;operations.push_back("copy");
}
static void del(GLsizei n,const GLuint* ids){for(int i=0;i<n;i++)attachments.erase(ids[i]);}
static GLboolean enabled(GLenum v){assert(v==GL_SCISSOR_TEST);return scissor;}
static void enable(GLenum v){assert(v==GL_SCISSOR_TEST);scissor=true;}
static void disable(GLenum v){assert(v==GL_SCISSOR_TEST);scissor=false;}
static void flush(){++flushes;operations.push_back("flush");}
static EGLContext context(){return current;}
static EGLDisplay getDisplay(){return display;}
static CopyAbGl gl(){return {integer,texture,gen,bind,attach,status,readBuffer,blit,del,enabled,enable,disable,flush,context,getDisplay};}
static XrResult create(XrSession owner,const XrSwapchainCreateInfo* shape,XrSwapchain* out){assert(owner==(XrSession)7);createdShapes.push_back(*shape);*out=(XrSwapchain)nextChain++;operations.push_back("create");return XR_SUCCESS;}
static XrResult enumerate(XrSwapchain chain,uint32_t cap,uint32_t* count,XrSwapchainImageBaseHeader* out){
 *count=freshCount;if(!cap)return XR_SUCCESS;assert(cap==freshCount);
 auto* images=reinterpret_cast<XrSwapchainImageOpenGLESKHR*>(out);
 for(uint32_t i=0;i<freshCount;i++){assert(images[i].type==XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR&&!images[i].next);images[i].image=1000+uintptr_t(chain)*10+i;pixels[images[i].image]=0;}
 return XR_SUCCESS;
}
static XrResult acquire(XrSwapchain chain,const XrSwapchainImageAcquireInfo* info,uint32_t* index){assert(info->type==XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO&&!info->next);++acquireCalls;operations.push_back("acquire");*index=(chainAcquires[uintptr_t(chain)]+++1)%3;return acquireResult;}
static XrResult wait(XrSwapchain,const XrSwapchainImageWaitInfo* info){assert(info->timeout==20000000);++waitCalls;operations.push_back("wait");return waitResult;}
static XrResult release(XrSwapchain,const XrSwapchainImageReleaseInfo*){++releaseCalls;operations.push_back("release");return releaseResult;}
static CopyAbXr xr(){return {create,enumerate,acquire,wait,release};}
struct Fixture {
 CopyAb ab{true};XrSession owner=(XrSession)7;XrSwapchain chains[2]={(XrSwapchain)30,(XrSwapchain)31};
 XrCompositionLayerProjectionView views[2]{};XrCompositionLayerProjection projection{};const XrCompositionLayerBaseHeader* layers[1]{};XrFrameEndInfo info{};
 Fixture(){
  reset();ab.session(owner,display,current,gl());
  XrSwapchainCreateInfo shape{};shape.type=XR_TYPE_SWAPCHAIN_CREATE_INFO;shape.width=100;shape.height=110;shape.arraySize=shape.sampleCount=shape.faceCount=shape.mipCount=1;shape.format=GL_RGBA8;shape.usageFlags=XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT;
  for(int eye=0;eye<2;eye++){
   XrSwapchainCreateInfo adjusted{};auto* changed=ab.sourceInfo(owner,&shape,adjusted);assert(changed!=&shape&&(changed->usageFlags&XR_SWAPCHAIN_USAGE_TRANSFER_SRC_BIT));assert(shape.usageFlags==XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT);
   ab.created(owner,changed,XR_SUCCESS,chains[eye]);
   XrSwapchainImageOpenGLESKHR images[3]{};for(int i=0;i<3;i++){images[i].type=XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR;images[i].image=100+eye*10+i;pixels[images[i].image]=0;}
   ab.enumerated(chains[eye],XR_SUCCESS,0,3,nullptr);ab.enumerated(chains[eye],XR_SUCCESS,3,3,reinterpret_cast<XrSwapchainImageBaseHeader*>(images));
   views[eye].type=XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW;views[eye].pose.orientation.w=1;views[eye].pose.position.x=eye?.032f:-.032f;views[eye].fov={-.8f,.7f,.9f,-.6f};views[eye].subImage={chains[eye],{{0,0},{100,110}},0};
  }
  projection.type=XR_TYPE_COMPOSITION_LAYER_PROJECTION;projection.space=(XrSpace)9;projection.viewCount=2;projection.views=views;
  layers[0]=reinterpret_cast<const XrCompositionLayerBaseHeader*>(&projection);info.type=XR_TYPE_FRAME_END_INFO;info.displayTime=123456;info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;info.layerCount=1;info.layers=layers;
  ab.state(owner,XR_SESSION_STATE_FOCUSED);
 }
 void render(){
  XrFrameState state{};state.type=XR_TYPE_FRAME_STATE;state.shouldRender=XR_TRUE;ab.frame(owner,XR_SUCCESS,&state);
  for(int i=0;i<2;i++){uint32_t index=i?1:2;pixels[100+i*10+index]=i?202:101;ab.acquired(chains[i],XR_SUCCESS,index);ab.waited(chains[i],XR_SUCCESS);ab.beforeRelease(chains[i],xr());ab.released(chains[i],XR_SUCCESS);}
 }
};
int main(int argc,char** argv){
 assert(argc==2);std::string mode=argv[1];
 if(mode.rfind("env-",0)==0){
  unsetenv("SPUDZWARE_XR_COPY_AB");unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");unsetenv("SPUDZWARE_XR_KNOWN_COLOR");unsetenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR");unsetenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR");
  if(mode=="env-late"){assert(!copy_ab_requested());setenv("SPUDZWARE_XR_COPY_AB","1",1);assert(copy_ab_requested());std::cout<<"PASS env-late\n";return 0;}
  if(mode!="env-off")setenv("SPUDZWARE_XR_COPY_AB",mode=="env-zero"?"0":"1",1);
  if(mode=="env-color")setenv("SPUDZWARE_XR_KNOWN_COLOR","1",1);
  if(mode=="env-pixels")setenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS","1",1);
  if(mode=="env-images")setenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR","unused",1);
  if(mode=="env-metadata")setenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR","unused",1);
  assert(copy_ab_requested()==(mode=="env-on"));std::cout<<"PASS "<<mode<<'\n';return 0;
 }
 if(mode=="disabled"){
  reset();CopyAb off(false);off.session((XrSession)7,display,current,gl());XrSwapchainCreateInfo source{},adjusted{};assert(off.sourceInfo((XrSession)7,&source,adjusted)==&source);CopyAbSelection selection;XrFrameEndInfo info{};assert(off.select((XrSession)7,&info,1,selection)==&info);off.beforeRelease((XrSwapchain)30,xr());assert(!blits&&!acquireCalls);std::cout<<off.snapshot()<<'\n';return 0;
 }
 Fixture f;
 if(mode=="flow"){
  auto originalInfo=f.info;auto originalProjection=f.projection;XrCompositionLayerProjectionView originalViews[2];std::memcpy(originalViews,f.views,sizeof(f.views));
  for(int phase=0;phase<4;phase++){
   int priorBlits=blits,priorAcquire=acquireCalls,priorRelease=releaseCalls;f.render();
   CopyAbSelection selection;auto* selected=f.ab.select(f.owner,&f.info,1000000000ULL+phase*20000000000ULL,selection);
   if(phase==1){assert(selected==&selection.end&&selection.fresh);assert(selected->displayTime==f.info.displayTime&&selected->environmentBlendMode==f.info.environmentBlendMode);
    auto* projection=reinterpret_cast<const XrCompositionLayerProjection*>(selected->layers[0]);assert(projection->space==f.projection.space&&projection->views==selection.views.data());
    for(int i=0;i<2;i++){assert(projection->views[i].subImage.swapchain==(XrSwapchain)uintptr_t(100+i));auto expected=originalViews[i];expected.subImage.swapchain=(XrSwapchain)uintptr_t(100+i);assert(!std::memcmp(&expected,&projection->views[i],sizeof(expected)));}
   }else assert(selected==&f.info&&!selection.fresh);
   assert(blits-priorBlits==2&&acquireCalls-priorAcquire==2&&releaseCalls-priorRelease==2);
   assert(readFbo==37&&drawFbo==42&&scissor&&attachments.empty());assert(!std::memcmp(&f.info,&originalInfo,sizeof(f.info)));assert(!std::memcmp(&f.projection,&originalProjection,sizeof(f.projection)));assert(!std::memcmp(f.views,originalViews,sizeof(f.views)));
   f.ab.submitted(XR_SUCCESS);
  }
  assert(createdShapes.size()==2);for(auto& shape:createdShapes)assert(shape.usageFlags==(XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT|XR_SWAPCHAIN_USAGE_TRANSFER_DST_BIT));
  assert(pixels[2000+1]==101&&pixels[2010+1]==202); // Final cycle used independent fresh index1.
  assert(flushes==blits&&blits==8);std::cout<<f.ab.snapshot()<<'\n';return 0;
 }
 if(mode=="timeout")waitResult=XR_TIMEOUT_EXPIRED;
 if(mode=="acquire-failure")acquireResult=XR_ERROR_RUNTIME_FAILURE;
 if(mode=="release-failure")releaseResult=XR_ERROR_RUNTIME_FAILURE;
 if(mode=="incomplete")incomplete=true;
 if(mode=="wrong-context")current=(EGLContext)99;
 if(mode=="image-count")freshCount=2;
 if(mode=="missing-dispatch"){
  XrFrameState state{};state.shouldRender=XR_TRUE;f.ab.frame(f.owner,XR_SUCCESS,&state);f.ab.acquired(f.chains[0],XR_SUCCESS,2);f.ab.waited(f.chains[0],XR_SUCCESS);auto missing=xr();missing.wait=nullptr;f.ab.beforeRelease(f.chains[0],missing);
 }else
 if(mode=="source-wait"){
  XrFrameState state{};state.shouldRender=XR_TRUE;f.ab.frame(f.owner,XR_SUCCESS,&state);f.ab.acquired(f.chains[0],XR_SUCCESS,2);f.ab.waited(f.chains[0],XR_TIMEOUT_EXPIRED);f.ab.beforeRelease(f.chains[0],xr());
 }else if(mode=="source-reacquire"){
  f.ab.acquired(f.chains[0],XR_SUCCESS,2);f.ab.acquired(f.chains[0],XR_SUCCESS,1);f.ab.beforeRelease(f.chains[0],xr());
 }else{f.render();}
 if(mode=="focus-loss"){CopyAbSelection first;f.ab.select(f.owner,&f.info,1,first);f.ab.state(f.owner,XR_SESSION_STATE_VISIBLE);}
 if(mode=="end-error"){CopyAbSelection first;f.ab.select(f.owner,&f.info,1,first);f.ab.submitted(XR_FRAME_DISCARDED);}
 if(mode=="wrong-subimage")f.views[1].subImage.imageArrayIndex=1;
 if(mode=="zero-layers")f.info.layerCount=0;
 if(mode=="extension")f.projection.next=&f.info;
 if(mode=="clock-reversed"){CopyAbSelection first;f.ab.select(f.owner,&f.info,23000000000ULL,first);}
 CopyAbSelection selection;assert(f.ab.select(f.owner,&f.info,22000000000ULL,selection)==&f.info&&!selection.fresh);
 std::string snapshot=f.ab.snapshot();assert(snapshot.find("\"aborted\":true")!=std::string::npos);
 if(mode=="timeout"||mode=="acquire-failure")assert(!blits&&!releaseCalls);
 if(mode=="incomplete")assert(!blits&&releaseCalls==1&&readFbo==37&&drawFbo==42&&scissor&&attachments.empty());
 if(mode=="source-wait"||mode=="source-reacquire"||mode=="wrong-context"||mode=="image-count"||mode=="missing-dispatch")assert(!blits);
 std::cout<<snapshot<<'\n';return 0;
}
