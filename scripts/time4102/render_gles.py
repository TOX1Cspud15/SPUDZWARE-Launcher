"""Render actual production geometry/GLSL through offscreen SDK ANGLE GLES3.
This validates desktop GLES output only, never Quest compositor visibility/FPS.
"""
from pathlib import Path
import ctypes as C,json,math,os,time,statistics,sys,re,struct
from PIL import Image,ImageChops,ImageStat
R=Path(__file__).resolve().parents[2];D=R/'Reports/time4102'
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/emulator')
handles=[os.add_dll_directory(str(sdk/'lib64')),os.add_dll_directory(str(sdk/'lib64/gles_angle'))]
egl=C.WinDLL(str(sdk/'lib64/gles_angle/libEGL.dll'));gles=C.WinDLL(str(sdk/'lib64/gles_angle/libGLESv2.dll'))
ptr=C.c_void_p;u=C.c_uint;i=C.c_int;f=C.c_float
def bind(dll,name,result,args):
 fn=getattr(dll,name);fn.restype=result;fn.argtypes=args;return fn
ed=bind(egl,'eglGetDisplay',ptr,[ptr]);ei=bind(egl,'eglInitialize',u,[ptr,C.POINTER(i),C.POINTER(i)])
ec=bind(egl,'eglChooseConfig',u,[ptr,C.POINTER(i),C.POINTER(ptr),i,C.POINTER(i)])
ep=bind(egl,'eglCreatePbufferSurface',ptr,[ptr,ptr,C.POINTER(i)]);ect=bind(egl,'eglCreateContext',ptr,[ptr,ptr,ptr,C.POINTER(i)])
em=bind(egl,'eglMakeCurrent',u,[ptr,ptr,ptr,ptr]);error=bind(egl,'eglGetError',u,[])
destroy=bind(egl,'eglDestroyContext',u,[ptr,ptr]);ds=bind(egl,'eglDestroySurface',u,[ptr,ptr]);terminate=bind(egl,'eglTerminate',u,[ptr])
display=ed(None);a=i();b=i();assert ei(display,C.byref(a),C.byref(b)),hex(error())
config=ptr();count=i();attrs=(i*15)(0x3033,1,0x3040,0x40,0x3024,8,0x3023,8,0x3022,8,0x3021,8,0x3025,24,0x3038)
assert ec(display,attrs,C.byref(config),1,C.byref(count)) and count.value,hex(error())
W,H=1280,720;surface=ep(display,config,(i*5)(0x3057,W,0x3056,H,0x3038));context=ect(display,config,None,(i*3)(0x3098,3,0x3038))
assert surface and context and em(display,surface,surface,context),hex(error())
def gl(name,result,args):return bind(gles,'gl'+name,result,args)
string=gl('GetString',C.c_char_p,[u]);geterror=gl('GetError',u,[])
info=dict(vendor=string(0x1F00).decode(),renderer=string(0x1F01).decode(),version=string(0x1F02).decode(),size=[W,H],scope='Offscreen Windows GLES validation, not Quest performance/visibility')
print(json.dumps(info),flush=True)
createShader=gl('CreateShader',u,[u]);source=gl('ShaderSource',None,[u,i,C.POINTER(C.c_char_p),C.POINTER(i)]);compileShader=gl('CompileShader',None,[u]);shaderiv=gl('GetShaderiv',None,[u,u,C.POINTER(i)]);shaderlog=gl('GetShaderInfoLog',None,[u,i,C.POINTER(i),C.c_char_p])
createProgram=gl('CreateProgram',u,[]);attach=gl('AttachShader',None,[u,u]);link=gl('LinkProgram',None,[u]);programiv=gl('GetProgramiv',None,[u,u,C.POINTER(i)]);programlog=gl('GetProgramInfoLog',None,[u,i,C.POINTER(i),C.c_char_p]);use=gl('UseProgram',None,[u])
deleteShader=gl('DeleteShader',None,[u]);deleteProgram=gl('DeleteProgram',None,[u])
def program(vs,fs):
 stages=[]
 for typ,text in [(0x8B31,vs),(0x8B30,fs)]:
  s=createShader(typ);data=C.c_char_p(text.encode());source(s,1,C.byref(data),None);compileShader(s);status=i();shaderiv(s,0x8B81,C.byref(status))
  if not status.value:
   log=C.create_string_buffer(32768);shaderlog(s,len(log),None,log);raise RuntimeError(log.value.decode())
  stages.append(s)
 p=createProgram()
 for s in stages:attach(p,s)
 link(p);status=i();programiv(p,0x8B82,C.byref(status))
 if not status.value:
  log=C.create_string_buffer(32768);programlog(p,len(log),None,log);raise RuntimeError(log.value.decode())
 for s in stages:deleteShader(s)
 return p
