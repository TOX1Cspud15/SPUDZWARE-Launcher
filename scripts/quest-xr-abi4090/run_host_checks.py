"""Run real before/after Java ABI checks without accessing a device or changing payloads."""
from pathlib import Path
import hashlib,json,subprocess,zipfile,os
R=Path(__file__).resolve().parents[2];B=R/'Build/quest-xr-abi4090';D=R/'Reports/quest-xr-abi4090'
E=B/'evidence';E.mkdir(parents=True,exist_ok=True)
H=B/'host-probe';H.mkdir(exist_ok=True)
java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cache=Path(os.environ['USERPROFILE'])/'.gradle/caches/modules-2/files-2.1/org.ow2.asm'
cp=';'.join([str(H)]+[str(next((cache/n/'9.9').rglob(n+'-9.9.jar'))) for n in ['asm','asm-tree']])
with zipfile.ZipFile(R/'Output/SPUDZWARE-QUEST-4089-SHADER-TOKEN-PLAY-SIGNED.apk') as z:
    (E/'quest4089-bridge.jar').write_bytes(z.read('assets/runtime/lwjgl34/android-lwjgl34.jar'))
with zipfile.ZipFile(R/'native/shared/src/main/assets/runtime/vivecraft/26.3/vivecraft-26.3-1.3.17-spudzware-android1-fabric.jar') as z:
    for name in ['lwjgl-openxr-3.4.1-patched.jar','questcraft-android-openxr-extras.jar']:(E/name).write_bytes(z.read('META-INF/jars/'+name))
sources=[str(p) for p in (R/'scripts/quest-xr-abi4090').glob('*.java')]
compiled=subprocess.run([str(java/'javac.exe'),'-cp',cp,'-d',str(H),*sources],capture_output=True,text=True)
(D/'HOST_COMPILE.txt').write_text(compiled.stdout+compiled.stderr);assert compiled.returncode==0,compiled.stderr
before=E/'quest4089-bridge.jar';after=B/'quest/generated/quest-sdl-context/assets/runtime/lwjgl34/android-lwjgl34.jar'
def run(name,*args):
    p=subprocess.run([str(java/'java.exe'),'-cp',cp,name,*map(str,args)],capture_output=True,text=True)
    return p
p=run('AndroidXrAbiProbe',before,after,E/'questcraft-android-openxr-extras.jar')
(D/'ABI_PROBE.txt').write_text(p.stdout+p.stderr);assert p.returncode==0,p.stderr
assert 'originalFieldFailures=7 fixedNativeMemoryRoundTrips=7 existingPointerOperationsUnchanged=true' in p.stdout
native=Path(os.environ['LOCALAPPDATA'])/'net.spudzware.launcher/downloads/libraries/org/lwjgl/lwjgl/3.4.3/lwjgl-3.4.3-natives-windows.jar'
assert native.is_file(),'Use the already verified cached official Windows LWJGL core artifact'
memory=[];references=[]
for mode,jar in [('before',before),('after',after)]:
    fullcp=';'.join(map(str,[H,jar,E/'questcraft-android-openxr-extras.jar',E/'lwjgl-openxr-3.4.1-patched.jar',native]))
    p=subprocess.run([str(java/'java.exe'),'-cp',fullcp,'FullAndroidXrMemoryProbe',mode],capture_output=True,text=True)
    (D/('FULL_MEMORY_'+mode.upper()+'.txt')).write_text(p.stdout+p.stderr);assert p.returncode==0,p.stdout+p.stderr
    memory.append({'mode':mode,'exitCode':p.returncode,'summary':p.stdout.strip().splitlines()[-1]})
    p=run('AndroidXrReferenceScan',jar,E/'lwjgl-openxr-3.4.1-patched.jar',E/'questcraft-android-openxr-extras.jar')
    (D/('OPENXR_CORE_'+mode.upper()+'.txt')).write_text(p.stdout+p.stderr)
    assert p.returncode==(1 if mode=='before' else 0),p.stdout+p.stderr
    assert ('missingUniqueReferences=10' if mode=='before' else 'missingUniqueReferences=0') in p.stdout
    references.append({'mode':mode,'exitCode':p.returncode,'summary':p.stdout.strip().splitlines()[-1]})
result={'fullClasses':5,'beforeAfterResults':memory,'referenceChecks':references,'nativeHost':'cached official LWJGL3.4.3 Windows core DLL; no OpenXR session','hostNativeJarSha256':hashlib.file_digest(native.open('rb'),'sha256').hexdigest(),'limits':'Host Java17; Android Java25 and physical headset presentation remain unverified'}
(D/'ABI_MEMORY_VERIFICATION.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
