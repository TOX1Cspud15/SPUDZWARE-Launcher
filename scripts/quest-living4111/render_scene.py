"""Render shipped geometry, panorama and GLSL on real host GLES. Not a headset/FPS test."""
from pathlib import Path
import json,re,struct,hashlib
root=Path(__file__).resolve().parents[2];report=root/'Reports/quest-living4111';geometry=root/'Reports/time4102'
header=(root/'native/quest/src/main/cpp/vr_valley_shaders.h').read_text(encoding='utf-8')
sources=re.findall(r'R"SPUDZ\((.*?)\)SPUDZ"',header,re.S);assert len(sources)==4
for name,source in zip(['home.vert','legacy.vert','home.frag','legacy.frag'],sources):(report/name).write_text(source,encoding='utf-8')
panoramaSources=re.findall(r'R"SPW\((.*?)\)SPW"',(root/'native/quest/src/main/cpp/vr_panorama_shaders.h').read_text(encoding='utf-8'),re.S);assert len(panoramaSources)==2
# Reuse the existing low-level EGL/ANGLE validation harness and exact geometry.
# Stop before its old test driver; this driver supplies the new production shader.
original=root/'scripts/time4102/render_gles.py';prefix=original.read_text(encoding='utf-8').split('results=[]',1)[0]
assert "D=R/'Reports/time4102'" in prefix
prefix=prefix.replace("D=R/'Reports/time4102'","D=R/'Reports/quest-living4111'")
exec(compile(prefix,str(original),'exec'),globals())
background=program(*panoramaSources)
genTextures=gl('GenTextures',None,[i,C.POINTER(u)]);bindTexture=gl('BindTexture',None,[u,u])
texImage=gl('TexImage2D',None,[u,i,i,i,i,i,u,u,ptr]);texParameter=gl('TexParameteri',None,[u,u,i]);mipmap=gl('GenerateMipmap',None,[u]);activeTexture=gl('ActiveTexture',None,[u]);uniformInt=gl('Uniform1i',None,[i,i])
blendFunc=gl('BlendFunc',None,[u,u])
raw=(root/'native/quest/src/main/assets/quest-home/enchanted_valley4111.rgba').read_bytes();magic,width,height=struct.unpack('<8sII',raw[:16]);assert magic==b'SPWPN01\0' and width==height*2
texture=u();genTextures(1,C.byref(texture));activeTexture(0x84C0);bindTexture(0x0DE1,texture)
texParameter(0x0DE1,0x2802,0x2901);texParameter(0x0DE1,0x2803,0x812F);texParameter(0x0DE1,0x2801,0x2703);texParameter(0x0DE1,0x2800,0x2601)
imageBytes=C.create_string_buffer(raw[16:]);texImage(0x0DE1,0,0x8058,width,height,0,0x1908,0x1401,imageBytes);mipmap(0x0DE1);assert geterror()==0
e=json.loads((geometry/'quality1.json').read_text());scene,sceneBuffer=mesh((geometry/'quality1.bin').read_bytes());particles,particleBuffer=mesh((geometry/'particles1.bin').read_bytes())
pixels=(C.c_ubyte*(W*H*4))()
def shot():
    finish();read(0,0,W,H,0x1908,0x1401,pixels)
    assert geterror()==0
    return Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
def drawScene(clock=42,preset=1,yaw=0,pitch=0,eye=0,terrain=True,loading=False):
    m=vp(e['farPlane'],yaw,eye,pitch)
    viewport(0,0,W,H);disable(0x0BE2);disable(0x0B71);clearColor(.1,.1,.15,1);clear(0x4000|0x0100);bindvao(scene)
    use(background);activeTexture(0x84C0);bindTexture(0x0DE1,texture)
    uniformInt(loc(background,b'panorama'),0);matrix4(loc(background,b'vp'),1,0,(f*16)(*m));uniform3(loc(background,b'eye'),eye,0,0)
    uniform1(loc(background,b'clock'),clock);uniform1(loc(background,b'timePreset'),preset);draw(4,0,e['skyCount'])
    if terrain:
        use(home);matrix4(loc(home,b'vp'),1,0,(f*16)(*m));uniform3(loc(home,b'eye'),eye,0,0)
        for name,value in [('homeScene',0 if loading else 1),('timePreset',preset),('effectQuality',1),('fogStart',e['fogStart']),('fogEnd',e['fogEnd']),('clock',clock),('fogAmount',1),('water',0),('blockDetail',1)]:uniform(name,value)
        enable(0x0B71)
        for first,count,motion,*rest in e['batches']:
            if visible([first,count,motion,*rest],m):uniform('motion',motion);draw(4,first,count)
        uniform('motion',0);uniform('blockDetail',0);uniform('water',1);draw(4,e['skyCount']+e['landCount'],e['waterCount']);uniform('water',0);uniform('motion',1);draw(4,e['cloudFirst'],e['cloudCount']);uniform('motion',0)
        bindvao(particles);draw(0,0,24)
    return m
