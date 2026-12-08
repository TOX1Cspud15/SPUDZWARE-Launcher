#pragma once
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>
#include <jni.h>
#include <GLES3/gl3.h>
#include <array>
#include "vr_panorama_data.h"
#include "vr_panorama_shaders.h"

namespace spudzware {
/** Cosmetic background only. No XR, EGL, Java-game or surface operations. */
class LivingPanorama {
    GLuint program_=0,texture_=0;
    GLint matrix_=-1,eye_=-1,clock_=-1,preset_=-1,sampler_=-1;
    static GLuint stage(GLenum kind,const char* source){
        GLuint shader=glCreateShader(kind);if(!shader)return 0;
        glShaderSource(shader,1,&source,nullptr);glCompileShader(shader);GLint ok=0;
        glGetShaderiv(shader,GL_COMPILE_STATUS,&ok);
        if(!ok){glDeleteShader(shader);return 0;}return shader;
    }
public:
    bool init(JNIEnv* env,jobject activity){
        // Executed once on the existing VR worker with its current GL context.
        jclass type=env->GetObjectClass(activity);
        jmethodID assetsMethod=env->GetMethodID(type,"getAssets","()Landroid/content/res/AssetManager;");
        jobject assets=assetsMethod?env->CallObjectMethod(activity,assetsMethod):nullptr;
        env->DeleteLocalRef(type);
        if(env->ExceptionCheck()){env->ExceptionClear();if(assets)env->DeleteLocalRef(assets);return false;}
        if(!assets)return false;
        AAssetManager* manager=AAssetManager_fromJava(env,assets);
        AAsset* asset=manager?AAssetManager_open(manager,"quest-home/enchanted_valley4111.rgba",AASSET_MODE_BUFFER):nullptr;
        bool valid=false;
        if(asset){
            PanoramaPixels image;
            auto size=AAsset_getLength64(asset);
            valid=size>0&&size<=16+4096LL*2048LL*4&&
                panoramaPixels(static_cast<const uint8_t*>(AAsset_getBuffer(asset)),size_t(size),image);
            GLint max=0;glGetIntegerv(GL_MAX_TEXTURE_SIZE,&max);
            if(valid&&image.width<=uint32_t(max)){
                GLint active=0,previous=0;glGetIntegerv(GL_ACTIVE_TEXTURE,&active);glActiveTexture(GL_TEXTURE0);
                glGetIntegerv(GL_TEXTURE_BINDING_2D,&previous);glGenTextures(1,&texture_);glBindTexture(GL_TEXTURE_2D,texture_);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_REPEAT);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
                glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR_MIPMAP_LINEAR);glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
                glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA8,image.width,image.height,0,GL_RGBA,GL_UNSIGNED_BYTE,image.rgba);glGenerateMipmap(GL_TEXTURE_2D);
                valid=glGetError()==GL_NO_ERROR;
                glBindTexture(GL_TEXTURE_2D,GLuint(previous));glActiveTexture(GLenum(active));
            }else valid=false;
            AAsset_close(asset); // CPU image storage is released immediately after upload.
        }
        env->DeleteLocalRef(assets);
        if(!valid){destroy();return false;}
        GLuint vertex=stage(GL_VERTEX_SHADER,panoramaVertex()),fragment=stage(GL_FRAGMENT_SHADER,panoramaFragment());
        if(!vertex||!fragment){if(vertex)glDeleteShader(vertex);if(fragment)glDeleteShader(fragment);destroy();return false;}
        program_=glCreateProgram();glAttachShader(program_,vertex);glAttachShader(program_,fragment);glLinkProgram(program_);
        glDeleteShader(vertex);glDeleteShader(fragment);GLint ok=0;glGetProgramiv(program_,GL_LINK_STATUS,&ok);
        if(!ok){destroy();return false;}
        matrix_=glGetUniformLocation(program_,"vp");eye_=glGetUniformLocation(program_,"eye");clock_=glGetUniformLocation(program_,"clock");preset_=glGetUniformLocation(program_,"timePreset");sampler_=glGetUniformLocation(program_,"panorama");
        __android_log_write(ANDROID_LOG_INFO,"SPUDZWARE-SCENE","Immersive panorama ready; scene-only texture; original XR handoff retained");
        return true;
    }
    bool draw(const std::array<float,16>& matrix,float x,float y,float z,int skyCount,float clock,float preset){
        if(!program_||!texture_)return false;
        GLint previousProgram=0,active=0,previousTexture=0;
        glGetIntegerv(GL_CURRENT_PROGRAM,&previousProgram);glGetIntegerv(GL_ACTIVE_TEXTURE,&active);glActiveTexture(GL_TEXTURE0);glGetIntegerv(GL_TEXTURE_BINDING_2D,&previousTexture);
        glUseProgram(program_);glBindTexture(GL_TEXTURE_2D,texture_);glUniform1i(sampler_,0);
        glUniformMatrix4fv(matrix_,1,GL_FALSE,matrix.data());glUniform3f(eye_,x,y,z);glUniform1f(clock_,clock);glUniform1f(preset_,preset);
        glDrawArrays(GL_TRIANGLES,0,skyCount);
        glBindTexture(GL_TEXTURE_2D,GLuint(previousTexture));glActiveTexture(GLenum(active));glUseProgram(GLuint(previousProgram));
        return true;
    }
    void destroy(){if(texture_)glDeleteTextures(1,&texture_);if(program_)glDeleteProgram(program_);texture_=program_=0;}
};
}
