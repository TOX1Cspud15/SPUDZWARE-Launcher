#pragma once
#include <cstddef>
#include <cstdint>
#include <cstring>

namespace spudzware {
// Original lossless RGBA asset container. Limits keep a bad/missing asset cosmetic.
struct PanoramaPixels { uint32_t width=0,height=0;const uint8_t* rgba=nullptr; };
inline bool panoramaPixels(const uint8_t* bytes,size_t size,PanoramaPixels& result){
    result={};
    if(!bytes||size<16||std::memcmp(bytes,"SPWPN01\0",8))return false;
    auto integer=[&](size_t offset){return uint32_t(bytes[offset])|uint32_t(bytes[offset+1])<<8|
        uint32_t(bytes[offset+2])<<16|uint32_t(bytes[offset+3])<<24;};
    uint32_t width=integer(8),height=integer(12);
    if(width<512||width>4096||height<256||height>2048||width!=height*2)return false;
    if(size!=16+size_t(width)*size_t(height)*4)return false;
    result={width,height,bytes+16};return true;
}
}
