// Original SPUDZWARE passive image diagnostics. Does not alter game texture content,
// allocate game storage, change XR layers, or consume the application's GL errors.
#include "gl_image_diagnostics.h"
#include <GLES3/gl31.h>
#include <dlfcn.h>
#include <sys/stat.h>
#include <sys/syscall.h>
#include <time.h>
#include <fcntl.h>
#include <unistd.h>
#include <cerrno>
#include <climits>
#include <cstdlib>
#include <cstring>
#include <cstdio>
#include <array>
#include <algorithm>
#include <atomic>
#include <mutex>
#include <string>
#include <sstream>
#include <vector>

namespace {
constexpr uint64_t MAX_PIXELS=4u*1024u*1024u, MAX_DISK=96u*1024u*1024u;
constexpr uint64_t BATCH_DISK=MAX_DISK/2, MAX_SCRATCH=MAX_PIXELS*4;
constexpr size_t MAX_LINE=2048, MAX_META=16384;
enum Role { SCENE, GUI, FSAA1, FSAA2, ROLE_COUNT, NO_ROLE };
const char* roleName(Role role){static const char* names[]={"scene","gui","fsaa1","fsaa2"};return role<ROLE_COUNT?names[role]:"xr";}
struct Source {uint32_t texture=0,width=0,height=0;};
struct Registry {std::mutex mutex;std::array<Source,ROLE_COUNT> sources{};Role pending=NO_ROLE;uint32_t width=0,height=0;bool menuBuilt=false;};
Registry& registry(){static Registry value;return value;}
std::atomic<bool> disabledAfterException{false};
bool enabled(){const char* dir=std::getenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR");return !disabledAfterException.load(std::memory_order_relaxed)&&dir&&*dir&&std::getenv("SPUDZWARE_XR_KNOWN_COLOR")==nullptr;}
std::string trim(std::string text){while(!text.empty()&&(text.back()==' '||text.back()=='\t'||text.back()=='\r'||text.back()=='\n'))text.pop_back();auto end=text.find("]]>");if(end!=std::string::npos&&(text.compare(end,std::string::npos,"]]>")==0||text.compare(end,std::string::npos,"]]></log4j:Message>")==0))text.resize(end);size_t start=text.find_first_not_of(" \t\r\n");return start==std::string::npos?"":text.substr(start);}
bool number(const char*& cursor,uint32_t& value){while(*cursor==' '||*cursor=='\t')++cursor;if(*cursor<'0'||*cursor>'9')return false;uint64_t result=0;do{result=result*10+unsigned(*cursor++-'0');if(result>UINT32_MAX)return false;}while(*cursor>='0'&&*cursor<='9');value=uint32_t(result);return true;}
bool sizeLine(const std::string& text,uint32_t& width,uint32_t& height){if(text.rfind("Size:",0)!=0)return false;const char* p=text.c_str()+5;if(!number(p,width))return false;while(*p==' '||*p=='\t')++p;if(*p++!='x'||!number(p,height))return false;while(*p==' '||*p=='\t')++p;return !*p&&width&&height&&width<=16384&&height<=16384;}
bool textureLine(const std::string& text,uint32_t& texture){if(text.rfind("Tex ID:",0)!=0)return false;const char* p=text.c_str()+7;if(!number(p,texture))return false;while(*p==' '||*p=='\t')++p;return !*p&&texture;}
bool menuLine(const std::string& text){for(const char* marker:{"Vivecraft: MenuWorlds: Built ","Vivecraft: MenuWorlds: Used "}){auto at=text.find(marker);if(at==std::string::npos)continue;const char* p=text.c_str()+at+std::strlen(marker);uint32_t count=0;if(!number(p,count)||!count)continue;if(std::strcmp(marker,"Vivecraft: MenuWorlds: Built ")==0){if(std::strncmp(p," blocks in ",11)==0)return true;}else if(std::strncmp(p," temporary buffers ",19)==0)return true;}return false;}

struct Driver {
    decltype(&eglGetCurrentContext) currentContext=nullptr;
    decltype(&eglGetCurrentDisplay) currentDisplay=nullptr;
    decltype(&glGetIntegerv) integers=nullptr;
    decltype(&glGetString) string=nullptr;
    decltype(&glIsTexture) isTexture=nullptr;
    decltype(&glActiveTexture) activeTexture=nullptr;
    decltype(&glBindTexture) bindTexture=nullptr;
    decltype(&glGetTexLevelParameteriv) textureLevel=nullptr;
    decltype(&glGetTexParameteriv) textureParameter=nullptr;
    decltype(&glGenFramebuffers) genFramebuffers=nullptr;
    decltype(&glBindFramebuffer) bindFramebuffer=nullptr;
    decltype(&glFramebufferTexture2D) attachTexture=nullptr;
    decltype(&glCheckFramebufferStatus) framebufferStatus=nullptr;
    decltype(&glGetFramebufferAttachmentParameteriv) attachmentParameter=nullptr;
    decltype(&glReadBuffer) readBuffer=nullptr;
    decltype(&glBindBuffer) bindBuffer=nullptr;
    decltype(&glPixelStorei) pixelStore=nullptr;
    decltype(&glDeleteFramebuffers) deleteFramebuffers=nullptr;
    decltype(&glReadPixels) readPixels=nullptr;
    bool ready(){static std::once_flag once;static bool loaded=false;std::call_once(once,[&]{
#ifndef SPUDZWARE_IMAGE_HOST_TEST
        void* gl=dlopen("libGLESv3.so",RTLD_NOW|RTLD_LOCAL);void* egl=dlopen("libEGL.so",RTLD_NOW|RTLD_LOCAL);if(!gl||!egl)return;
#define LOAD(member,library,name) member=reinterpret_cast<decltype(member)>(dlsym(library,name));if(!member)return
        LOAD(currentContext,egl,"eglGetCurrentContext");LOAD(currentDisplay,egl,"eglGetCurrentDisplay");
        LOAD(integers,gl,"glGetIntegerv");LOAD(string,gl,"glGetString");LOAD(isTexture,gl,"glIsTexture");
        LOAD(activeTexture,gl,"glActiveTexture");LOAD(bindTexture,gl,"glBindTexture");
        LOAD(textureLevel,gl,"glGetTexLevelParameteriv");LOAD(textureParameter,gl,"glGetTexParameteriv");
        LOAD(genFramebuffers,gl,"glGenFramebuffers");LOAD(bindFramebuffer,gl,"glBindFramebuffer");
        LOAD(attachTexture,gl,"glFramebufferTexture2D");LOAD(framebufferStatus,gl,"glCheckFramebufferStatus");
        LOAD(attachmentParameter,gl,"glGetFramebufferAttachmentParameteriv");LOAD(readBuffer,gl,"glReadBuffer");
        LOAD(bindBuffer,gl,"glBindBuffer");LOAD(pixelStore,gl,"glPixelStorei");
        LOAD(deleteFramebuffers,gl,"glDeleteFramebuffers");LOAD(readPixels,gl,"glReadPixels");
#undef LOAD
#else
        currentContext=::eglGetCurrentContext;currentDisplay=::eglGetCurrentDisplay;integers=::glGetIntegerv;string=::glGetString;isTexture=::glIsTexture;
        activeTexture=::glActiveTexture;bindTexture=::glBindTexture;textureLevel=::glGetTexLevelParameteriv;textureParameter=::glGetTexParameteriv;
        genFramebuffers=::glGenFramebuffers;bindFramebuffer=::glBindFramebuffer;attachTexture=::glFramebufferTexture2D;
        framebufferStatus=::glCheckFramebufferStatus;attachmentParameter=::glGetFramebufferAttachmentParameteriv;readBuffer=::glReadBuffer;
        bindBuffer=::glBindBuffer;pixelStore=::glPixelStorei;deleteFramebuffers=::glDeleteFramebuffers;readPixels=::glReadPixels;
#endif
        loaded=true;
    });return loaded;}
};
Driver& driver(){static Driver value;return value;}
std::string quote(const std::string& text){std::string out="\"";for(unsigned char c:text){if(c=='"'||c=='\\'){out+='\\';out+=char(c);}else if(c>=32&&c<127)out+=char(c);else out+='?';}return out+'"';}
std::string driverText(Driver& d,GLenum name){const GLubyte* text=d.string(name);return text?std::string(reinterpret_cast<const char*>(text),strnlen(reinterpret_cast<const char*>(text),512)):"unavailable";}
struct State {
    Driver& d;GLint read=0,draw=0,readBuffer=0,rbo=0,pbo=0,active=0,texture=0,alignment=0,row=0,skipRows=0,skipPixels=0;GLuint temporary=0;
    explicit State(Driver& driver):d(driver){d.integers(GL_READ_FRAMEBUFFER_BINDING,&read);d.integers(GL_DRAW_FRAMEBUFFER_BINDING,&draw);d.integers(GL_READ_BUFFER,&readBuffer);d.integers(GL_RENDERBUFFER_BINDING,&rbo);d.integers(GL_PIXEL_PACK_BUFFER_BINDING,&pbo);d.integers(GL_ACTIVE_TEXTURE,&active);d.integers(GL_TEXTURE_BINDING_2D,&texture);d.integers(GL_PACK_ALIGNMENT,&alignment);d.integers(GL_PACK_ROW_LENGTH,&row);d.integers(GL_PACK_SKIP_ROWS,&skipRows);d.integers(GL_PACK_SKIP_PIXELS,&skipPixels);}
    ~State(){d.activeTexture(active);d.bindTexture(GL_TEXTURE_2D,texture);d.bindFramebuffer(GL_READ_FRAMEBUFFER,read);d.readBuffer(readBuffer);d.bindBuffer(GL_PIXEL_PACK_BUFFER,pbo);d.pixelStore(GL_PACK_ALIGNMENT,alignment);d.pixelStore(GL_PACK_ROW_LENGTH,row);d.pixelStore(GL_PACK_SKIP_ROWS,skipRows);d.pixelStore(GL_PACK_SKIP_PIXELS,skipPixels);if(temporary)d.deleteFramebuffers(1,&temporary);}
};
struct Batch {uint64_t frame=0,bytes=0;bool sources=false;std::array<uint64_t,2> chains{};unsigned count=0;};
struct Captures {std::mutex mutex;std::array<Batch,2> batches{};int directory=-1;std::string path;uint64_t bytes=0;std::vector<unsigned char> scratch;};
Captures& captures(){static Captures value;return value;}
bool prepareDirectory(Captures& c){const char* env=std::getenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR");if(!env||!*env||env[0]!='/'||strnlen(env,PATH_MAX)>=PATH_MAX)return false;char canonical[PATH_MAX];if(!realpath(env,canonical)||std::strcmp(canonical,env))return false;if(c.directory>=0)return c.path==env;int fd=open(env,O_RDONLY|O_DIRECTORY|O_CLOEXEC|O_NOFOLLOW);if(fd<0)return false;struct stat st{};if(fstat(fd,&st)||!S_ISDIR(st.st_mode)||st.st_uid!=geteuid()){close(fd);return false;}c.directory=fd;c.path=env;return true;}
bool writeAll(int fd,const void* data,size_t length){const auto* p=static_cast<const unsigned char*>(data);while(length){ssize_t n=write(fd,p,length);if(n<0&&errno==EINTR)continue;if(n<=0)return false;p+=n;length-=size_t(n);}return true;}
bool safeFile(Captures& c,Batch& b,const std::string& name,const std::string& content){if(content.size()>MAX_META||c.bytes+content.size()>MAX_DISK||b.bytes+content.size()>BATCH_DISK)return false;int fd=openat(c.directory,name.c_str(),O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);if(fd<0)return false;bool ok=writeAll(fd,content.data(),content.size());if(close(fd))ok=false;if(!ok){unlinkat(c.directory,name.c_str(),0);return false;}c.bytes+=content.size();b.bytes+=content.size();return true;}
std::string baseName(unsigned batch,uint64_t frame,uint64_t chain,uint32_t index,const char* role){return "eye-capture-b"+std::to_string(batch)+"-f"+std::to_string(frame)+"-c"+std::to_string(chain)+"-i"+std::to_string(index)+"-"+role;}
bool imageFile(Captures& c,Batch& b,const std::string& name,uint32_t width,uint32_t height){std::string header="P6\n"+std::to_string(width)+" "+std::to_string(height)+"\n255\n";uint64_t length=header.size()+uint64_t(width)*height*3;if(c.bytes+length>MAX_DISK||b.bytes+length>BATCH_DISK)return false;int fd=openat(c.directory,name.c_str(),O_WRONLY|O_CREAT|O_EXCL|O_NOFOLLOW|O_CLOEXEC,0600);if(fd<0)return false;bool ok=writeAll(fd,header.data(),header.size());for(uint32_t y=height;ok&&y>0;--y)ok=writeAll(fd,c.scratch.data()+size_t(y-1)*width*3,size_t(width)*3);if(close(fd))ok=false;if(!ok){unlinkat(c.directory,name.c_str(),0);return false;}c.bytes+=length;b.bytes+=length;return true;}
void capture(Captures& c,Batch& batch,unsigned number,uint64_t chain,uint32_t index,GLuint texture,uint32_t expectedW,uint32_t expectedH,Role role,uint64_t reserve,EGLDisplay display,EGLContext context){
    struct timespec boot{};bool clockValid=clock_gettime(CLOCK_BOOTTIME,&boot)==0;
    uint64_t monotonicMs=clockValid?uint64_t(boot.tv_sec)*1000+uint64_t(boot.tv_nsec)/1000000:0;
    Driver& d=driver();std::string base=baseName(number,batch.frame,chain,index,roleName(role));std::string reason="unavailable",file;GLint width=0,height=0,depth=0,format=0,immutable=0,actualAttachment=0,actualType=0,readFormat=0,readType=0;GLenum status=0;uint64_t rgbaHash=14695981039346656037ull,rgbHash=rgbaHash,nonblack=0;unsigned minRGB=255,maxRGB=0,minAlpha=255,maxAlpha=0;bool requestedRead=false,readBufferChanged=false;
    State state(d);GLint drawAttachment=0,drawType=0,drawBuffer=0,viewport[4]={};d.integers(GL_VIEWPORT,viewport);d.integers(GL_DRAW_BUFFER0,&drawBuffer);
    if(state.draw&&drawBuffer>=GL_COLOR_ATTACHMENT0&&drawBuffer<=GL_COLOR_ATTACHMENT31){d.attachmentParameter(GL_DRAW_FRAMEBUFFER,drawBuffer,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE,&drawType);if(drawType==GL_TEXTURE||drawType==GL_RENDERBUFFER)d.attachmentParameter(GL_DRAW_FRAMEBUFFER,drawBuffer,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME,&drawAttachment);}
    if(!texture||!d.isTexture(texture))reason="NOT_A_REAL_TEXTURE";
    else {
        d.bindTexture(GL_TEXTURE_2D,texture);GLint bound=0;d.integers(GL_TEXTURE_BINDING_2D,&bound);
        if(bound!=GLint(texture))reason="NOT_SUPPORTED_2D_BINDING";
        else {
            d.textureLevel(GL_TEXTURE_2D,0,GL_TEXTURE_WIDTH,&width);d.textureLevel(GL_TEXTURE_2D,0,GL_TEXTURE_HEIGHT,&height);d.textureLevel(GL_TEXTURE_2D,0,GL_TEXTURE_DEPTH,&depth);d.textureLevel(GL_TEXTURE_2D,0,GL_TEXTURE_INTERNAL_FORMAT,&format);d.textureParameter(GL_TEXTURE_2D,GL_TEXTURE_IMMUTABLE_FORMAT,&immutable);
            uint64_t pixels=width>0&&height>0?uint64_t(width)*uint64_t(height):0;
            if(!pixels||depth!=1||pixels>MAX_PIXELS||pixels*4>MAX_SCRATCH)reason="UNSUPPORTED_IMAGE_DIMENSIONS";
            else if(uint32_t(width)!=expectedW||uint32_t(height)!=expectedH)reason=role==NO_ROLE?"XR_DRIVER_DIMENSIONS_DIFFER":"SOURCE_ALLOCATION_DIMENSIONS_DIFFER";
            else if(format!=GL_RGBA8&&format!=GL_SRGB8_ALPHA8)reason="UNSUPPORTED_COLOR_FORMAT";
            else if(batch.bytes+reserve+pixels*3+MAX_META>BATCH_DISK||c.bytes+reserve+pixels*3+MAX_META>MAX_DISK)reason="CAPTURE_BUDGET";
            else {
                d.genFramebuffers(1,&state.temporary);if(!state.temporary)reason="NO_DIAGNOSTIC_FBO";
                else {
                    d.bindFramebuffer(GL_READ_FRAMEBUFFER,state.temporary);d.attachTexture(GL_READ_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_TEXTURE_2D,texture,0);status=d.framebufferStatus(GL_READ_FRAMEBUFFER);
                    d.attachmentParameter(GL_READ_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE,&actualType);if(actualType==GL_TEXTURE)d.attachmentParameter(GL_READ_FRAMEBUFFER,GL_COLOR_ATTACHMENT0,GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME,&actualAttachment);
                    if(status!=GL_FRAMEBUFFER_COMPLETE||actualType!=GL_TEXTURE||actualAttachment!=GLint(texture))reason="INCOMPLETE_OR_DIFFERENT_READ_ATTACHMENT";
                    else {
                        d.readBuffer(GL_COLOR_ATTACHMENT0);d.integers(GL_IMPLEMENTATION_COLOR_READ_FORMAT,&readFormat);d.integers(GL_IMPLEMENTATION_COLOR_READ_TYPE,&readType);
                        d.bindBuffer(GL_PIXEL_PACK_BUFFER,0);d.pixelStore(GL_PACK_ALIGNMENT,1);d.pixelStore(GL_PACK_ROW_LENGTH,0);d.pixelStore(GL_PACK_SKIP_ROWS,0);d.pixelStore(GL_PACK_SKIP_PIXELS,0);
                        // Free the old block before growing: vector growth must
                        // not transiently retain two image-sized allocations.
                        size_t scratchBytes=size_t(pixels)*4;
                        if(scratchBytes>c.scratch.capacity())std::vector<unsigned char>().swap(c.scratch);
                        c.scratch.assign(scratchBytes,205);d.readPixels(0,0,width,height,GL_RGBA,GL_UNSIGNED_BYTE,c.scratch.data());requestedRead=true;
                        for(size_t p=0;p<size_t(pixels);++p){bool lit=false;for(unsigned k=0;k<4;++k){unsigned char v=c.scratch[p*4+k];readBufferChanged|=v!=205;rgbaHash^=v;rgbaHash*=1099511628211ull;if(k<3){minRGB=std::min(minRGB,unsigned(v));maxRGB=std::max(maxRGB,unsigned(v));lit|=v>3;}else{minAlpha=std::min(minAlpha,unsigned(v));maxAlpha=std::max(maxAlpha,unsigned(v));}}if(lit)++nonblack;for(unsigned k=0;k<3;++k){unsigned char v=c.scratch[p*4+k];c.scratch[p*3+k]=v;rgbHash^=v;rgbHash*=1099511628211ull;}}
                        if(!readBufferChanged)reason="UNVERIFIED_NO_OBSERVED_BUFFER_WRITE";
                        else{file=base+".ppm";if(imageFile(c,batch,file,width,height))reason="DRIVER_RGBA_READ_REQUESTED_IMAGE_WRITTEN";else{reason="IMAGE_FILE_WRITE_FAILED";file.clear();}}
                    }
                }
            }
        }
    }
    std::ostringstream out;out<<"{\"schema\":1,\"pid\":"<<getpid()<<",\"renderTid\":"<<syscall(SYS_gettid)<<",\"clock\":\"CLOCK_BOOTTIME\",\"monotonicMs\":"<<monotonicMs<<",\"clockValid\":"<<(clockValid?"true":"false")<<",\"phase\":\"END_OF_EYE_BEFORE_RELEASE\",\"batch\":"<<number<<",\"frame\":"<<batch.frame<<",\"chain\":"<<chain<<",\"imageIndex\":"<<index<<",\"role\":"<<quote(roleName(role))<<",\"eyeAssignment\":\"UNVERIFIED_CORRELATE_COMPOSITION_CHAIN\",\"texture\":"<<texture<<",\"sourceOrigin\":"<<quote(role==NO_ROLE?"XR_RUNTIME_ENUMERATED_IMAGE":"PARSED_VIVECRAFT_ALLOCATION_LOG_NUMERIC_GLES_LOOKUP_NOT_DRAW_PROVENANCE")<<",\"allocationWidth\":"<<expectedW<<",\"allocationHeight\":"<<expectedH<<",\"driverWidth\":"<<width<<",\"driverHeight\":"<<height<<",\"driverDepth\":"<<depth<<",\"internalFormat\":"<<format<<",\"immutableStorage\":"<<immutable<<",\"readFramebufferStatus\":"<<status<<",\"readAttachmentType\":"<<actualType<<",\"readAttachmentTexture\":"<<actualAttachment<<",\"originalReadFbo\":"<<state.read<<",\"originalReadBuffer\":"<<state.readBuffer<<",\"originalDrawFbo\":"<<state.draw<<",\"originalDrawBuffer0\":"<<drawBuffer<<",\"originalDrawAttachmentType\":"<<drawType<<",\"originalDrawAttachmentObject\":"<<drawAttachment<<",\"originalRenderbuffer\":"<<state.rbo<<",\"viewport\":["<<viewport[0]<<','<<viewport[1]<<','<<viewport[2]<<','<<viewport[3]<<"],\"currentDisplay\":"<<quote(std::to_string(uintptr_t(d.currentDisplay())))<<",\"currentContext\":"<<quote(std::to_string(uintptr_t(d.currentContext())))<<",\"expectedDisplay\":"<<quote(std::to_string(uintptr_t(display)))<<",\"expectedContext\":"<<quote(std::to_string(uintptr_t(context)))<<",\"realGlesVersion\":"<<quote(driverText(d,GL_VERSION))<<",\"realGlesRenderer\":"<<quote(driverText(d,GL_RENDERER))<<",\"apiValidation\":\"REAL_GLES31_OR_NEWER_RGBA8_OR_SRGB8_ALPHA8_SINGLE_SAMPLE_2D\",\"implementationReadFormat\":"<<readFormat<<",\"implementationReadType\":"<<readType<<",\"readFormat\":\"RGBA_UNSIGNED_BYTE\",\"glErrorConsumed\":false,\"scratchInitializedByte\":205,\"readBufferChanged\":"<<(readBufferChanged?"true":"false")<<",\"readRequested\":"<<(requestedRead?"true":"false")<<",\"readbackSuccessByGlError\":\"NOT_CHECKED_DO_NOT_INFER_FROM_BLACK_PIXELS\",\"imageFile\":"<<quote(file)<<",\"fileEncoding\":\"PPM_P6_RGB_TOP_ROW_FIRST_ALPHA_IN_STATS_ONLY\",\"rawRgbaFnv1a64\":"<<quote(std::to_string(rgbaHash))<<",\"packedRgbBottomFirstFnv1a64\":"<<quote(std::to_string(rgbHash))<<",\"nonblackPixels\":"<<nonblack<<",\"minRgb\":"<<minRGB<<",\"maxRgb\":"<<maxRGB<<",\"minAlpha\":"<<minAlpha<<",\"maxAlpha\":"<<maxAlpha<<",\"menuWorldConstructionObserved\":true,\"menuOrGameVisibilityVerified\":false,\"sourceSamplingSemantics\":"<<quote(role==NO_ROLE?"XR_IMAGE_AT_PRE_RELEASE_HOOK":"SHARED_LATEST_SOURCE_AT_END_FRAME_NOT_ORIGINAL_EYE")<<",\"sourceEyeProvenance\":\"UNVERIFIED_REQUIRES_TARGET_AND_DRAW_CORRELATION\",\"status\":"<<quote(reason)<<"}\n";
    safeFile(c,batch,base+".json",out.str());
}
}

void noteLine(const char* line){
    if(!enabled()||!line||strnlen(line,MAX_LINE+1)>MAX_LINE)return;std::string text=trim(line);auto& r=registry();std::lock_guard<std::mutex> lock(r.mutex);if(menuLine(text)){r.menuBuilt=true;return;}
    const char* marker="Vivecraft RenderTarget:";auto at=text.find(marker);if(at!=std::string::npos){std::string label=trim(text.substr(at+std::strlen(marker)));r.pending=label=="3D Render"?SCENE:label=="GUI"?GUI:label=="FSAA Pass1 FBO"?FSAA1:label=="FSAA Pass2 FBO"?FSAA2:NO_ROLE;r.width=r.height=0;return;}
    if(r.pending==NO_ROLE)return;uint32_t w=0,h=0,texture=0;if(sizeLine(text,w,h)){r.width=w;r.height=h;return;}if(textureLine(text,texture)){if(r.width&&r.height)r.sources[r.pending]={texture,r.width,r.height};r.pending=NO_ROLE;r.width=r.height=0;return;}
    if(text.rfind("Size:",0)==0||text.rfind("Tex ID:",0)==0){r.pending=NO_ROLE;r.width=r.height=0;}
}
void releaseImage(uint64_t frame,uint64_t chain,uint32_t index,uint32_t texture,uint32_t width,uint32_t height,EGLDisplay expectedDisplay,EGLContext expectedContext){
    if(!enabled()||!frame||!chain||!texture||!width||!height||uint64_t(width)*height>MAX_PIXELS||expectedDisplay==EGL_NO_DISPLAY||expectedContext==EGL_NO_CONTEXT)return;
    Driver& d=driver();if(!d.ready()||d.currentDisplay()!=expectedDisplay||d.currentContext()!=expectedContext)return;GLint major=0,minor=0;d.integers(GL_MAJOR_VERSION,&major);d.integers(GL_MINOR_VERSION,&minor);if(major<3||(major==3&&minor<1))return;
    std::array<Source,ROLE_COUNT> sources;{auto& r=registry();std::lock_guard<std::mutex> lock(r.mutex);if(!r.menuBuilt)return;sources=r.sources;}
    auto& c=captures();std::unique_lock<std::mutex> lock(c.mutex,std::try_to_lock);if(!lock||!prepareDirectory(c))return;
    unsigned selected=2;for(unsigned i=0;i<2;++i){auto& b=c.batches[i];if(b.frame==frame&&b.count<2){selected=i;break;}if(!b.frame){uint64_t threshold=i?std::max<uint64_t>(2400,c.batches[0].frame+1200):360;if(frame>=threshold&&(i==0||c.batches[0].count==2)){b.frame=frame;selected=i;}break;}}
    if(selected>=2)return;auto& batch=c.batches[selected];for(unsigned i=0;i<batch.count;++i)if(batch.chains[i]==chain)return;
    batch.chains[batch.count++]=chain;uint64_t reserve=batch.count<2?uint64_t(width)*height*3+MAX_META*2:0;
    capture(c,batch,selected,chain,index,texture,width,height,NO_ROLE,reserve,expectedDisplay,expectedContext);
    if(!batch.sources){batch.sources=true;for(unsigned role=0;role<ROLE_COUNT;++role){const auto& source=sources[role];if(source.texture)capture(c,batch,selected,chain,index,source.texture,source.width,source.height,Role(role),reserve,expectedDisplay,expectedContext);}}
}
// No diagnostic allocation, filesystem, parser, or iostream exception may cross
// either C ABI boundary into the JVM/driver. Disable this optional feature after
// any exception; State and lock destructors restore state during unwinding.
extern "C" __attribute__((visibility("default"))) void spudzware_eye_capture_note_line(const char* line){
    try{noteLine(line);}catch(...){disabledAfterException.store(true,std::memory_order_relaxed);}
}
extern "C" void spudzware_eye_capture_release(uint64_t frame,uint64_t chain,uint32_t index,uint32_t texture,uint32_t width,uint32_t height,EGLDisplay expectedDisplay,EGLContext expectedContext){
    try{releaseImage(frame,chain,index,texture,width,height,expectedDisplay,expectedContext);}catch(...){disabledAfterException.store(true,std::memory_order_relaxed);}
}
