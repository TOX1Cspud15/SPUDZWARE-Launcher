#include <cassert>
#include <fstream>
#include <iterator>
#include <iostream>
#include <vector>
#include "vr_panorama_data.h"
int main(int argc,char** argv){
    assert(argc==2);std::ifstream stream(argv[1],std::ios::binary);
    std::vector<uint8_t> original((std::istreambuf_iterator<char>(stream)),{});
    spudzware::PanoramaPixels result;assert(spudzware::panoramaPixels(original.data(),original.size(),result));
    assert(result.width==1774&&result.height==887&&result.rgba==original.data()+16);
    assert(!spudzware::panoramaPixels(nullptr,0,result));assert(!result.rgba);
    for(size_t length:{size_t(0),size_t(1),size_t(8),size_t(15),original.size()-1})assert(!spudzware::panoramaPixels(original.data(),length,result));
    auto broken=original;broken[0]^=1;assert(!spudzware::panoramaPixels(broken.data(),broken.size(),result));
    broken=original;broken.push_back(0);assert(!spudzware::panoramaPixels(broken.data(),broken.size(),result));
    broken=original;for(int n=8;n<16;n++)broken[n]=0xff;assert(!spudzware::panoramaPixels(broken.data(),broken.size(),result));
    broken=original;broken[8]=0;broken[9]=0;assert(!spudzware::panoramaPixels(broken.data(),broken.size(),result));
    broken=original;broken[12]^=1;assert(!spudzware::panoramaPixels(broken.data(),broken.size(),result));
    assert(spudzware::panoramaPixels(original.data(),original.size(),result));
    std::cout<<"PASS: valid shipped panorama, null/truncated/oversize/wrong-magic/overflow/invalid-dimensions/wrong-aspect rejected; failed parse clears pointers.\n";
}
