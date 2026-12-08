"""Run production copy controller with explicit host XR/GLES doubles; no device I/O."""
from pathlib import Path
import argparse,hashlib,json,os,shutil,subprocess
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);p.add_argument('--ndk',type=Path,required=True);p.add_argument('--openxr-include',type=Path,required=True);p.add_argument('--compiler',required=True);a=p.parse_args()
out=a.output.resolve();out.mkdir(parents=True,exist_ok=False);headers=out/'headers';headers.mkdir()
src=Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp'
include=next((a.ndk/'toolchains/llvm/prebuilt').glob('*/sysroot/usr/include'))
for folder in ['EGL','GLES2','GLES3','KHR']:shutil.copytree(include/folder,headers/folder)
(headers/'jni.h').write_text('#pragma once\ntypedef void* jobject;\n')
(headers/'android').mkdir();(headers/'android/log.h').write_text('#pragma once\n#define ANDROID_LOG_INFO 4\n#define ANDROID_LOG_ERROR 6\nextern "C" int __android_log_print(int,const char*,const char*,...);\n')
binary=out/'copy-ab-fixture'
cmd=[a.compiler,'-std=c++17','-Wall','-Wextra','-Werror','-Wno-missing-field-initializers','-O1','-pthread','-DANDROID','-DXR_USE_PLATFORM_ANDROID','-DXR_USE_GRAPHICS_API_OPENGL_ES','-I'+str(cpp),'-I'+str(headers),'-I'+str(a.openxr_include),str(src/'composition_fixture.cpp'),str(cpp/'xr_copy_ab.cpp'),'-o',str(binary)]
compiled=subprocess.run(cmd,capture_output=True,text=True,timeout=120);(out/'compile.txt').write_text(compiled.stdout+compiled.stderr);assert compiled.returncode==0,compiled.stderr
fixtures=['env-off','env-on','env-zero','env-old','env-completion','env-all','env-pixels','env-color','env-images','env-ring','env-late','disabled','missing-finish','no-readback-dispatch','space-failure','space-null','missing-space','timeout','finish-error','incomplete','wrong-context','flags','blend','space-alias','null-projection-space','focus-loss','end-error','clock-reversed','flow','preexisting','reverse-eye-order','frame-boundaries']
results=[]
for mode in fixtures:
 r=subprocess.run([str(binary),mode],capture_output=True,text=True,timeout=15);(out/(mode+'.txt')).write_text(r.stdout+r.stderr);assert r.returncode==0,(mode,r.stdout,r.stderr)
 if r.stdout.startswith('{'):
  data=json.loads(r.stdout)
  if mode in ['flow','preexisting','reverse-eye-order','frame-boundaries']:
   c=data['completion'];assert c['gpuFinishReturned']==8 and c['gpuFinishErrorFree']==8
   assert [p['finish']['count'] for p in c['phases']]==[4,2,2] if mode=='frame-boundaries' else [p['finish']['count'] for p in c['phases']]==[2,4,2]
   assert all(p['readbackAndStats']['count']==0 for p in c['phases'])
   assert c['memory']['peakReadbackRamBytes']==0 and c['pairedMeasurementFrame']==0
   assert all(not p['attempted'] for p in c['pairs'])
   q=data['compositionTest']['lastConfiguredQuad'];assert q['eyeVisibility']==0 and q['position']==[0,0,-2] and q['orientation']==[0,0,0,1] and q['arrayIndex']==0
   assert q['freshChain']==(101 if mode=='reverse-eye-order' else 100)
   assert q['imageIndex']!=data['eyes'][0]['sourceIndex'] or mode=='reverse-eye-order'
 results.append({'fixture':mode,'status':'PASS'})
integration=out/'observer-copy-fixture'
cmd=[a.compiler,'-std=c++17','-O1','-pthread','-Wno-return-type','-DSPUDZWARE_VISUAL_HOST_TEST','-DSPUDZWARE_COPY_AB_HOST_INTEGRATION','-DANDROID','-DXR_USE_PLATFORM_ANDROID','-DXR_USE_GRAPHICS_API_OPENGL_ES','-I'+str(cpp),'-I'+str(headers),'-I'+str(a.openxr_include),str(src/'observer_composition_fixture.cpp'),str(cpp/'xr_copy_ab.cpp'),'-o',str(integration)]
r=subprocess.run(cmd,capture_output=True,text=True,timeout=120);(out/'observer-compile.txt').write_text(r.stdout+r.stderr);assert r.returncode==0,r.stderr
for mode in ['disabled','projection','quad','return-projection']:
 r=subprocess.run([str(integration),mode],capture_output=True,text=True,timeout=15);(out/('observer-'+mode+'.txt')).write_text(r.stdout+r.stderr);assert r.returncode==0,(mode,r.stdout,r.stderr)
 results.append({'fixture':'production-observer-'+mode,'status':'PASS'})
report={'status':'PASS','fixtures':results,'productionControllerExecuted':True,'sourceSha256':{f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in [cpp/'xr_copy_ab.h',cpp/'xr_copy_ab.cpp',cpp/'xr_copy_completion.h',cpp/'openxr_visual_trace.cpp',src/'composition_fixture.cpp',src/'observer_composition_fixture.cpp']},'scope':'Deterministic host doubles verify constant completion/no readback in all arms, quad geometry/front face, source mapping independent of enumeration order, VIEW creation/failures, phase boundaries and the production observer. No real GPU or headset acceptance.','physicalVisibilityVerified':False}
(out/'result.json').write_text(json.dumps(report,indent=2));print(json.dumps({'status':'PASS','fixtures':len(results),'physicalVisibilityVerified':False},indent=2))
