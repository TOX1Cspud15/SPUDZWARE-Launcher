// Execute the production passive capture C ABI against explicit driver doubles.
// These are host safety/contract checks; no headset or real GL rendering is tested.
#define SPUDZWARE_IMAGE_HOST_TEST
#include "gl_image_diagnostics.cpp"
#include <cassert>
#include <map>
#include <stdexcept>
#include <iostream>

namespace fixture {
struct Texture { GLint width=2,height=2,depth=1,format=GL_RGBA8,immutable=1; bool twoD=true; };
struct Framebuffer { GLint texture=0,readBuffer=GL_COLOR_ATTACHMENT0; };
std::map<GLuint,Texture> textures;
std::map<GLuint,Framebuffer> framebuffers;
std::map<GLint,GLuint> textureUnits{{GL_TEXTURE5,555}};
GLint readFbo=41,drawFbo=42,rbo=77,pbo=88,active=GL_TEXTURE5;
GLint alignment=8,row=17,skipRows=2,skipPixels=3;
GLint major=3,minor=1;
EGLContext current=(EGLContext)3;
EGLDisplay display=(EGLDisplay)1;
bool incomplete=false,throwOnRead=false,noWrite=false,blackRead=false;
GLuint nextFbo=9000;
unsigned generated=0,deleted=0;
std::vector<GLuint> reads;
void unchanged(){
    assert(readFbo==41&&drawFbo==42&&rbo==77&&pbo==88&&active==GL_TEXTURE5);
    assert(textureUnits[active]==555&&alignment==8&&row==17&&skipRows==2&&skipPixels==3);
    assert(framebuffers[41].readBuffer==GL_COLOR_ATTACHMENT3);
    assert(generated==deleted);
}
void note(const std::string& text){spudzware_eye_capture_note_line(text.c_str());}
void role(const char* name,GLuint id,unsigned width=2,unsigned height=2){
    note(std::string("<log4j:Message><![CDATA[Vivecraft RenderTarget: ")+name);
    note("Size: "+std::to_string(width)+" x "+std::to_string(height));
    note("Tex ID: "+std::to_string(id)+"]]></log4j:Message>");
}
void menu(){note("<log4j:Message><![CDATA[Vivecraft: MenuWorlds: Built 11964854 blocks in 220 ms]]></log4j:Message>");}
void release(uint64_t frame=360,uint64_t chain=900,uint32_t index=2,GLuint tex=101,uint32_t width=2,uint32_t height=2){
    spudzware_eye_capture_release(frame,chain,index,tex,width,height,(EGLDisplay)1,(EGLContext)3);
    unchanged();
}
void initialize(){
    framebuffers[41]={666,GL_COLOR_ATTACHMENT3};framebuffers[42]={144,GL_COLOR_ATTACHMENT2};
    for(GLuint id:{101,202,701,811,991,992,555})textures[id]={};
}
}

