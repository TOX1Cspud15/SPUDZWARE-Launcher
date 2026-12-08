"""Batch actual OpenXR-to-core Java linkage checks for every reviewed component.
No libraries are loaded and no device or production runtime files are changed.
"""
from pathlib import Path
import json,zipfile,hashlib,subprocess,os
R=Path(__file__).resolve().parents[2];D=R/'Reports/compatibility-release4091';B=R/'Build/compatibility-release4091';H=B/'abi-host';H.mkdir(parents=True,exist_ok=True)
source=(R/'scripts/quest-xr-abi4090/AndroidXrReferenceScan.java').read_text()
source=source.replace('e.getName().endsWith(".class")&&!e.getName().startsWith("META-INF/")','e.getName().endsWith(".class")&&e.getName().startsWith("org/lwjgl/")&&!e.getName().startsWith("org/lwjgl/vulkan/")&&!e.getName().startsWith("org/lwjgl/openvr/")')
source=source.replace('new ClassReader(z.getInputStream(e)).accept(c,0)','new ClassReader(z.getInputStream(e)).accept(c,e.getName().startsWith("org/lwjgl/openxr/")?ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES:ClassReader.SKIP_CODE|ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES)')
source=source.replace('!call.owner.startsWith("org/lwjgl/openxr/")','!call.owner.startsWith("org/lwjgl/openxr/")&&!call.owner.startsWith("org/lwjgl/vulkan/")&&!call.owner.startsWith("org/lwjgl/openvr/")')
java_source=H/'AndroidXrReferenceScan.java';java_source.write_text(source)
cache=Path(os.environ['USERPROFILE'])/'.gradle/caches/modules-2/files-2.1/org.ow2.asm'
cp=';'.join([str(H)]+[str(next((cache/n/'9.9').rglob(n+'-9.9.jar'))) for n in ['asm','asm-tree']])
java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
subprocess.run([str(java/'javac.exe'),'-cp',cp,'-d',str(H),str(java_source)],check=True)
empty=H/'empty.jar'
with zipfile.ZipFile(empty,'w'):pass
artifacts=json.loads((D/'COMPONENT_AUDIT.json').read_text())['rows'];rows=[]
modern=R/'Build/quest-xr-abi4090/quest/generated/quest-sdl-context/assets/runtime/lwjgl34/android-lwjgl34.jar'
legacy=R/'native/shared/src/main/assets/runtime/lwjgl-glfw-classes.jar'
for i,row in enumerate(artifacts):
    if not row['integrityVerified']:continue
    path=Path(row['path']);bindings=[]
    with zipfile.ZipFile(path) as z:
        if any(n.startswith('org/lwjgl/openxr/') and n.endswith('.class') for n in z.namelist()):bindings=[path]
        else:
            for n in z.namelist():
                if n.startswith('META-INF/jars/') and n.endswith('.jar') and ('openxr' in n or 'extras' in n) and '-natives-' not in n:
                    data=z.read(n);pin=hashlib.sha256(data).hexdigest();p=H/(pin+'.jar')
                    if not p.exists():p.write_bytes(data)
                    bindings.append(p)
    assert 1<=len(bindings)<=2,bindings
    generation='ANDROID_LWJGL34' if any(v.startswith('26.') for v in row['minecraftVersions']) else 'ANDROID_GLFW_LWJGL33'
    core=modern if generation=='ANDROID_LWJGL34' else legacy
    args=[str(java/'java.exe'),'-Xmx256m','-cp',cp,'AndroidXrReferenceScan',str(core),str(bindings[0]),str(bindings[1] if len(bindings)>1 else empty)]
    run=subprocess.run(args,capture_output=True,text=True,timeout=60)
    log=D/f'ABI-{i:02d}.txt';log.write_text(run.stdout+run.stderr)
    result={k:row[k] for k in ['minecraftVersions','loader','version','sha256']};result.update(nativeGeneration=generation,exitCode=run.returncode,summary=run.stdout.strip().splitlines()[-1] if run.stdout.strip() else run.stderr,missingReferences=[line for line in run.stdout.splitlines() if line.startswith('MISSING ')],evidence=str(log),hardwareVerified=False)
    rows.append(result);print(row['version'],row['loader'],run.returncode,result['summary'],flush=True)
(D/'JAVA_ABI_MATRIX.json').write_text(json.dumps({'components':len(rows),'rows':rows,'limits':'Static Java-to-core member resolution only; optional Vulkan/OpenVR members are outside this GLES scope. Native dispatch, loader isolation and physical frames require version-specific launch tests. Uses exact4090 Java bridge; does not alter it.'},indent=2))
print(json.dumps({'components':len(rows),'coreApiPassed':sum(x['exitCode']==0 for x in rows),'blocked':sum(x['exitCode']!=0 for x in rows)},indent=2))
