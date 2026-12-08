// Execute the production controller with deterministic XR/GLES doubles.
#include "xr_copy_ab.h"
#include <cassert>
#include <cstring>
#include <iostream>
#include <map>
#include <vector>
using namespace spudzware;
static uint64_t ticks=1000000000ULL;
static int finishes=0,reads=0,errorCalls=0;
static bool black=false,mismatch=false,alphaMismatch=false,finishError=false,copyError=false,readError=false,stuckError=false;
static std::vector<GLenum> errorQueue;
static std::map<GLuint,int> pending;
static GLint packBuffer=53,packAlignment=8,packRow=200,packRows=7,packPixels=9;
static uint64_t clockNs(){ticks+=1000;return ticks;}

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
static void integer(GLenum name,GLint* out){
 switch(name){case GL_READ_FRAMEBUFFER_BINDING:*out=readFbo;break;case GL_DRAW_FRAMEBUFFER_BINDING:*out=drawFbo;break;
 case GL_PIXEL_PACK_BUFFER_BINDING:*out=packBuffer;break;case GL_PACK_ALIGNMENT:*out=packAlignment;break;case GL_PACK_ROW_LENGTH:*out=packRow;break;case GL_PACK_SKIP_ROWS:*out=packRows;break;case GL_PACK_SKIP_PIXELS:*out=packPixels;break;default:assert(false);}
}
static GLboolean texture(GLuint id){return pixels.count(id)?GL_TRUE:GL_FALSE;}
static void gen(GLsizei n,GLuint* out){for(int i=0;i<n;i++)out[i]=nextFbo++;}
static void bind(GLenum target,GLuint id){if(target==GL_READ_FRAMEBUFFER)readFbo=id;else{assert(target==GL_DRAW_FRAMEBUFFER);drawFbo=id;}}
static void attach(GLenum target,GLenum attachment,GLenum kind,GLuint id,GLint level){assert(attachment==GL_COLOR_ATTACHMENT0&&kind==GL_TEXTURE_2D&&level==0);attachments[target==GL_READ_FRAMEBUFFER?readFbo:drawFbo]=id;}
static GLenum status(GLenum){return incomplete?GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT:GL_FRAMEBUFFER_COMPLETE;}
static void readBuffer(GLenum name){assert(name==GL_COLOR_ATTACHMENT0&&readFbo>=500);}
static void blit(GLint x,GLint y,GLint w,GLint h,GLint dx,GLint dy,GLint dw,GLint dh,GLbitfield bits,GLenum filter){
 assert(!x&&!y&&!dx&&!dy&&w==100&&h==110&&dw==w&&dh==h&&bits==GL_COLOR_BUFFER_BIT&&filter==GL_NEAREST&&!scissor);
 assert(attachments[readFbo]!=attachments[drawFbo]);pending[attachments[drawFbo]]=pixels[attachments[readFbo]];if(copyError)errorQueue.push_back(GL_INVALID_OPERATION);++blits;operations.push_back("copy");
}
static void del(GLsizei n,const GLuint* ids){for(int i=0;i<n;i++)attachments.erase(ids[i]);}
static GLboolean enabled(GLenum v){assert(v==GL_SCISSOR_TEST);return scissor;}
static void enable(GLenum v){assert(v==GL_SCISSOR_TEST);scissor=true;}
static void disable(GLenum v){assert(v==GL_SCISSOR_TEST);scissor=false;}
static void flush(){++flushes;operations.push_back("flush");}
static EGLContext context(){return current;}
static EGLDisplay getDisplay(){return display;}
static GLenum error(){++errorCalls;if(stuckError)return 0x0507; if(errorQueue.empty())return GL_NO_ERROR;auto code=errorQueue.front();errorQueue.erase(errorQueue.begin());return code;}
static void finish(){++finishes;operations.push_back("finish");for(auto entry:pending)pixels[entry.first]=entry.second;pending.clear();if(finishError)errorQueue.push_back(GL_INVALID_OPERATION);}
static void bindBuffer(GLenum target,GLuint buffer){assert(target==GL_PIXEL_PACK_BUFFER);packBuffer=buffer;}
static void store(GLenum name,GLint value){switch(name){case GL_PACK_ALIGNMENT:packAlignment=value;break;case GL_PACK_ROW_LENGTH:packRow=value;break;case GL_PACK_SKIP_ROWS:packRows=value;break;case GL_PACK_SKIP_PIXELS:packPixels=value;break;default:assert(false);}}
static void readPixels(GLint x,GLint y,GLsizei w,GLsizei h,GLenum format,GLenum type,void* buffer){
 assert(!x&&!y&&w==100&&h==110&&format==GL_RGBA&&type==GL_UNSIGNED_BYTE&&buffer);
 assert(!packBuffer&&packAlignment==1&&!packRow&&!packRows&&!packPixels);++reads;operations.push_back("read");
 auto* p=(unsigned char*)buffer;GLuint texture=attachments[readFbo];bool fresh=texture>=1000;
 for(int i=0;i<w*h;i++){p[4*i]=black?0:pixels[texture];p[4*i+1]=black?0:i%251;p[4*i+2]=black?0:i%7;p[4*i+3]=black?0:(i%2?255:0);}
 if(fresh&&mismatch)p[0]^=1;
 if(fresh&&alphaMismatch)p[3]^=1;
 if(readError)errorQueue.push_back(GL_INVALID_OPERATION);
}
static CopyAbGl gl(){return {integer,texture,gen,bind,attach,status,readBuffer,blit,del,enabled,enable,disable,flush,context,getDisplay,finish,error,readPixels,bindBuffer,store,clockNs};}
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
static int spaceCalls=0;static XrResult spaceResult=XR_SUCCESS;static bool nullSpace=false;
static XrResult createSpace(XrSession owner,const XrReferenceSpaceCreateInfo* info,XrSpace* out){
 assert(owner==(XrSession)7&&info->type==XR_TYPE_REFERENCE_SPACE_CREATE_INFO&&!info->next&&info->referenceSpaceType==XR_REFERENCE_SPACE_TYPE_VIEW);
 XrPosef identity{};identity.orientation.w=1;assert(!std::memcmp(&identity,&info->poseInReferenceSpace,sizeof(identity)));++spaceCalls;*out=nullSpace?XR_NULL_HANDLE:(XrSpace)77;return spaceResult;
}
static CopyAbXr xr(){return {create,enumerate,acquire,wait,release,createSpace};}
struct Fixture {
 CopyAb ab{true,false,true};XrSession owner=(XrSession)7;XrSwapchain chains[2]={(XrSwapchain)30,(XrSwapchain)31};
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
 void render(bool crossBoundary=false){
  XrFrameState state{};state.type=XR_TYPE_FRAME_STATE;state.shouldRender=XR_TRUE;ab.frame(owner,XR_SUCCESS,&state);
  for(int i=0;i<2;i++){uint32_t index=i?1:2;pixels[100+i*10+index]=i?202:101;ab.acquired(chains[i],XR_SUCCESS,index);ab.waited(chains[i],XR_SUCCESS);ab.beforeRelease(chains[i],xr());ab.released(chains[i],XR_SUCCESS);if(i==0&&crossBoundary)ticks+=2000000ULL;}
 }
};


