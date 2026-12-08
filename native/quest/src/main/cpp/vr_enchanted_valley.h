#pragma once
#include "vr_environment.h"

namespace spudzware {
// Original offline scenery. Six-float vertices reuse the existing launcher VBO.
// Materials are opaque; motion IDs also identify a few inexpensive shader effects.
class EnchantedValley {
    Environment scene;
    enum Material {Plank=1,Blossom=2,Foliage=3,Cobble=4,Snow=5,Dirt=6,Petal=7,
        Grass=8,GrassSide=9,Bark=10,Plaster=11,Sand=12,Path=13,Roof=14,Obsidian=15,Stone=16};
    static constexpr WorldColor meadow{.27f,.48f,.23f},soil{.40f,.29f,.20f},rock{.43f,.47f,.53f};
    static constexpr WorldColor wood{.48f,.29f,.17f},darkWood{.24f,.145f,.12f},water{.12f,.38f,.49f};
    static unsigned hash(int x,int y,int z=0){unsigned h=unsigned(x)*0x8da6b343u^unsigned(y)*0xd8163841u^unsigned(z)*0xcb1ab31fu;h^=h>>13;h*=0x85ebca6bu;return h^(h>>16);}
    static int material(WorldColor c){
        if(c.r>.70f&&c.g>.70f&&c.b>.75f&&std::abs(c.r-c.b)<.12f)return 5; // snow
        if(c.r>.64f&&c.b>c.g*1.05f&&c.b>.45f)return 2; // blossoms
        if(c.g>c.r*1.10f&&c.g>c.b*1.14f)return 3; // vegetation
        if(std::abs(c.r-soil.r)<.025f&&std::abs(c.g-soil.g)<.025f)return 6;
        if(c.r>c.g*1.2f&&c.b<.41f)return 1; // timber/bark
        return Stone;
    }
    static float smooth(float a,float b,float x){float t=std::clamp((x-a)/(b-a),0.f,1.f);return t*t*(3.f-2.f*t);}
    static float lakeCenter(float z){return 3.f+3.5f*std::sin((z+12.f)*.037f);}
    static float lakeWidth(float z){return 10.f+9.f*std::sin(std::clamp((-z-8.f)/83.f,0.f,1.f)*3.14159265f);}
    static bool lakeCell(int x,int z){
        if(z<=-87||z>=-10)return false;
        int center=int(std::floor(lakeCenter(float(z)))),width=int(std::floor(lakeWidth(float(z))));
        return x>=center-width&&x<center+width;
    }
    static float height(float x,float z){
        if(std::abs(x)<6.4f&&z>-5.8f&&z<6)return -2.f;
        if(lakeCell(int(std::floor(x)),int(std::floor(z))))return -8.0f;
        // Carved outlet beneath the existing main waterfall. It must remain
        // open at every LOD rather than a coarse hillside hiding the curtain.
        if(x>=27&&x<33&&z>=-56&&z< -49)return -8.f;
        auto peak=[&](float px,float pz,float rx,float rz,float h){return h*std::exp(-std::pow((x-px)/rx,2.f)-std::pow((z-pz)/rz,2.f));};
        float mountains=std::max({peak(-70,-194,39,48,91),peak(5,-284,39,55,68),peak(78,-249,49,48,76),peak(158,-151,47,57,63),peak(-158,-111,51,57,51)});
        float bank=std::min(10.f,std::max(0.f,std::abs(x-lakeCenter(z))-lakeWidth(z))*.24f);
        float behind=z>5?2.8f+2.f*std::sin(x*.08f+z*.07f):0.f;
        float cliff=23.f*std::exp(-std::pow((x-39.f)/17.f,2.f)-std::pow((z+65.f)/24.f,2.f));
        float y=-5.7f+bank+behind+mountains+cliff;
        // Integer terraces and deterministic ridges, with the existing peak/lake
        // composition retained. No smoothed vertices or displaced camera.
        float ridge=.60f*std::sin(x*.17f+z*.12f)+.25f*std::sin(x*.39f-z*.21f)+.15f*std::cos(x*.61f+z*.47f);
        y+=1.2f*std::sin(x*.13f+z*.06f)*std::cos(z*.11f)+.065f*mountains*ridge;
        if(z>-10&&std::abs(x)<12)y=std::max(-2.8f,y);
        // Walkable-looking ledges belong to scenery; no player/world simulation.
        if(x>-31&&x<-13&&z<-23&&z>-45)y=2.0f+std::floor((-z-23)/8.f)*2.f;
        if(x>26&&x<36&&z<-56&&z>-68)y=21.f;
        if(z<-9&&z>-89&&std::abs(x-lakeCenter(z))<lakeWidth(z)+3.f)y=std::max(-6.f,y);
        return std::floor(y);
    }
    int start()const{return int(scene.vertices.size()/6);}
    void point(float x,float y,float z,WorldColor c,float light=1.f,int surface=0){
        // Baked warm lantern bounce. No per-frame dynamic lights or shadow passes.
        float warmth=0;
        if(y<2&&z>-8&&z<6&&std::abs(x)<9){for(float lx:{-3.1f,3.1f})for(float lz:{-3.7f,2.f}){
            float lampX=lz>0?lx/3.1f*4.7f:lx;
            float dx=x-lampX,dy=y+.1f,dz=z-lz;warmth+=.30f/(1.f+dx*dx+dy*dy+dz*dz);
        }}
        if(y<-.9f&&y>-1.7f&&z>-5.2f&&z<4.5f){float canopy=std::exp(-std::pow((x+5.3f)/2.5f,2.f)-std::pow((z+3.3f)/3.1f,2.f))+.7f*std::exp(-std::pow((x-5.5f)/2.4f,2.f)-std::pow((z+3.f)/2.8f,2.f));light*=1.f-.22f*canopy;}
        int id=surface?surface:material(c);
        // Pack an integer material into the unused red range; the six-float VBO
        // layout and its renderer stay EXACT. The home vertex shader decodes it.
        float v[]={x,y,z,float(id*2)+std::clamp(c.r*light+warmth,0.f,1.f),std::clamp(c.g*light+warmth*.50f,0.f,1.f),std::clamp(c.b*light+warmth*.16f,0.f,1.f)};
        scene.vertices.insert(scene.vertices.end(),v,v+6);
    }
    void quad(std::array<float,3>a,std::array<float,3>b,std::array<float,3>c,std::array<float,3>d,WorldColor color,float light=1.f,int surface=0){
        for(const auto& p:{a,b,c,a,c,d})point(p[0],p[1],p[2],color,light,surface);
    }
    void box(float x,float y,float z,float sx,float sy,float sz,WorldColor color,bool bottom=false,int surface=0){
        std::array<float,3> v[8]={{{x,y,z}},{{x+sx,y,z}},{{x+sx,y+sy,z}},{{x,y+sy,z}},{{x,y,z+sz}},{{x+sx,y,z+sz}},{{x+sx,y+sy,z+sz}},{{x,y+sy,z+sz}}};
        auto face=[&](int a,int b,int c,int d,float light){
            for(int index:{a,b,c,a,c,d}){const auto& p=v[index];float contact=.85f+.15f*std::clamp((p[1]-y)/std::max(.1f,sy),0.f,1.f);point(p[0],p[1],p[2],color,light*contact,surface);}
        };
        face(0,1,2,3,.76f);face(4,7,6,5,.98f);face(3,2,6,7,1.10f);face(0,3,7,4,.71f);face(1,5,6,2,.88f);if(bottom)face(0,4,5,1,.58f);
    }
    void beam(std::array<float,3>a,std::array<float,3>b,float width,WorldColor color,int material=Plank){
        std::array<float,3>d{b[0]-a[0],b[1]-a[1],b[2]-a[2]};float n=std::sqrt(d[0]*d[0]+d[1]*d[1]+d[2]*d[2]);if(n<.001f)return;for(float& v:d)v/=n;
        std::array<float,3>u=std::abs(d[1])>.9f?std::array<float,3>{1,0,0}:std::array<float,3>{d[2],0,-d[0]};float un=std::sqrt(u[0]*u[0]+u[2]*u[2]);for(float& v:u)v*=width*.5f/un;
        std::array<float,3>v{d[1]*u[2]-d[2]*u[1],d[2]*u[0]-d[0]*u[2],d[0]*u[1]-d[1]*u[0]};std::array<float,3>p[8];
        for(int end=0;end<2;end++)for(int corner=0;corner<4;corner++){float s=corner==0||corner==3?-1.f:1.f,t=corner<2?-1.f:1.f;for(int k=0;k<3;k++)p[end*4+corner][k]=(end?b[k]:a[k])+s*u[k]+t*v[k];}
        quad(p[0],p[1],p[2],p[3],color,.75f,material);quad(p[4],p[7],p[6],p[5],color,.85f,material);quad(p[0],p[4],p[5],p[1],color,.72f,material);quad(p[1],p[5],p[6],p[2],color,.9f,material);quad(p[2],p[6],p[7],p[3],color,1,material);quad(p[3],p[7],p[4],p[0],color,.8f,material);
    }
    void batch(int first,int material=0){
        if(first==start())return;
        float lo[3]={1e8f,1e8f,1e8f},hi[3]={-1e8f,-1e8f,-1e8f};
        for(int i=first;i<start();i++)for(int k=0;k<3;k++){float p=scene.vertices[i*6+k];lo[k]=std::min(lo[k],p);hi[k]=std::max(hi[k],p);}
        float r=0;for(int k=0;k<3;k++)r+=(hi[k]-lo[k])*(hi[k]-lo[k])*.25f;
        scene.batches.push_back({first,start()-first,material,(lo[0]+hi[0])*.5f,(lo[1]+hi[1])*.5f,(lo[2]+hi[2])*.5f,std::sqrt(r)+.08f});
    }
    void sky(){
        for(int ring=0;ring<18;ring++)for(int segment=0;segment<64;segment++){
            auto vertex=[&](int r,int s){
                float t=r/18.f,a=s*6.2831853f/64.f,e=-.40f+t*1.98f,radius=scene.visibleMeters*1.2f;
                float up=smooth(0.f,.9f,std::sin(e)),sun=std::pow(std::max(0.f,std::sin(a)*.42f-std::cos(a)*.91f),8.f)*(1.f-up);
                WorldColor c{.98f*(1-up)+.29f*up,.71f*(1-up)+.45f*up,.66f*(1-up)+.75f*up};
                c.r+=sun*.04f;c.g+=sun*.17f;c.b-=sun*.13f;
                point(radius*std::cos(e)*std::sin(a),radius*std::sin(e),radius*std::cos(e)*std::cos(a),c);
            };
            vertex(ring,segment);vertex(ring+1,segment);vertex(ring+1,segment+1);
            vertex(ring,segment);vertex(ring+1,segment+1);vertex(ring,segment+1);
        }
        box(56,57,-142,14,14,.3f,{1.f,.94f,.73f},true);scene.skyCount=start();
    }
    void terrainTile(int x0,int z0,int size,int step){
        int first=start();
        for(int z=z0;z<z0+size;z+=step)for(int x=x0;x<x0+size;x+=step){
            int sx=std::min(step,x0+size-x),sz=std::min(step,z0+size-z);float y=height(x+sx*.5f,z+sz*.5f);
            bool snowy=y>47.f+2.f*std::sin(x*.09f+z*.12f),shore=y<=-5.f,stony=y>23;
            int topMaterial=snowy?Snow:stony?Stone:shore?Sand:Grass;
            WorldColor top=snowy?WorldColor{.89f,.90f,.94f}:stony?WorldColor{.47f,.49f,.53f}:shore?WorldColor{.72f,.65f,.45f}:WorldColor{.33f,.57f,.21f};
            // The water is opaque; submerged bottom faces cannot be seen from
            // the overlook. Keep edge cells, omit only completely covered tops.
            if(y< -7&&lakeCell(x,z)&&lakeCell(x+sx-1,z)&&lakeCell(x,z+sz-1)&&lakeCell(x+sx-1,z+sz-1))continue;
            float variation=1.f+.025f*float((x*x+z*z+3307)%7-3);
            float neighbours[4];for(int face=0;face<4;face++)neighbours[face]=height(x+sx*.5f+(face==0?-step:face==1?step:0),z+sz*.5f+(face==2?-step:face==3?step:0));
            std::array<std::array<float,3>,4> corners{{{float(x),y,float(z)},{float(x+sx),y,float(z)},{float(x+sx),y,float(z+sz)},{float(x),y,float(z+sz)}}};
            for(int corner:{0,1,2,0,2,3}){int a=corner==0||corner==3?0:1,b=corner<2?2:3;float ao=(neighbours[a]>y?.82f:1.f)*(neighbours[b]>y?.82f:1.f);auto p=corners[corner];point(p[0],p[1],p[2],top,variation*ao,topMaterial);}
            for(int face=0;face<4;face++){
                float lower=neighbours[face];
                if(lower>=y)continue;
                auto side=[&](float a,float b,WorldColor c,float light,int id){if(a<=b)return;
                    if(face==0)quad({float(x),b,float(z)},{float(x),a,float(z)},{float(x),a,float(z+sz)},{float(x),b,float(z+sz)},c,light*.76f,id);
                    if(face==1)quad({float(x+sx),b,float(z+sz)},{float(x+sx),a,float(z+sz)},{float(x+sx),a,float(z)},{float(x+sx),b,float(z)},c,light*.94f,id);
                    if(face==2)quad({float(x+sx),b,float(z)},{float(x+sx),a,float(z)},{float(x),a,float(z)},{float(x),b,float(z)},c,light*.74f,id);
                    if(face==3)quad({float(x),b,float(z+sz)},{float(x),a,float(z+sz)},{float(x+sx),a,float(z+sz)},{float(x+sx),b,float(z+sz)},c,light,id);
                };
                if(stony||snowy){float cap=std::max(lower,y-(snowy?.25f:1.f));side(y,cap,top,1,topMaterial);side(cap,lower,rock,variation,Stone);}
                else if(shore){side(y,lower,top,1,Sand);}
                else{float cap=std::max(lower,y-1.f),soilBottom=std::max(lower,y-3.f);side(y,cap,soil,1,GrassSide);side(cap,soilBottom,soil,1,Dirt);side(soilBottom,lower,rock,variation,Stone);}
            }
        }
        batch(first);float d=std::hypot(float(x0+size/2),float(z0+size/2));
        if(d<48)scene.nearChunks++;else if(d<128)scene.midChunks++;else if(d<352)scene.farChunks++;else scene.silhouetteChunks++;
    }
    int terrainStep(int x0,int z0)const{
        float d=std::hypot(float(x0+16),float(z0+16));
        int step=scene.quality==0?(d<45?2:d<96?8:d<180?16:32):
            scene.quality==1?(d<45?2:d<112?4:d<304?8:d<352?16:32):
            (d<45?1:d<144?4:d<320?8:d<384?16:32);
        if(scene.quality==0&&z0< -128&&d<224)step=8;
        if(z0>48&&d>64)step=std::min(32,step*2);
        if(x0==0&&z0==-64)step=2;
        return step;
    }
    float ground(float x,float z)const{
        // Place scenery on the SAME sampled cell as its terrain LOD; otherwise
        // a coarse rising hillside can bury an accurately sampled tree or house.
        int x0=int(std::floor(x/32.f))*32,z0=int(std::floor(z/32.f))*32,step=terrainStep(x0,z0);
        return height(x0+std::floor((x-x0)/step)*step+step*.5f,z0+std::floor((z-z0)/step)*step+step*.5f);
    }
    void terrain(){
        int limit=int(scene.visibleMeters),tile=32;
        for(int z=-limit;z<limit;z+=tile)for(int x=-limit;x<limit;x+=tile){
            float d=std::hypot(float(x+16),float(z+16));if(d>limit+20)continue;
            terrainTile(x,z,tile,terrainStep(x,z));
        }
    }
    void lantern(float x,float y,float z,float scale=1){
        int first=start();box(x-.25f*scale,y,z-.25f*scale,.5f*scale,.08f*scale,.5f*scale,darkWood);
        box(x-.23f*scale,y+.61f*scale,z-.23f*scale,.46f*scale,.08f*scale,.46f*scale,darkWood);
        for(int a:{-1,1})for(int b:{-1,1})box(x+a*.18f*scale,y+.08f*scale,z+b*.18f*scale,.055f*scale,.53f*scale,.055f*scale,{.22f,.19f,.18f});
        box(x-.055f*scale,y+.69f*scale,z-.055f*scale,.11f*scale,.15f*scale,.11f*scale,darkWood);
        // Squared handle/chain links and a stepped iron base, all in this batch.
        for(int j=0;j<2;j++){float h=y+(.84f+j*.14f)*scale;
            box(x-.07f*scale,h,z-.025f*scale,.14f*scale,.035f*scale,.05f*scale,{.20f,.21f,.24f});
            box(x-.07f*scale,h,z-.025f*scale,.035f*scale,.14f*scale,.05f*scale,{.20f,.21f,.24f});
            box(x+.035f*scale,h,z-.025f*scale,.035f*scale,.14f*scale,.05f*scale,{.20f,.21f,.24f});}
        box(x-.22f*scale,y-.04f*scale,z-.22f*scale,.44f*scale,.04f*scale,.44f*scale,{.24f,.23f,.24f});
        box(x-.29f*scale,y+.69f*scale,z-.29f*scale,.58f*scale,.05f*scale,.58f*scale,{.30f,.20f,.12f});
        for(float h:{.24f,.46f}){box(x-.23f*scale,y+h*scale,z-.215f*scale,.46f*scale,.035f*scale,.035f*scale,{.24f,.19f,.14f});box(x-.215f*scale,y+h*scale,z-.23f*scale,.035f*scale,.035f*scale,.46f*scale,{.24f,.19f,.14f});}batch(first);
        first=start();box(x-.16f*scale,y+.10f*scale,z-.16f*scale,.36f*scale,.49f*scale,.36f*scale,{1.f,.67f,.24f},true);batch(first,3);
    }
    void deckPlank(float x,float z,float length,int seed){
        float t=float(hash(seed,17)%11)/10.f;WorldColor c{.43f+t*.11f,.27f+t*.07f,.16f+t*.055f};
        box(x,-1.49f,z,.982f,.075f,length,c);
        if(scene.quality==0){quad({x,-1.414f,z},{x+.982f,-1.414f,z},{x+.982f,-1.414f,z+length},{x,-1.414f,z+length},c,1.08f,Plank);return;}
        quad({x+.012f,-1.4f,z},{x+.970f,-1.4f,z},{x+.970f,-1.4f,z+length},{x+.012f,-1.4f,z+length},c,1.1f,Plank);
        quad({x,-1.415f,z},{x+.012f,-1.4f,z},{x+.012f,-1.4f,z+length},{x,-1.415f,z+length},c,.82f,Plank);
        quad({x+.970f,-1.4f,z},{x+.982f,-1.415f,z},{x+.982f,-1.415f,z+length},{x+.970f,-1.4f,z+length},c,.88f,Plank);
    }
    void railPost(float x,float y,float z){
        box(x-.02f,y,z-.02f,.19f,1.02f,.19f,darkWood);box(x-.06f,y-.015f,z-.06f,.27f,.17f,.27f,wood);
        box(x-.06f,y+.96f,z-.06f,.27f,.08f,.27f,wood);box(x-.025f,y+1.04f,z-.025f,.20f,.07f,.20f,darkWood);
    }
    void platform(){
        int first=start();
        for(int i=0;i<12;i++){float x=-6.f+i,z=-5.f;int j=0;while(z<4.2f){float length=std::min(4.2f-z,1.f);deckPlank(x,z,length-.018f,i*11+j);z+=length;j++;}}
        box(-6.05f,-1.72f,-5.19f,12.1f,.23f,.23f,wood);box(-6.05f,-1.75f,-5.25f,12.1f,.075f,.35f,darkWood);
        for(int i=0;i<13;i++)railPost(-5.5f+i*.92f,-1.4f,-3.74f);
        box(-5.5f,-.59f,-3.79f,11.2f,.14f,.25f,wood);box(-5.5f,-1.06f,-3.74f,11.2f,.10f,.14f,darkWood);
        // Paired horizontal fence bars and squared gates read as a block build.
        box(-5.5f,-.86f,-3.74f,11.2f,.09f,.14f,wood);
        for(int i=0;i<12;i++)beam({-5.39f+i*.92f,-1.02f,-3.66f},{-4.67f+i*.92f,-.60f,-3.66f},.075f,darkWood);
        for(int side:{-1,1}){float x=side*5.55f;
            for(int j=0;j<8;j++)railPost(x,-1.4f,-3.6f+j*1.1f);
            box(x-.04f,-.59f,-3.6f,.25f,.14f,7.9f,wood);box(x,-1.06f,-3.6f,.14f,.10f,7.9f,darkWood);box(x,-.86f,-3.6f,.14f,.09f,7.9f,wood);
            for(int j=0;j<7;j++)beam({x+.07f,-1.02f,-3.48f+j*1.1f},{x+.07f,-.60f,-2.60f+j*1.1f},.075f,darkWood);
            for(float z:{-4.6f,1.9f}){box(x-.12f,-6.7f,z-.1f,.42f,5.1f,.42f,darkWood);beam({x+.08f,-4.3f,z+.1f},{side*3.5f,-1.7f,z+.1f},.24f,wood);}
            box(x-.15f,-1.75f,-5.2f,.35f,.25f,9.5f,wood);
        }
        // Stone stairway descends toward the lakeside, well behind the UI.
        for(int i=0;i<12;i++)box(-9.2f,-1.65f-i*.43f,-5.2f-i*.58f,3.f,.24f,.8f,{.53f,.51f,.48f});
        batch(first);scene.structures++;
        for(int side:{-1,1}){lantern(side*3.1f,-.43f,-3.65f,1);lantern(side*4.7f,-.43f,2.f,1);}
        first=start();
        for(int side:{-1,1}){
            float x=side*4.05f;box(x-.48f,-1.39f,-3.05f,.95f,.34f,1.15f,wood);box(x-.40f,-1.05f,-2.98f,.79f,.06f,1.01f,soil);batch(first);first=start();
            for(int j=0;j<7;j++){float px=x-.30f+float(j%3)*.22f,pz=-2.85f+float(j/3)*.28f,py=-.99f;
                box(px,py,pz,.045f,.46f,.045f,meadow);WorldColor petal=j%3?WorldColor{.96f,.58f,.73f}:WorldColor{.70f,.39f,.85f};
                box(px-.12f,py+.42f,pz-.08f,.27f,.10f,.21f,petal,false,7);box(px-.065f,py+.51f,pz-.04f,.15f,.07f,.12f,{1.f,.79f,.54f},false,7);
            }
            batch(first,2);first=start();
        }
        batch(first,2);
    }
    void cherry(float x,float z,float scale,int seed,bool floating=false,float base=0){
        float y=floating?base:ground(x,z);int first=start();WorldColor trunk{.39f,.24f,.23f};
        box(x-.375f*scale,y,z-.375f*scale,.75f*scale,4.5f*scale,.75f*scale,trunk,false,Bark);
        box(x-1.5f*scale,y+3.0f*scale,z-.375f*scale,2.25f*scale,.75f*scale,.75f*scale,trunk,false,Bark);
        box(x+.375f*scale,y+3.75f*scale,z-.375f*scale,1.5f*scale,.75f*scale,.75f*scale,trunk,false,Bark);
        box(x-1.5f*scale,y+3.75f*scale,z-.375f*scale,.75f*scale,.75f*scale,.75f*scale,trunk,false,Bark);batch(first);
        if(std::abs(x)<15&&std::abs(z)<16){
            // An occupied voxel canopy emits EXPOSED faces only, not overlapping
            // slab boxes. Finite cells produce an irregular, light-catching edge.
            first=start();int radius=3;float cell=.80f*scale;
            auto filled=[&](int a,int b,int c){if(b< -1||b>2)return false;int r=b==2?1:b==-1?2:radius;bool edge=std::abs(a)==r&&std::abs(c)==r;return std::abs(a)<=r&&std::abs(c)<=r&&(!edge||hash(a+seed,b,c)%3==0);};
            for(int a=-radius;a<=radius;a++)for(int b=-1;b<=2;b++)for(int c=-radius;c<=radius;c++)if(filled(a,b,c)){
                float xx=x+a*cell,yy=y+4.25f*scale+b*cell,zz=z+c*cell;unsigned h=hash(a+seed,b,c);WorldColor pink=h%3==0?WorldColor{.98f,.67f,.76f}:h%3==1?WorldColor{.88f,.43f,.62f}:WorldColor{.96f,.56f,.72f};
                if(!filled(a-1,b,c))quad({xx,yy,zz},{xx,yy+cell,zz},{xx,yy+cell,zz+cell},{xx,yy,zz+cell},pink,.78f,2);
                if(!filled(a+1,b,c))quad({xx+cell,yy,zz+cell},{xx+cell,yy+cell,zz+cell},{xx+cell,yy+cell,zz},{xx+cell,yy,zz},pink,.91f,2);
                if(!filled(a,b-1,c))quad({xx,yy,zz},{xx,yy,zz+cell},{xx+cell,yy,zz+cell},{xx+cell,yy,zz},pink,.66f,2);
                if(!filled(a,b+1,c))quad({xx,yy+cell,zz},{xx+cell,yy+cell,zz},{xx+cell,yy+cell,zz+cell},{xx,yy+cell,zz+cell},pink,1.10f,2);
                if(!filled(a,b,c-1))quad({xx,yy,zz},{xx+cell,yy,zz},{xx+cell,yy+cell,zz},{xx,yy+cell,zz},pink,.80f,2);
                if(!filled(a,b,c+1))quad({xx,yy,zz+cell},{xx,yy+cell,zz+cell},{xx+cell,yy+cell,zz+cell},{xx+cell,yy,zz+cell},pink,1.f,2);
            }
            batch(first,2);scene.trees++;return;
        }
        first=start();int clusters=scene.quality==0?6:scene.quality==1?11:16;
        for(int i=0;i<clusters;i++){
            float a=i*2.399963f+seed*.19f,r=std::sqrt(float(i)/clusters)*2.5f*scale;
            float cx=x+std::sin(a)*r,cz=z+std::cos(a)*r,cy=y+(4.4f+.25f*(i%3)-.16f*std::sqrt(float(i)))*scale;
            float size=(1.2f+.22f*(i%3))*scale;WorldColor pink=i%3==0?WorldColor{.95f,.58f,.69f}:i%3==1?WorldColor{.80f,.37f,.53f}:WorldColor{.98f,.72f,.79f};
            box(cx-size*.5f,cy,cz-size*.5f,size,size*.8f,size,pink,true,Blossom);
            box(cx-size*.32f,cy+size*.8f,cz-size*.32f,size*.64f,size*.5f,size*.64f,pink,true,Blossom);
        }
        batch(first,2);scene.trees++;
    }
    void greenTree(float x,float z,float size,int seed){
        float y=ground(x,z);int first=start();box(x,y,z,.75f*size,4.7f*size,.75f*size,wood,false,Bark);batch(first);
        first=start();WorldColor leaves=seed%2?WorldColor{.22f,.43f,.20f}:WorldColor{.32f,.49f,.20f};
        if(seed%3==0){for(int i=0;i<4;i++){float s=(3.f-.5f*i)*size;box(x+.375f*size-s*.5f,y+(2.8f+i)*size,z+.375f*size-s*.5f,s,size,s,leaves,true,Foliage);}}
        else{box(x-1.2f*size,y+3.f*size,z-1.2f*size,3.f*size,2.f*size,3.f*size,leaves,true,Foliage);box(x-.7f*size,y+5.f*size,z-.7f*size,2.f*size,size,2.f*size,leaves,true,Foliage);box(x-1.9f*size,y+3.f*size,z-.4f*size,size,size,1.5f*size,leaves,true,Foliage);}
        batch(first,2);scene.trees++;
    }
    void vine(float x,float y,float z,float length,int seed){
        int first=start(),count=std::max(1,int(length/.55f));for(int j=0;j<count;j++){float yy=y-j*.55f,xx=x+.08f*std::sin(seed+j);box(xx,yy,z,.075f,.58f,.075f,{.18f,.35f,.15f});box(xx-.14f,yy-.22f,z-.05f,.33f,.17f,.18f,j%3?meadow:WorldColor{.39f,.49f,.20f},true,3);}batch(first,2);
    }
    void garden(){
        // Main trees frame the overlook; the central valley stays open.
        cherry(-9.3f,-6.8f,1.18f,1);cherry(10.0f,-7.8f,1.14f,2);cherry(-8.6f,4.2f,1.1f,3);cherry(8.8f,5.5f,1.15f,4);
        int trees=scene.quality==0?22:scene.quality==1?42:62;
        const std::array<std::array<float,2>,14> groves{{{-19,-29},{-34,-44},{-24,-56},{-35,-70},{-47,-91},{-21,-101},{-61,-121},{22,-37},{39,-44},{47,-65},{31,-89},{42,-105},{67,-125},{17,-114}}};
        for(int i=0;i<trees;i++){
            auto anchor=groves[i%groves.size()];float ring=float(i/groves.size()),x=anchor[0]+ring*2.2f*std::sin(i*2.4f),z=anchor[1]+ring*2.2f*std::cos(i*2.4f);
            if(height(x,z)<-6.f||height(x,z)>35.f)continue;
            if(i%4==0)cherry(x,z,.65f+float(i%3)*.07f,i);else greenTree(x,z,.84f+float(i%4)*.10f,i);
        }
        for(int i=0;i<(scene.quality==0?6:scene.quality==1?12:20);i++){float side=i%2?-1.f:1.f,x=side*(52.f+float(i%5)*9.f),z=-117.f-float((i*13)%70);if(height(x,z)>36)continue;greenTree(x,z,.95f,i);}
        int first=start();for(int side:{-1,1})for(int j=0;j<4;j++){float x=side*(6.3f+.55f*j),z=-3.4f-.8f*j,y=height(x,z);box(x-.4f,y+.05f,z-.35f,.9f,.65f,.8f,{.23f,.43f,.23f},true,3);box(x-.25f,y+.7f,z-.2f,.6f,.3f,.5f,{.34f,.51f,.23f},true,3);}batch(first,2);
        first=start();int flowers=scene.quality==0?36:scene.quality==1?76:110;
        for(int i=0;i<flowers;i++){
            float side=i%2?-1.f:1.f,x=side*(6.2f+float((i*7)%43)*.075f),z=4.f-float((i*13)%94)*.15f,y=height(x,z);
            box(x,y,z,.0625f,.375f,.0625f,meadow);WorldColor petal=i%4==0?WorldColor{.96f,.74f,.34f}:i%3==0?WorldColor{.72f,.47f,.84f}:WorldColor{.98f,.57f,.74f};
            box(x-.125f,y+.3125f,z-.0625f,.3125f,.125f,.1875f,petal,false,Petal);box(x-.0625f,y+.3125f,z-.125f,.1875f,.125f,.3125f,petal,false,Petal);if(scene.quality>0)box(x+.22f,y,z+.25f,.0625f,.5f,.0625f,meadow);scene.flowers++;
        }
        batch(first,2);
    }
    void house(float x,float z,int variant){
        float y=std::max({ground(x,z),ground(x+5.6f,z),ground(x,z+5.f),ground(x+5.6f,z+5.f)}),h=variant==0?6.9f:3.7f;int first=start();WorldColor plaster{.73f,.64f,.48f},roof{.38f,.23f,.17f};
        box(x-.4f,y-.5f,z-.4f,6.4f,.7f,5.8f,rock,false,Cobble);box(x,y+.2f,z,5.6f,h,5.f,plaster,false,Plaster);
        for(int a=0;a<3;a++)for(int b=0;b<2;b++)box(x+a*2.6f,y+.2f,z+b*4.8f,.375f,h+.1f,.375f,darkWood,false,Bark);
        for(float floor:{2.1f,3.45f})box(x,y+floor,z+4.8f,5.6f,.18f,.23f,darkWood);
        for(int j=0;j<4;j++)box(x-.55f+j*.75f,y+h+.25f+j*.5f,z-.6f,6.7f-j*1.5f,.5f,6.2f,roof,false,Roof);
        box(x+4.4f,y+h+.2f,z+.6f,.75f,2.5f,.75f,rock,false,Cobble);
        box(x-.8f,y+.16f,z+5.f,7.2f,.2f,2.6f,wood);
        for(int i=0;i<7;i++)box(x-.65f+i*1.08f,y+.36f,z+7.4f,.1f,.90f,.1f,darkWood);
        box(x-.65f,y+1.20f,z+7.4f,6.6f,.12f,.12f,wood);box(x+2.25f,y+.2f,z+4.98f,1.f,2.6f,.06f,darkWood);
        for(float dx:{-.6f,5.7f}){box(x+dx,y-1.5f,z+6.5f,.18f,1.9f,.18f,darkWood);beam({x+dx,y+.1f,z+6.8f},{x+dx,y+2.1f,z+5.f},.12f,wood);}
        if(variant==0){box(x-.6f,y+3.5f,z+5,6.8f,.18f,1.4f,wood);for(int j=0;j<7;j++)box(x-.4f+j*1.0f,y+3.68f,z+6.2f,.1f,.85f,.1f,darkWood);box(x-.4f,y+4.46f,z+6.2f,6.2f,.12f,.12f,wood);}
        for(int floor=0;floor<(variant==0?2:1);floor++)for(float dx:{.8f,3.8f}){box(x+dx-.08f,y+1.08f+floor*3.2f,z+5.04f,.99f,1.60f,.08f,darkWood);box(x+dx+.35f,y+1.12f+floor*3.2f,z+5.18f,.0625f,1.5f,.0625f,wood);box(x+dx,y+1.85f+floor*3.2f,z+5.18f,.8f,.0625f,.0625f,wood);}
        box(x+2.3f,y+.25f,z+5.06f,.875f,2.5f,.0625f,wood,false,Plank);box(x+2.99f,y+1.35f,z+5.14f,.125f,.125f,.0625f,{.65f,.52f,.20f});
        // Small practical details: porch steps, window boxes and a log pile.
        for(int j=0;j<3;j++)box(x+1.9f,y-.15f-j*.25f,z+7.55f+j*.5f,1.7f,.25f,.5f,rock,false,Cobble);
        for(float dx:{.7f,3.7f})box(x+dx,y+.85f,z+5.2f,1.f,.25f,.5f,wood);
        if(variant==0)for(int j=0;j<3;j++)box(x+6.5f,y+.1f+j*.5f,z+1.f+j%2*.25f,.75f,.5f,1.5f,wood,false,Bark);
        if(scene.quality>0){beam({x+.25f,y+h-.1f,z+4.99f},{x+2.6f,y+h-2.f,z+4.99f},.12f,darkWood);beam({x+2.8f,y+h-2.f,z+4.99f},{x+5.1f,y+h-.1f,z+4.99f},.12f,darkWood);}
        batch(first);first=start();
        for(int floor=0;floor<(variant==0?2:1);floor++)for(float dx:{.8f,3.8f})box(x+dx,y+1.18f+floor*3.2f,z+5.13f,.82f,1.40f,.035f,{1.f,.68f,.27f});batch(first,3);
        lantern(x+.3f,y+1.15f,z+6.7f,.65f);lantern(x+5.f,y+1.15f,z+6.7f,.65f);scene.structures++;
        vine(x-.4f,y+3.4f,z+5.7f,2.8f,variant);if(scene.quality>0)vine(x+5.8f,y+3.4f,z+5.5f,3.3f,variant+1);
        if(variant%2==0)cherry(x-3,z+1,.75f,variant);
    }
    void settlement(){house(-24,-36,0);house(-26,-48,1);house(-35,-66,2);if(scene.quality==2)house(43,-49,3);}
    void paths(){
        int first=start();const std::array<std::array<float,2>,6> route{{{-9,-12},{-15,-19},{-19,-25},{-21,-30},{-24,-42},{-30,-56}}};
        for(size_t j=1;j<route.size();j++){
            auto a=route[j-1],b=route[j];int steps=int(std::max(std::abs(b[0]-a[0]),std::abs(b[1]-a[1])))+1;
            for(int k=0;k<steps;k++){float t=float(k)/steps,x=std::floor(a[0]+(b[0]-a[0])*t),z=std::floor(a[1]+(b[1]-a[1])*t),y=ground(x+.5f,z+.5f);box(x,y+.015f,z,1.5f,.0625f,1.f,{.56f,.43f,.27f},false,Path);}
        }
        // Small tilled plot beside the house, aligned with actual terrain cells.
        for(int row=0;row<4;row++)for(int col=0;col<3;col++){float x=-31.f+col,z=-39.f-row,y=ground(x+.5f,z+.5f);box(x,y+.025f,z,.9f,.0625f,.9f,{.30f,.20f,.12f},false,Dirt);if(scene.quality>0)for(int k=0;k<2;k++)box(x+.2f+k*.4f,y+.08f,z+.4f,.125f,.45f,.125f,{.48f,.57f,.19f},false,Foliage);}
        batch(first);
    }
    void bridge(){
        float z=-70.f,a=lakeCenter(z)-lakeWidth(z)-1.f,b=lakeCenter(z)+lakeWidth(z)+1.f,y0=height(a,z)+.35f,y1=height(b,z)+.35f;int n=scene.quality==0?12:18,first=start();
        auto deck=[&](float t){return std::floor((y0+(y1-y0)*t+1.2f*std::sin(t*3.14159265f))*2.f)*.5f;};
        for(int j=0;j<n;j++){float t=float(j)/n,tt=float(j+1)/n,x=a+(b-a)*t,xx=a+(b-a)*tt,y=deck(t),yy=deck(tt);
            box(x,y-.25f,z-1,xx-x,.25f,2.f,wood,false,Plank);
            if(j%2==0)for(int side:{-1,1}){box(x,y,z+side*.98f,.1875f,.9f,.1875f,darkWood);box(x,y+.75f,z+side*1.03f,xx-x,.125f,.125f,wood);box(x,y+.40f,z+side*1.03f,xx-x,.125f,.125f,wood);}
            if(j%4==0)for(int side:{-1,1})box(x,-7.6f,z+side*.76f,.24f,std::max(.2f,y+7.6f),.24f,darkWood);
        }
        batch(first);scene.structures++;for(float t:{.22f,.78f})lantern(a+(b-a)*t,deck(t)+.9f,z+1.f,.55f);
    }
    void curtain(float x,float z,float top,float bottom,float width){
        int first=start();quad({x,bottom,z},{x+width,bottom,z},{x+width,top,z},{x,top,z},{.34f,.66f,.77f});
        for(int j=0;j<3;j++){float xx=x+width*(.10f+j*.31f);quad({xx,bottom,z+.02f},{xx+.12f*width,bottom,z+.02f},{xx+.12f*width,top,z+.02f},{xx,top,z+.02f},{.72f,.85f,.88f});}
        batch(first,5);scene.waterfalls++;
    }
    void waterfall(){
        int first=start();box(25.9f,-7.8f,-60,1.2f,30,3.5f,rock);box(32.9f,-7.8f,-60,1.2f,30,3.5f,rock);
        box(27.1f,20.7f,-64,5.8f,.5f,5.f,meadow);
        for(int i=0;i<7;i++)box(24.7f+i*.25f,-6.f+i*3.8f,-59.3f,.6f,3.9f,.6f,i%2?rock:WorldColor{.31f,.40f,.31f});batch(first);
        first=start();quad({27.f,-7.f,-55.98f},{33.f,-7.f,-55.98f},{33.f,21.f,-55.98f},{27.f,21.f,-55.98f},{.39f,.66f,.74f});
        for(int i=0;i<3;i++)quad({27.3f+i*1.8f,-7.05f,-55.95f},{27.75f+i*1.8f,-7.05f,-55.95f},{27.75f+i*1.8f,21.f,-55.95f},{27.3f+i*1.8f,21.f,-55.95f},{.65f,.80f,.83f});
        for(int j=0;j<6;j++)box(27.f+j,-7.05f,-55.9f,1.f,.125f,.75f,{.62f,.80f,.84f});batch(first,5);scene.waterfalls=1;
        first=start();box(-28.2f,5.8f,-45.5f,5.2f,.45f,4,rock);batch(first);curtain(-27.2f,-41.48f,6.25f,-7.f,2.7f);
        for(int j=0;j<(scene.quality==0?2:5);j++)vine(25.3f+j*2.3f,17.f,-56.2f,4.f+j%3,j);
    }
    void portal(){
        float x=-20.f,z=-22.f,y=ground(x,z);int first=start();WorldColor obsidian{.13f,.10f,.20f};
        box(x,y,z,1.f,6.f,1.f,obsidian,false,Obsidian);box(x+4.f,y,z,1.f,6.f,1.f,obsidian,false,Obsidian);box(x+1,y+5.f,z,3.f,1.f,1.f,obsidian,false,Obsidian);box(x,y,z,5.f,1.f,1.f,obsidian,false,Obsidian);
        for(int i=0;i<7;i++)box(x-1.f+i,y-.25f,z+1.f,1.f,.25f,3.f,rock,false,Cobble);batch(first);
        first=start();for(int side:{0,1})for(int j=0;j<4;j++)box(x+.15f+side*3.9f,y+.75f+j*1.05f,z+1.01f,.55f,.18f,.06f,{.42f,.22f,.58f});batch(first,4);
        first=start();quad({x+1,y+1.f,z+.96f},{x+4.f,y+1.f,z+.96f},{x+4.f,y+5.f,z+.96f},{x+1,y+5.f,z+.96f},{.49f,.20f,.73f});batch(first,4);scene.structures++;
        vine(x-.25f,y+4.5f,z+1.f,3.2f,4);
    }
    void islands(){
        int count=scene.quality==0?1:scene.quality==1?2:3;
        for(int i=0;i<count;i++){
            float x=i==0?82.f:i==1?-43.f:13.f,z=i==0?-130.f:-128.f-i*24.f,y=i==0?48.f:38.f+i*10.f,r=i==0?9.2f:5.7f;int first=start();
            for(int j=0;j<6;j++){float half=r-j*r*.14f;box(x-half,y-j*2.1f,z-half*.70f,2*half,2.1f,half*1.4f,rock,true);}
            box(x-r,y+2.1f,z-r*.7f,2*r,.5f,1.4f*r,meadow,true);batch(first);cherry(x-3,z,.75f,2+i,true,y+2.6f);
            if(i==0){first=start();box(x+1.5f,y+2.6f,z-1.f,3.8f,9.6f,3.8f,rock);for(int j=0;j<3;j++)box(x+1.1f-j*.18f,y+12.2f+j*.6f,z-1.4f-j*.18f,4.6f+j*.36f,.6f,4.6f+j*.36f,darkWood);
                for(int side:{0,1})box(x+1.3f+side*3.8f,y+2.6f,z-1.2f,.3f,11.f,.3f,{.50f,.47f,.55f});batch(first);
                first=start();for(int j=0;j<2;j++)box(x+2.7f,y+4.f+j*4.f,z+2.85f,1.3f,2.5f,.06f,{.70f,.31f,.96f});box(x+2.7f,y+14.f,z+.1f,1.2f,2.8f,1.2f,{.64f,.25f,.91f},true);batch(first,4);
                curtain(x+5.5f,z+5.5f,y+2.6f,y-23.f,2.3f);vine(x-6.f,y+2.3f,z+4.f,8.f,2);
            }
            scene.structures++;
        }
    }
    void lake(){
        int first=start();
        for(int z=-86;z<-10;z++){int center=int(std::floor(lakeCenter(float(z)))),width=int(std::floor(lakeWidth(float(z))));float a=float(center-width),b=float(center+width);
            quad({a,-7.f,float(z)},{b,-7.f,float(z)},{b,-7.f,float(z+1)},{a,-7.f,float(z+1)},water);
        }
        // Waterfall run-out joins the main lake in the distance.
        quad({13,-7.f,-63},{35,-7.f,-63},{35,-7.f,-51},{13,-7.f,-51},water);scene.waterCount=start()-first;
    }
    void clouds(){
        scene.cloudFirst=start();int count=scene.quality==0?12:scene.quality==1?20:28;
        for(int i=0;i<count;i++){
            float x=-160.f+float((i*67)%330),z=-38.f-float((i*37)%210),y=28.f+float(i%5)*7.5f;
            WorldColor c=i%2?WorldColor{.96f,.77f,.74f}:WorldColor{.88f,.75f,.82f};
            box(x,y,z,14.f+float(i%3)*4,1.35f,6.5f,c,true);box(x+3.f,y+1.35f,z+1,10,1.4f,5,c,true);
        }
        scene.cloudCount=start()-scene.cloudFirst;
    }
    void group(){
        std::map<std::tuple<int,int,int,int>,std::vector<EnvironmentBatch>> cells;
        for(auto b:scene.batches){float distance=std::hypot(b.x,b.z);int cell=distance>352?256:distance>180?128:64;cells[{b.motion,cell,int(std::floor(b.x/cell)),int(std::floor(b.z/cell))}].push_back(b);}
        std::vector<float> input=std::move(scene.vertices);scene.vertices.reserve(input.size());scene.vertices.insert(scene.vertices.end(),input.begin(),input.begin()+scene.skyCount*6);scene.batches.clear();
        for(const auto& cell:cells){int first=start();for(auto b:cell.second)scene.vertices.insert(scene.vertices.end(),input.begin()+b.first*6,input.begin()+(b.first+b.count)*6);batch(first,std::get<0>(cell.first));}
        scene.vertices.insert(scene.vertices.end(),input.begin()+(scene.skyCount+scene.landCount)*6,input.end());
    }
public:
    Environment build(int quality,int distance){
        scene.quality=std::clamp(quality,0,2);scene.distance=std::clamp(distance,0,3);
        scene.visibleMeters=std::array<float,4>{192,320,512,768}[scene.distance];scene.farPlane=scene.visibleMeters*1.8f;
        // Layered haze begins at the far ridges, independent of the far terrain ring.
        scene.fogStart=70.f;scene.fogEnd=std::min(350.f,scene.visibleMeters*.92f);
        sky();terrain();platform();garden();settlement();paths();bridge();waterfall();portal();islands();scene.landCount=start()-scene.skyCount;lake();clouds();group();return std::move(scene);
    }
};
inline Environment buildEnchantedValley(int quality,int distance){return EnchantedValley().build(quality,distance);}

// Bounded home-only effects. Existing runtime loading-panel particles are separate.
inline void enchantedValleyParticles(std::vector<float>& out,int quality,float time,bool focused){
    if(!focused)return;quality=std::clamp(quality,0,2);int petals=quality==0?8:quality==1?18:28,magic=quality==0?3:quality==1?6:10;
    out.reserve(out.size()+(petals+magic)*6);
    auto add=[&](float x,float y,float z,float r,float g,float b){float p[]={x,y,z,r,g,b};out.insert(out.end(),p,p+6);};
    for(int i=0;i<petals;i++){
        float phase=i*2.399963f,fall=std::fmod(time*.16f+i*.431f,6.f),side=i%2?-1.f:1.f;
        add(side*(5.7f+1.7f*std::sin(phase))+.35f*std::sin(time*.19f+phase),3.9f-fall,-5.5f-float((i*7)%15),.98f,.60f,.76f);
    }
    for(int i=0;i<magic;i++){float phase=i*2.718f;add(5.f*std::sin(phase),-.8f+.5f*std::sin(time*.23f+phase),-5.f-float((i*11)%12),.67f,.37f,.94f);}
}
}
