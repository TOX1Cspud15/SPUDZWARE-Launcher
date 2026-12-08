#!/usr/bin/env python3
"""Run actual fade/frame-observer code against explicit host XR/GLES doubles."""
from pathlib import Path
import argparse,subprocess,json,shutil,os
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);p.add_argument('--ndk',type=Path,required=True);p.add_argument('--openxr-include',type=Path,required=True);a=p.parse_args();src=Path(__file__).resolve().parent;n=src.parents[1];cpp=n/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);stubs=out/'stubs';stubs.mkdir(exist_ok=True)
include=a.ndk/'toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include'
for folder in ['EGL','GLES2','GLES3','KHR']:shutil.copytree(include/folder,stubs/folder,dirs_exist_ok=True)
(stubs/'android').mkdir(exist_ok=True);(stubs/'android/log.h').write_text('#pragma once\n#define ANDROID_LOG_INFO 4\n#define ANDROID_LOG_ERROR 6\nextern "C" int __android_log_print(int,const char*,const char*,...);\n')
jdk=Path(os.environ['JAVA_HOME']) if os.environ.get('JAVA_HOME') else Path(shutil.which('javac') or '').resolve().parents[1]
flags=['-std=c++17','-pthread','-g','-O1','-I'+str(cpp),'-I'+str(n/'quest/src/main/cpp'),'-I'+str(stubs),'-I'+str(a.openxr_include),'-I'+str(jdk/'include'),'-I'+str(jdk/'include/linux'),'-DSPUDZWARE_VISUAL_HOST_TEST','-DANDROID','-DXR_USE_PLATFORM_ANDROID','-DXR_USE_GRAPHICS_API_OPENGL_ES']
rows=[]
for name in ['visual_pipeline']:
 subprocess.run(['g++',*flags,str(src/(name+'_fixture.cpp')),'-o',str(out/name)],check=True)
 result=subprocess.run([str(out/name)],text=True,capture_output=True,timeout=15);(out/(name+'.txt')).write_text(result.stdout+result.stderr);assert result.returncode==0,(name,result.stdout,result.stderr);rows.append({'fixture':name,'status':'PASS','scope':'Host execution; fake XR/GLES, not headset'})
(out/'result.json').write_text(json.dumps({'status':'PASS','fixtures':rows},indent=2));print(json.dumps(rows,indent=2))
