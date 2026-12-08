"""Execute actual original/patched method bytecode; no phone/GPU access."""
from pathlib import Path
import os, subprocess, json, zipfile, hashlib

r=Path(__file__).resolve().parents[3]
b=r/'Build/mobile-sdl4026-host';d=r/'Reports/mobile-sdl4026';b.mkdir(parents=True,exist_ok=True)
j=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');cache=Path.home()/'.gradle/caches/modules-2/files-2.1/org.ow2.asm'
asm=[next((cache/name/'9.9').rglob(name+'-9.9.jar')) for name in ['asm','asm-tree']]
cp=os.pathsep.join(map(str,asm));classes=b/'classes';classes.mkdir(exist_ok=True)
def run(*args,**kw):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT,**kw)
source=r/'native/tests/quest-sdl-4088';tool=r/'scripts/quest-sdl4088/QuestSdlContextPatch.java'
run(j/'javac.exe','-cp',cp,'-d',classes,tool,*source.rglob('*.java'),Path(__file__).with_name('VerifyContextMethods.java'))
classpath=str(classes)+os.pathsep+cp
original=r/'native/shared/src/main/assets/runtime/lwjgl34/android-lwjgl34.jar'
for scope in ['phone','quest']:
    args=['phone'] if scope=='phone' else []
    run(j/'java.exe','-cp',classpath,'QuestSdlContextPatch',r,b/scope,*args)
phone=b/'phone/runtime/lwjgl34/android-lwjgl34.jar';quest=b/'quest/runtime/lwjgl34/android-lwjgl34.jar'
with zipfile.ZipFile(r/'Output/SPUDZWARE-QUEST-4089-SHADER-TOKEN-PLAY-SIGNED.apk') as z:
    assert z.read('assets/runtime/lwjgl34/android-lwjgl34.jar')==quest.read_bytes(),'Quest overlay output changed'
with zipfile.ZipFile(original) as old,zipfile.ZipFile(phone) as new:
    assert set(old.namelist())==set(new.namelist())
    changed=[n for n in old.namelist() if old.read(n)!=new.read(n)]
    assert changed==['org/lwjgl/opengl/GL.class'],changed
    for name,archive in [('original',old),('phone',new)]:
        (b/(name+'.class')).write_bytes(archive.read(changed[0]))
run(j/'java.exe','-cp',classpath,'VerifyContextMethods',b/'original.class',b/'phone.class')
tests=[]
cases=[('sdl-zero','ANDROID_LWJGL34',0),('sdl-live','ANDROID_LWJGL34',123),('legacy-zero','ANDROID_GLFW_LWJGL33',0),('legacy-live','ANDROID_GLFW_LWJGL33',123),('unset','',0),('unknown','UNKNOWN',123)]
for variant,jar in [('before',original),('phone',phone),('quest',quest)]:
    run(j/'java.exe','-cp',classpath,'ExtractProbe',jar,classes/'ContextProbe.class')
    for name,generation,context in cases:
        for profile in ['phone','quest']:
            skip=generation=='ANDROID_LWJGL34' and (variant=='phone' or variant=='quest' and profile=='quest')
            calls=0 if skip else 1;failed=not skip and context==0
            env=os.environ.copy();env.pop('SPUDZWARE_NATIVE_GENERATION',None)
            if generation:env['SPUDZWARE_NATIVE_GENERATION']=generation
            result=run(j/'java.exe','-Xverify:all','-cp',classpath,'ProbeRunner',profile,context,calls,str(failed).lower(),env=env)
            tests.append(dict(variant=variant,case=name,profile=profile,calls=calls,legacyNullEntry=failed,passed=True,output=result.strip()))
record=dict(count=len(tests),failures=0,tests=tests,questOverlayByteIdenticalTo4089=True,onlyChangedJarEntry=changed[0],allOtherClassMembersPreserved=True,originalSha256=hashlib.sha256(original.read_bytes()).hexdigest(),phoneSha256=hashlib.sha256(phone.read_bytes()).hexdigest(),scope='Actual extracted bytecode, instrumented GLFW; not device graphics or physical crash attribution.')
(d/'CONTEXT_HOST_TESTS.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
print(json.dumps({k:v for k,v in record.items() if k!='tests'},indent=2))
