// Actual production recorder; no runtime, compositor, GLES, or headset simulation.
#include "xr_presentation_diagnostics.h"
#include <EGL/egl.h>
#define XR_USE_GRAPHICS_API_OPENGL_ES
#include <openxr/openxr_platform.h>
#include <cassert>
#include <cstring>
#include <cstdlib>
#include <cstdio>
#include <cmath>
#include <limits>
#include <thread>
#include <vector>
#include <chrono>
using namespace spudzware;
static XrSession session=(XrSession)uintptr_t(7);
static XrSwapchain left=(XrSwapchain)uintptr_t(30),right=(XrSwapchain)uintptr_t(31);
static uint64_t begin(const char* name,XrSwapchain c){return presentation_begin(name,uint64_t(uintptr_t(c)));}
static void create(XrSwapchain c,uint32_t array=1){
    XrSwapchainCreateInfo info{XR_TYPE_SWAPCHAIN_CREATE_INFO};info.width=1680;info.height=1760;info.arraySize=array;info.sampleCount=1;info.format=32856;info.faceCount=info.mipCount=1;
    auto original=info;presentation_create_swapchain(begin("xrCreateSwapchain",c),session,XR_SUCCESS,&info,c);assert(!memcmp(&info,&original,sizeof(info)));
    XrSwapchainImageOpenGLESKHR images[3]={{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR},{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR},{XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR}};
    for(unsigned i=0;i<3;i++)images[i].image=uint32_t(uintptr_t(c))*100+i;
    presentation_enumerate_images(begin("xrEnumerateSwapchainImages",c),c,XR_SUCCESS,3,3,(XrSwapchainImageBaseHeader*)images);
}
static void acquire(XrSwapchain c,unsigned i,XrResult result=XR_SUCCESS){presentation_acquire(begin("xrAcquireSwapchainImage",c),c,result,i);}
static void wait(XrSwapchain c,XrResult result=XR_SUCCESS){presentation_wait_image(begin("xrWaitSwapchainImage",c),c,5000000,result);}
static void release(XrSwapchain c,XrResult result=XR_SUCCESS){auto call=begin("xrReleaseSwapchainImage",c);presentation_release_entry(call,c);presentation_release(call,c,result);}
static void frame(){XrFrameState state{XR_TYPE_FRAME_STATE};state.predictedDisplayTime=1234567890;state.predictedDisplayPeriod=13888888;state.shouldRender=true;
    presentation_wait_frame(presentation_begin("xrWaitFrame",7),session,XR_SUCCESS,&state);auto c=presentation_begin("xrBeginFrame",7);presentation_result(c,XR_SUCCESS);
}
static void submit(bool quadFirst=false,XrResult result=XR_SUCCESS,bool array=false,bool invalid=false){
    XrCompositionLayerProjectionView views[2]={{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW},{XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW}};
    for(unsigned i=0;i<2;i++){views[i].subImage.swapchain=i==0||array?left:right;views[i].subImage.imageRect={{17,23},{1600,1700}};views[i].subImage.imageArrayIndex=array?i:0;
        views[i].pose.orientation={0.123456789f,-0.23456789f,0.3456789f,0.8765432f};views[i].pose.position={i?-0.032f:0.032f,1.653422f,-0.000123f};views[i].fov={-.9f,.8f,.85f,-.84f};}
    if(invalid)views[0].pose.position.x=std::numeric_limits<float>::infinity();
    XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)uintptr_t(40);projection.viewCount=2;projection.views=views;
    XrCompositionLayerQuad quad{XR_TYPE_COMPOSITION_LAYER_QUAD};quad.space=(XrSpace)uintptr_t(41);quad.layerFlags=XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT|XR_COMPOSITION_LAYER_UNPREMULTIPLIED_ALPHA_BIT;quad.eyeVisibility=XR_EYE_VISIBILITY_BOTH;quad.subImage=views[0].subImage;quad.pose=views[0].pose;quad.size={2.f,3.f};if(invalid)quad.size.width=std::numeric_limits<float>::quiet_NaN();
    const XrCompositionLayerBaseHeader* layers[2];layers[quadFirst?0:1]=(XrCompositionLayerBaseHeader*)&quad;layers[quadFirst?1:0]=(XrCompositionLayerBaseHeader*)&projection;
    XrFrameEndInfo end{XR_TYPE_FRAME_END_INFO};end.displayTime=1234567890;end.environmentBlendMode=XR_ENVIRONMENT_BLEND_MODE_OPAQUE;end.layerCount=2;end.layers=layers;
    auto savedEnd=end;auto savedProjection=projection;auto savedQuad=quad;XrCompositionLayerProjectionView savedViews[2];memcpy(savedViews,views,sizeof(views));
    auto c=presentation_begin("xrEndFrame",7);presentation_end_frame_entry(c,session,&end);presentation_result(c,result);
    assert(!memcmp(&savedEnd,&end,sizeof(end))&&!memcmp(&savedProjection,&projection,sizeof(projection))&&!memcmp(&savedQuad,&quad,sizeof(quad))&&!memcmp(savedViews,views,sizeof(views)));
}
int main(int argc,char** argv){
    assert(argc==3);const char* mode=argv[1];const char* directory=argv[2];
    if(strcmp(mode,"disabled"))setenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR",directory,1);else unsetenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR");
    if(!strcmp(mode,"knowncolor"))setenv("SPUDZWARE_XR_KNOWN_COLOR","",1);
    bool enabled=presentation_prepare();
    if(!strcmp(mode,"disabled")||!strcmp(mode,"knowncolor")||!strcmp(mode,"missing")||!strcmp(mode,"noncanonical")||!strcmp(mode,"symlinkdir")||!strcmp(mode,"collision")){
        assert(!enabled);assert(!presentation_begin("xrEndFrame",7));presentation_marker("IGNORED");presentation_shutdown();return 0;
    }
    assert(enabled);
    if(!strcmp(mode,"concurrent")){
        std::vector<std::thread> threads;for(int i=0;i<4;i++)threads.emplace_back([]{for(int j=0;j<500;j++){auto c=presentation_begin("xrEndFrame",7);presentation_result(c,j%2?XR_SUCCESS:XR_FRAME_DISCARDED);}});for(auto& t:threads)t.join();
        std::thread a(presentation_shutdown),b(presentation_shutdown);a.join();b.join();assert(!presentation_begin("xrEndFrame",7));return 0;
    }
    if(!strcmp(mode,"budget")){
        for(int batch=0;batch<4;batch++){for(int i=0;i<9000;i++){auto c=presentation_begin("xrEndFrame",7);presentation_result(c,XR_SUCCESS);}std::this_thread::sleep_for(std::chrono::milliseconds(300));}
        presentation_marker("AFTER_NORMAL_BUDGET_EXIT_TAIL");presentation_shutdown();return 0;
    }
    create(left,!strcmp(mode,"array")?2:1);create(right);frame();presentation_session_state(session,XR_SESSION_STATE_FOCUSED);
    if(!strcmp(mode,"loss_pending")){
        XrFrameState state{XR_TYPE_FRAME_STATE};state.predictedDisplayTime=99887766;state.predictedDisplayPeriod=13888888;state.shouldRender=true;
        presentation_wait_frame(presentation_begin("xrWaitFrame",7),session,XR_SESSION_LOSS_PENDING,&state);
        acquire(left,1,XR_SESSION_LOSS_PENDING);wait(left,XR_TIMEOUT_EXPIRED);wait(left,XR_SESSION_LOSS_PENDING);release(left,XR_SESSION_LOSS_PENDING);submit(false,XR_SESSION_LOSS_PENDING);
    }else if(!strcmp(mode,"anomalies")){
        acquire(left,2);acquire(left,2);wait(left);release(left);acquire(right,0);wait(right);wait(right);release(right);submit();
    }else if(!strcmp(mode,"array")){
        acquire(left,1);wait(left);release(left);submit(false,XR_SUCCESS,true);
    }else if(!strcmp(mode,"limits")){
        XrCompositionLayerProjectionView views[5]{};for(auto& v:views){v.type=XR_TYPE_COMPOSITION_LAYER_PROJECTION_VIEW;v.pose.orientation.w=1;v.subImage.swapchain=left;v.subImage.imageRect={{0,0},{1680,1760}};}
        XrCompositionLayerProjection projection{XR_TYPE_COMPOSITION_LAYER_PROJECTION};projection.space=(XrSpace)uintptr_t(40);projection.viewCount=5;projection.views=views;projection.next=(void*)uintptr_t(0xdeadbeef);
        const XrCompositionLayerBaseHeader* layers[33];for(auto& p:layers)p=(XrCompositionLayerBaseHeader*)&projection;XrFrameEndInfo end{XR_TYPE_FRAME_END_INFO};end.layerCount=33;end.layers=layers;end.next=(void*)uintptr_t(0xdeadbeef);auto c=presentation_begin("xrEndFrame",7);presentation_end_frame_entry(c,session,&end);presentation_result(c,XR_SUCCESS);
        XrSwapchainImageOpenGLESKHR many[65]{};for(unsigned i=0;i<65;i++){many[i].type=XR_TYPE_SWAPCHAIN_IMAGE_OPENGL_ES_KHR;many[i].image=9000+i;}
        presentation_enumerate_images(begin("xrEnumerateSwapchainImages",left),left,XR_SUCCESS,65,65,(XrSwapchainImageBaseHeader*)many);acquire(left,0);wait(left);release(left);submit();
    }else if(!strcmp(mode,"invalid_flags")){
        XrViewLocateInfo request{XR_TYPE_VIEW_LOCATE_INFO};request.displayTime=11223344;request.space=(XrSpace)uintptr_t(40);XrViewState state{XR_TYPE_VIEW_STATE};state.viewStateFlags=XR_VIEW_STATE_ORIENTATION_VALID_BIT;
        XrView views[2]={{XR_TYPE_VIEW},{XR_TYPE_VIEW}};for(auto& v:views){v.pose.position.x=std::numeric_limits<float>::quiet_NaN();v.pose.orientation.w=1;}
        presentation_locate_views(presentation_begin("xrLocateViews",7),session,&request,XR_SUCCESS,&state,2,2,views);
    }else{
        // Two pending acquisitions: wait/release implicitly use FIFO index2,
        // not the most recently acquired index0. A failed release keeps index2.
        acquire(left,2);acquire(left,0);wait(left,XR_TIMEOUT_EXPIRED);release(left,XR_ERROR_CALL_ORDER_INVALID);wait(left);release(left,XR_ERROR_RUNTIME_FAILURE);release(left);
        presentation_capture(1,left,2,3002,"SYNTHETIC_METADATA_ONLY");
        acquire(right,1);wait(right);release(right);acquire(left,1);
        presentation_marker("LATEST_RELEASE_SURVIVES_REACQUIRE");submit(false,XR_SUCCESS,false,!strcmp(mode,"nonfinite"));
        wait(left);release(left);presentation_marker("FIFO_NEXT_RELEASE");submit(true,XR_FRAME_DISCARDED);
        frame();wait(left);release(left);presentation_marker("NEXT_FRAME_RELEASE");submit();
        presentation_session_state(session,XR_SESSION_STATE_VISIBLE);presentation_marker("ACTIVITY_PAUSE_TEST_MARKER");submit();presentation_session_state(session,XR_SESSION_STATE_STOPPING);
        presentation_destroy_swapchain(begin("xrDestroySwapchain",left),left,XR_ERROR_RUNTIME_FAILURE);submit();presentation_destroy_swapchain(begin("xrDestroySwapchain",left),left,XR_SUCCESS);submit();
        create(left);submit();
    }
    presentation_shutdown();assert(!presentation_begin("xrEndFrame",7));puts("PASS production metadata recorder; no physical headset claim");
}
