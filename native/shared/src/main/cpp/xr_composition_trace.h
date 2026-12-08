#pragma once
#include <openxr/openxr.h>
#include <sstream>
#include <cstdint>
#include <algorithm>
namespace spudzware {
inline void compositionPose(std::ostream& out,const XrPosef& p){out<<"{\"position\":["<<p.position.x<<','<<p.position.y<<','<<p.position.z<<"],\"orientation\":["<<p.orientation.x<<','<<p.orientation.y<<','<<p.orientation.z<<','<<p.orientation.w<<"]}";}
inline void compositionImage(std::ostream& out,const XrSwapchainSubImage& image){out<<"{\"swapchain\":"<<uintptr_t(image.swapchain)<<",\"imageRect\":["<<image.imageRect.offset.x<<','<<image.imageRect.offset.y<<','<<image.imageRect.extent.width<<','<<image.imageRect.extent.height<<"],\"arrayIndex\":"<<image.imageArrayIndex<<'}';}
// Bounded diagnostic copy only: never reorder, remove, or modify game layers.
inline std::string compositionLayers(XrSession session,const XrFrameEndInfo* info){
 std::ostringstream out;out<<"{\"owner\":\"MINECRAFT_VIVECRAFT\",\"session\":"<<uintptr_t(session)<<",\"environmentBlendMode\":"<<(info?int(info->environmentBlendMode):0)<<",\"displayTime\":"<<(info?info->displayTime:0)<<",\"layerCount\":"<<(info?info->layerCount:0)<<",\"layers\":[";
 if(info&&info->layers)for(uint32_t i=0;i<std::min(info->layerCount,32u);++i){
  if(i)out<<',';auto* layer=info->layers[i];if(!layer){out<<"null";continue;}
  out<<"{\"index\":"<<i<<",\"owner\":\"MINECRAFT_VIVECRAFT\",\"type\":"<<int(layer->type)<<",\"space\":"<<uintptr_t(layer->space)<<",\"flags\":"<<layer->layerFlags<<",\"sourceAlpha\":"<<((layer->layerFlags&XR_COMPOSITION_LAYER_BLEND_TEXTURE_SOURCE_ALPHA_BIT)?"true":"false")<<",\"unpremultipliedAlpha\":"<<((layer->layerFlags&XR_COMPOSITION_LAYER_UNPREMULTIPLIED_ALPHA_BIT)?"true":"false");
  if(layer->type==XR_TYPE_COMPOSITION_LAYER_PROJECTION){auto* p=reinterpret_cast<const XrCompositionLayerProjection*>(layer);out<<",\"views\":[";if(p->views)for(uint32_t eye=0;eye<std::min(p->viewCount,4u);++eye){if(eye)out<<',';auto& v=p->views[eye];out<<"{\"eye\":"<<eye<<",\"image\":";compositionImage(out,v.subImage);out<<",\"pose\":";compositionPose(out,v.pose);out<<",\"fov\":["<<v.fov.angleLeft<<','<<v.fov.angleRight<<','<<v.fov.angleUp<<','<<v.fov.angleDown<<"]}";}out<<']';}
  else if(layer->type==XR_TYPE_COMPOSITION_LAYER_QUAD){auto* q=reinterpret_cast<const XrCompositionLayerQuad*>(layer);out<<",\"image\":";compositionImage(out,q->subImage);out<<",\"pose\":";compositionPose(out,q->pose);out<<",\"size\":["<<q->size.width<<','<<q->size.height<<']';}
  else if(layer->type==XR_TYPE_COMPOSITION_LAYER_CYLINDER_KHR){auto* q=reinterpret_cast<const XrCompositionLayerCylinderKHR*>(layer);out<<",\"image\":";compositionImage(out,q->subImage);out<<",\"pose\":";compositionPose(out,q->pose);out<<",\"radius\":"<<q->radius<<",\"centralAngle\":"<<q->centralAngle;}
  out<<'}';
 }
 out<<"]}";return out.str();
}
}
