#version 300 es
precision highp float;
layout(location=0) in vec3 p;
layout(location=1) in vec3 rgb;
uniform mat4 vp;
uniform vec3 eye;
uniform float motion;
uniform float clock;
uniform float homeScene;
uniform float effectQuality;
uniform float timePreset;
out vec3 color;
out float fogDistance;
out vec3 world;
out vec3 textureWorld;
flat out float surface;
out float nightWarmth;
float lamp(vec3 position){vec3 d=p-position;return 1./(1.+dot(d,d)*.70);}
float warmPool(){
    float light=0.;
    if(p.z> -8.&&p.z<7.&&abs(p.x)<10.){
        light=lamp(vec3(-3.1,-.10,-3.65))+lamp(vec3(3.1,-.10,-3.65))
            +lamp(vec3(-4.7,-.10,2.))+lamp(vec3(4.7,-.10,2.));
    }else if(p.z> -78.&&p.z< -20.&&p.x< -10.&&p.x> -45.){
        light=lamp(vec3(-21.,6.5,-29.5))+lamp(vec3(-23.,8.,-41.5))+lamp(vec3(-32.,8.,-59.5));
    }
    return min(1.5,light*1.4);
}
void main(){
    vec3 position=p;
    if(motion>.5&&motion<1.5){position.x+=2.5*sin(clock*.016);position.z+=sin(clock*.011);}
    if(motion>1.5&&(homeScene<.5||motion<2.5))
        position.x+=.025*sin(clock*.42+p.x*.2+p.z*.17)*clamp((p.y+2.)/8.,0.,1.);
    gl_Position=vp*vec4(position,1.0);
    surface=floor(rgb.r*.5);
    color=vec3(rgb.r-surface*2.,rgb.gb);
    world=position;textureWorld=p;fogDistance=length(position-eye);
    nightWarmth=homeScene>.5&&timePreset>1.5?warmPool():0.;
    gl_PointSize=homeScene>.5&&effectQuality>.5?4.0:3.0;
}
