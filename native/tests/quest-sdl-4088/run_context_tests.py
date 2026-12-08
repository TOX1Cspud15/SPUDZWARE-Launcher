"""Run the actual original/patched GL workaround bytecode with an instrumented GLFW owner."""
from pathlib import Path
import os,subprocess,json,zipfile,hashlib
R=Path(__file__).resolve().parents[3];B=R/'Build/sdl4088';D=R/'Reports/sdl-context4088';D.mkdir(parents=True,exist_ok=True)
J=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');cache=Path.home()/'.gradle/caches/modules-2/files-2.1/org.ow2.asm'
asm=[next((cache/name/'9.9').rglob(name+'-9.9.jar')) for name in ['asm','asm-tree']];cp=os.pathsep.join(map(str,asm));classes=B/'host-context';classes.mkdir(parents=True,exist_ok=True)
def run(*args,**kw):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT,**kw)
source=R/'native/tests/quest-sdl-4088';tool=R/'scripts/quest-sdl4088/QuestSdlContextPatch.java'
run(J/'javac.exe','-cp',cp,'-d',classes,tool,*source.rglob('*.java'))
classpath=str(classes)+os.pathsep+cp
overlay=B/'quest/generated/quest-sdl-context/assets';run(J/'java.exe','-cp',classpath,'QuestSdlContextPatch',R,overlay)
original=R/'native/shared/src/main/assets/runtime/lwjgl34/android-lwjgl34.jar';patched=overlay/'runtime/lwjgl34/android-lwjgl34.jar'
tests=[]
for variant,jar in [('before',original),('after',patched)]:
 run(J/'java.exe','-cp',classpath,'ExtractProbe',jar,classes/'ContextProbe.class')
 for name,generation,quest,context in [('sdl-quest-null','ANDROID_LWJGL34',True,0),('legacy-quest-null','ANDROID_GLFW_LWJGL33',True,0),('legacy-quest-live','ANDROID_GLFW_LWJGL33',True,123),('sdl-phone','ANDROID_LWJGL34',False,0),('unset-generation','',True,123),('unknown-generation','UNKNOWN',True,123)]:
  skip=variant=='after' and quest and generation=='ANDROID_LWJGL34';calls=0 if skip else 1;failed=not skip and context==0
  env=os.environ.copy();env.pop('SPUDZWARE_NATIVE_GENERATION',None)
  if generation:env['SPUDZWARE_NATIVE_GENERATION']=generation
  result=run(J/'java.exe','-Xverify:all','-cp',classpath,'ProbeRunner','quest' if quest else 'phone',context,calls,str(failed).lower(),env=env)
  tests.append({'variant':variant,'case':name,'calls':calls,'legacyNullEntry':failed,'passed':True,'output':result.strip()})
with zipfile.ZipFile(original) as old,zipfile.ZipFile(patched) as new:
 assert set(old.namelist())==set(new.namelist());changes=[n for n in old.namelist() if old.read(n)!=new.read(n)];assert changes==['org/lwjgl/opengl/GL.class'],changes
record={'tests':tests,'count':len(tests),'failures':0,'changedJarEntries':changes,'originalSha256':hashlib.sha256(original.read_bytes()).hexdigest(),'patchedSha256':hashlib.sha256(patched.read_bytes()).hexdigest(),'scope':'Actual extracted method bytecode; instrumented GLFW, not device graphics. Before reproduces legacy null-owner call; after skips only Quest SDL. Does not prove physical crash origin/gameplay.'}
(D/'CONTEXT_HOST_TESTS.json').write_text(json.dumps(record,indent=2),encoding='utf-8');print(json.dumps(record,indent=2))
