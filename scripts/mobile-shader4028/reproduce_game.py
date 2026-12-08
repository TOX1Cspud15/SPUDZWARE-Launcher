"""Offline translation of actual local game shader resources; never contacts a device."""
from pathlib import Path
import re,zipfile,subprocess,json,hashlib
R=Path(__file__).resolve().parents[2];B=R/'Build/mobile-shader4028/game';D=R/'Reports/mobile-shader4028'
B.mkdir(parents=True,exist_ok=True)
validator=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/emulator/lib64/vulkan/glslangValidator.exe')
cross=R/'Build/mobile-shader4028/cross-host/spirv-cross.exe'
jar=R/'Build/bridge4087/inspection/client26.3.jar'
with zipfile.ZipFile(jar) as z: shaders={n:z.read(n).decode('utf-8') for n in z.namelist() if '/shaders/' in n and n.endswith(('.fsh','.vsh','.glsl'))}
def expand(name,stack=()):
    assert name not in stack,'Recursive include'
    return re.sub(r'^\s*#include\s+<minecraft:([^>]+)>\s*$',lambda m:expand('assets/minecraft/shaders/include/'+m[1],stack+(name,)),shaders[name],flags=re.M)
records=[]
for shader in ['position_color','terrain','clouds','text','item','entity','block','particle']:
    for count in [4,8,16]:
        name=f'{shader}-oit{count}';src=B/(name+'.frag');spv=B/(name+'.spv');es=B/(name+'.essl.frag')
        code=expand('assets/minecraft/shaders/core/'+shader+'.fsh')
        defines='\n#define OIT\n#define OIT_TRANSMITTANCE\n#define OIT_ALPHA_ONLY\n'+f'#define OIT_COEFF_COUNT {count}\n#define OIT_COEFF_ATTACHMENT_COUNT {count//4}\n#define OIT_WAVELET_RANK {count.bit_length()-2}\n'
        # Same game sources with explicit fixture variant defines; not a captured full phone shader.
        src.write_text(code.replace('#version 330','#version 330'+defines,1),encoding='utf-8')
        p=subprocess.run([str(validator),'-G','--auto-map-bindings','--auto-map-locations','-S','frag','-o',str(spv),str(src)],capture_output=True,text=True)
        (B/(name+'.desktop.log')).write_text(p.stdout+p.stderr,encoding='utf-8')
        record={'name':name,'desktopCompileExit':p.returncode}
        if p.returncode==0:
            q=subprocess.run([str(cross),str(spv),'--es','--version','320','--output',str(es)],capture_output=True,text=True)
            record['crossExit']=q.returncode
            if q.returncode==0:
                # Match existing removeLayoutBinding before the driver compiler.
                code=es.read_text();code=re.sub(r'layout\s*\(\s*binding\s*=\s*\d+\s*\)\s*','',code);code=re.sub(r'layout\s*\(\s*binding\s*=\s*\d+\s*,','layout(',code);es.write_text(code)
                t=subprocess.run([str(validator),'-S','frag',str(es)],capture_output=True,text=True)
                (B/(name+'.essl.log')).write_text(t.stdout+t.stderr,encoding='utf-8');record['esslCompileExit']=t.returncode;record['esslError']=t.stdout+t.stderr
        records.append(record)
with jar.open('rb') as f: pin=hashlib.file_digest(f,'sha256').hexdigest()
(D/'GAME_TRANSLATION_BEFORE.json').write_text(json.dumps({'clientJarSha256':pin,'completeCapturedPhoneShader':False,'scope':'Actual game sources/includes, chosen OIT defines, SDK glslang front end, pinned SPIRV-Cross backend; not the complete MobileGlues pipeline','records':records},indent=2),encoding='utf-8')
print(json.dumps(records,indent=2))
