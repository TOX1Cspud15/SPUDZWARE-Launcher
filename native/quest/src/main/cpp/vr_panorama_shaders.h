#pragma once
namespace spudzware {
inline const char* panoramaVertex(){return R"SPW(#version 300 es
precision highp float;
layout(location=0) in vec3 p;
uniform mat4 vp;
uniform vec3 eye;
out vec3 ray;
void main(){
    ray=p;
    // Distant imagery rotates with the real view, but never follows head translation.
    // Close terrain/avatar remain the existing separately rendered stereo geometry.
    gl_Position=vp*vec4(p+eye,1.);
}
)SPW";}
inline const char* panoramaFragment(){return R"SPW(#version 300 es
precision highp float;
in vec3 ray;
uniform sampler2D panorama;
uniform float clock;
uniform float timePreset;
out vec4 outputColor;
vec3 sampleScene(vec2 uv){
    float edge=min(uv.x,1.-uv.x);
    vec3 primary=texture(panorama,uv).rgb;
    // Match the longitude seam in a narrow band behind the viewer, even for
    // generated images whose edge pixels are not numerically identical.
    vec3 opposite=texture(panorama,vec2(1.-uv.x,uv.y)).rgb;
    return mix(primary,opposite,.5*(1.-smoothstep(0.,.018,edge)));
}
void main(){
    vec3 d=normalize(ray);
    vec2 uv=vec2(fract(.5+atan(d.x,-d.z)/6.28318530718),.5-asin(clamp(d.y,-1.,1.))/3.14159265359);
    // Only the high clouds breathe. No rotating horizon or artificial camera motion.
    float sky=smoothstep(.12,.55,d.y);
    uv.x=fract(uv.x+sky*.0008*sin(clock*.045+uv.y*8.));
    vec3 color=sampleScene(uv);
    float pole=1.-smoothstep(.0,.018,uv.y);
    color=mix(color,texture(panorama,vec2(.5,.015)).rgb,pole);
    if(timePreset<.5)color=mix(color,color*vec3(.82,1.02,1.16)+vec3(.07,.09,.12),.65);
    else if(timePreset>1.5){
        color=color*vec3(.12,.17,.30)+vec3(.006,.008,.018);
        vec2 cell=vec2(uv.x*820.,uv.y*410.);
        float seed=fract(sin(dot(floor(cell),vec2(12.9898,78.233)))*43758.5453);
        float star=step(.996,seed)*(1.-smoothstep(.035,.16,length(fract(cell)-.5)));
        color+=star*sky*vec3(.48,.53,.68)*(.90+.10*sin(clock*.55+seed*20.));
    }
    outputColor=vec4(color,1.);
}
)SPW";}
}