home=program((D/'home.vert').read_text(),(D/'home.frag').read_text());legacy=program((D/'legacy.vert').read_text(),(D/'legacy.frag').read_text())
info['legacyAndHomeProgramsCompiledAndLinked']=True
vao=gl('GenVertexArrays',None,[i,C.POINTER(u)]);bindvao=gl('BindVertexArray',None,[u]);gen=gl('GenBuffers',None,[i,C.POINTER(u)]);buf=gl('BindBuffer',None,[u,u]);data=gl('BufferData',None,[u,C.c_ssize_t,ptr,u]);attrib=gl('VertexAttribPointer',None,[u,i,u,u,i,ptr]);enableAttrib=gl('EnableVertexAttribArray',None,[u])
draw=gl('DrawArrays',None,[u,i,i]);enable=gl('Enable',None,[u]);disable=gl('Disable',None,[u]);clearColor=gl('ClearColor',None,[f,f,f,f]);clear=gl('Clear',None,[u]);viewport=gl('Viewport',None,[i,i,i,i]);read=gl('ReadPixels',None,[i,i,i,i,u,u,ptr]);finish=gl('Finish',None,[])
loc=gl('GetUniformLocation',i,[u,C.c_char_p]);uniform1=gl('Uniform1f',None,[i,f]);uniform3=gl('Uniform3f',None,[i,f,f,f]);matrix4=gl('UniformMatrix4fv',None,[i,i,u,C.POINTER(f)])
def uniform(name,value):uniform1(loc(home,name.encode()),value)
def mesh(binary):
 v=u();vbo=u();vao(1,C.byref(v));bindvao(v);gen(1,C.byref(vbo));buf(0x8892,vbo);content=C.create_string_buffer(binary);data(0x8892,len(binary),content,0x88E4)
 for n in [0,1]:enableAttrib(n);attrib(n,3,0x1406,0,24,ptr(n*12))
 return v.value,vbo.value
def vp(far,yaw=0,eye=0,pitch=0):
 near=.08;proj=[0.]*16;proj[0]=1080/W;proj[5]=1080/H;proj[10]=-(far+near)/(far-near);proj[11]=-1;proj[14]=-2*far*near/(far-near)
 a=math.radians(yaw);c=math.cos(a);s=math.sin(a)
 view=[c,0,-s,0, 0,1,0,0, s,0,c,0, -eye*c,0,eye*s,1]
 if pitch:
  a=math.radians(pitch);c=math.cos(a);s=math.sin(a);rot=[1,0,0,0,0,c,s,0,0,-s,c,0,0,0,0,1]
  view=[sum(rot[k*4+r]*view[col*4+k] for k in range(4)) for col in range(4) for r in range(4)]
 return [sum(proj[k*4+r]*view[col*4+k] for k in range(4)) for col in range(4) for r in range(4)]
def visible(b,m):
 first,count,motion,x,y,z,radius=b
 for axis in range(3):
  for sign in [-1,1]:
   a=m[3]+sign*m[axis];c=m[7]+sign*m[4+axis];d=m[11]+sign*m[8+axis];e=m[15]+sign*m[12+axis]
   if a*x+c*y+d*z+e < -radius*math.sqrt(a*a+c*c+d*d):return False
 return True
