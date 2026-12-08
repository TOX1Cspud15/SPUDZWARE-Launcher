#pragma once
#include <cstdint>
namespace spudzware {
// No focus/lifecycle event is terminal. Audio and framebuffer creation are not XR presentation.
struct XrVisualProgress {
    bool sessionRunning=false,visible=false,shouldRender=false,waited=false,begun=false;
    uint64_t frame=0,accepted=0; int stereoViews=0;
    void wait(bool success,bool render){waited=success;begun=false;shouldRender=render;if(success)++frame;}
    void begin(bool success){begun=success&&waited;}
    bool end(bool success,bool twoValidReleasedImages,bool matchingContext,bool bothEyesHaveContent){
        bool presented=success&&sessionRunning&&visible&&shouldRender&&waited&&begun&&stereoViews==2&&twoValidReleasedImages&&matchingContext&&bothEyesHaveContent;
        if(presented)++accepted;waited=begun=false;return presented;
    }
};
}