extern "C" EGLContext eglGetCurrentContext(){return fixture::current;}
extern "C" EGLDisplay eglGetCurrentDisplay(){return fixture::display;}
extern "C" void glGetIntegerv(GLenum name,GLint* out){using namespace fixture;switch(name){
case GL_READ_FRAMEBUFFER_BINDING:*out=readFbo;break;case GL_DRAW_FRAMEBUFFER_BINDING:*out=drawFbo;break;
case GL_READ_BUFFER:*out=framebuffers[readFbo].readBuffer;break;case GL_RENDERBUFFER_BINDING:*out=rbo;break;
case GL_PIXEL_PACK_BUFFER_BINDING:*out=pbo;break;case GL_ACTIVE_TEXTURE:*out=active;break;
case GL_TEXTURE_BINDING_2D:*out=textureUnits[active];break;case GL_PACK_ALIGNMENT:*out=alignment;break;
case GL_PACK_ROW_LENGTH:*out=row;break;case GL_PACK_SKIP_ROWS:*out=skipRows;break;case GL_PACK_SKIP_PIXELS:*out=skipPixels;break;
case GL_MAJOR_VERSION:*out=major;break;case GL_MINOR_VERSION:*out=minor;break;
case GL_VIEWPORT:out[0]=11;out[1]=12;out[2]=640;out[3]=480;break;
case GL_DRAW_BUFFER0:*out=GL_COLOR_ATTACHMENT2;break;
case GL_IMPLEMENTATION_COLOR_READ_FORMAT:*out=GL_RGBA;break;case GL_IMPLEMENTATION_COLOR_READ_TYPE:*out=GL_UNSIGNED_BYTE;break;
default:assert(false&&"Unexpected integer query");}}
extern "C" const GLubyte* glGetString(GLenum name){return reinterpret_cast<const GLubyte*>(name==GL_VERSION?"OpenGL ES 3.1 HOST DOUBLE":"Explicit fake GLES driver");}
extern "C" GLboolean glIsTexture(GLuint id){return fixture::textures.count(id)?GL_TRUE:GL_FALSE;}
extern "C" void glActiveTexture(GLenum value){fixture::active=value;}
extern "C" void glBindTexture(GLenum target,GLuint id){assert(target==GL_TEXTURE_2D);if(!id||fixture::textures.at(id).twoD)fixture::textureUnits[fixture::active]=id;}
extern "C" void glGetTexLevelParameteriv(GLenum target,GLint level,GLenum name,GLint* out){
    using namespace fixture;assert(target==GL_TEXTURE_2D&&level==0);const auto& texture=textures.at(textureUnits[active]);
    switch(name){case GL_TEXTURE_WIDTH:*out=texture.width;break;case GL_TEXTURE_HEIGHT:*out=texture.height;break;case GL_TEXTURE_DEPTH:*out=texture.depth;break;case GL_TEXTURE_INTERNAL_FORMAT:*out=texture.format;break;default:assert(false);}
}
extern "C" void glGetTexParameteriv(GLenum target,GLenum name,GLint* out){using namespace fixture;assert(target==GL_TEXTURE_2D&&name==GL_TEXTURE_IMMUTABLE_FORMAT);*out=textures.at(textureUnits[active]).immutable;}
extern "C" void glGenFramebuffers(GLsizei count,GLuint* out){assert(count==1);*out=fixture::nextFbo++;fixture::framebuffers[*out]={};++fixture::generated;}
extern "C" void glBindFramebuffer(GLenum target,GLuint id){assert(target==GL_READ_FRAMEBUFFER);fixture::readFbo=id;}
extern "C" void glFramebufferTexture2D(GLenum target,GLenum attachment,GLenum textureTarget,GLuint id,GLint level){
    using namespace fixture;assert(target==GL_READ_FRAMEBUFFER&&attachment==GL_COLOR_ATTACHMENT0&&textureTarget==GL_TEXTURE_2D&&level==0&&readFbo>=9000);framebuffers[readFbo].texture=id;
}
extern "C" GLenum glCheckFramebufferStatus(GLenum target){assert(target==GL_READ_FRAMEBUFFER);return fixture::incomplete?GL_FRAMEBUFFER_INCOMPLETE_ATTACHMENT:GL_FRAMEBUFFER_COMPLETE;}
extern "C" void glGetFramebufferAttachmentParameteriv(GLenum target,GLenum attachment,GLenum name,GLint* out){
    using namespace fixture;assert(target==GL_READ_FRAMEBUFFER||target==GL_DRAW_FRAMEBUFFER);
    GLuint id=target==GL_READ_FRAMEBUFFER?readFbo:drawFbo;
    assert(attachment==(target==GL_READ_FRAMEBUFFER?GL_COLOR_ATTACHMENT0:GL_COLOR_ATTACHMENT2));
    if(name==GL_FRAMEBUFFER_ATTACHMENT_OBJECT_TYPE)*out=id==42?GL_RENDERBUFFER:GL_TEXTURE;
    else{assert(name==GL_FRAMEBUFFER_ATTACHMENT_OBJECT_NAME);*out=framebuffers.at(id).texture;}
}
extern "C" void glReadBuffer(GLenum value){fixture::framebuffers[fixture::readFbo].readBuffer=value;}
extern "C" void glBindBuffer(GLenum target,GLuint id){assert(target==GL_PIXEL_PACK_BUFFER);fixture::pbo=id;}
extern "C" void glPixelStorei(GLenum name,GLint value){using namespace fixture;switch(name){case GL_PACK_ALIGNMENT:alignment=value;break;case GL_PACK_ROW_LENGTH:row=value;break;case GL_PACK_SKIP_ROWS:skipRows=value;break;case GL_PACK_SKIP_PIXELS:skipPixels=value;break;default:assert(false);}}
extern "C" void glDeleteFramebuffers(GLsizei count,const GLuint* ids){assert(count==1&&ids[0]>=9000&&fixture::readFbo!=GLint(ids[0]));fixture::framebuffers.erase(ids[0]);++fixture::deleted;}
extern "C" void glReadPixels(GLint x,GLint y,GLsizei width,GLsizei height,GLenum format,GLenum type,void* buffer){
    using namespace fixture;assert(x==0&&y==0&&format==GL_RGBA&&type==GL_UNSIGNED_BYTE&&pbo==0&&alignment==1&&row==0&&skipRows==0&&skipPixels==0);
    assert(readFbo>=9000&&framebuffers[readFbo].readBuffer==GL_COLOR_ATTACHMENT0);
    if(throwOnRead)throw std::bad_alloc();
    GLuint id=framebuffers[readFbo].texture;reads.push_back(id);if(noWrite)return;auto* bytes=static_cast<unsigned char*>(buffer);
    for(GLsizei rowIndex=0;rowIndex<height;++rowIndex)for(GLsizei col=0;col<width;++col){size_t at=(size_t(rowIndex)*width+col)*4;bytes[at]=blackRead?0:id%251;bytes[at+1]=blackRead?0:rowIndex%251;bytes[at+2]=blackRead?0:col%251;bytes[at+3]=blackRead?255:200;}
}
// Intentionally no glGetError, shader, storage, renderbuffer-bind, texture-write,
// draw, or XR function exists here. Any such production call fails at link time.