results=[]
try:
 for quality in range(3):
  e=json.loads((D/f'quality{quality}.json').read_text());v,vbo=mesh((D/f'quality{quality}.bin').read_bytes());points,pbo=mesh((D/f'particles{quality}.bin').read_bytes());use(home)
  m=vp(e['farPlane']);location=loc(home,b'vp');matrix4(location,1,0,(f*16)(*m));uniform3(loc(home,b'eye'),0,0,0)
  uniform('homeScene',1);uniform('timePreset',1);uniform('effectQuality',quality);uniform('fogStart',e['fogStart']);uniform('fogEnd',e['fogEnd']);uniform('clock',42)
  batches=[b for b in e['batches'] if visible(b,m)]
  def frame(clock=42):
   use(home);uniform('clock',clock);bindvao(v);viewport(0,0,W,H);clearColor(.6,.5,.7,1);clear(0x4000|0x0100)
   disable(0x0B71);uniform('fogAmount',0);uniform('water',0);uniform('motion',0);uniform('blockDetail',0);draw(4,0,e['skyCount'])
   enable(0x0B71);uniform('fogAmount',1);uniform('blockDetail',1)
   for first,count,motion,*rest in batches:uniform('motion',motion);draw(4,first,count)
   uniform('motion',0);uniform('blockDetail',0);uniform('water',1);draw(4,e['skyCount']+e['landCount'],e['waterCount']);uniform('water',0);uniform('motion',1);draw(4,e['cloudFirst'],e['cloudCount']);uniform('motion',0)
   bindvao(points);draw(0,0,[11,24,38][quality])
  for _ in range(3):frame();finish()
  times=[]
  for n in range(12):
   begin=time.perf_counter();frame(42+n/72);finish();times.append((time.perf_counter()-begin)*1000)
  frame();finish();pixels=(C.c_ubyte*(W*H*4))();read(0,0,W,H,0x1908,0x1401,pixels)
  im=Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM);im.save(D/f'ENVIRONMENT_{["LOW","BALANCED","HIGH"][quality]}.png')
  errorCode=geterror();assert errorCode==0,hex(errorCode)
  results.append(dict(quality=quality,visibleLandBatches=len(batches),drawCallsPerEye=len(batches)+4,meanSynchronousHostFrameMs=round(statistics.mean(times),3),p95SynchronousHostFrameMs=round(sorted(times)[-1],3),glError=errorCode))
  modeTiming={}
  for preset,name in enumerate(['DAY','SUNSET','NIGHT']):
   uniform('timePreset',preset)
   for _ in range(2):frame();finish()
   samples=[]
   for _ in range(8):
    begin=time.perf_counter();frame();finish();samples.append((time.perf_counter()-begin)*1000)
   modeTiming[name]=dict(meanSynchronousHostMs=round(statistics.mean(samples),3),maxSynchronousHostMs=round(max(samples),3))
   if quality!=1:
    read(0,0,W,H,0x1908,0x1401,pixels);Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(D/f'ENVIRONMENT_{["LOW","BALANCED","HIGH"][quality]}_{name}.png')
  results[-1]['perPresetTimingNotQuestFPS']=modeTiming;uniform('timePreset',1)
  if quality==1:
   frame(52);finish();read(0,0,W,H,0x1908,0x1401,pixels);later=Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM)
   assert ImageChops.difference(im.convert('RGB'),later.convert('RGB')).getbbox() is not None
   info['productionShaderAnimationChangesTheRenderedFrame']=True
   presets={};stats={}
   for preset,name in enumerate(['DAY','SUNSET','NIGHT']):
    uniform('timePreset',preset);frame(42);finish();read(0,0,W,H,0x1908,0x1401,pixels);shot=Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM);shot.save(D/f'ENVIRONMENT_{name}.png');presets[name]=shot
    floor=ImageStat.Stat(shot.crop((250,550,1000,710))).mean[:3]
    stats[name]=dict(wholeFrameMeanRGB=ImageStat.Stat(shot).mean[:3],deckMeanRGB=floor,brightLanternPixels=sum(1 for r,g,b,a in shot.crop((130,315,220,420)).get_flattened_data() if r>210 and g>120))
   assert ImageChops.difference(presets['DAY'],presets['SUNSET']).convert('RGB').getbbox() is not None
   day=stats['DAY'];night=stats['NIGHT'];assert sum(night['wholeFrameMeanRGB'])<sum(day['wholeFrameMeanRGB'])*.65
   assert night['brightLanternPixels']>100 and night['brightLanternPixels']>=day['brightLanternPixels']*.8
   assert sum(night['deckMeanRGB'])>35 and night['deckMeanRGB'][0]>night['deckMeanRGB'][2]
   stats['nightStarsInSkyCrop']=sum(1 for r,g,b,a in presets['NIGHT'].crop((400,0,820,180)).get_flattened_data() if b>100 and b>=r and r>60)
   assert stats['nightStarsInSkyCrop']>2
   info['threeHomeTimePresetsRenderDistinctlyWithNightEmissiveLanterns']=True;(D/'TIME_PRESET_CHECKS.json').write_text(json.dumps(stats,indent=2))
   uniform('timePreset',1)
   for yaw in [-32,32,180]:
    m=vp(e['farPlane'],yaw);matrix4(location,1,0,(f*16)(*m));batches=[b for b in e['batches'] if visible(b,m)];frame();finish();read(0,0,W,H,0x1908,0x1401,pixels);Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(D/f'ENVIRONMENT_YAW_{yaw}.png')
   # True per-eye camera offsets, using the same production mesh and shader.
   for name,yaw,pitch in [('DECK_DETAIL',-20,32),('VILLAGE',-22,-8),('ISLAND',34,-18)]:
    m=vp(e['farPlane'],yaw,0,pitch);matrix4(location,1,0,(f*16)(*m));batches=[b for b in e['batches'] if visible(b,m)];frame();finish();read(0,0,W,H,0x1908,0x1401,pixels);Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(D/f'ENVIRONMENT_{name}.png')
   for preset,mode in enumerate(['DAY','SUNSET','NIGHT']):
    uniform('timePreset',preset);pair=[]
    for name,offset in [('LEFT',-.032),('RIGHT',.032)]:
     m=vp(e['farPlane'],0,offset);matrix4(location,1,0,(f*16)(*m));uniform3(loc(home,b'eye'),offset,0,0);batches=[b for b in e['batches'] if visible(b,m)];frame();finish();read(0,0,W,H,0x1908,0x1401,pixels);shot=Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM);shot.save(D/f'ENVIRONMENT_{mode}_{name}.png');pair.append(shot)
     if preset==1:shot.save(D/f'ENVIRONMENT_{name}.png')
    assert ImageChops.difference(*pair).convert('RGB').getbbox() is not None
   info['allThreePresetsHaveDistinctStereoViews']=True;uniform('timePreset',1)
 # Same legacy geometry, time and uniforms: compare the retained-home legacy
 # shader branch with the exact old program. No new effect may leak into loading.
 newHome=home;e=json.loads((D/'legacy.json').read_text());v,vbo=mesh((D/'legacy.bin').read_bytes());quality=1;m=vp(e['farPlane']);batches=[b for b in e['batches'] if visible(b,m)]
 for preset in range(3):
  images=[]
  for active in [newHome,legacy]:
   home=active;use(home);matrix4(loc(home,b'vp'),1,0,(f*16)(*m));uniform3(loc(home,b'eye'),0,0,0);uniform('homeScene',0);uniform('timePreset',preset);uniform('effectQuality',1);uniform('fogStart',e['fogStart']);uniform('fogEnd',e['fogEnd']);frame();finish();read(0,0,W,H,0x1908,0x1401,pixels);images.append(Image.frombytes('RGBA',(W,H),bytes(pixels)))
  diff=ImageChops.difference(*images);maxDifference=max(max(x) for x in diff.getextrema());assert maxDifference==0,('Legacy shader pixel mismatch',preset,maxDifference)
 info['retainedLegacyShaderMatchesOldProgramPixelForPixel']=True;info['loadingShaderPixelEquivalentForAll3TimePresets']=True;home=newHome;use(home);uniform('timePreset',1)
 # Exercise all sixteen encoded production material kinds at readable texel
 # scale. Colors are taken from the actual valley mesh; no painted textures.
 content=(D/'quality1.bin').read_bytes();numbers=struct.unpack('<'+str(len(content)//4)+'f',content);colors={}
 meta=json.loads((D/'quality1.json').read_text())
 for k in range(meta['skyCount']*6,(meta['skyCount']+meta['landCount'])*6,6):
  mid=int(numbers[k+3]//2)
  if mid not in colors:colors[mid]=(numbers[k+3]-mid*2,numbers[k+4],numbers[k+5])
 assert set(range(1,17))<=colors.keys()
 tiles=[]
 for mid in range(1,17):
  col=(mid-1)%4;row=(mid-1)//4;x=-4.+col*2.1;y=1.25-row*1.15;c=colors[mid]
  for xx,yy in [(x,y),(x+1.9,y),(x+1.9,y+1.),(x,y),(x+1.9,y+1.),(x,y+1.)]:tiles.extend([xx,yy,0.,mid*2+c[0],c[1],c[2]])
 tileVao,tileBuffer=mesh(struct.pack('<'+str(len(tiles))+'f',*tiles));bindvao(tileVao);use(home)
 ortho=[1/4.2,0,0,0,0,1/2.3625,0,0,0,0,-.1,0,0,0,0,1]
 matrix4(loc(home,b'vp'),1,0,(f*16)(*ortho));uniform3(loc(home,b'eye'),0,0,8)
 uniform('homeScene',1);uniform('effectQuality',1);uniform('water',0);uniform('fogAmount',0);uniform('blockDetail',1);uniform('motion',0);uniform('clock',42)
 clearColor(.07,.07,.09,1);clear(0x4000|0x0100);disable(0x0B71);draw(4,0,len(tiles)//6);finish();assert geterror()==0
 read(0,0,W,H,0x1908,0x1401,pixels);im=Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM);im.save(D/'MATERIAL_SWATCHES.png')
 names=['Planks','Cherry leaves','Green leaves','Cobblestone','Snow','Dirt','Flower petals','Grass top','Grass side','Log bark','Pale infill','Sand','Compacted path','Roof planks','Obsidian','Natural stone']
 (D/'MATERIAL_SWATCHES.json').write_text(json.dumps(dict(orderLeftToRightTopToBottom=names,source='Actual production shader and decoded mesh colors; orthographic test fixture, not environment screenshot'),indent=2))
 info['all16ProductionMaterialKindsRenderedWithoutGlErrors']=True
 if (D/'FALLBACK_SKIN.png').exists() and (D/'HOME_PANEL.png').exists():
  # Same skin shaders, mesh and placement as the actual launcher. Account data is
  # synthetic; the violet fallback texture is rendered by production Java Canvas.
  renderer=(R/'native/quest/src/main/cpp/vr_player_renderer.h').read_text()
  skinSources=[json.loads(re.search(r'const char\* '+s+r'=("(?:[^"\\]|\\.)*");',renderer).group(1)) for s in ['vs','fs']]
  playerProgram=program(*skinSources)
  panelProgram=program('#version 300 es\nlayout(location=0)in vec3 p;layout(location=1)in vec2 uv;uniform mat4 vp;out vec2 tex;void main(){gl_Position=vp*vec4(p,1);tex=uv;}',
   '#version 300 es\nprecision highp float;uniform sampler2D skin;in vec2 tex;out vec4 color;void main(){color=texture(skin,tex);}')
  genTexture=gl('GenTextures',None,[i,C.POINTER(u)]);bindTexture=gl('BindTexture',None,[u,u]);textureImage=gl('TexImage2D',None,[u,i,i,i,i,i,u,u,ptr]);textureParameter=gl('TexParameteri',None,[u,u,i]);blend=gl('BlendFunc',None,[u,u])
  def texture(path,linear=False):
   im=Image.open(path).convert('RGBA');content=C.create_string_buffer(im.tobytes());t=u();genTexture(1,C.byref(t));bindTexture(0x0DE1,t);textureImage(0x0DE1,0,0x1908,im.width,im.height,0,0x1908,0x1401,content)
   textureParameter(0x0DE1,0x2801,0x2601 if linear else 0x2600);textureParameter(0x0DE1,0x2800,0x2601 if linear else 0x2600);textureParameter(0x0DE1,0x2802,0x812F);textureParameter(0x0DE1,0x2803,0x812F);return t.value
  skinTexture=texture(D/'FALLBACK_SKIN.png');panelTexture=texture(D/'HOME_PANEL.png',True)
  panelPoints=[(-1.4,-.7875,-2.4,0,1,0),(1.4,-.7875,-2.4,1,1,0),(1.4,.7875,-2.4,1,0,0),(-1.4,-.7875,-2.4,0,1,0),(1.4,.7875,-2.4,1,0,0),(-1.4,.7875,-2.4,0,0,0)]
  panelVao,panelBuffer=mesh(struct.pack('<36f',*[n for vertex in panelPoints for n in vertex]));attrib(1,2,0x1406,0,24,ptr(12))
  e=json.loads((D/'quality1.json').read_text());quality=1;v,vbo=mesh((D/'quality1.bin').read_bytes());points,pbo=mesh((D/'particles1.bin').read_bytes());m=vp(e['farPlane']);batches=[b for b in e['batches'] if visible(b,m)]
  use(home);matrix4(loc(home,b'vp'),1,0,(f*16)(*m));uniform3(loc(home,b'eye'),0,0,0);uniform('homeScene',1);uniform('effectQuality',1);uniform('fogStart',e['fogStart']);uniform('fogEnd',e['fogEnd'])
  for placement in json.loads((D/'PLAYER_PLACEMENTS.json').read_text()):
   for preset,suffix in ([(1,"")]+([(0,"_DAY"),(2,"_NIGHT")] if placement["side"]==1 and placement["pose"]==0 else [])):
    use(home);uniform('timePreset',preset);frame();playerVao,playerBuffer=mesh((D/f'player{placement["pose"]}.bin').read_bytes());attrib(1,2,0x1406,0,24,ptr(12));enableAttrib(2);attrib(2,1,0x1406,0,24,ptr(20))
    use(playerProgram);matrix4(loc(playerProgram,b'vp'),1,0,(f*16)(*m));uniform3(loc(playerProgram,b'offset'),*placement['position']);uniform1(loc(playerProgram,b'clock'),42);bindTexture(0x0DE1,skinTexture);enable(0x0B71);draw(4,0,432)
    # Simulate only the existing compositor's final transparent UI quad, with its
    # unchanged physical dimensions. No artwork is painted over a fabricated scene.
    use(panelProgram);matrix4(loc(panelProgram,b'vp'),1,0,(f*16)(*m));bindvao(panelVao);bindTexture(0x0DE1,panelTexture);disable(0x0B71);enable(0x0BE2);blend(0x0302,0x0303);draw(4,0,6);disable(0x0BE2);finish()
    assert geterror()==0
    read(0,0,W,H,0x1908,0x1401,pixels);Image.frombytes('RGBA',(W,H),bytes(pixels)).transpose(Image.Transpose.FLIP_TOP_BOTTOM).save(D/f'LAUNCHER_{["LEFT","RIGHT"][placement["side"]]}_{["STANDING","SITTING","FENCE"][placement["pose"]]}{suffix}.png')
  info['productionPanelAndSkinRenderedInSixExistingPlacements']=True
 info['results']=results;info['hardwareQuestTested']=False;(D/'GLES_PREVIEW.json').write_text(json.dumps(info,indent=2));print(json.dumps(results),flush=True)
finally:
 em(display,None,None,None);destroy(display,context);ds(display,surface);terminate(display)
