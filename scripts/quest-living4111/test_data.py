"""Run real C++ malformed-asset checks using the existing local host compiler."""
from pathlib import Path
import os,subprocess,json
root=Path(__file__).resolve().parents[2];report=root/'Reports/quest-living4111';build=root/'Build/quest-living4111/host';build.mkdir(exist_ok=True)
tools=root.parent/'TOOLS/desktop-rust';msvc=tools/'msvc/VC/Tools/MSVC/14.44.35207';sdk=tools/'sdk/microsoft.windows.sdk.cpp/c/Include/10.0.26100.0';libs=tools/'sdk/microsoft.windows.sdk.cpp.x64/c'
env=dict(os.environ,INCLUDE=';'.join(str(p) for p in [msvc/'include',sdk/'ucrt',sdk/'shared',sdk/'um']),LIB=';'.join(str(p) for p in [msvc/'lib/x64',msvc/'lib/onecore/x64',libs/'ucrt/x64',libs/'um/x64']))
env['PATH']=str(msvc/'bin/Hostx64/x64')+';'+env['PATH'];env['TEMP']=env['TMP']=str(root/'Build/tmp')
args=[str(msvc/'bin/Hostx64/x64/cl.exe'),'/nologo','/EHsc','/std:c++17','/O2','/I'+str(root/'native/quest/src/main/cpp'),str(root/'scripts/quest-living4111/panorama_data_test.cpp'),'/Fe'+str(build/'panorama-check.exe'),'/Fo'+str(build/'panorama-check.obj')]
result=subprocess.run(args,cwd=build,env=env,capture_output=True,text=True,timeout=90)
(report/'DATA-COMPILE.txt').write_text(result.stdout+result.stderr,encoding='utf-8');assert result.returncode==0,result.stdout+result.stderr
result=subprocess.run([str(build/'panorama-check.exe'),str(root/'native/quest/src/main/assets/quest-home/enchanted_valley4111.rgba')],cwd=build,capture_output=True,text=True,timeout=30)
(report/'DATA-TEST.txt').write_text(result.stdout+result.stderr,encoding='utf-8');assert result.returncode==0,result.stdout+result.stderr
(report/'DATA-TEST.json').write_text(json.dumps({'passed':True,'checks':'valid/null/truncated/oversize/wrong-magic/overflow/bad-dimensions/wrong-aspect and clear-on-failure','hardwareUsed':False},indent=2)+'\n',encoding='utf-8')
print(result.stdout)
