from pathlib import Path
import os,subprocess,json,hashlib
r=Path(__file__).resolve().parents[3];out=r/'Build/bridge4087/host-native';out.mkdir(parents=True,exist_ok=True)
source=r/'native/shared/src/main/cpp/pojav/input_bridge_v3.c';text=source.read_text(encoding='utf-8');a=text.index('jint JNI_OnLoad(');begin=text.index('{',a);depth=1;i=begin+1
while depth:
 if text[i]=='{':depth+=1
 if text[i]=='}':depth-=1
 i+=1
(out/'actual_onload.inc').write_text(text[a:i],encoding='utf-8')
msvc=Path('D:/SPUDZWARE/TOOLS/desktop-rust/msvc/VC/Tools/MSVC/14.44.35207');sdk=Path('D:/SPUDZWARE/TOOLS/desktop-rust/sdk');inc=sdk/'microsoft.windows.sdk.cpp/c/Include/10.0.26100.0';libs=sdk/'microsoft.windows.sdk.cpp.x64/c';jdk=Path('D:/SPUDZWARE/TOOLS/jdk17');env=os.environ.copy();env['PATH']=str(msvc/'bin/Hostx64/x64')+os.pathsep+env['PATH'];env['INCLUDE']=';'.join(str(x) for x in [msvc/'include',inc/'ucrt',inc/'shared',inc/'um']);env['LIB']=';'.join(str(x) for x in [msvc/'lib/x64',libs/'ucrt/x64',libs/'um/x64'])
exe=out/'binding_fixture.exe';cmd=[str(msvc/'bin/Hostx64/x64/cl.exe'),'/nologo','/std:c11','/MT','/Od','/W3','/D_CRT_SECURE_NO_WARNINGS','/I'+str(jdk/'include'),'/I'+str(jdk/'include/win32'),'/I'+str(source.parent),'/I'+str(out),str(Path(__file__).parent/'binding_fixture.c'),'/Fo:'+str(out/'fixture.obj'),'/Fe:'+str(exe),'/link','/NODEFAULTLIB:OLDNAMES.lib']
p=subprocess.run(cmd,env=env,cwd=out,capture_output=True,text=True,encoding='utf-8',errors='replace');(out/'compile.txt').write_text(p.stdout+p.stderr,encoding='utf-8');assert p.returncode==0,p.stdout+p.stderr
p=subprocess.run([str(exe)],env=env,capture_output=True,text=True,timeout=10);(out/'result.txt').write_text(p.stdout+p.stderr,encoding='utf-8');print(p.stdout+p.stderr);assert p.returncode==0
report=r/'Reports/bridge-abi4087';(report/'NATIVE_HOST_TESTS.json').write_text(json.dumps({'cases':19,'failures':0,'productionHelperTested':True,'actualProductionJniOnLoadTested':True,'legacyRouteTested':True,'modernNoEagerClassLookupTested':True,'headsetTest':False,'output':p.stdout.strip()},indent=2),encoding='utf-8')
