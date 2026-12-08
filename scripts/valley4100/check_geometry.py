from pathlib import Path
import json,os,subprocess
R=Path(__file__).resolve().parents[2];B=R/'Build/valley4100/host';B.mkdir(parents=True,exist_ok=True);D=R/'Reports/valley4100'
for source,target,namespace in [('vr_environment.h','reference_environment.h','reference')]:
 data=subprocess.check_output(['git','show','checkpoint/quest4099-enchanted-valley-candidate:native/quest/src/main/cpp/'+source],cwd=R).decode().replace('namespace spudzware {','namespace '+namespace+' {')
 data=data.replace('#include "vr_enchanted_valley.h"','').replace('return cherryDeck?buildEnchantedValley(quality,distance):BlockWorld().build(quality,distance,false);','return BlockWorld().build(quality,distance,false);')
 (B/target).write_text(data)
root=Path('D:/SPUDZWARE/TOOLS/desktop-rust');msvc=root/'msvc/VC/Tools/MSVC/14.44.35207';sdk=root/'sdk/microsoft.windows.sdk.cpp/c/Include/10.0.26100.0';libs=root/'sdk/microsoft.windows.sdk.cpp.x64/c'
env=dict(os.environ,INCLUDE=';'.join(str(p) for p in [msvc/'include',sdk/'ucrt',sdk/'shared',sdk/'um']),LIB=';'.join(str(p) for p in [msvc/'lib/x64',msvc/'lib/onecore/x64',libs/'ucrt/x64',libs/'um/x64']))
env['PATH']=str(msvc/'bin/Hostx64/x64')+';'+env['PATH']
command=[str(msvc/'bin/Hostx64/x64/cl.exe'),'/nologo','/EHsc','/std:c++17','/O2','/I'+str(R/'native/quest/src/main/cpp'),'/I'+str(B),str(R/'scripts/valley4100/environment_check.cpp'),'/Fe'+str(B/'check.exe'),'/Fo'+str(B/'check.obj')]
result=subprocess.run(command,cwd=B,env=env,capture_output=True,text=True,timeout=90)
(D/'HOST_COMPILE.txt').write_text(result.stdout+result.stderr);assert result.returncode==0,result.stdout+result.stderr
result=subprocess.run([str(B/'check.exe'),str(D)],cwd=B,capture_output=True,text=True,timeout=40)
(D/'GEOMETRY_CHECKS.txt').write_text(result.stdout+result.stderr);assert result.returncode==0,result.stdout+result.stderr
print(result.stdout)
