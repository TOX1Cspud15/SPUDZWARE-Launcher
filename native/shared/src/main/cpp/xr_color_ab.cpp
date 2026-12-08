#include "xr_color_ab.h"
#include <chrono>
#include <cstdlib>
#include <cstring>
#include <sstream>

namespace spudzware {
bool color_ab_requested(){const char* v=std::getenv("SPUDZWARE_XR_COLOR_AB");return v&&std::strcmp(v,"1")==0;}
ColorProjectionAb& color_ab(){static auto* value=new ColorProjectionAb;return *value;}
static uint64_t steadyNs(){return std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();}
static const char* name(int p){return p==0?"A_MINECRAFT":p==1?"B_SOLID_COLOR":p==2?"A_RETURN_MINECRAFT":"WAITING";}
void ColorProjectionAb::note(){
 std::ostringstream o;o<<"{\"phase\":\""<<(aborted_?"ABORTED":done_?"DONE_RETURN_BASELINE":name(phase_))<<"\",\"reason\":\""<<reason_<<"\",\"frame\":"<<frame_<<",\"session\":"<<uint64_t(session_)<<",\"sessionState\":"<<int(state_)<<",\"monotonicNs\":"<<ns_<<",\"projectionMatchedThisFrame\":"<<(projectionMatched_?"true":"false")<<",\"layerCount\":"<<actualLayerCount_<<",\"environmentBlendMode\":"<<int(actualBlend_)<<",\"projectionFlags\":"<<actualFlags_<<",\"space\":"<<uint64_t(actualSpace_)<<",\"predictedDisplayTime\":"<<predictedDisplayTime_<<",\"submittedDisplayTime\":"<<submittedDisplayTime_<<",\"hasEndResult\":"<<(hasEndResult_?"true":"false")<<",\"lastEndFrameResult\":"<<int(lastEndResult_)<<",\"accepted\":["<<accepted_[0]<<','<<accepted_[1]<<','<<accepted_[2]<<"],\"eyes\":[";
 for(int i=0;i<2;i++){if(i)o<<',';auto it=samples_.find(chains_[i]);o<<"{\"eye\":"<<i<<",\"chain\":"<<uint64_t(chains_[i]);if(it!=samples_.end()){auto& s=it->second;o<<",\"index\":"<<s.image.index<<",\"texture\":"<<s.image.texture<<",\"releaseFrame\":"<<s.frame<<",\"released\":"<<(s.released?"true":"false")<<",\"handledPhase\":"<<s.phase<<",\"sampled\":"<<(s.sampled?"true":"false")<<",\"rgba\":["<<int(s.rgba[0])<<','<<int(s.rgba[1])<<','<<int(s.rgba[2])<<','<<int(s.rgba[3])<<"],\"completionNs\":"<<s.completionNs;}o<<'}';}o<<"],\"priorGlError\":"<<priorError_<<",\"operationGlError\":"<<operationError_<<",\"extraEyeImageStorageBytes\":0}";event_=o.str();
}
void ColorProjectionAb::fail(const char* why){if(aborted_||done_)return;aborted_=true;reason_=why;note();}
void ColorProjectionAb::session(XrSession s,EGLDisplay d,EGLContext c,ColorAbGl gl){
 if(session_!=XR_NULL_HANDLE){fail("SECOND_SESSION_NOT_COMPARED");return;}
 session_=s;display_=d;context_=c;gl_=gl;note();
}
void ColorProjectionAb::state(XrSession s,XrSessionState state){if(s!=session_)return;state_=state;if(started_&&state!=XR_SESSION_STATE_FOCUSED)fail("FOCUS_CHANGED_COMPARISON_INVALID");}
void ColorProjectionAb::frame(XrSession s,XrResult r,const XrFrameState* out,uint64_t ns){
 if(s!=session_||aborted_||done_)return;
 if(r!=XR_SUCCESS||!out){fail("WAIT_FRAME_NOT_XR_SUCCESS");return;}
 frame_++;begun_=false;pending_=false;projectionMatched_=false;shouldRender_=out->shouldRender;predictedDisplayTime_=out->predictedDisplayTime;ns_=ns;
 if(started_){if(ns<start_){fail("CLOCK_REVERSED");return;}if(!shouldRender_||state_!=XR_SESSION_STATE_FOCUSED){fail("FRAME_NOT_FOCUSED_RENDERABLE");return;}
  uint64_t elapsed=ns-start_;int next=elapsed<20000000000ULL?0:elapsed<30000000000ULL?1:elapsed<50000000000ULL?2:3;
  if(next>phase_+1){fail("PHASE_SKIPPED");return;}
  if(next==3){if(!accepted_[0]||!accepted_[1]||!accepted_[2]){fail("PHASE_NOT_SUBMITTED");return;}done_=true;reason_="50_SECONDS_COMPLETE";note();return;}
  if(next!=phase_){phase_=next;reason_="CONTENT_PHASE_CHANGED";note();}
 }
}
void ColorProjectionAb::begin(XrResult r){if(aborted_||done_)return;begun_=r==XR_SUCCESS;if(started_&&!begun_)fail("BEGIN_FRAME_NOT_XR_SUCCESS");}
bool ColorProjectionAb::gpu(Sample& s,int eye){
 auto& g=gl_;
 if(!g.integer||!g.boolean||!g.floating||!g.enabled||!g.enable||!g.disable||!g.mask||!g.clearColor||!g.clear||!g.gen||!g.bind||!g.attach||!g.status||!g.erase||!g.readBuffer||!g.buffer||!g.pixelStore||!g.read||!g.finish||!g.error||!g.display||!g.context){fail("MISSING_REAL_GLES_ENTRYPOINT");return false;}
 if(g.display()!=display_||g.context()!=context_){fail("WRONG_EGL_BINDING");return false;}
 priorError_=g.error();if(priorError_!=GL_NO_ERROR){reason_="PREEXISTING_GL_ERROR";fail(reason_);return false;}
 GLint draw=0,read=0,readBuffer=0,pbo=0,align=0,row=0,rows=0,pixels=0;GLfloat clear[4];GLboolean mask[4];
 g.integer(GL_DRAW_FRAMEBUFFER_BINDING,&draw);g.integer(GL_READ_FRAMEBUFFER_BINDING,&read);g.integer(GL_READ_BUFFER,&readBuffer);
 g.integer(GL_PIXEL_PACK_BUFFER_BINDING,&pbo);g.integer(GL_PACK_ALIGNMENT,&align);g.integer(GL_PACK_ROW_LENGTH,&row);g.integer(GL_PACK_SKIP_ROWS,&rows);g.integer(GL_PACK_SKIP_PIXELS,&pixels);
 g.floating(GL_COLOR_CLEAR_VALUE,clear);g.boolean(GL_COLOR_WRITEMASK,mask);bool scissor=g.enabled(GL_SCISSOR_TEST);
 GLuint fbo=0;g.gen(1,&fbo);g.bind(GL_FRAMEBUFFER,fbo);g.attach(GL_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,s.image.texture,0);
 bool complete=g.status(GL_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE;
 if(complete){
  g.disable(GL_SCISSOR_TEST);g.mask(GL_TRUE,GL_TRUE,GL_TRUE,GL_TRUE);
  // Fixed moderate-bright magenta/green; opaque; static ten-second phase, no flashing.
  g.clearColor(eye==0?.6f:0.f,eye==1?.6f:0.f,eye==0?.6f:0.f,1.f);
  if(phase_==1)g.clear(GL_COLOR_BUFFER_BIT);
  g.readBuffer(GL_COLOR_ATTACHMENT0);g.buffer(GL_PIXEL_PACK_BUFFER,0);g.pixelStore(GL_PACK_ALIGNMENT,1);g.pixelStore(GL_PACK_ROW_LENGTH,0);g.pixelStore(GL_PACK_SKIP_ROWS,0);g.pixelStore(GL_PACK_SKIP_PIXELS,0);
  if(sampledPhase_[eye]!=phase_){g.read(GLint(s.image.width/2),GLint(s.image.height/2),1,1,GL_RGBA,GL_UNSIGNED_BYTE,s.rgba.data());s.sampled=true;sampledPhase_[eye]=phase_;}
 }
 g.clearColor(clear[0],clear[1],clear[2],clear[3]);g.mask(mask[0],mask[1],mask[2],mask[3]);if(scissor)g.enable(GL_SCISSOR_TEST);else g.disable(GL_SCISSOR_TEST);
 g.bind(GL_READ_FRAMEBUFFER,read);g.readBuffer(GLenum(readBuffer));g.bind(GL_DRAW_FRAMEBUFFER,draw);g.buffer(GL_PIXEL_PACK_BUFFER,pbo);g.pixelStore(GL_PACK_ALIGNMENT,align);g.pixelStore(GL_PACK_ROW_LENGTH,row);g.pixelStore(GL_PACK_SKIP_ROWS,rows);g.pixelStore(GL_PACK_SKIP_PIXELS,pixels);g.erase(1,&fbo);
 uint64_t before=steadyNs();g.finish();s.completionNs=steadyNs()-before;operationError_=g.error();
 if(!complete){fail("INCOMPLETE_EYE_FBO");return false;}if(operationError_!=GL_NO_ERROR){fail("GL_OPERATION_ERROR");return false;}
 if(phase_==1&&s.sampled){auto c=s.rgba;bool ok=eye==0?(c[0]>100&&c[1]<5&&c[2]>100):(c[0]<5&&c[1]>100&&c[2]<5);if(!ok||c[3]<250){fail("SOLID_COLOR_NUMERIC_CHECK_FAILED");return false;}}
 return true;
}
void ColorProjectionAb::beforeRelease(const ColorAbImage& image){
 if(aborted_||done_||image.session!=session_)return;
 if(samples_.size()>=8&&samples_.find(image.chain)==samples_.end()){fail("CHAIN_CAPACITY");return;}
 Sample s;s.image=image;s.frame=frame_;s.phase=phase_;
 bool shape=image.acquired&&image.waited&&image.texture&&image.width&&image.height&&image.array==1&&image.samples==1&&(image.format==GL_RGBA8||image.format==GL_SRGB8_ALPHA8);
 if(!shape){fail("UNSUPPORTED_OR_UNWAITED_EYE");return;}
 if(started_){int eye=image.chain==chains_[0]?0:image.chain==chains_[1]?1:-1;if(eye<0)return;if(!begun_){fail("RELEASE_BEFORE_FRAME_BEGIN");return;}s.handled=gpu(s,eye);}
 samples_[image.chain]=s;if(aborted_)note();
}
void ColorProjectionAb::released(XrSwapchain c,XrResult r){if(aborted_||done_)return;auto it=samples_.find(c);if(it==samples_.end())return;it->second.released=r==XR_SUCCESS;if(r!=XR_SUCCESS)fail("RELEASE_NOT_XR_SUCCESS");}
bool ColorProjectionAb::sameShape(const XrFrameEndInfo* info,bool learn){
 if(!info||info->displayTime!=predictedDisplayTime_||info->next||info->layerCount!=1||!info->layers||!info->layers[0]||info->layers[0]->type!=XR_TYPE_COMPOSITION_LAYER_PROJECTION)return false;
 auto* p=reinterpret_cast<const XrCompositionLayerProjection*>(info->layers[0]);
 if(p->next||p->viewCount!=2||!p->views||!p->space||p->layerFlags!=0||info->environmentBlendMode!=XR_ENVIRONMENT_BLEND_MODE_OPAQUE)return false;
 for(int i=0;i<2;i++){const auto& v=p->views[i];const auto& sub=v.subImage;auto it=samples_.find(sub.swapchain);
  if(v.next||it==samples_.end()||it->second.frame!=frame_||!it->second.released)return false;
  auto& image=it->second.image;if(sub.imageArrayIndex!=0||sub.imageRect.offset.x!=0||sub.imageRect.offset.y!=0||sub.imageRect.extent.width!=int(image.width)||sub.imageRect.extent.height!=int(image.height))return false;
  if(!learn&&(sub.swapchain!=chains_[i]||std::memcmp(&sub.imageRect,&sub_[i].imageRect,sizeof(sub.imageRect))||!it->second.handled||it->second.phase!=phase_))return false;
 }
 if(p->views[0].subImage.swapchain==p->views[1].subImage.swapchain)return false;
 if(learn){space_=p->space;flags_=p->layerFlags;blend_=info->environmentBlendMode;for(int i=0;i<2;i++){chains_[i]=p->views[i].subImage.swapchain;sub_[i]=p->views[i].subImage;}}
 return p->space==space_&&p->layerFlags==flags_&&info->environmentBlendMode==blend_;
}
void ColorProjectionAb::beforeEnd(XrSession s,const XrFrameEndInfo* info,uint64_t ns){
 if(aborted_||done_||s!=session_)return;pending_=false;pendingNs_=ns;projectionMatched_=false;
 actualLayerCount_=info?info->layerCount:0;actualBlend_=info?info->environmentBlendMode:XR_ENVIRONMENT_BLEND_MODE_OPAQUE;submittedDisplayTime_=info?info->displayTime:0;
 if(info&&info->layerCount&&info->layers&&info->layers[0]&&info->layers[0]->type==XR_TYPE_COMPOSITION_LAYER_PROJECTION){auto* p=reinterpret_cast<const XrCompositionLayerProjection*>(info->layers[0]);actualFlags_=p->layerFlags;actualSpace_=p->space;}
 if(!shouldRender_||!begun_||state_!=XR_SESSION_STATE_FOCUSED)return;
 pending_=sameShape(info,!started_);projectionMatched_=pending_;if(!pending_){fail("SUBMITTED_PROJECTION_OR_RELEASE_CHANGED");return;}
}
void ColorProjectionAb::submitted(XrResult r){
 hasEndResult_=true;lastEndResult_=r;
 if(aborted_||done_||!pending_)return;pending_=false;
 if(r!=XR_SUCCESS){fail("END_FRAME_NOT_XR_SUCCESS");return;}
 if(!started_){started_=true;start_=pendingNs_;phase_=0;reason_="FIRST_ACCEPTED_ORIGINAL_PROJECTION";note();return;}
 accepted_[phase_]++;if(accepted_[phase_]==1||accepted_[phase_]%120==0){reason_="MATCHED_PROJECTION_SUBMISSION";note();}
}
void ColorProjectionAb::destroyed(XrSession s){if(s==session_&&!done_)fail("SESSION_ENDED_BEFORE_COMPARISON_COMPLETE");}
std::string ColorProjectionAb::event(){std::string out;out.swap(event_);return out;}
}
