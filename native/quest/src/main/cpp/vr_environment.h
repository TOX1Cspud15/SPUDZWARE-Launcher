#pragma once
#include <vector>
#include <array>
#include <cmath>
#include <algorithm>
#include <cstdint>
#include <map>
#include <tuple>

namespace spudzware {
// Original geometry and procedural materials. No game textures, copied village models or skybox assets.
struct EnvironmentBatch {int first=0,count=0,motion=0;float x=0,y=0,z=0,radius=0;};
struct Environment {
    std::vector<float> vertices;
    std::vector<EnvironmentBatch> batches;
    int skyCount=0,landCount=0,waterCount=0,cloudFirst=0,cloudCount=0;
    int quality=1,distance=1,trees=0,structures=0,flowers=0,waterfalls=0;
    int nearChunks=0,midChunks=0,farChunks=0,silhouetteChunks=0;
    float visibleMeters=320,fogStart=240,fogEnd=320,farPlane=576;
};
struct WorldColor {float r,g,b;};
class BlockWorld {
    Environment scene;
    bool scenic=false;
    static constexpr WorldColor grass{.30f,.48f,.19f},dirt{.40f,.27f,.15f},stone{.43f,.46f,.46f},sand{.73f,.64f,.40f},bark{.31f,.21f,.12f},leaf{.20f,.37f,.15f},water{.17f,.43f,.51f};
    void point(float x,float y,float z,WorldColor c,float light=1) {
        const float v[]={x,y,z,std::clamp(c.r*light,0.f,1.f),std::clamp(c.g*light,0.f,1.f),std::clamp(c.b*light,0.f,1.f)};scene.vertices.insert(scene.vertices.end(),v,v+6);
    }
    void quad(std::array<float,3>a,std::array<float,3>b,std::array<float,3>c,std::array<float,3>d,WorldColor color,float light=1) {
        for(const auto& p:{a,b,c,a,c,d})point(p[0],p[1],p[2],color,light);
    }
    void box(float x,float y,float z,float sx,float sy,float sz,WorldColor color,bool bottom=false) {
        std::array<float,3> v[8]={{{x,y,z}},{{x+sx,y,z}},{{x+sx,y+sy,z}},{{x,y+sy,z}},{{x,y,z+sz}},{{x+sx,y,z+sz}},{{x+sx,y+sy,z+sz}},{{x,y+sy,z+sz}}};
        quad(v[0],v[1],v[2],v[3],color,.78f);quad(v[4],v[7],v[6],v[5],color,.95f);quad(v[3],v[2],v[6],v[7],color,1.14f);quad(v[0],v[3],v[7],v[4],color,.68f);quad(v[1],v[5],v[6],v[2],color,.84f);if(bottom)quad(v[0],v[4],v[5],v[1],color,.48f);
    }
    int start(){return int(scene.vertices.size()/6);}
    void batch(int first,int motion,float x,float y,float z,float radius){scene.batches.push_back({first,start()-first,motion,x,y,z,radius});}
    static float river(float z){return 7.f+6.f*std::sin((z+8.f)*.085f);}
    static bool riverBed(float x,float z){return z<-10&&z>-76&&std::abs(x-river(z))<3.6f;}
    float terrain(float x,float z) {
        if(scenic&&z<-6&&z>-48&&x>-17&&x<20)return -7.5f;
        if(std::abs(x)<6&&z>-6&&z<9)return -1.5f; // A stable grassy overlook surrounding the user.
        float radius=std::sqrt(x*x+z*z);
        if(std::abs(x)>52||z<-90||z>34){
            // Four connected, hand-positioned ridges rise from the same terrain surface.
            // Broad peak footprints keep the skyline geological rather than a row of stacked towers.
            auto peak=[&](float px,float pz,float rx,float rz,float h){return h*std::exp(-std::pow((x-px)/rx,2.f)-std::pow((z-pz)/rz,2.f));};
            float hills=3.f+3.f*std::sin(x*.021f)*std::cos(z*.016f);
            float ridges=peak(-75,-120,52,40,35)+peak(48,-150,66,48,48)+peak(140,-95,60,45,31)+peak(-160,-45,58,54,27);
            float distant=std::max(0.f,radius-180.f)*.06f;
            float height=std::min(72.f,hills+ridges+distant);
            if(std::pow((x-58.f)/36.f,2)+std::pow((z+68.f)/26.f,2.f)<1)height=-8.5f;
            return std::floor(height);
        }
        float valley=std::max(0.f,1.f-std::abs(z+34.f)/38.f)*std::max(0.f,1.f-std::abs(x)/48.f);
        float slopes=std::max(0.f,std::abs(x)-24.f)*.24f;
        float foothills=z<-57?(-z-57)*.22f:0;
        float y=-1.5f-6.f*valley+slopes+foothills+1.1f*std::sin(x*.17f+z*.045f)*std::sin(z*.13f);
        if(z>-5)y=std::max(-2.5f,y);
        if(riverBed(x,z))y=-7.f;
        if(std::abs(x-8.f)<9&&std::abs(z+42.f)<7)y=-7.f; // River opens into a lake.
        // Deliberate level village ledges and a ridge for the waterfall.
        if(x>-34&&x<-16&&z<-27&&z>-52)y=-3.5f;
        if(x>24&&x<31&&z<-47&&z>-65)y=7.f;
        return std::floor(y*2.f)*.5f;
    }
    void side(float x,float z,float sx,float sz,float top,float lower,int face,WorldColor color) {
        if(lower>=top)return;
        float x2=x+sx,z2=z+sz;
        if(face==0)quad({x,lower,z},{x,top,z},{x,top,z2},{x,lower,z2},color,.66f);
        if(face==1)quad({x2,lower,z2},{x2,top,z2},{x2,top,z},{x2,lower,z},color,.88f);
        if(face==2)quad({x2,lower,z},{x2,top,z},{x,top,z},{x,lower,z},color,.75f);
        if(face==3)quad({x,lower,z2},{x,top,z2},{x2,top,z2},{x2,lower,z2},color,.95f);
    }
    void terrainChunk(int x0,int z0,int width,int depth,int forcedStep=0) {
        float cx=x0+width*.5f,cz=z0+depth*.5f,distance=std::sqrt(cx*cx+cz*cz);
        int step=distance>64?8:distance>28?2:1;if(scene.quality==0&&distance>24)step=std::max(step,2);if(scene.quality==2&&distance<32)step=1;
        if(forcedStep>0)step=forcedStep;
        if(distance<48)scene.nearChunks++;else if(distance<128)scene.midChunks++;else if(distance<352)scene.farChunks++;else scene.silhouetteChunks++;
        int first=start();
        for(int z=z0;z<z0+depth;z+=step)for(int x=x0;x<x0+width;x+=step){int sx=std::min(step,x0+width-x),sz=std::min(step,z0+depth-z);float y=terrain(x+.5f*sx,z+.5f*sz);bool shore=(z<-10&&std::abs(x-river(z))<5.4f)||y<-6.f;
            WorldColor top=shore?sand:y>9?stone:grass;float mottled=1+.035f*float((x*x+z*z+7001)%5-2);
            quad({float(x),y,float(z)},{float(x+sx),y,float(z)},{float(x+sx),y,float(z+sz)},{float(x),y,float(z+sz)},top,mottled);
            for(int face=0;face<4;face++){float nx=x+sx*.5f+(face==0?-step:face==1?step:0),nz=z+sz*.5f+(face==2?-step:face==3?step:0);float lower=terrain(nx,nz);if(lower>=y)continue;
                float cap=std::max(lower,y-.18f);side(x,z,sx,sz,y,cap,face,top);float soil=std::max(lower,y-1.6f);side(x,z,sx,sz,cap,soil,face,shore?sand:dirt);side(x,z,sx,sz,soil,lower,face,stone);
            }
        }
        batch(first,0,cx,0,cz,std::sqrt(float(width*width+depth*depth))*.5f+12);
    }
    void tree(float x,float z,int variant) {
        float y=terrain(x,z),height=variant%4==0?7.2f:variant%4==1?5.8f:4.4f;int first=start();
        box(x+.3f,y,z+.3f,.65f,height,.65f,variant%4==0?WorldColor{.65f,.61f,.48f}:bark);batch(first,0,x,y+height*.5f,z,5);
        first=start();WorldColor foliage=scenic&&variant%3!=0?(variant%2?WorldColor{.91f,.48f,.63f}:WorldColor{.98f,.66f,.73f}):variant%3==0?WorldColor{.15f,.31f,.23f}:leaf;
        if(variant%4==0){for(int layer=0;layer<5;layer++){float width=3.8f-layer*.62f;box(x+.62f-width*.5f,y+2.1f+layer*1.15f,z+.62f-width*.5f,width,.85f,width,foliage,true);}}
        else {box(x-1.1f,y+height-1.4f,z-1.1f,3.4f,1.3f,3.4f,foliage,true);box(x-.6f,y+height-.1f,z-.6f,2.4f,1.f,2.4f,foliage,true);box(x-.1f,y+height+.9f,z-.1f,1.4f,.8f,1.4f,foliage,true);if(variant%4==2){box(x-1.8f,y+height-1.f,z-.2f,1.3f,1.3f,1.8f,foliage,true);box(x+2.3f,y+height-1.2f,z-.7f,1.3f,1.5f,2.3f,foliage,true);}}
        if(scene.quality==2){box(x+.2f,y+height+1.7f,z+.2f,.8f,.5f,.8f,foliage,true);}batch(first,2,x,y+height,z,5);scene.trees++;
    }
    void house(float x,float z,int variant) {
        float y=-3.5f;WorldColor timber{.37f,.25f,.14f},plaster{.77f,.69f,.50f},roof{.48f,.25f,.18f};int first=start();
        box(x,y,z,5,.6f,5,stone);box(x+.25f,y+.6f,z+.25f,4.5f,3,4.5f,plaster);for(int i=0;i<2;i++)for(int j=0;j<2;j++)box(x+.15f+i*4.3f,y+.6f,z+.15f+j*4.3f,.35f,3.3f,.35f,timber);
        // Rectilinear stepped roof with original asymmetric porch; no copied game structure.
        for(int level=0;level<3;level++)box(x-.3f+level*.75f,y+3.55f+level*.55f,z-.3f,5.6f-level*1.5f,.55f,5.6f,roof);
        box(x+1.8f,y+.6f,z+4.78f,1.1f,2.f,.08f,timber);box(x+.75f,y+1.8f,z+4.82f,.8f,.8f,.10f,{.85f,.66f,.29f});box(x+3.6f,y+1.8f,z+4.82f,.8f,.8f,.10f,{.73f,.65f,.38f});
        box(x+1.6f,y+.2f,z+5,1.5f,.4f,1.2f,stone);box(x+3.5f,y+4.1f,z+.8f,.65f,1.8f,.65f,stone);if(variant%2)box(x-.7f,y+2.5f,z+1,1.f,.3f,2.8f,timber);
        batch(first,0,x+2.5f,y+2.5f,z+2.5f,7);scene.structures++;
    }
    void distantWorld() {
        // Four expanding rings. Only exposed height-field faces are emitted; far cells are merged.
        const int extents[]={128,256,512,768};int previous=64;
        int limit=int(scene.visibleMeters);
        for(int ring=0;ring<4;ring++){int extent=std::min(extents[ring],limit),tile=ring<2?32:64,step=ring==0?8:ring==1?16:32;if(extent<=previous)break;
            for(int z=-extent;z<extent;z+=tile)for(int x=-extent;x<extent;x+=tile){float cx=x+tile*.5f,cz=z+tile*.5f;if(std::max(std::abs(cx),std::abs(cz))<previous)continue;if(std::sqrt(cx*cx+cz*cz)>limit+tile*.25f)continue;
                // The original asymmetric foreground includes terrain down to z=-92.
                if(ring==0&&x>=-64&&x<64&&z>=-96&&z<64)continue;
                terrainChunk(x,z,tile,tile,step);}
            previous=extent;
        }
        int count=scene.quality==0?36:scene.quality==1?86:140;
        for(int i=0;i<count;i++){float angle=i*2.399963f,radius=70.f+float((i*29)%130),x=std::floor(std::sin(angle)*radius),z=std::floor(std::cos(angle)*radius);if(radius>scene.visibleMeters*.8f||terrain(x,z)<-6)continue;
            if(radius<115&&scene.quality>0)tree(x,z,i);else {int first=start();float y=terrain(x,z);box(x,y,z,.65f,4.f,.65f,bark);box(x-1.3f,y+3,z-1.3f,3.3f,2.6f,3.3f,i%2?leaf:WorldColor{.15f,.31f,.22f},true);batch(first,0,x,y+3,z,5);scene.trees++;}}
        // The terrain rings themselves form the horizon. No disconnected floating mountain boxes.

    }
    void scenicDeck(){
        int first=start();WorldColor plank{.55f,.33f,.20f},rail{.36f,.20f,.13f};
        for(int i=0;i<25;i++)box(-5+i*.4f,-1.48f,-4.2f,.385f,.08f,6.7f,plank);
        for(int i=0;i<11;i++)box(-4.6f+i*.92f,-1.4f,-3.72f,.14f,1.02f,.14f,rail);
        box(-4.6f,-.55f,-3.7f,9.34f,.1f,.12f,rail);box(-4.6f,-1.04f,-3.7f,9.34f,.09f,.12f,rail);
        for(int side:{-1,1}){
            float x=side*4.65f;for(int i=0;i<6;i++)box(x,-1.4f,-3.6f+i*1.15f,.14f,1.02f,.14f,rail);
            box(x,-.55f,-3.6f,.12f,.10f,5.9f,rail);box(x,-1.04f,-3.6f,.12f,.09f,5.9f,rail);
            for(float z:{-3.6f,1.7f}){box(x-.23f,-.40f,z-.23f,.6f,.10f,.6f,rail);box(x-.16f,-.30f,z-.16f,.46f,.55f,.46f,{1.f,.72f,.32f});box(x-.23f,.25f,z-.23f,.6f,.1f,.6f,rail);}
        }
        batch(first,0,0,-.8f,-1,9);scene.structures++;
        for(int side:{-1,1}){
            float x=side*6.6f,z=-4.8f,y=terrain(x,z);first=start();box(x,y,z,.9f,6.8f,.9f,{.43f,.26f,.24f});
            box(x-2.2f,y+5.1f,z-2.0f,5.3f,1.1f,4.8f,{.91f,.48f,.64f},true);box(x-1.7f,y+6.2f,z-1.5f,4.3f,.8f,3.8f,{.98f,.66f,.75f},true);
            box(x-3.1f,y+4.8f,z-.6f,1.3f,.8f,2.6f,{.87f,.42f,.59f},true);batch(first,2,x,y+5,z,6);scene.trees++;
        }
        int islands=scene.quality==0?1:3;
        for(int i=0;i<islands;i++){
            float x=i==0?28.f:i==1?-32.f:5.f,z=-65.f-i*14.f,y=20.f+i*9.f;first=start();
            box(x-4,y,z-3,8,1.1f,6,{.32f,.49f,.24f},true);box(x-3,y-3,z-2,6,3,4,stone,true);box(x-1.5f,y-5,z-.8f,3,2,2,stone,true);
            box(x,y+1,z,.55f,4,.55f,bark);box(x-1.5f,y+4,z-1.3f,3.7f,1.3f,3.4f,{.96f,.56f,.73f},true);
            box(x+2.3f,y-10,z-.1f,.65f,11,.45f,{.46f,.71f,.82f},true);batch(first,0,x,y,z,14);
        }
    }
public:
    Environment build(int quality,int distance=1,bool cherryDeck=false) {
        scenic=cherryDeck;
        scene.quality=std::clamp(quality,0,2);
        scene.distance=std::clamp(distance,0,3);scene.visibleMeters=std::array<float,4>{192,320,512,768}[scene.distance];scene.fogStart=scene.visibleMeters*.75f;scene.fogEnd=scene.visibleMeters;scene.farPlane=scene.visibleMeters*1.8f;
        // Original atmospheric blue dome; branding remains a restrained foreground accent.
        for(int ring=0;ring<12;ring++)for(int seg=0;seg<48;seg++){
            auto sky=[&](int r,int s){float t=r/12.f,a=s*6.2831853f/48,e=-.20f+t*1.77f;float warm=std::max(0.f,-std::sin(a))*.04f;float radius=scene.visibleMeters*1.3f;WorldColor color=scenic?WorldColor{.97f*(1-t)+.29f*t,.65f*(1-t)+.43f*t,.69f*(1-t)+.73f*t}:WorldColor{.72f*(1-t)+.22f*t+warm,.76f*(1-t)+.47f*t,.78f*(1-t)+.78f*t};point(radius*std::cos(e)*std::sin(a),radius*std::sin(e),radius*std::cos(e)*std::cos(a),color);};sky(ring,seg);sky(ring+1,seg);sky(ring+1,seg+1);sky(ring,seg);sky(ring+1,seg+1);sky(ring,seg+1);
        }
        box(scenic?43.f:-43.f,scenic?51.f:31.f,-115,6.f,6.f,.4f,{.91f,.83f,.67f},true);scene.skyCount=start();
        // Batches are spatially culled. Distant terrain uses larger grid cells; foreground remains one-meter blocks.
        for(int z=-96;z<64;z+=32)for(int x=-64;x<64;x+=32)terrainChunk(x,z,32,32);
        distantWorld();
        // Composed forest clusters intentionally leave a sightline to the water, village and waterfall.
        int trees=scene.quality==0?26:scene.quality==1?46:66;
        for(int i=0;i<trees;i++){float x=(i%2?1:-1)*(12.f+float((i*7)%30)),z=-12.f-float((i*13)%52);if(riverBed(x,z)||(x>-36&&x<-14&&z<-25&&z>-54)||(x>23&&z<-44))continue;tree(x,z,i);}
        house(-30,-38,0);house(-23,-46,1);house(-32,-49,2);house(-20,-33,3);
        int first=start(); // Original village watchtower, well, paths and planted field.
        box(-17,-3.5f,-45,2.2f,7.5f,2.2f,{.54f,.50f,.37f});box(-17.7f,4,-45.7f,3.6f,.7f,3.6f,{.36f,.25f,.16f});box(-27,-3.5f,-43,2.2f,.7f,2.2f,stone);box(-26.8f,-2.8f,-42.8f,1.8f,.08f,1.8f,water);
        for(int i=0;i<12;i++)box(-32+i*1.3f,-3.45f,-40,.95f,.12f,1.5f,sand);
        for(int i=0;i<8;i++){box(-29+i*.8f,-3.42f,-53,.55f,.12f,5,dirt);if(scene.quality>0)for(int j=0;j<4;j++)box(-28.9f+i*.8f,-3.3f,-52.7f+j*1.2f,.16f,.65f,.16f,{.71f,.65f,.26f});}
        batch(first,0,-25,0,-44,18);scene.structures+=2;
        first=start();float bridge=river(-24);
        for(int i=0;i<10;i++){box(bridge-5+i,-5.65f,-24.8f,.97f,.2f,2.2f,{.48f,.34f,.20f});}
        for(int i=0;i<5;i++)for(int side=0;side<2;side++){box(bridge-4.5f+i*2,-5.45f,-24.8f+side*2.1f,.14f,1.1f,.14f,bark);box(bridge-4.5f+i*2,-4.4f,-24.8f+side*2.1f,1.9f,.12f,.12f,bark);}batch(first,0,bridge,-5,-24,7);scene.structures++;
        first=start(); // Cave arch, actual recessed interior, lit crystals and rubble.
        box(-16,-5.5f,-22,1.6f,5.5f,3.5f,stone);box(-10.6f,-5.5f,-22,1.6f,5.5f,3.5f,stone);box(-14.4f,-.2f,-22,3.8f,1.6f,3.5f,stone);
        quad({-14.4f,-5.5f,-22.1f},{-10.6f,-5.5f,-22.1f},{-10.6f,-.2f,-22.1f},{-14.4f,-.2f,-22.1f},{.045f,.055f,.075f});box(-14,-5.4f,-21.9f,3,.15f,3.8f,{.24f,.26f,.29f});box(-13.6f,-5.2f,-21.6f,.25f,.75f,.25f,{.56f,.40f,.76f});box(-11.2f,-5.2f,-21.6f,.35f,.45f,.35f,{.42f,.48f,.74f});batch(first,0,-13,-2,-21,6);
        first=start(); // Waterfall ridge and stepped stone edges.
        box(23.6f,-6.5f,-52,1.f,13.5f,3,stone);box(28.4f,-6.5f,-52,1.2f,13.5f,3,stone);box(24.6f,6.5f,-54,3.8f,.5f,3,stone);batch(first,0,26,1,-52,11);
        first=start(); // Flowers, grass tufts, stones and restrained branding around the overlook.
        int flowers=scene.quality==0?18:scene.quality==1?44:76;
        for(int i=0;i<flowers;i++){float x=(i%2?1:-1)*(3.5f+(i*3)%12),z=9.f-float((i*7)%22);float y=terrain(x,z);if(riverBed(x,z))continue;
            box(x,y,z,.07f,.42f,.07f,grass);box(x-.12f,y+.36f,z-.12f,.3f,.14f,.3f,i%3==0?WorldColor{.94f,.76f,.32f}:i%3==1?WorldColor{.80f,.46f,.55f}:WorldColor{.77f,.76f,.59f});
            if(scene.quality>0){quad({x+.4f,y,z},{x+.55f,y+.5f,z},{x+.7f,y+.3f,z},{x+.65f,y,z},grass);}scene.flowers++;
        }
        for(int i=0;i<12;i++){float x=(i%2?1:-1)*(7.f+i%5),z=4.f-float(i*2);box(x,terrain(x,z),z,.8f,.5f,.8f,stone);}box(-4.8f,-1.4f,-3.5f,.3f,.18f,.3f,{.53f,.28f,.76f});box(4.5f,-1.4f,-3.5f,.3f,.18f,.3f,{.53f,.28f,.76f});batch(first,2,0,0,-2,25);
        // Original exposed mineral details and a second distant rock/cave formation.
        first=start();box(-69,terrain(-69,-80),-80,3.5f,9,5,stone);box(-61,terrain(-61,-80),-80,3.5f,9,5,stone);box(-66,terrain(-66,-80)+8,-80,7,2,5,stone);box(-65,terrain(-65,-79)+1,-79,.45f,.6f,.45f,{.64f,.49f,.31f});batch(first,0,-64,terrain(-64,-80)+5,-80,12);
        if(scenic)scenicDeck();
        scene.landCount=start()-scene.skyCount;
        first=start(); // Opaque stylized water uses a single cheap animated shader; no reflection render pass.
        for(int z=-75;z<-10;z+=2){float a=river(z),b=river(z+2);quad({a-3.4f,-6.58f,float(z)},{a+3.4f,-6.58f,float(z)},{b+3.4f,-6.58f,float(z+2)},{b-3.4f,-6.58f,float(z+2)},water);}
        quad({-1,-6.55f,-48},{17,-6.55f,-48},{17,-6.55f,-36},{-1,-6.55f,-36},water);quad({24.7f,-6.5f,-50.8f},{28.3f,-6.5f,-50.8f},{28.3f,6.8f,-50.8f},{24.7f,6.8f,-50.8f},{.42f,.67f,.72f});box(24,-6.55f,-51,5,.12f,4,{.62f,.73f,.72f});scene.waterCount=start()-first;scene.waterfalls=1;
        if(scenic)quad({-17,-6.55f,-48},{20,-6.55f,-48},{20,-6.55f,-6},{-17,-6.55f,-6},water);
        // A much larger lake with rectilinear, stepped shores. Cheap strips rather than a reflection pass.
        for(int z=-92;z<-44;z+=4){float half=36.f*std::sqrt(std::max(0.f,1-std::pow((z+68.f)/26.f,2.f)));half=std::floor(half/2)*2;quad({58-half,-8.1f,float(z)},{58+half,-8.1f,float(z)},{58+half,-8.1f,float(z+4)},{58-half,-8.1f,float(z+4)},water);}scene.waterCount=start()-first;
        scene.cloudFirst=start();int clouds=scene.quality==0?12:scene.quality==1?22:32;
        for(int i=0;i<clouds;i++){float x=-130.f+float((i*53)%265),z=-35.f-float((i*31)%185),y=30.f+float(i%4)*7;box(x,y,z,15.f+float(i%3)*5,1.f,8,{.85f,.87f,.87f},true);box(x+3,y+1,z+1,9,.8f,5,{.94f,.94f,.91f},true);}scene.cloudCount=start()-scene.cloudFirst;
        // Group static/foliage geometry in 32-meter spatial cells. One VBO, bounded material batches.
        std::map<std::tuple<int,int,int,int>,std::vector<EnvironmentBatch>> grouped;
        int unique=0;for(const auto& b:scene.batches){float distance=std::sqrt(b.x*b.x+b.z*b.z);int cell=distance>256?256:distance>64?128:64;grouped[{b.motion,int(std::floor(b.x/cell)),int(std::floor(b.z/cell)),b.radius>cell*1.5f?1000+ ++unique:cell}].push_back(b);}
        std::vector<float> original=std::move(scene.vertices);scene.vertices.reserve(original.size());scene.vertices.insert(scene.vertices.end(),original.begin(),original.begin()+scene.skyCount*6);scene.batches.clear();
        for(const auto& group:grouped){int begin=start();float minx=1e6f,miny=1e6f,minz=1e6f,maxx=-1e6f,maxy=-1e6f,maxz=-1e6f;
            for(const auto& b:group.second){scene.vertices.insert(scene.vertices.end(),original.begin()+b.first*6,original.begin()+(b.first+b.count)*6);minx=std::min(minx,b.x-b.radius);maxx=std::max(maxx,b.x+b.radius);miny=std::min(miny,b.y-b.radius);maxy=std::max(maxy,b.y+b.radius);minz=std::min(minz,b.z-b.radius);maxz=std::max(maxz,b.z+b.radius);}
            float rx=(maxx-minx)*.5f,ry=(maxy-miny)*.5f,rz=(maxz-minz)*.5f;batch(begin,std::get<0>(group.first),(minx+maxx)*.5f,(miny+maxy)*.5f,(minz+maxz)*.5f,std::sqrt(rx*rx+ry*ry+rz*rz));
        }
        scene.vertices.insert(scene.vertices.end(),original.begin()+(scene.skyCount+scene.landCount)*6,original.end());return std::move(scene);
    }
};
// Clip each spatial batch against the actual per-eye frustum. No head-pose assumptions.
inline bool environmentVisible(const EnvironmentBatch& b,const std::array<float,16>& m) {
    for(int axis=0;axis<3;axis++)for(int sign:{-1,1}){float a=m[3]+sign*m[axis],c=m[7]+sign*m[4+axis],d=m[11]+sign*m[8+axis],e=m[15]+sign*m[12+axis];if(a*b.x+c*b.y+d*b.z+e < -b.radius*std::sqrt(a*a+c*c+d*d))return false;}
    return true;
}
}
#include "vr_enchanted_valley.h"
namespace spudzware {
inline Environment buildEnvironment(int quality=1,int distance=1,bool cherryDeck=false){
    return cherryDeck?buildEnchantedValley(quality,distance):BlockWorld().build(quality,distance,false);
}
}