def difference(a,b):return sum(ImageStat.Stat(ImageChops.difference(a.convert('RGB'),b.convert('RGB'))).mean)/3
checks={}
try:
    drawScene(terrain=False,eye=-.032);leftSky=shot();drawScene(terrain=False,eye=.032);rightSky=shot()
    checks['distantSkyMeanStereoDifference']=round(difference(leftSky,rightSky),5);assert difference(leftSky,rightSky)<.25,'Sky must not swim with eye translation'
    drawScene(eye=-.032);left=shot();left.save(report/'STEREO-LEFT.png');drawScene(eye=.032);right=shot();right.save(report/'STEREO-RIGHT.png')
    checks['realForegroundMeanStereoDifference']=round(difference(left,right),4);assert difference(left,right)>.1,'Foreground must retain stereo parallax'
    drawScene(terrain=False,yaw=179.999);seamA=shot();drawScene(terrain=False,yaw=-179.999);seamB=shot();seamA.save(report/'PANORAMA-BACK-SEAM.png')
    checks['backSeamMeanDifference']=round(difference(seamA,seamB),5);assert difference(seamA,seamB)<1.0,'Longitude wrap must be continuous'
    drawScene(terrain=False,clock=0);a=shot();drawScene(terrain=False,clock=35);b=shot()
    checks['cloudAnimationChangesSky']=difference(a,b)>.01;assert checks['cloudAnimationChangesSky']
    checks['horizonStaysFixedDuringSkyAnimation']=difference(a.crop((0,H//2,W,H)),b.crop((0,H//2,W,H)))<.01;assert checks['horizonStaysFixedDuringSkyAnimation']
    for yaw,name in [(0,'FRONT'),(-55,'LEFT'),(55,'RIGHT'),(180,'BACK')]:
        drawScene(yaw=yaw);shot().save(report/('ENVIRONMENT-'+name+'.png'))
    presets={}
    for preset,name in enumerate(['DAY','SUNSET','NIGHT']):
        drawScene(preset=preset);presets[name]=shot();presets[name].save(report/('ENVIRONMENT-'+name+'.png'))
    checks['nightDarkerThanSunset']=sum(ImageStat.Stat(presets['NIGHT'].convert('RGB')).mean)<sum(ImageStat.Stat(presets['SUNSET'].convert('RGB')).mean)*.65;assert checks['nightDarkerThanSunset']
    drawScene(loading=True);shot().save(report/'LOADING-ENVIRONMENT.png');checks['retainedLoadingSceneRenders']=True
    for pitch in [75,-40]:drawScene(pitch=pitch);shot().save(report/('LOOK-'+('UP' if pitch>0 else 'DOWN')+'.png'))
    # Overlay the actual production Canvas UI fixture on the same plane as the
    # existing OpenXR quad. This preview is explicitly host-rendered, not Quest capture.
    panelFixture=report/'HOME_PANEL.png'
    if not panelFixture.is_file():panelFixture=geometry/'HOME_PANEL.png'
    checks['uiFixture']=str(panelFixture.relative_to(root))
    ui=Image.open(panelFixture).convert('RGBA');uiTexture=u();genTextures(1,C.byref(uiTexture));bindTexture(0x0DE1,uiTexture)
    texParameter(0x0DE1,0x2801,0x2601);texParameter(0x0DE1,0x2800,0x2601);texParameter(0x0DE1,0x2802,0x812F);texParameter(0x0DE1,0x2803,0x812F)
    uiBytes=C.create_string_buffer(ui.tobytes());texImage(0x0DE1,0,0x8058,ui.width,ui.height,0,0x1908,0x1401,uiBytes)
    quadProgram=program('#version 300 es\nlayout(location=0) in vec3 p;layout(location=1) in vec3 color;uniform mat4 vp;out vec2 uv;void main(){uv=color.xy;gl_Position=vp*vec4(p,1.);}',
        '#version 300 es\nprecision highp float;in vec2 uv;uniform sampler2D panel;out vec4 outColor;void main(){outColor=texture(panel,uv);}')
    vertices=[]
    for x,y,s,t in [(-1.4,-.7875,0,1),(1.4,-.7875,1,1),(1.4,.7875,1,0),(-1.4,-.7875,0,1),(1.4,.7875,1,0),(-1.4,.7875,0,0)]:vertices.extend([x,y,-2.4,s,t,0])
    quad,quadBuffer=mesh(struct.pack('<'+'f'*len(vertices),*vertices))
    m=drawScene();use(quadProgram);matrix4(loc(quadProgram,b'vp'),1,0,(f*16)(*m));activeTexture(0x84C0);bindTexture(0x0DE1,uiTexture);uniformInt(loc(quadProgram,b'panel'),0)
    bindvao(quad);disable(0x0B71);enable(0x0BE2);blendFunc(0x0302,0x0303);draw(4,0,6);shot().save(report/'LAUNCHER-HOST-PREVIEW.png');disable(0x0BE2)
    checks.update(shadersCompiledAndLinked=True,glErrors=0,textureSize=[width,height],baseTextureBytes=width*height*4,
        liveSceneUsesExistingGeometryAndShaders=True,scope='Host GLES and UI fixtures only. Quest stereo visibility, comfort and FPS still require headset testing.')
    info.update(checks=checks)
    (report/'GLES-CHECKS.json').write_text(json.dumps(info,indent=2)+'\n',encoding='utf-8');print(json.dumps(checks),flush=True)
finally:
    em(display,None,None,None);destroy(display,context);ds(display,surface);terminate(display)
