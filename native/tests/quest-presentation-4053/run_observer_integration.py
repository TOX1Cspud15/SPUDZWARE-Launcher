"""Production observer+recorder pass-through with explicit host XR/GLES doubles."""
from pathlib import Path
import argparse,json,subprocess,shutil
p=argparse.ArgumentParser();p.add_argument('--output',required=True,type=Path);p.add_argument('--ndk',required=True,type=Path);p.add_argument('--openxr-include',required=True,type=Path);p.add_argument('--compiler',default='g++');a=p.parse_args()
out=a.output.resolve();out.mkdir(parents=True,exist_ok=False);headers=out/'headers';headers.mkdir()
src=Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp';include=next((a.ndk/'toolchains/llvm/prebuilt').glob('*/sysroot/usr/include'))
for name in ['EGL','GLES2','GLES3','KHR']:shutil.copytree(include/name,headers/name)
(headers/'jni.h').write_text('#pragma once\ntypedef void* jobject;\n')
(headers/'android').mkdir();(headers/'android/log.h').write_text('#pragma once\n#define ANDROID_LOG_INFO 4\n#define ANDROID_LOG_ERROR 6\nextern "C" int __android_log_print(int,const char*,const char*,...);\n')
binary=out/'observer-integration'
cmd=[a.compiler,'-std=c++17','-O1','-pthread','-DSPUDZWARE_VISUAL_HOST_TEST','-DSPUDZWARE_PRESENTATION_HOST_INTEGRATION','-DANDROID','-DXR_USE_PLATFORM_ANDROID','-DXR_USE_GRAPHICS_API_OPENGL_ES','-I'+str(cpp),'-I'+str(headers),'-I'+str(a.openxr_include),str(src/'observer_integration_fixture.cpp'),str(cpp/'xr_presentation_diagnostics.cpp'),'-o',str(binary)]
result=subprocess.run(cmd,capture_output=True,text=True,timeout=120);(out/'compile.txt').write_text(result.stdout+result.stderr);assert result.returncode==0,result.stderr
directory=out/'session';directory.mkdir();result=subprocess.run([str(binary),str(directory)],capture_output=True,text=True,timeout=30);(out/'execution.txt').write_text(result.stdout+result.stderr);assert result.returncode==0,result.stdout+result.stderr
rows=[json.loads(line) for line in (directory/'xr-presentation.ndjson').read_text().splitlines()]
calls=[r for r in rows if r['kind']=='END_FRAME_ENTRY'];assert len(calls)==1
entry=calls[0];assert entry['data']['displayTime']==123456789 and entry['data']['layerCount']==1
images=[r for r in rows if r['kind']=='END_FRAME_IMAGE' and r['call']==entry['call']];assert len(images)==2
assert [r['data']['chain'] for r in images]==[100,101]
assert all(r['data']['releasedIndex']==0 and r['data']['hasSuccessfulRelease'] and r['data']['mappingKnown'] for r in images)
returned=[r for r in rows if r['kind']=='API_RETURN' and r['call']==entry['call']];assert len(returned)==1 and returned[0]['data']['result']==9
report={'status':'PASS','productionObserverAndRecorderExecuted':True,'argumentPointerAndProjectionBytesUnchanged':True,'originalNonzeroResultPreserved':True,'latestReleasedIndicesMappedToEndFrame':True,'records':len(rows),'physicalVisibilityVerified':False,'scope':'Explicit host XR/GLES doubles, not Android driver/compositor proof'}
(out/'result.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
