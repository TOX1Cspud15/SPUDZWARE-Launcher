#version 300 es
precision highp float;
precision highp int;
in vec3 color;
in float fogDistance;
in vec3 world;
in vec3 textureWorld;
flat in float surface;
in float nightWarmth;
uniform vec3 eye;
uniform float fogAmount;
uniform float fogStart;
uniform float fogEnd;
uniform float water;
uniform float blockDetail;
uniform float motion;
uniform float clock;
uniform float homeScene;
uniform float effectQuality;
uniform float timePreset;
out vec4 outputColor;
// The generator inserts the exact original loading-panel fragment body here.
void legacyPanel();
uint bits(ivec2 p){uint h=uint(p.x)*0x8da6b343u^uint(p.y)*0xd8163841u;h^=h>>13;h*=0x85ebca6bu;return h^(h>>16);}
float texel(vec2 p,float scale){return float(bits(ivec2(floor(p*scale)))&65535u)/65535.;}
vec3 material(vec3 base,vec2 uv,vec3 normal){
    // Original sixteen-pixel-per-block motifs, not copied game textures. World
    // alignment makes a coarse LOD face still read as individual voxel blocks.
    vec2 tile=fract(uv),pixel=floor(tile*16.);
    float n=texel(uv,16.),fleck=texel(uv,4.);
    float detail=1.-smoothstep(.035,.18,max(fwidth(uv.x),fwidth(uv.y)));
    float motif=1.;vec3 tint=base;
    if(surface<1.5){
        float row=floor(pixel.y/4.),edge=mod(pixel.y,4.);
        float end=mod(pixel.x+mod(row,2.)*8.,16.);
        float grain=texel(vec2(floor(uv.x*4.),floor(uv.y*16.)),1.);
        motif=.86+.18*grain+.08*n;
        if(edge<1.)motif*=.69;
        if(edge>2.5)motif*=1.09;
        if(end<1.)motif*=.77;
        if(end>1.&&end<3.&&edge>1.&&edge<3.)motif*=.78;
    }else if(surface<3.5){
        motif=.72+.35*step(.38,fleck)+.10*n;
        if(n>.88&&fleck>.55)tint+=vec3(.10,.085,.055);
        // Only the existing foliage batch can cut out; LOW remains opaque.
        if(effectQuality>.5&&motion>1.5&&motion<2.5&&detail>.45&&fleck<.17&&n<.33)discard;
    }else if(surface<4.5){
        vec2 cell=uv*3.;cell.x+=mod(floor(cell.y),2.)*.5;
        vec2 rock=min(fract(cell),1.-fract(cell));float chip=texel(floor(cell),1.);
        motif=.83+.22*chip+.11*n;
        if(min(rock.x,rock.y)<.08)motif*=.65;
        else if(rock.y>.32)motif*=1.09;
    }else if(surface<5.5){motif=.94+.09*step(.65,fleck)+.025*n;
    }else if(surface<6.5){motif=.72+.36*fleck+.14*n;tint+=vec3(.035,.016,.001)*step(.93,n);
    }else if(surface<7.5){motif=.92+.10*n;
    }else if(surface<8.5){motif=.79+.23*fleck+.15*n;tint+=vec3(.045,.045,0.)*step(.83,fleck);
    }else if(surface<9.5){
        float fringe=.75+floor(texel(vec2(floor(uv.x*8.),0.),1.)*3.)/16.;
        if(tile.y>fringe)tint=base*vec3(.85,1.75,.65);
        motif=.78+.26*fleck+.13*n;
    }else if(surface<10.5){
        if(abs(normal.y)>.5){
            float ring=floor(max(abs(pixel.x-7.5),abs(pixel.y-7.5)));
            motif=mod(ring,3.)<1.?.62:.97;tint*=vec3(1.25,1.16,.92);
        }else{
            float groove=texel(vec2(floor(uv.x*8.),floor(uv.y*2.)),1.);
            motif=.67+.35*step(.30,groove)+.13*n;
            if(mod(pixel.x,4.)<1.)motif*=.83;
        }
    }else if(surface<11.5){motif=.94+.05*fleck+.045*n;
    }else if(surface<12.5){motif=.88+.12*fleck+.08*n;
    }else if(surface<13.5){motif=.77+.23*fleck+.13*n;tint*=vec3(1.03,.97,.85);
    }else if(surface<14.5){
        float row=floor(pixel.y/4.),joint=mod(pixel.x+mod(row,2.)*8.,16.);
        motif=.85+.16*fleck+.07*n;
        if(mod(pixel.y,4.)<1.||joint<1.)motif*=.66;
    }else if(surface<15.5){motif=.68+.32*step(.42,fleck)+.09*n;tint+=vec3(.025,.007,.05)*step(.75,fleck);
    }else{
        motif=.84+.20*fleck+.10*n;
        // Sparse angular mineral chips, not a regular brick wall on the peaks.
        if(n>.94)tint+=vec3(.06,.055,.05);
        if(n<.045)motif*=.83;
    }
    return mix(base,tint*motif,detail);
}
vec3 presetSky(){
    vec3 direction=normalize(world);float up=clamp(direction.y,0.,1.);
    bool orb=world.z> -142.1&&world.z< -141.5&&world.x>=56.&&world.x<=70.&&world.y>=57.&&world.y<=71.;
    if(timePreset<.5){
        if(orb)return vec3(1.,.98,.79);
        return mix(vec3(.68,.84,.96),vec3(.20,.48,.83),sqrt(up));
    }
    if(orb){float crater=texel((world.xy-vec2(56.,57.))/14.,8.);return mix(vec3(.65,.72,.84),vec3(.88,.93,1.),step(.34,crater));}
    vec3 sky=mix(vec3(.095,.105,.19),vec3(.014,.024,.07),sqrt(up));
    if(direction.y>.08){
        vec2 cell=direction.xz/(direction.y+.35)*105.;vec2 center=abs(fract(cell)-.5);
        float size=max(.065,max(fwidth(cell.x),fwidth(cell.y))*.45);
        float star=step(.994,texel(floor(cell),1.))*(1.-smoothstep(size*.45,size,max(center.x,center.y)));
        star*=1.-smoothstep(.65,1.25,max(fwidth(cell.x),fwidth(cell.y)));
        sky+=vec3(.65,.72,.85)*star;
    }
    return sky;
}
void main(){
    if(homeScene<.5){legacyPanel();return;}
    float fog=fogAmount*smoothstep(fogStart,fogEnd,fogDistance);
    vec3 shade=color;
    if(water>.5){
        vec2 pixel=floor(world.xz*16.)/16.;float tick=floor(clock*6.)/6.;
        float ripple=texel(pixel+vec2(tick*.0625,-tick*.125),8.);
        shade=mix(vec3(.055,.25,.46),vec3(.12,.36,.53),.35+.30*ripple);
        if(effectQuality>.5){
            float lane=clamp(1.-abs(world.x-10.-sin(world.z*.11)*3.)*.08,0.,1.);
            lane*=lane;lane*=lane;
            float detail=1.-smoothstep(.05,.25,length(fwidth(world.xz)));
            shade+=vec3(.10,.08,.06)*lane*step(.97,ripple)*detail;
        }
    }else if(blockDetail>.5){
        if(motion>2.5&&motion<3.5){
            shade=color*(.97+.03*sin(clock*1.1+world.x*.7));
            shade+=vec3(.07,.025,.003)*(.5+.5*sin(world.y*5.));
        }else if(motion>3.5&&motion<4.5){
            float swirl=.5+.25*sin(world.y*4.+sin(world.x*3.+clock*.18))+.25*sin(world.x*7.-clock*.38);
            shade=mix(vec3(.20,.035,.34),vec3(.83,.43,.98),swirl);
            shade+=vec3(.16,.08,.19)*step(.98,texel(world.xy+vec2(0.,clock*.08),12.));
        }else if(motion>4.5&&motion<5.5){
            float flow=texel(vec2(floor(world.x*4.)*.25,world.y+floor(clock*8.)*.25),4.);
            shade=mix(color*.82,vec3(.82,.91,.94),.18+.32*step(.72,flow));
        }else{
            vec3 normal=normalize(cross(dFdx(world),dFdy(world)));
            if(dot(normal,eye-world)<0.)normal=-normal;
            vec3 n=abs(normal);vec2 uv=n.y>.5?textureWorld.xz:n.x>n.z?textureWorld.zy:textureWorld.xy;
            if(surface<1.5&&n.y>.5)uv=textureWorld.zx;
            shade=material(color,uv,normal);
            float sun=max(0.,dot(normal,normalize(vec3(.48,.83,.28))));
            shade*=.72+.28*sun;
            shade+=vec3(.055,.022,.004)*sun;
        }
    }else if(fogAmount<.5&&fogDistance>80.){
        if(timePreset<.5||timePreset>1.5)shade=presetSky();
        else{float halo=pow(max(0.,dot(normalize(world),normalize(vec3(63.,64.,-142.)))),24.);shade=mix(shade,vec3(1.,.81,.62),halo*.58);}
    }
    vec3 haze=mix(vec3(.66,.64,.78),vec3(.94,.74,.66),clamp(world.x/max(1.,-world.z)*.5+.38,0.,1.));
    if(timePreset<.5){
        haze=vec3(.68,.81,.91);
        if(motion>.5&&motion<1.5)shade=mix(shade,vec3(.95,.97,1.),.80);
    }else if(timePreset>1.5){
        haze=mix(vec3(.055,.08,.15),vec3(.12,.09,.18),clamp(world.x/max(1.,-world.z)*.5+.38,0.,1.));
        if(water>.5)shade*=vec3(.20,.29,.48);
        else if(blockDetail>.5){
            if(motion>2.5&&motion<3.5)shade=min(vec3(1.),shade*1.12); // opaque emissive lanterns/windows
            else if(motion>3.5&&motion<4.5)shade*=1.04; // portal glow
            else shade=shade*vec3(.24,.32,.52)+nightWarmth*vec3(.48,.24,.075)*(color+.22);
        }else if(motion>.5&&motion<1.5)shade=shade*vec3(.14,.17,.25)+vec3(.015,.02,.045);
        else if(fogAmount>.5)shade*=vec3(.75,.70,.95); // existing bounded petals
    }
    outputColor=vec4(mix(shade,haze,fog*.62),1.0);
}