int main(int argc,char** argv){
    using namespace fixture;assert(argc==3);std::string mode=argv[1];initialize();
    unsetenv("SPUDZWARE_XR_KNOWN_COLOR");setenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR",argv[2],1);
    if(mode=="disabled-no-dir"){unsetenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR");menu();release();assert(reads.empty());}
    else if(mode=="knowncolor-empty"){setenv("SPUDZWARE_XR_KNOWN_COLOR","",1);menu();release();assert(reads.empty());}
    else if(mode=="missing-dir"||mode=="noncanonical-dir"||mode=="symlink-dir"){menu();release();assert(reads.empty());}
    else if(mode=="wrong-context"){menu();current=(EGLContext)9;release();assert(reads.empty());}
    else if(mode=="old-api"){menu();major=3;minor=0;release();assert(reads.empty());}
    else if(mode=="before-menu"){
        release();note("Vivecraft: MenuWorlds: Built INVALID blocks in 2 ms");release();assert(reads.empty());
        menu();release(359);assert(reads.empty());release();release();assert(reads.size()==1);
        release(361,100,1,202);assert(reads.size()==1);release(360,100,1,202);assert(reads.size()==2);
        release(2399,100,1,202);assert(reads.size()==2);release(2400,100,1,202);release(2400,900,2,101);assert(reads.size()==4);
        release(5000,100,1,202);assert(reads.size()==4);
    }else if(mode=="paired"){
        textures[991].width=4;textures[991].height=3;
        textures[992].width=3;textures[992].height=2;
        role("3D Render",701);role("GUI",811);role("FSAA Pass1 FBO",991,4,3);role("FSAA Pass2 FBO",992,3,2);menu();
        release();release(360,100,1,202);assert((reads==std::vector<GLuint>{101,701,811,991,992,202}));
        release(2400,100,0,202);release(2400,900,2,101);assert(reads.size()==12);
        assert(captures().scratch.size()<=MAX_SCRATCH);
    }else if(mode=="malformed"){
        note("Vivecraft RenderTarget: 3D Render");note("Size: 2 x 2");note("Size: invalid");note("Tex ID: 701");
        note("Vivecraft RenderTarget: GUI");note("Size: 2 x 2");note("Tex ID: 811]]>PRIVATE_UNKNOWN_SUFFIX");
        note("Vivecraft RenderTarget: FSAA Pass1 FBO");note("Size: 2 x 2");note("Vivecraft RenderTarget: PRIVATE_ACCOUNT_NAME");note("Tex ID: 991");
        note(std::string(2050,'x')+"Vivecraft RenderTarget: GUI");menu();release();assert((reads==std::vector<GLuint>{101}));
    }else if(mode=="source-mismatch"){
        role("3D Render",701,3,2);menu();release();assert((reads==std::vector<GLuint>{101}));
    }else if(mode=="xr-mismatch"){
        textures[101].width=3;menu();release();assert(reads.empty());
    }else if(mode=="unsupported"){
        textures[101].format=GL_RGB8;menu();release();assert(reads.empty());
    }else if(mode=="incomplete"){
        incomplete=true;menu();release();assert(reads.empty());
    }else if(mode=="bind-mismatch"){
        textures[101].twoD=false;menu();release();assert(reads.empty());
    }else if(mode=="no-write"){
        noWrite=true;menu();release();assert(reads.size()==1);
    }else if(mode=="black-read"){
        blackRead=true;menu();release();assert(reads.size()==1);
    }else if(mode=="exception"){
        throwOnRead=true;menu();release();assert(reads.empty());assert(disabledAfterException.load());throwOnRead=false;release(360,100,1,202);assert(reads.empty());
    }else if(mode=="collision"){
        menu();release();assert(reads.size()==1);
    }else if(mode=="budget"){
        for(auto& entry:textures){entry.second.width=2048;entry.second.height=2048;}
        role("3D Render",701,2048,2048);role("GUI",811,2048,2048);role("FSAA Pass1 FBO",991,2048,2048);role("FSAA Pass2 FBO",992,2048,2048);menu();
        release(360,900,2,101,2048,2048);release(360,100,1,202,2048,2048);
        release(2400,900,2,101,2048,2048);release(2400,100,1,202,2048,2048);
        assert(captures().scratch.size()==16u*1024u*1024u&&captures().scratch.capacity()<=16u*1024u*1024u);
        assert(captures().bytes<=96u*1024u*1024u);assert(reads.size()>=4);
        assert(reads[0]==101&&std::count(reads.begin(),reads.end(),202)==2);
        release(5000,999,0,101,2049,2048);assert(captures().bytes<=96u*1024u*1024u);
    }else assert(false&&"Unknown test mode");
    unchanged();std::cout<<"PASS "<<mode<<" driverReads="<<reads.size()<<" generatedFbos="<<generated<<"\n";
}