static void restored(){assert(readFbo==37&&drawFbo==42&&scissor&&attachments.empty());assert(packBuffer==53&&packAlignment==8&&packRow==200&&packRows==7&&packPixels==9);assert(!reads);}
static void submit(Fixture& f,bool quad){
 auto info=f.info;auto projection=f.projection;XrCompositionLayerProjectionView views[2];std::memcpy(views,f.views,sizeof(views));
 CopyAbSelection selection;auto* ptr=f.ab.select(f.owner,&f.info,ticks,selection);assert(ptr==&selection.end&&selection.fresh&&selection.isQuad==quad);
 assert(ptr->displayTime==f.info.displayTime&&ptr->environmentBlendMode==XR_ENVIRONMENT_BLEND_MODE_OPAQUE&&ptr->layerCount==1&&!ptr->next);
 auto* layer=ptr->layers[0];assert(layer->layerFlags==0&&!layer->next);
 if(quad){
  assert(layer->type==XR_TYPE_COMPOSITION_LAYER_QUAD);auto* q=(const XrCompositionLayerQuad*)layer;
  assert(q==&selection.quad&&q->space==(XrSpace)77&&q->eyeVisibility==XR_EYE_VISIBILITY_BOTH);
  assert(q->subImage.swapchain==(XrSwapchain)uintptr_t(f.views[0].subImage.swapchain==f.chains[0]?100:101));
  assert(!q->subImage.imageArrayIndex&&!q->subImage.imageRect.offset.x&&!q->subImage.imageRect.offset.y);
  assert(q->subImage.imageRect.extent.width==100&&q->subImage.imageRect.extent.height==110);
  assert(q->pose.position.x==0&&q->pose.position.y==0&&q->pose.position.z==-2&&q->pose.orientation.x==0&&q->pose.orientation.y==0&&q->pose.orientation.z==0&&q->pose.orientation.w==1);
  assert(q->size.width==.8f&&q->size.height>.8799f&&q->size.height<.8801f);
 }else{
  assert(layer->type==XR_TYPE_COMPOSITION_LAYER_PROJECTION);auto* p=(const XrCompositionLayerProjection*)layer;assert(p->space==projection.space&&p->viewCount==2);
  for(int i=0;i<2;i++){auto expected=views[i];expected.subImage.swapchain=(XrSwapchain)uintptr_t(views[i].subImage.swapchain==f.chains[0]?100:101);assert(!std::memcmp(&expected,&p->views[i],sizeof(expected)));}
 }
 assert(!std::memcmp(&info,&f.info,sizeof(info))&&!std::memcmp(&projection,&f.projection,sizeof(projection))&&!std::memcmp(views,f.views,sizeof(views)));
 f.ab.submitted(XR_SUCCESS,12345);restored();
}
static void abortAndOriginal(Fixture& f,const char* reason){CopyAbSelection selection;assert(f.ab.select(f.owner,&f.info,ticks,selection)==&f.info);auto snapshot=f.ab.snapshot();assert(snapshot.find("\"aborted\":true")!=std::string::npos&&snapshot.find(reason)!=std::string::npos);restored();std::cout<<snapshot<<'\n';}
int main(int argc,char** argv){
 assert(argc==2);std::string mode=argv[1];
 if(mode.rfind("env-",0)==0){
  for(auto* name:{"SPUDZWARE_XR_COPY_AB","SPUDZWARE_XR_COPY_COMPLETION_AB","SPUDZWARE_XR_COPY_COMPOSITION_AB","SPUDZWARE_XR_PIXEL_DIAGNOSTICS","SPUDZWARE_XR_KNOWN_COLOR","SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR","SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR"})unsetenv(name);
  assert(!copy_ab_requested()&&!copy_composition_requested());
  if(mode!="env-off")setenv("SPUDZWARE_XR_COPY_COMPOSITION_AB",mode=="env-zero"?"0":"1",1);
  if(mode=="env-old")setenv("SPUDZWARE_XR_COPY_AB","1",1);
  if(mode=="env-completion")setenv("SPUDZWARE_XR_COPY_COMPLETION_AB","1",1);
  if(mode=="env-all"){setenv("SPUDZWARE_XR_COPY_AB","1",1);setenv("SPUDZWARE_XR_COPY_COMPLETION_AB","1",1);}
  if(mode=="env-pixels")setenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS","1",1);
  if(mode=="env-color")setenv("SPUDZWARE_XR_KNOWN_COLOR","1",1);
  if(mode=="env-images")setenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR","unused",1);
  if(mode=="env-ring")setenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR","unused",1);
  bool wanted=mode=="env-on"||mode=="env-late";assert(copy_ab_requested()==wanted&&copy_composition_requested()==wanted&&!copy_completion_requested());puts("PASS composition environment gate");return 0;
 }
 if(mode=="disabled"){
  reset();CopyAb ab(false,false,true);ab.session((XrSession)7,display,current,gl());ab.beforeRelease((XrSwapchain)30,xr());CopyAbSelection selection;XrFrameEndInfo info{};assert(ab.select((XrSession)7,&info,ticks,selection)==&info&&!finishes&&!blits&&!spaceCalls&&!errorCalls&&!reads);std::cout<<ab.snapshot()<<'\n';return 0;
 }
 if(mode=="missing-finish"||mode=="no-readback-dispatch"){
  auto g=gl();if(mode=="missing-finish")g.finish=nullptr;else{g.readPixels=nullptr;g.bindBuffer=nullptr;g.pixelStore=nullptr;}
  CopyAb ab(true,false,true);ab.session((XrSession)7,display,current,g);auto snapshot=ab.snapshot();assert((snapshot.find("COMPOSITION_DISPATCH_UNAVAILABLE")!=std::string::npos)==(mode=="missing-finish"));std::cout<<snapshot<<'\n';return 0;
 }
 Fixture f;
 if(mode=="space-failure")spaceResult=XR_ERROR_REFERENCE_SPACE_UNSUPPORTED;
 if(mode=="space-null")nullSpace=true;
 if(mode=="missing-space"){
  XrFrameState state{};state.shouldRender=XR_TRUE;f.ab.frame(f.owner,XR_SUCCESS,&state);f.ab.acquired(f.chains[0],XR_SUCCESS,2);f.ab.waited(f.chains[0],XR_SUCCESS);auto dispatch=xr();dispatch.createSpace=nullptr;f.ab.beforeRelease(f.chains[0],dispatch);abortAndOriginal(f,"VIEW_SPACE_DISPATCH_UNAVAILABLE");assert(!blits&&!finishes&&!spaceCalls);return 0;
 }
 if(mode=="timeout")waitResult=XR_TIMEOUT_EXPIRED;
 if(mode=="finish-error")finishError=true;
 if(mode=="incomplete")incomplete=true;
 if(mode=="wrong-context")current=(EGLContext)99;
 if(mode=="preexisting")errorQueue={GL_INVALID_ENUM};
 f.render();
 if(mode=="space-failure"||mode=="space-null"){abortAndOriginal(f,"VIEW_SPACE_CREATION_FAILED");assert(spaceCalls==1&&!blits&&!acquireCalls&&!finishes);return 0;}
 if(mode=="timeout"){abortAndOriginal(f,"FRESH_WAIT_FAILED_OR_TIMEOUT");assert(!blits&&!releaseCalls&&!finishes);return 0;}
 if(mode=="finish-error"){abortAndOriginal(f,"COMPLETION_GL_OR_READBACK_FAILURE");assert(finishes==1&&releaseCalls==1);return 0;}
 if(mode=="incomplete"){abortAndOriginal(f,"COPY_FRAMEBUFFER_INCOMPLETE");assert(!blits&&!finishes&&releaseCalls==1);return 0;}
 if(mode=="wrong-context"){abortAndOriginal(f,"COPY_PRECONDITIONS_FAILED");assert(!blits&&!spaceCalls&&!finishes);return 0;}
 if(mode=="flags"||mode=="blend"||mode=="space-alias"||mode=="null-projection-space"){
  if(mode=="flags")f.projection.layerFlags=XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT;
  if(mode=="blend")f.info.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_ADDITIVE;
  if(mode=="space-alias")f.projection.space=(XrSpace)77;
  if(mode=="null-projection-space")f.projection.space=XR_NULL_HANDLE;
  abortAndOriginal(f,"COMPOSITION_BASELINE_OR_SPACE_UNSUPPORTED");return 0;
 }
 submit(f,false);assert(finishes==2&&blits==2&&releaseCalls==2&&spaceCalls==1);
 if(mode=="focus-loss"){f.ab.state(f.owner,XR_SESSION_STATE_VISIBLE);ticks=22000000000ULL;f.render();abortAndOriginal(f,"FOCUS_LOST_DURING_AB");assert(finishes==2);return 0;}
 if(mode=="end-error"){f.ab.submitted(XR_FRAME_DISCARDED);abortAndOriginal(f,"END_FRAME_NOT_SUCCESS");return 0;}
 if(mode=="clock-reversed"){ticks=1;f.render();abortAndOriginal(f,"PHASE_CLOCK_REVERSED");return 0;}
 if(mode=="reverse-eye-order")std::swap(f.views[0],f.views[1]);
 if(mode=="frame-boundaries"){
  ticks=20999000000ULL;f.render(true);submit(f,false);assert(finishes==4);
  ticks=40999000000ULL;f.render(true);submit(f,true);assert(finishes==6);
 }else{
  ticks=21010000000ULL;f.render();submit(f,true);assert(finishes==4);
  ticks=31010000000ULL;f.render();submit(f,true);assert(finishes==6&&!reads); // No old 4055 readback at B+10.
 }
 ticks=41010000000ULL;f.render();submit(f,false);assert(finishes==8&&!reads&&spaceCalls==1&&createdShapes.size()==2);
 ticks=61010000000ULL;int prior=blits;f.render();CopyAbSelection end;assert(f.ab.select(f.owner,&f.info,ticks,end)==&f.info&&blits==prior&&finishes==8&&!reads);restored();
 auto snapshot=f.ab.snapshot();assert(snapshot.find("COMPLETE_ORIGINAL")!=std::string::npos&&snapshot.find("\"aborted\":false")!=std::string::npos);std::cout<<snapshot<<'\n';return 0;
}
