#include "xr_presentation_diagnostics.h"
#ifndef XR_USE_GRAPHICS_API_OPENGL_ES
#define XR_USE_GRAPHICS_API_OPENGL_ES
#endif
// The recorder needs the swapchain image ABI, but no GLES implementation.
#include <EGL/egl.h>
#ifdef XR_USE_PLATFORM_ANDROID
#include <jni.h>
#endif
#include <openxr/openxr_platform.h>
#include <algorithm>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <mutex>
#include <new>
#include <pthread.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <thread>
#include <time.h>
#include <unistd.h>
#include <vector>
#include <limits.h>
#include <cstdarg>
#include <cmath>

namespace spudzware { namespace {
constexpr size_t RECORD_BYTES=1280, RING_RECORDS=8192, CHAIN_LIMIT=32,
    IMAGE_LIMIT=64, QUEUE_LIMIT=64, SESSION_LIMIT=8;
#ifdef SPUDZWARE_PRESENTATION_SMALL_HOST_BOUNDS
constexpr size_t NORMAL_BYTES=16*1024;
#else
constexpr size_t NORMAL_BYTES=16*1024*1024, TAIL_BYTES=RING_RECORDS*RECORD_BYTES+4096;
#endif
#ifdef SPUDZWARE_PRESENTATION_SMALL_HOST_BOUNDS
constexpr size_t TAIL_BYTES=RING_RECORDS*RECORD_BYTES+4096;
#endif
struct Text {
    char bytes[896]{}; size_t used=0; bool truncated=false;
    void add(const char* format, ...) noexcept {
        if(truncated)return;
        va_list args; va_start(args,format);
        int length=vsnprintf(bytes+used,sizeof(bytes)-used,format,args); va_end(args);
        if(length<0||size_t(length)>=sizeof(bytes)-used){bytes[used]=0;truncated=true;return;}
        used+=size_t(length);
    }
};
struct Record {uint64_t sequence=0; uint16_t length=0; char bytes[RECORD_BYTES]{};};
struct Acquired {uint32_t index=0; uint64_t call=0,frame=0; bool waited=false;};
struct Chain {
    bool used=false,uncertain=false,hasRelease=false; uint64_t handle=0,session=0,generation=0;
    uint32_t width=0,height=0,array=0,samples=0,imageCount=0; int64_t format=0;
    uint32_t images[IMAGE_LIMIT]{}; Acquired queue[QUEUE_LIMIT]{}; size_t depth=0;
    uint32_t releasedIndex=0,releasedTexture=0; uint64_t releasedCall=0,releasedFrame=0;
};
struct Session {bool used=false; uint64_t handle=0,frame=0,waitCall=0; XrTime predicted=0;
    XrDuration period=0; XrSessionState state=XR_SESSION_STATE_UNKNOWN; bool shouldRender=false;};
struct Recorder {
    std::mutex mutex; std::condition_variable wake; std::thread writer;
    std::atomic<bool> enabled{true}; bool stopping=false,checkpoint=false; uint64_t next=0,nextCall=0,generation=0;
    uint64_t overwritten=0,normalCursor=0,tailGeneration=0; size_t normalBytes=0;
    bool normalBudget=false; int normal=-1,tails[2]={-1,-1}; Record ring[RING_RECORDS];
    Chain chains[CHAIN_LIMIT]; Session sessions[SESSION_LIMIT];
};
std::once_flag initialized; std::atomic<Recorder*> recorder{nullptr};
std::mutex shutdownGate;
uint64_t ns(clockid_t clock) noexcept {timespec value{};return clock_gettime(clock,&value)==0?uint64_t(value.tv_sec)*1000000000ull+uint64_t(value.tv_nsec):0;}
// Registry-defined successful completion for the observed frame/image APIs.
// In particular XR_TIMEOUT_EXPIRED is positive but does not complete a wait.
bool completed(XrResult result) noexcept {return result==XR_SUCCESS||result==XR_SESSION_LOSS_PENDING;}
bool literal(const char* value) noexcept {
    if(!value||!*value)return false; size_t n=0;
    for(;value[n];++n)if(n>=80||!((value[n]>='a'&&value[n]<='z')||(value[n]>='A'&&value[n]<='Z')||(value[n]>='0'&&value[n]<='9')||value[n]=='_'))return false;
    return true;
}
uint64_t handle(XrSession value) noexcept {return uint64_t(uintptr_t(value));}
uint64_t handle(XrSwapchain value) noexcept {return uint64_t(uintptr_t(value));}
Chain* chain(Recorder& r,XrSwapchain value) noexcept {for(auto& c:r.chains)if(c.used&&c.handle==handle(value))return &c;return nullptr;}
Session* session(Recorder& r,XrSession value,bool create=true) noexcept {
    for(auto& s:r.sessions)if(s.used&&s.handle==handle(value))return &s;
    if(create)for(auto& s:r.sessions)if(!s.used){s={};s.used=true;s.handle=handle(value);return &s;}
    return nullptr;
}
uint64_t frame(Recorder& r,uint64_t owner) noexcept {for(auto& s:r.sessions)if(s.used&&s.handle==owner)return s.frame;return 0;}
void append(Recorder& r,const char* kind,uint64_t call,const Text& data) noexcept {
    if(!r.enabled.load(std::memory_order_relaxed))return;
    uint64_t sequence=++r.next; auto& record=r.ring[(sequence-1)%RING_RECORDS];
    if(record.sequence)++r.overwritten;
    Text bounded;if(data.truncated)bounded.add("\"intendedKind\":\"%s\",\"dataTruncated\":true",kind);
    int n=snprintf(record.bytes,sizeof(record.bytes),"{\"seq\":%llu,\"kind\":\"%s\",\"call\":%llu,\"boottimeNs\":%llu,\"monotonicNs\":%llu,\"realtimeNs\":%llu,\"pid\":%d,\"tid\":%ld,\"data\":{%s},\"recordTruncated\":%s}\n",
        (unsigned long long)sequence,data.truncated?"RECORD_OVERFLOW":kind,(unsigned long long)call,(unsigned long long)ns(CLOCK_BOOTTIME),
        (unsigned long long)ns(CLOCK_MONOTONIC),(unsigned long long)ns(CLOCK_REALTIME),getpid(),syscall(SYS_gettid),data.truncated?bounded.bytes:data.bytes,data.truncated?"true":"false");
    // A record must remain valid JSON. A formatting/bounds failure is explicit.
    if(n<=0||size_t(n)>=sizeof(record.bytes))n=snprintf(record.bytes,sizeof(record.bytes),"{\"seq\":%llu,\"kind\":\"RECORD_OVERFLOW\",\"call\":%llu,\"recordTruncated\":true}\n",(unsigned long long)sequence,(unsigned long long)call);
    record.sequence=sequence;record.length=uint16_t(std::max(0,n));
}
bool writeAll(int fd,const char* bytes,size_t length) noexcept {
    while(length){ssize_t n=write(fd,bytes,length);if(n<0&&errno==EINTR)continue;if(n<=0)return false;bytes+=n;length-=size_t(n);}return true;
}
void writer(Recorder* r) noexcept {
    try {
        std::vector<Record> copy;copy.reserve(RING_RECORDS);uint64_t checkpointAt=0,checkpointSeq=0;
        for(;;){
            bool stop=false,checkpoint=false;uint64_t last=0,overwritten=0;
            {std::unique_lock<std::mutex> lock(r->mutex);r->wake.wait_for(lock,std::chrono::milliseconds(250),[&]{return r->stopping||r->checkpoint;});
                stop=r->stopping;last=r->next;overwritten=r->overwritten;copy.clear();
                uint64_t first=last>=RING_RECORDS?last-RING_RECORDS+1:1;
                checkpoint=stop||r->checkpoint||(last!=checkpointSeq&&ns(CLOCK_MONOTONIC)-checkpointAt>=1000000000ull);r->checkpoint=false;
                // Normal drains copy only new records; the full ring is copied
                // at most once/second or for an explicit lifecycle checkpoint.
                if(!checkpoint)first=r->normalBudget?last+1:std::max(first,r->normalCursor+1);
                for(uint64_t i=first;i<=last;++i)copy.push_back(r->ring[(i-1)%RING_RECORDS]);
            }
            bool ok=true;
            if(!r->normalBudget&&!copy.empty()&&copy.front().sequence>r->normalCursor+1){
                char gap[256];int n=snprintf(gap,sizeof(gap),"{\"kind\":\"NORMAL_GAP\",\"afterSeq\":%llu,\"nextAvailableSeq\":%llu}\n",(unsigned long long)r->normalCursor,(unsigned long long)copy.front().sequence);
                if(n<=0||size_t(n)>=sizeof(gap)||r->normalBytes+size_t(n)>NORMAL_BYTES)r->normalBudget=true;
                else {ok=writeAll(r->normal,gap,size_t(n));r->normalBytes+=size_t(n);}
            }
            for(auto& record:copy)if(record.sequence>r->normalCursor){
                if(!r->normalBudget&&r->normalBytes+record.length<=NORMAL_BYTES){ok=writeAll(r->normal,record.bytes,record.length);if(!ok)break;r->normalBytes+=record.length;}
                else r->normalBudget=true;
                r->normalCursor=record.sequence;
            }
            if(!ok){r->enabled.store(false);break;}
            if(!checkpoint)continue;
            // Alternating complete checkpoints: a killed/partially-written slot
            // can be distinguished by generation/header/footer from the other.
            int fd=r->tails[(++r->tailGeneration)&1];size_t bytes=0;
            char header[1024];int length=snprintf(header,sizeof(header),"{\"schema\":1,\"kind\":\"TAIL_HEADER\",\"generation\":%llu,\"firstSeq\":%llu,\"lastSeq\":%llu,\"ringRecords\":%zu,\"recordBytes\":%zu,\"overwrittenTotal\":%llu,\"normalBudgetReached\":%s,\"normalCursor\":%llu,\"clock\":\"CLOCK_BOOTTIME_NS_WITH_MONOTONIC_REALTIME_CORRELATION\",\"physicalVisibilityVerified\":false,\"compositorConsumptionVerified\":false}\n",
                (unsigned long long)r->tailGeneration,(unsigned long long)(copy.empty()?0:copy.front().sequence),
                (unsigned long long)last,RING_RECORDS,RECORD_BYTES,(unsigned long long)overwritten,r->normalBudget?"true":"false",(unsigned long long)r->normalCursor);
            ok=ok&&lseek(fd,0,SEEK_SET)==0&&length>0&&size_t(length)<sizeof(header)&&writeAll(fd,header,size_t(length));bytes=size_t(std::max(0,length));
            for(auto& record:copy){if(bytes+record.length+256>TAIL_BYTES){ok=false;break;}ok=ok&&writeAll(fd,record.bytes,record.length);bytes+=record.length;}
            char footer[256];length=snprintf(footer,sizeof(footer),"{\"kind\":\"TAIL_COMPLETE\",\"generation\":%llu,\"lastSeq\":%llu,\"records\":%zu}\n",(unsigned long long)r->tailGeneration,(unsigned long long)last,copy.size());
            ok=ok&&length>0&&writeAll(fd,footer,size_t(length));bytes+=size_t(std::max(0,length));
            ok=ok&&ftruncate(fd,off_t(bytes))==0;
            if(!ok){r->enabled.store(false);break;}
            checkpointAt=ns(CLOCK_MONOTONIC);checkpointSeq=last;
            if(stop)break;
        }
    } catch(...) {r->enabled.store(false);}
    close(r->normal);close(r->tails[0]);close(r->tails[1]);r->normal=r->tails[0]=r->tails[1]=-1;
}
Recorder* get() noexcept {
    try {std::call_once(initialized,[]{
        const char* directory=getenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR");
        if(!directory||!*directory||getenv("SPUDZWARE_XR_KNOWN_COLOR")!=nullptr)return;
        char canonical[PATH_MAX];if(directory[0]!='/'||!realpath(directory,canonical)||strcmp(directory,canonical))return;
        int dir=open(directory,O_RDONLY|O_DIRECTORY|O_NOFOLLOW|O_CLOEXEC);if(dir<0)return;
        struct stat directoryStat{};if(fstat(dir,&directoryStat)||!S_ISDIR(directoryStat.st_mode)||directoryStat.st_uid!=getuid()){close(dir);return;}
        // Three bounded, dedicated files; never overwrite a pre-existing file.
        int files[3]={-1,-1,-1};const char* names[]={"xr-presentation.ndjson","xr-presentation-tail-a.ndjson","xr-presentation-tail-b.ndjson"};
        bool ok=true;for(int i=0;i<3;i++){files[i]=openat(dir,names[i],O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);if(files[i]<0){ok=false;break;}}
        auto cleanup=[&]{for(int i=0;i<3;i++)if(files[i]>=0){struct stat own{},named{};if(fstat(files[i],&own)==0&&own.st_size==0&&fstatat(dir,names[i],&named,AT_SYMLINK_NOFOLLOW)==0&&own.st_dev==named.st_dev&&own.st_ino==named.st_ino)unlinkat(dir,names[i],0);close(files[i]);}close(dir);};
        if(!ok){cleanup();return;}
        Recorder* created=nullptr;try{created=new(std::nothrow) Recorder;}catch(...){cleanup();return;}if(!created){cleanup();return;}
        created->normal=files[0];created->tails[0]=files[1];created->tails[1]=files[2];
        Text data;data.add("\"version\":1,\"ringRecords\":%zu,\"recordBytes\":%zu,\"normalByteLimit\":%zu,\"tailByteLimitEach\":%zu,\"chainLimit\":%zu,\"imageLimit\":%zu,\"queueLimit\":%zu,\"sessionLimit\":%zu,\"normalDrainMs\":250,\"tailCheckpointMs\":1000,\"noGlCalls\":true,\"physicalVisibilityVerified\":false",RING_RECORDS,RECORD_BYTES,NORMAL_BYTES,TAIL_BYTES,CHAIN_LIMIT,IMAGE_LIMIT,QUEUE_LIMIT,SESSION_LIMIT);
        append(*created,"RECORDER_READY",0,data);
        try {created->writer=std::thread(writer,created);recorder.store(created);close(dir);}
        catch(...) {cleanup();delete created;}
    });auto* r=recorder.load();return r&&r->enabled.load()?r:nullptr;}catch(...){return nullptr;}
}
template<class F> void locked(F action) noexcept {try {if(auto* r=get()){std::lock_guard<std::mutex> lock(r->mutex);action(*r);}}catch(...){if(auto* r=recorder.load())r->enabled.store(false);}}
void pose(Text& t,const XrPosef& p,const char* prefix="",bool orientationValid=true,bool positionValid=true) noexcept {
    t.add("%s\"positionValid\":%s,\"orientationValid\":%s",prefix,positionValid?"true":"false",orientationValid?"true":"false");
    if(positionValid){if(!std::isfinite(p.position.x)||!std::isfinite(p.position.y)||!std::isfinite(p.position.z))t.add(",\"positionFinite\":false");else t.add(",\"positionFinite\":true,\"position\":[%.9g,%.9g,%.9g]",p.position.x,p.position.y,p.position.z);}
    if(orientationValid){if(!std::isfinite(p.orientation.x)||!std::isfinite(p.orientation.y)||!std::isfinite(p.orientation.z)||!std::isfinite(p.orientation.w))t.add(",\"orientationFinite\":false");else t.add(",\"orientationFinite\":true,\"orientation\":[%.9g,%.9g,%.9g,%.9g]",p.orientation.x,p.orientation.y,p.orientation.z,p.orientation.w);}
}
void fov(Text& t,const XrFovf& p) noexcept {
    if(!std::isfinite(p.angleLeft)||!std::isfinite(p.angleRight)||!std::isfinite(p.angleUp)||!std::isfinite(p.angleDown))t.add(",\"fovFinite\":false");
    else t.add(",\"fovFinite\":true,\"fov\":[%.9g,%.9g,%.9g,%.9g]",p.angleLeft,p.angleRight,p.angleUp,p.angleDown);
}
void image(Recorder& r,uint64_t call,uint32_t layer,uint32_t view,const XrSwapchainSubImage& i,const XrPosef* p,const XrFovf* f) noexcept {
    Chain* c=chain(r,i.swapchain);Text data;
    data.add("\"layer\":%u,\"view\":%u,\"chain\":%llu,\"rect\":[%d,%d,%d,%d],\"arrayIndex\":%u,\"chainKnown\":%s",layer,view,(unsigned long long)handle(i.swapchain),i.imageRect.offset.x,i.imageRect.offset.y,i.imageRect.extent.width,i.imageRect.extent.height,i.imageArrayIndex,c?"true":"false");
    if(c){bool outstanding=false;if(c->hasRelease)for(size_t k=0;k<c->depth;k++)outstanding|=c->queue[k].index==c->releasedIndex;
        data.add(",\"generation\":%llu,\"mappingKnown\":%s,\"hasSuccessfulRelease\":%s,\"releasedIndex\":%u,\"releasedTexture\":%u,\"releaseCall\":%llu,\"releaseFrame\":%llu,\"queueDepth\":%zu,\"releasedImageOutstanding\":%s,\"shape\":[%u,%u,%u,%u]",(unsigned long long)c->generation,!c->uncertain&&c->hasRelease?"true":"false",c->hasRelease?"true":"false",c->releasedIndex,c->releasedTexture,(unsigned long long)c->releasedCall,(unsigned long long)c->releasedFrame,c->depth,outstanding?"true":"false",c->width,c->height,c->array,c->samples);}
    if(p)pose(data,*p,",");if(f)fov(data,*f);append(r,"END_FRAME_IMAGE",call,data);
}
} // namespace

bool presentation_prepare() noexcept {return get()!=nullptr;}
uint64_t presentation_begin(const char* api,uint64_t object) noexcept {uint64_t result=0;if(!literal(api))return 0;locked([&](Recorder& r){result=++r.nextCall;Text data;data.add("\"api\":\"%s\",\"object\":%llu",api,(unsigned long long)object);append(r,"API_BEGIN",result,data);});return result;}
void presentation_result(uint64_t call,int result) noexcept {if(!call)return;locked([&](Recorder& r){Text d;d.add("\"result\":%d",result);append(r,"API_RETURN",call,d);});}
void presentation_wait_frame(uint64_t call,XrSession owner,XrResult result,const XrFrameState* state) noexcept {if(!call)return;locked([&](Recorder& r){auto* s=session(r,owner);if(completed(result)&&state&&s){++s->frame;s->waitCall=call;s->predicted=state->predictedDisplayTime;s->period=state->predictedDisplayPeriod;s->shouldRender=state->shouldRender;}
    Text d;d.add("\"session\":%llu,\"result\":%d,\"frameKnown\":%s,\"frame\":%llu,\"outputsValid\":%s",(unsigned long long)handle(owner),result,s?"true":"false",(unsigned long long)(s?s->frame:0),completed(result)&&state?"true":"false");if(completed(result)&&state)d.add(",\"predictedDisplayTime\":%lld,\"predictedDisplayPeriod\":%lld,\"shouldRender\":%s",(long long)state->predictedDisplayTime,(long long)state->predictedDisplayPeriod,state->shouldRender?"true":"false");append(r,"WAIT_FRAME_RETURN",call,d);});}
void presentation_locate_views(uint64_t call,XrSession owner,const XrViewLocateInfo* request,XrResult result,const XrViewState* state,uint32_t capacity,uint32_t count,const XrView* views) noexcept {if(!call)return;locked([&](Recorder& r){Text d;d.add("\"session\":%llu,\"result\":%d,\"frame\":%llu,\"requestPresent\":%s,\"capacity\":%u,\"count\":%u",(unsigned long long)handle(owner),result,(unsigned long long)frame(r,handle(owner)),request?"true":"false",capacity,count);if(request)d.add(",\"displayTime\":%lld,\"space\":%llu,\"configuration\":%d",(long long)request->displayTime,(unsigned long long)uintptr_t(request->space),int(request->viewConfigurationType));if(completed(result)&&state)d.add(",\"viewFlags\":%llu",(unsigned long long)state->viewStateFlags);append(r,"LOCATE_VIEWS_RETURN",call,d);
    if(completed(result)&&views)for(uint32_t i=0;i<std::min({capacity,count,4u});i++){Text v;v.add("\"view\":%u,",i);pose(v,views[i].pose,"",state&&(state->viewStateFlags&XR_VIEW_STATE_ORIENTATION_VALID_BIT),state&&(state->viewStateFlags&XR_VIEW_STATE_POSITION_VALID_BIT));fov(v,views[i].fov);append(r,"LOCATED_VIEW",call,v);}
    if(completed(result)&&count>4){Text d;d.add("\"reported\":%u,\"retained\":4",count);append(r,"VIEW_CAPACITY_LIMIT",call,d);}
});}
void presentation_create_swapchain(uint64_t call,XrSession owner,XrResult result,const XrSwapchainCreateInfo* info,XrSwapchain value) noexcept {if(!call)return;locked([&](Recorder& r){Chain* c=nullptr;if(completed(result)&&info){c=chain(r,value);if(!c)for(auto& candidate:r.chains)if(!candidate.used){c=&candidate;break;}if(c){*c={};c->used=true;c->handle=handle(value);c->session=handle(owner);c->generation=++r.generation;c->width=info->width;c->height=info->height;c->array=info->arraySize;c->samples=info->sampleCount;c->format=info->format;}}
    Text d;d.add("\"session\":%llu,\"chain\":%llu,\"result\":%d,\"tracked\":%s",(unsigned long long)handle(owner),(unsigned long long)handle(value),result,c?"true":"false");if(info)d.add(",\"size\":[%u,%u],\"arraySize\":%u,\"samples\":%u,\"format\":%lld,\"usageFlags\":%llu,\"createFlags\":%llu,\"mipCount\":%u,\"faceCount\":%u",info->width,info->height,info->arraySize,info->sampleCount,(long long)info->format,(unsigned long long)info->usageFlags,(unsigned long long)info->createFlags,info->mipCount,info->faceCount);append(r,"CREATE_SWAPCHAIN_RETURN",call,d);
});}
void presentation_destroy_swapchain(uint64_t call,XrSwapchain value,XrResult result) noexcept {if(!call)return;locked([&](Recorder& r){auto* c=chain(r,value);Text d;d.add("\"chain\":%llu,\"result\":%d,\"generation\":%llu",(unsigned long long)handle(value),result,(unsigned long long)(c?c->generation:0));append(r,"DESTROY_SWAPCHAIN_RETURN",call,d);if(result==XR_SUCCESS&&c)*c={};});}
void presentation_enumerate_images(uint64_t call,XrSwapchain value,XrResult result,uint32_t capacity,uint32_t count,const XrSwapchainImageBaseHeader* images) noexcept {if(!call)return;locked([&](Recorder& r){auto* c=chain(r,value);bool valid=completed(result)&&images&&capacity&&images->type==XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR;Text d;d.add("\"chain\":%llu,\"result\":%d,\"capacity\":%u,\"count\":%u,\"glesImages\":%s",(unsigned long long)handle(value),result,capacity,count,valid?"true":"false");append(r,"ENUMERATE_IMAGES_RETURN",call,d);if(valid&&c){c->imageCount=std::min({count,capacity,uint32_t(IMAGE_LIMIT)});c->uncertain|=count>IMAGE_LIMIT||count>capacity;const auto* p=reinterpret_cast<const XrSwapchainImageOpenGLESKHR*>(images);for(uint32_t i=0;i<c->imageCount;i++){c->images[i]=p[i].image;Text d;d.add("\"chain\":%llu,\"index\":%u,\"texture\":%u",(unsigned long long)handle(value),i,p[i].image);append(r,"SWAPCHAIN_IMAGE",call,d);}}});}
void presentation_acquire(uint64_t call,XrSwapchain value,XrResult result,uint32_t index) noexcept {if(!call)return;locked([&](Recorder& r){auto* c=chain(r,value);bool duplicate=false;if(completed(result)&&c){for(size_t i=0;i<c->depth;i++)duplicate|=c->queue[i].index==index;if(c->depth>=QUEUE_LIMIT||index>=c->imageCount||duplicate)c->uncertain=true;else c->queue[c->depth++]={index,call,frame(r,c->session),false};}Text d;d.add("\"chain\":%llu,\"result\":%d,\"indexValid\":%s,\"index\":%u,\"mappingKnown\":%s,\"queueDepth\":%zu,\"duplicatePendingIndex\":%s",(unsigned long long)handle(value),result,completed(result)?"true":"false",completed(result)?index:0,c&&!c->uncertain?"true":"false",c?c->depth:0,duplicate?"true":"false");append(r,"ACQUIRE_RETURN",call,d);});}
void presentation_wait_image(uint64_t call,XrSwapchain value,XrDuration timeout,XrResult result) noexcept {if(!call)return;locked([&](Recorder& r){auto* c=chain(r,value);Acquired* a=c&&c->depth&&!c->uncertain?&c->queue[0]:nullptr;bool already=a&&a->waited;bool anomaly=completed(result)&&(!a||already);Text d;d.add("\"chain\":%llu,\"timeoutNs\":%lld,\"result\":%d,\"fifoKnown\":%s,\"index\":%u,\"acquireCall\":%llu,\"alreadyWaited\":%s,\"callOrderAnomaly\":%s",(unsigned long long)handle(value),(long long)timeout,result,a?"true":"false",a?a->index:0,(unsigned long long)(a?a->call:0),already?"true":"false",anomaly?"true":"false");append(r,"WAIT_IMAGE_RETURN",call,d);if(anomaly&&c)c->uncertain=true;else if(a&&completed(result))a->waited=true;});}
void presentation_release_entry(uint64_t call,XrSwapchain value) noexcept {if(!call)return;locked([&](Recorder& r){auto* c=chain(r,value);Acquired* a=c&&c->depth&&!c->uncertain?&c->queue[0]:nullptr;Text d;d.add("\"chain\":%llu,\"fifoKnown\":%s,\"index\":%u,\"texture\":%u,\"acquireCall\":%llu,\"waited\":%s,\"frame\":%llu",(unsigned long long)handle(value),a?"true":"false",a?a->index:0,a&&a->index<c->imageCount?c->images[a->index]:0,(unsigned long long)(a?a->call:0),a&&a->waited?"true":"false",(unsigned long long)(c?frame(r,c->session):0));append(r,"RELEASE_IMAGE_ENTRY",call,d);});}
void presentation_release(uint64_t call,XrSwapchain value,XrResult result) noexcept {if(!call)return;locked([&](Recorder& r){auto* c=chain(r,value);Acquired* a=c&&c->depth&&!c->uncertain?&c->queue[0]:nullptr;Text d;d.add("\"chain\":%llu,\"result\":%d,\"fifoKnown\":%s,\"index\":%u,\"texture\":%u,\"acquireCall\":%llu,\"waited\":%s,\"frame\":%llu",(unsigned long long)handle(value),result,a?"true":"false",a?a->index:0,a&&a->index<c->imageCount?c->images[a->index]:0,(unsigned long long)(a?a->call:0),a&&a->waited?"true":"false",(unsigned long long)(c?frame(r,c->session):0));append(r,"RELEASE_IMAGE_RETURN",call,d);
    if(completed(result)&&c){if(a&&a->waited){c->hasRelease=true;c->releasedIndex=a->index;c->releasedTexture=c->images[a->index];c->releasedCall=call;c->releasedFrame=frame(r,c->session);for(size_t i=1;i<c->depth;i++)c->queue[i-1]=c->queue[i];--c->depth;}else c->uncertain=true;}
});}
void presentation_end_frame_entry(uint64_t call,XrSession owner,const XrFrameEndInfo* info) noexcept {if(!call)return;locked([&](Recorder& r){auto* s=session(r,owner,false);Text d;d.add("\"session\":%llu,\"frame\":%llu,\"waitCall\":%llu,\"sessionState\":%d,\"infoPresent\":%s",(unsigned long long)handle(owner),(unsigned long long)(s?s->frame:0),(unsigned long long)(s?s->waitCall:0),s?int(s->state):0,info?"true":"false");if(info)d.add(",\"displayTime\":%lld,\"predictedDisplayTime\":%lld,\"predictedDisplayPeriod\":%lld,\"shouldRender\":%s,\"environmentBlendMode\":%d,\"layerCount\":%u,\"layersPresent\":%s,\"nextPresent\":%s",(long long)info->displayTime,(long long)(s?s->predicted:0),(long long)(s?s->period:0),s&&s->shouldRender?"true":"false",int(info->environmentBlendMode),info->layerCount,info->layers?"true":"false",info->next?"true":"false");append(r,"END_FRAME_ENTRY",call,d);
    if(!info||!info->layers)return;
    for(uint32_t i=0;i<std::min(info->layerCount,32u);i++){const auto* p=info->layers[i];Text l;l.add("\"index\":%u,\"present\":%s",i,p?"true":"false");if(!p){append(r,"END_FRAME_LAYER",call,l);continue;}l.add(",\"type\":%d,\"space\":%llu,\"flags\":%llu,\"sourceAlpha\":%s,\"unpremultipliedAlpha\":%s,\"nextPresent\":%s",int(p->type),(unsigned long long)uintptr_t(p->space),(unsigned long long)p->layerFlags,p->layerFlags&XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT?"true":"false",p->layerFlags&XR_COMPOSITION_LAYER_UNPREMULTIPLIED_ALPHA_BIT?"true":"false",p->next?"true":"false");
        if(p->type==XR_TYPE_COMPOSITION_LAYER_PROJECTION){auto* q=reinterpret_cast<const XrCompositionLayerProjection*>(p);l.add(",\"viewCount\":%u,\"viewsPresent\":%s",q->viewCount,q->views?"true":"false");append(r,"END_FRAME_LAYER",call,l);if(q->views)for(uint32_t j=0;j<std::min(q->viewCount,4u);j++)image(r,call,i,j,q->views[j].subImage,&q->views[j].pose,&q->views[j].fov);if(q->viewCount>4){Text d;d.add("\"layer\":%u,\"reported\":%u,\"retained\":4",i,q->viewCount);append(r,"VIEW_CAPACITY_LIMIT",call,d);}}
        else if(p->type==XR_TYPE_COMPOSITION_LAYER_QUAD){auto* q=reinterpret_cast<const XrCompositionLayerQuad*>(p);l.add(",\"eyeVisibility\":%d",int(q->eyeVisibility));if(std::isfinite(q->size.width)&&std::isfinite(q->size.height))l.add(",\"sizeFinite\":true,\"size\":[%.9g,%.9g]",q->size.width,q->size.height);else l.add(",\"sizeFinite\":false");append(r,"END_FRAME_LAYER",call,l);image(r,call,i,0,q->subImage,&q->pose,nullptr);}
        else append(r,"END_FRAME_LAYER",call,l);
    }
    if(info->layerCount>32){Text d;d.add("\"reported\":%u,\"retained\":32",info->layerCount);append(r,"LAYER_CAPACITY_LIMIT",call,d);}
});}
void presentation_session_state(XrSession owner,XrSessionState state) noexcept {locked([&](Recorder& r){auto* s=session(r,owner);if(s)s->state=state;Text d;d.add("\"session\":%llu,\"state\":%d,\"frame\":%llu",(unsigned long long)handle(owner),int(state),(unsigned long long)(s?s->frame:0));append(r,"SESSION_STATE",0,d);r.checkpoint=true;r.wake.notify_one();});}
void presentation_marker(const char* marker) noexcept {if(!literal(marker))return;locked([&](Recorder& r){Text d;d.add("\"marker\":\"%s\"",marker);append(r,"LIFECYCLE_MARKER",0,d);r.checkpoint=true;r.wake.notify_one();});}
void presentation_capture(uint64_t observedFrame,XrSwapchain value,uint32_t index,uint32_t texture,const char* status) noexcept {if(!literal(status))return;locked([&](Recorder& r){Text d;d.add("\"frame\":%llu,\"chain\":%llu,\"index\":%u,\"texture\":%u,\"status\":\"%s\",\"physicalVisibilityVerified\":false",(unsigned long long)observedFrame,(unsigned long long)handle(value),index,texture,status);append(r,"PIXEL_CAPTURE_ANNOTATION",0,d);});}
void presentation_shutdown() noexcept {try {std::lock_guard<std::mutex> stop(shutdownGate);Recorder* r=recorder.load();if(!r)return;{std::lock_guard<std::mutex> lock(r->mutex);if(!r->stopping){Text d;d.add("\"orderly\":true");append(*r,"RECORDER_STOP",0,d);r->stopping=true;r->enabled.store(false);}}r->wake.notify_all();if(r->writer.joinable()&&r->writer.get_id()!=std::this_thread::get_id())r->writer.join();}catch(...){if(auto* r=recorder.load())r->enabled.store(false);}}
} // namespace spudzware
