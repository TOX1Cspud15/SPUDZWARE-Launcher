#include "xr_copy_ab.h"
#include <algorithm>
#include <cstdlib>
#include <cstring>
#include <sstream>

namespace spudzware {
bool CopyAbGl::complete() const {
 return getInteger&&isTexture&&genFbo&&bindFbo&&attach&&fboStatus&&readBuffer&&blit&&deleteFbo&&isEnabled&&enable&&disable&&flush&&currentContext&&currentDisplay;
}
bool copy_ab_requested() {
 // Startup snapshots can precede Java's diagnostic preparation. Do not cache a
 // missing flag then permanently ignore the later, explicit pre-JVM opt-in.
 const bool requested=[] {
  const char* value=std::getenv("SPUDZWARE_XR_COPY_AB");
  const char* completion=std::getenv("SPUDZWARE_XR_COPY_COMPLETION_AB");
  const char* composition=std::getenv("SPUDZWARE_XR_COPY_COMPOSITION_AB");
  bool old=value&&!std::strcmp(value,"1"),next=completion&&!std::strcmp(completion,"1"),quad=composition&&!std::strcmp(composition,"1");
  return (int(old)+int(next)+int(quad)==1)&&!std::getenv("SPUDZWARE_XR_KNOWN_COLOR")
   &&!std::getenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR")&&!std::getenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS")
   &&!std::getenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR");
 }();return requested;
}
bool copy_completion_requested(){const char* v=std::getenv("SPUDZWARE_XR_COPY_COMPLETION_AB");return copy_ab_requested()&&v&&!std::strcmp(v,"1");}
bool copy_composition_requested(){const char* v=std::getenv("SPUDZWARE_XR_COPY_COMPOSITION_AB");return copy_ab_requested()&&v&&!std::strcmp(v,"1");}
CopyAb& copy_ab(){static CopyAb value(true,copy_completion_requested(),copy_composition_requested());return value;}
void CopyAb::phase(const char* value){if(std::strcmp(phase_,value)){phase_=value;++revision_;}}
void CopyAb::fail(const char* reason,XrResult result){if(!aborted_){aborted_=true;failure_=reason;failureResult_=result;phase("ABORTED");}}
CopyAb::Eye* CopyAb::eye(XrSwapchain chain){for(size_t i=0;i<count_;i++)if(eyes_[i].original==chain)return &eyes_[i];return nullptr;}
bool CopyAb::context() const {return gl_.complete()&&context_!=EGL_NO_CONTEXT&&display_!=EGL_NO_DISPLAY&&gl_.currentContext()==context_&&gl_.currentDisplay()==display_;}
void CopyAb::session(XrSession session,EGLDisplay display,EGLContext context,const CopyAbGl& gl){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_)return;
 if(session_!=XR_NULL_HANDLE||count_){fail("SECOND_SESSION_UNSUPPORTED");return;}
 session_=session;display_=display;context_=context;gl_=gl;
 if(composition_&&(!gl_.finish||!gl_.getError)){fail("COMPOSITION_DISPATCH_UNAVAILABLE");return;}
 if(completion_&&!composition_&&!completionProbe_.ready(gl_)){fail("COMPLETION_DISPATCH_UNAVAILABLE");return;}
 if(!this->context()){fail("SESSION_CONTEXT_OR_REAL_GLES_UNAVAILABLE");return;}
 phase("ARMED");
}
const XrSwapchainCreateInfo* CopyAb::sourceInfo(XrSession owner,const XrSwapchainCreateInfo* info,XrSwapchainCreateInfo& adjusted){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_)return info;
 if(owner!=session_||!context()||!info||info->next||info->createFlags||count_>=2
    ||info->arraySize!=1||info->sampleCount!=1||info->faceCount!=1||info->mipCount!=1
    ||!info->width||!info->height||info->width>4096||info->height>4096
    ||(info->format!=GL_RGBA8&&info->format!=GL_SRGB8_ALPHA8)
    ||!(info->usageFlags&XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT)){
  fail("UNSUPPORTED_SOURCE_SHAPE_OR_CONTEXT");return info;
 }
 adjusted=*info;adjusted.usageFlags|=XR_SWAPCHAIN_USAGE_TRANSFER_SRC_BIT;return &adjusted;
}
void CopyAb::created(XrSession owner,const XrSwapchainCreateInfo* info,XrResult result,XrSwapchain chain){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_)return;
 if(result!=XR_SUCCESS){fail("SOURCE_CREATION_FAILED",result);return;}
 if(owner!=session_||!info||!chain||count_>=2||!(info->usageFlags&XR_SWAPCHAIN_USAGE_TRANSFER_SRC_BIT)){fail("SOURCE_CREATION_NOT_TRACKABLE");return;}
 auto& e=eyes_[count_++];e.original=chain;e.shape=*info;
}
void CopyAb::enumerated(XrSwapchain chain,XrResult result,uint32_t cap,uint32_t count,const XrSwapchainImageBaseHeader* images){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_)return;auto* e=eye(chain);if(!e)return;
 if(result!=XR_SUCCESS){fail("SOURCE_ENUMERATION_FAILED",result);return;}
 if(!cap&&!images)return;
 if(!images||!count||count>64||count>cap){fail("SOURCE_IMAGE_COUNT_INVALID");return;}
 auto* p=reinterpret_cast<const XrSwapchainImageOpenGLESKHR*>(images);
 for(uint32_t i=0;i<count;i++){
  if(p[i].type!=XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR||p[i].next||!p[i].image){fail("SOURCE_IMAGE_INVALID");return;}
  if(e->count&&(e->count!=count||e->images[i]!=p[i].image)){fail("SOURCE_IMAGES_CHANGED");return;}
  e->images[i]=p[i].image;
 }e->count=count;
}
void CopyAb::state(XrSession owner,XrSessionState state){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||owner!=session_)return;state_=state;
 if(started_&&!finished_&&state!=XR_SESSION_STATE_FOCUSED)fail("FOCUS_LOST_DURING_AB");
}
void CopyAb::frame(XrSession owner,XrResult result,const XrFrameState* state){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_||finished_||owner!=session_)return;
 if(result!=XR_SUCCESS||!state){fail("WAIT_FRAME_FAILED",result);return;}
 for(size_t i=0;i<count_;i++)if(eyes_[i].acquired){fail("SOURCE_IMAGE_PENDING_AT_NEXT_FRAME");return;}
 ++frame_;shouldRender_=state->shouldRender;
}
void CopyAb::acquired(XrSwapchain chain,XrResult result,uint32_t index){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_||finished_)return;auto* e=eye(chain);if(!e)return;
 if(result!=XR_SUCCESS||e->acquired||index>=e->count){fail("SOURCE_ACQUIRE_FAILED_OR_AMBIGUOUS",result);return;}
 e->acquired=true;e->waited=false;e->index=index;
}
void CopyAb::waited(XrSwapchain chain,XrResult result){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_||finished_)return;auto* e=eye(chain);if(!e)return;
 if(result!=XR_SUCCESS||!e->acquired||e->waited){fail("SOURCE_WAIT_FAILED_OR_AMBIGUOUS",result);return;}e->waited=true;
}
bool CopyAb::createFresh(Eye& e,const CopyAbXr& xr){
 if(e.fresh)return e.freshCount>0;
 auto shape=e.shape;shape.usageFlags=XR_SWAPCHAIN_USAGE_COLOR_ATTACHMENT_BIT|XR_SWAPCHAIN_USAGE_TRANSFER_DST_BIT;
 XrResult result=xr.create(session_,&shape,&e.fresh);
 if(result!=XR_SUCCESS||!e.fresh){fail("FRESH_CREATION_FAILED",result);return false;}
 for(const auto& original:eyes_)if(e.fresh==original.original||(&original!=&e&&e.fresh==original.fresh)){fail("FRESH_CHAIN_ALIASES_EXISTING_HANDLE");return false;}
 uint32_t count=0;result=xr.enumerate(e.fresh,0,&count,nullptr);
 if(result!=XR_SUCCESS||!count||count>64||count!=e.count){fail("FRESH_IMAGE_COUNT_UNSUPPORTED",result);return false;}
 std::array<XrSwapchainImageOpenGLESKHR,64> images{};
 for(uint32_t i=0;i<count;i++)images[i].type=XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR;
 uint32_t actual=0;result=xr.enumerate(e.fresh,count,&actual,reinterpret_cast<XrSwapchainImageBaseHeader*>(images.data()));
 if(result!=XR_SUCCESS||actual!=count){fail("FRESH_ENUMERATION_FAILED",result);return false;}
 for(uint32_t i=0;i<count;i++){
  if(images[i].type!=XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR||images[i].next||!images[i].image){fail("FRESH_IMAGE_INVALID");return false;}
  for(const auto& original:eyes_)for(uint32_t j=0;j<original.count;j++)if(images[i].image==original.images[j]){fail("FRESH_TEXTURE_ALIASES_ORIGINAL_NAME");return false;}
  e.freshImages[i]=images[i].image;
 }e.freshCount=count;if(completion_)completionProbe_.estimatedFreshImageBytes+=uint64_t(e.shape.width)*e.shape.height*4*count;++revision_;return true;
}
bool CopyAb::completionFrame(){
 if(phaseFrame_==frame_)return !finished_&&!aborted_;
 phaseFrame_=frame_;uint64_t now=CopyCompletionProbe::now(gl_);
 if(!started_){started_=true;startNs_=now;}
 if(now<startNs_){fail("PHASE_CLOCK_REVERSED");return false;}
 uint64_t elapsed=now-startNs_;
 if(elapsed>=60000000000ULL){finished_=true;phase("COMPLETE_ORIGINAL");completionProbe_.memory();return false;}
 completionProbe_.phase=elapsed<20000000000ULL?0:elapsed<40000000000ULL?1:2;
 if(composition_)phase(completionProbe_.phase==0?"A_STEREO_PROJECTION":completionProbe_.phase==1?"B_HEADLOCKED_QUAD":"A_RETURN_STEREO_PROJECTION");
 else phase(completionProbe_.phase==0?"A_FRESH_FLUSH":completionProbe_.phase==1?"B_FRESH_FINISH":"A_RETURN_FRESH_FLUSH");
 if(completionProbe_.lastFrameNs)completionProbe_.phases[completionProbe_.phase].frameGap.add(now-completionProbe_.lastFrameNs);
 completionProbe_.lastFrameNs=now;
 if(!completionProbe_.lastSampleNs||now-completionProbe_.lastSampleNs>=1000000000ULL){completionProbe_.lastSampleNs=now;completionProbe_.memory();++revision_;}
 // One same-frame pair per eye, ten seconds into B. Readbacks occur only in B.
 if(!composition_&&completionProbe_.phase==1&&elapsed>=30000000000ULL&&!completionProbe_.measureFrame)completionProbe_.measureFrame=frame_;
 return true;
}
bool CopyAb::copy(Eye& e,uint32_t index){
 GLuint source=e.images[e.index],destination=e.freshImages[index];uint32_t width=e.shape.width,height=e.shape.height;
 uint64_t begin=completion_?CopyCompletionProbe::now(gl_):0;
 if(completion_){completionProbe_.drain(gl_,CopyCompletionProbe::PREEXISTING);if(completionProbe_.errors[CopyCompletionProbe::PREEXISTING].overflow){fail("GL_ERROR_DRAIN_OVERFLOW");return false;}}
 if(!context()||!gl_.isTexture(source)||!gl_.isTexture(destination)||source==destination){fail("COPY_TEXTURE_OR_CONTEXT_INVALID");return false;}
 GLint read=0,draw=0;gl_.getInteger(GL_READ_FRAMEBUFFER_BINDING,&read);gl_.getInteger(GL_DRAW_FRAMEBUFFER_BINDING,&draw);
 bool scissor=gl_.isEnabled(GL_SCISSOR_TEST);GLuint fbos[2]={};gl_.genFbo(2,fbos);
 bool complete=false,ok=true;
 if(fbos[0]&&fbos[1]&&fbos[0]!=fbos[1]){
  gl_.bindFbo(GL_READ_FRAMEBUFFER,fbos[0]);gl_.attach(GL_READ_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,source,0);
  gl_.readBuffer(GL_COLOR_ATTACHMENT0);
  gl_.bindFbo(GL_DRAW_FRAMEBUFFER,fbos[1]);gl_.attach(GL_DRAW_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,destination,0);
  complete=gl_.fboStatus(GL_READ_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE&&gl_.fboStatus(GL_DRAW_FRAMEBUFFER)==GL_FRAMEBUFFER_COMPLETE;
  if(complete){gl_.disable(GL_SCISSOR_TEST);gl_.blit(0,0,width,height,0,0,width,height,GL_COLOR_BUFFER_BIT,GL_NEAREST);}
 }
 if(completion_){
  gl_.flush();ok=completionProbe_.drain(gl_,CopyCompletionProbe::COPY);
  completionProbe_.phases[completionProbe_.phase].copy.add(CopyCompletionProbe::now(gl_)-begin);
  if(complete&&ok&&(composition_||completionProbe_.phase==1)){
   ok=completionProbe_.finish(gl_);
   size_t which=size_t(&e-eyes_.data());auto& pair=completionProbe_.pairs[which];
   if(!composition_&&ok&&completionProbe_.measureFrame==frame_&&!pair.attempted){
    pair.frame=frame_;pair.sourceChain=uint64_t(uintptr_t(e.original));pair.freshChain=uint64_t(uintptr_t(e.fresh));pair.sourceIndex=e.index;pair.freshIndex=index;
    pair.sourceTexture=source;pair.freshTexture=destination;pair.width=width;pair.height=height;
    ok=completionProbe_.readPair(gl_,pair,fbos[0],fbos[1]);++revision_;
   }
  }
 }
 if(scissor)gl_.enable(GL_SCISSOR_TEST);else gl_.disable(GL_SCISSOR_TEST);
 gl_.bindFbo(GL_READ_FRAMEBUFFER,read);gl_.bindFbo(GL_DRAW_FRAMEBUFFER,draw);gl_.deleteFbo(2,fbos);
 if(completion_){ok=completionProbe_.drain(gl_,CopyCompletionProbe::RESTORE)&&ok;if(!ok)completionProbe_.pairs[size_t(&e-eyes_.data())].valid=false;}
 if(!complete){fail("COPY_FRAMEBUFFER_INCOMPLETE");return false;}
 if(!ok){fail("COMPLETION_GL_OR_READBACK_FAILURE");return false;}
 if(!completion_)gl_.flush();
 return true;
}
void CopyAb::beforeRelease(XrSwapchain chain,const CopyAbXr& xr){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_||finished_)return;auto* e=eye(chain);if(!e)return;
 if(!shouldRender_||state_!=XR_SESSION_STATE_FOCUSED)return;
 if(!context()||!xr.complete()||count_!=2||!eyes_[0].count||!eyes_[1].count
    ||!e->acquired||!e->waited||e->copiedFrame==frame_){fail("COPY_PRECONDITIONS_FAILED");return;}
 if(composition_&&viewSpace_==XR_NULL_HANDLE){
  if(!xr.createSpace){fail("VIEW_SPACE_DISPATCH_UNAVAILABLE");return;}
  XrReferenceSpaceCreateInfo info{XR_TYPE_REFERENCE_SPACE_CREATE_INFO};info.referenceSpaceType=XR_REFERENCE_SPACE_TYPE_VIEW;info.poseInReferenceSpace.orientation.w=1.f;
  XrResult result=xr.createSpace(session_,&info,&viewSpace_);
  if(result!=XR_SUCCESS||viewSpace_==XR_NULL_HANDLE){fail("VIEW_SPACE_CREATION_FAILED",result);return;}
  ++revision_;
 }
 if(completion_&&!completionFrame())return;
 if(completion_){
  uint64_t bytes=0;for(const auto& candidate:eyes_){
   uint64_t imageBytes=uint64_t(candidate.shape.width)*candidate.shape.height*4;
   if(imageBytes>16*1024*1024){fail("READBACK_MEMORY_BUDGET_EXCEEDED");return;}
   bytes+=imageBytes*candidate.count;
  }
  if(bytes>96*1024*1024){fail("FRESH_IMAGE_MEMORY_BUDGET_EXCEEDED");return;}
 }
 // Initialize both destinations before the first copy; all dispatches are real,
 // unobserved runtime entrypoints to avoid recursive wrapping.
 for(auto& candidate:eyes_)if(!createFresh(candidate,xr))return;
 XrSwapchainImageAcquireInfo acquire{XR_TYPE_SWAPCHAIN_IMAGE_ACQUIRE_INFO};uint32_t index=UINT32_MAX;
 XrResult result=xr.acquire(e->fresh,&acquire,&index);
 if(result!=XR_SUCCESS||index>=e->freshCount){fail("FRESH_ACQUIRE_FAILED",result);return;}
 XrSwapchainImageWaitInfo wait{XR_TYPE_SWAPCHAIN_IMAGE_WAIT_INFO};wait.timeout=20000000;
 uint64_t waitBegin=completion_?CopyCompletionProbe::now(gl_):0;
 result=xr.wait(e->fresh,&wait);
 if(completion_)completionProbe_.phases[completionProbe_.phase].wait.add(CopyCompletionProbe::now(gl_)-waitBegin);
 if(result!=XR_SUCCESS){fail("FRESH_WAIT_FAILED_OR_TIMEOUT",result);return;}
 bool queued=copy(*e,index);
 // Successful wait permits release even when the copy validation aborts. Never
 // release a timed-out/unwaited image. Pending objects live until parent teardown.
 XrSwapchainImageReleaseInfo release{XR_TYPE_SWAPCHAIN_IMAGE_RELEASE_INFO};result=xr.release(e->fresh,&release);
 if(completion_){auto& pair=completionProbe_.pairs[size_t(e-eyes_.data())];if(pair.attempted&&pair.frame==frame_)pair.freshReleased=result==XR_SUCCESS;}
 if(result!=XR_SUCCESS){fail("FRESH_RELEASE_FAILED",result);return;}
 if(queued){e->freshIndex=index;e->copiedFrame=frame_;++e->copies;}
}
void CopyAb::released(XrSwapchain chain,XrResult result){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_||finished_)return;auto* e=eye(chain);if(!e)return;
 if(result!=XR_SUCCESS||!e->acquired||!e->waited){fail("SOURCE_RELEASE_FAILED_OR_AMBIGUOUS",result);return;}
 e->releasedFrame=frame_;e->acquired=false;e->waited=false;
 if(completion_){auto& pair=completionProbe_.pairs[size_t(e-eyes_.data())];if(pair.attempted&&pair.frame==frame_)pair.sourceReleased=true;}
}
const XrFrameEndInfo* CopyAb::select(XrSession owner,const XrFrameEndInfo* info,uint64_t now,CopyAbSelection& selection){
 std::lock_guard<std::mutex> lock(mutex_);selectedFresh_=false;selectedQuad_=false;selectionFrame_=frame_;
 if(!enabled_||aborted_||finished_||owner!=session_||!shouldRender_||state_!=XR_SESSION_STATE_FOCUSED)return info;
 if(!context()||!info||info->next||info->layerCount!=1||!info->layers||!info->layers[0]
    ||info->layers[0]->type!=XR_TYPE_COMPOSITION_LAYER_PROJECTION||info->layers[0]->next){fail("SUBMISSION_SHAPE_UNSUPPORTED");return info;}
 auto* p=reinterpret_cast<const XrCompositionLayerProjection*>(info->layers[0]);
 if(p->viewCount!=2||!p->views||p->next){fail("PROJECTION_SHAPE_UNSUPPORTED");return info;}
 if(composition_&&(info->environmentBlendMode!=XR_ENVIRONMENT_BLEND_MODE_OPAQUE||p->layerFlags||!p->space||!viewSpace_||p->space==viewSpace_)){
  fail("COMPOSITION_BASELINE_OR_SPACE_UNSUPPORTED");return info;
 }
 Eye* views[2]={eye(p->views[0].subImage.swapchain),eye(p->views[1].subImage.swapchain)};
 if(!views[0]||!views[1]||views[0]==views[1]){fail("STEREO_CHAIN_ASSOCIATION_INVALID");return info;}
 for(size_t i=0;i<2;i++){
  auto& sub=p->views[i].subImage;auto* e=views[i];
  if(p->views[i].next||e->acquired||e->copiedFrame!=frame_||e->releasedFrame!=frame_||!e->fresh
     ||sub.imageArrayIndex||sub.imageRect.offset.x||sub.imageRect.offset.y
     ||sub.imageRect.extent.width!=int32_t(e->shape.width)||sub.imageRect.extent.height!=int32_t(e->shape.height)){
   fail("COPY_AND_SUBMISSION_FRAME_MISMATCH");return info;
  }
 }
 if(!completion_&&!started_){started_=true;startNs_=now;}
 if(now<startNs_){fail("PHASE_CLOCK_REVERSED");return info;}
 uint64_t elapsed=now-startNs_;
 if(!completion_&&elapsed>=60000000000ULL){finished_=true;phase("COMPLETE_ORIGINAL");return info;}
 if(!completion_)phase(elapsed<20000000000ULL?"A_ORIGINAL":elapsed<40000000000ULL?"B_FRESH_COPY":"A_RETURN_ORIGINAL");
 if(!completion_&&(elapsed<20000000000ULL||elapsed>=40000000000ULL))return info;
 selection.end=*info;selection.projection=*p;
 for(size_t i=0;i<2;i++){selection.views[i]=p->views[i];selection.views[i].subImage.swapchain=views[i]->fresh;}
 selection.projection.views=selection.views.data();selection.layers[0]=reinterpret_cast<const XrCompositionLayerBaseHeader*>(&selection.projection);
 if(composition_&&completionProbe_.phase==1){
  // Same completed image and release discipline; only composition changes.
  selection.quad={XR_TYPE_COMPOSITION_LAYER_QUAD};auto& q=selection.quad;
  q.layerFlags=p->layerFlags;q.space=viewSpace_;q.eyeVisibility=XR_EYE_VISIBILITY_BOTH;
  q.subImage=selection.views[0].subImage;q.pose.orientation.w=1.f;q.pose.position.z=-2.f;
  q.size.width=.8f;q.size.height=.8f*float(views[0]->shape.height)/float(views[0]->shape.width);
  selection.layers[0]=reinterpret_cast<const XrCompositionLayerBaseHeader*>(&q);selection.isQuad=true;selectedQuad_=true;
  lastQuad_=q;quadOriginalChain_=uint64_t(uintptr_t(views[0]->original));quadFreshChain_=uint64_t(uintptr_t(views[0]->fresh));
  quadImageIndex_=views[0]->freshIndex;quadTexture_=views[0]->freshImages[quadImageIndex_];
 }
 selection.end.layers=selection.layers.data();selection.fresh=true;selectedFresh_=true;return &selection.end;
}
void CopyAb::submitted(XrResult result,uint64_t durationNs){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||aborted_||finished_||!started_)return;
 if(completion_)for(auto& pair:completionProbe_.pairs)if(pair.attempted&&pair.frame==frame_){pair.submissionObserved=true;pair.selectedFresh=selectedFresh_;pair.endFrameResult=result;}
 if(composition_){lastSubmittedFrame_=frame_;lastSubmittedResult_=result;lastSubmissionKind_=selectedQuad_?"HEADLOCKED_QUAD":selectedFresh_?"STEREO_PROJECTION":"ORIGINAL";}
 if(result!=XR_SUCCESS){fail("END_FRAME_NOT_SUCCESS",result);return;}
 if(completion_){auto& p=completionProbe_.phases[completionProbe_.phase];++p.submitted;p.endFrame.add(durationNs);if(completionProbe_.phase==1)++submittedB_;else ++submittedA_;}
 else if(selectedFresh_)++submittedB_;else ++submittedA_;
}
void CopyAb::destroying(XrSwapchain chain){std::lock_guard<std::mutex> lock(mutex_);if(enabled_&&eye(chain)&&!finished_)fail("SOURCE_DESTROYED");}
void CopyAb::sessionDestroyed(XrSession owner,XrResult result){
 std::lock_guard<std::mutex> lock(mutex_);if(!enabled_||owner!=session_||result!=XR_SUCCESS)return;
 // xrDestroySession destroys its child handles. Keep the at-most-two fresh
 // chains parent-owned until then; do not destroy GPU resources in mid-test or
 // add an unapproved finish/fence to the measured path.
 session_=XR_NULL_HANDLE;finished_=true;phase("SESSION_DESTROYED");
}
std::string CopyAb::snapshot() const {
 std::lock_guard<std::mutex> lock(mutex_);return snapshotLocked();
}
std::string CopyAb::snapshotLocked()const {
 std::ostringstream s;
 s<<"{\"enabled\":"<<(enabled_?"true":"false")<<",\"phase\":\""<<phase_<<"\",\"aborted\":"<<(aborted_?"true":"false")
  <<",\"failure\":\""<<failure_<<"\",\"failureResult\":"<<failureResult_<<",\"frame\":"<<frame_
  <<",\"phaseStartMonotonicNs\":"<<startNs_<<",\"submittedA\":"<<submittedA_<<",\"submittedB\":"<<submittedB_
  <<",\"copyCompletionVerified\":false,\"physicalVisibilityVerified\":false,\"eyes\":[";
 for(size_t i=0;i<count_;i++){auto& e=eyes_[i];if(i)s<<',';s<<"{\"originalChain\":"<<uint64_t(uintptr_t(e.original))<<",\"freshChain\":"<<uint64_t(uintptr_t(e.fresh))
  <<",\"sourceIndex\":"<<e.index<<",\"freshIndex\":"<<e.freshIndex<<",\"sourceTexture\":"<<(e.index<e.count?e.images[e.index]:0)
  <<",\"freshTexture\":"<<(e.freshIndex<e.freshCount?e.freshImages[e.freshIndex]:0)<<",\"copiedFrame\":"<<e.copiedFrame<<",\"copiesQueued\":"<<e.copies<<'}';}
 s<<"],\"compositionMode\":"<<(composition_?"true":"false");
 if(composition_){
  s<<",\"compositionTest\":{\"viewSpace\":"<<uint64_t(uintptr_t(viewSpace_))<<",\"lastSelectionFrame\":"<<selectionFrame_
   <<",\"selectedQuad\":"<<(selectedQuad_?"true":"false")<<",\"lastSubmittedFrame\":"<<lastSubmittedFrame_<<",\"lastSubmittedResult\":"<<lastSubmittedResult_
   <<",\"lastSubmissionKind\":\""<<lastSubmissionKind_<<"\",\"completionPolicy\":\"FINISH_EACH_EYE_ALL_THREE_PHASES\",\"readbacksDisabled\":true,\"lastConfiguredQuad\":{\"originalChain\":"<<quadOriginalChain_
   <<",\"freshChain\":"<<quadFreshChain_<<",\"imageIndex\":"<<quadImageIndex_<<",\"texture\":"<<quadTexture_<<",\"space\":"<<uint64_t(uintptr_t(lastQuad_.space))
   <<",\"eyeVisibility\":"<<int(lastQuad_.eyeVisibility)<<",\"flags\":"<<lastQuad_.layerFlags<<",\"imageRect\":["<<lastQuad_.subImage.imageRect.offset.x<<','<<lastQuad_.subImage.imageRect.offset.y<<','<<lastQuad_.subImage.imageRect.extent.width<<','<<lastQuad_.subImage.imageRect.extent.height
   <<"],\"arrayIndex\":"<<lastQuad_.subImage.imageArrayIndex<<",\"position\":["<<lastQuad_.pose.position.x<<','<<lastQuad_.pose.position.y<<','<<lastQuad_.pose.position.z
   <<"],\"orientation\":["<<lastQuad_.pose.orientation.x<<','<<lastQuad_.pose.orientation.y<<','<<lastQuad_.pose.orientation.z<<','<<lastQuad_.pose.orientation.w
   <<"],\"size\":["<<lastQuad_.size.width<<','<<lastQuad_.size.height<<"]}}";
 }
 s<<",\"completionMode\":"<<(completion_?"true":"false");if(completion_){s<<",\"completion\":";completionProbe_.json(s);}s<<"}";return s.str();
}
std::string CopyAb::event(){
 std::lock_guard<std::mutex> lock(mutex_);if(revision_==reported_)return {};reported_=revision_;
 if(completion_)return snapshotLocked();
 std::ostringstream s;s<<"phase="<<phase_<<" frame="<<frame_<<" startMonotonicNs="<<startNs_<<" failure="<<failure_<<" result="<<failureResult_
  <<" submittedA="<<submittedA_<<" submittedB="<<submittedB_<<" copies="<<eyes_[0].copies<<','<<eyes_[1].copies<<" noReadback=true noFinish=true visibilityVerified=false";return s.str();
}
}
