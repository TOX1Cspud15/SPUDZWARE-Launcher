from pathlib import Path
import argparse,hashlib,json,subprocess,shutil
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);p.add_argument('--ndk',type=Path,required=True);p.add_argument('--openxr-include',type=Path,required=True);a=p.parse_args()
src=Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);headers=out/'headers';headers.mkdir(exist_ok=True)
inc=next((a.ndk/'toolchains/llvm/prebuilt').glob('*/sysroot/usr/include'))
for name in ['EGL','KHR']:shutil.copytree(inc/name,headers/name,dirs_exist_ok=True)
shutil.copyfile(inc/'jni.h',headers/'jni.h');(headers/'android').mkdir(exist_ok=True)
(headers/'android/log.h').write_text('#pragma once\n#define ANDROID_LOG_INFO 4\n#define ANDROID_LOG_ERROR 6\nextern "C" int __android_log_print(int,const char*,const char*,...);\n')
exe=out/'route-fixture';cmd=['g++','-std=c++17','-O1','-pthread','-D__ANDROID__','-DXR_USE_PLATFORM_ANDROID','-DXR_USE_GRAPHICS_API_OPENGL_ES','-DSPUDZWARE_QUEST_PRESENTATION_ROUTE_TEST=1','-I'+str(headers),'-I'+str(a.openxr_include),'-I'+str(cpp),str(src/'route_fixture.cpp'),str(cpp/'spudzware_openxr.cpp'),str(cpp/'xr_presentation_route_test.cpp'),'-Wl,--wrap=dlopen','-Wl,--wrap=dlsym','-ldl','-o',str(exe)]
r=subprocess.run(cmd,capture_output=True,text=True,timeout=120);(out/'compile.txt').write_text(r.stdout+r.stderr);assert r.returncode==0,r.stderr
cases=[('off','normal'),('passthrough','wrong-platform')]+[(arm,case) for arm in ['observed','passthrough'] for case in ['normal','frozen','hidden','no-render','mono','alias','failed-end','discarded','actions','ownership-failure']]
rows=[]
for arm,case in cases:
 r=subprocess.run([str(exe),arm,case],capture_output=True,text=True,timeout=15);(out/(arm+'-'+case+'.txt')).write_text(r.stdout+r.stderr);assert r.returncode==0,(arm,case,r.stdout,r.stderr);rows.append({'arm':arm,'case':case,'status':'PASS'})
nm=subprocess.check_output(['nm','-u',str(exe)],text=True);assert not any((' '+n) in nm for n in ['glFlush','glFinish','glReadPixels','glGetIntegerv','eglGetCurrentContext','eglGetCurrentDisplay'])
report={'status':'PASS','cases':rows,'noGlEglFunctionsLinked':True,'productionFiles':{f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in [cpp/'spudzware_openxr.cpp',cpp/'xr_presentation_route_test.cpp',cpp/'xr_presentation_route_test.h']},'scope':'Actual ownership forwarder and route/status implementation, explicit loader/XR/visual-observer doubles. No Android GPU or compositor proof.'}
(out/'result.json').write_text(json.dumps(report,indent=2));print(json.dumps({'status':'PASS','cases':len(rows),'scope':report['scope']},indent=2))
