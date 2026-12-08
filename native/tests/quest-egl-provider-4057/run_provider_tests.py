from pathlib import Path
import argparse,shutil,subprocess,json,hashlib
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);p.add_argument('--ndk',type=Path,required=True);a=p.parse_args()
src=Path(__file__).resolve().parent;cpp=src.parents[1]/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);inc=next((a.ndk/'toolchains/llvm/prebuilt').glob('*/sysroot/usr/include'));headers=out/'headers';headers.mkdir(exist_ok=True)
for name in ['EGL','GLES2','GLES3','KHR']:shutil.copytree(inc/name,headers/name,dirs_exist_ok=True)
shutil.copyfile(inc/'jni.h',headers/'jni.h')
exe=out/'provider-fixture';cmd=['gcc','-std=gnu11','-O1','-pthread','-D__ANDROID__','-DSPUDZWARE_QUEST_EGL_PROVIDER_TEST=1','-I'+str(headers),'-I'+str(cpp/'pojav/ctxbridges'),'-I'+str(cpp),str(src/'provider_fixture.c'),'-ldl','-o',str(exe)]
r=subprocess.run(cmd,capture_output=True,text=True,timeout=90);(out/'compile.txt').write_text(r.stdout+r.stderr);assert r.returncode==0,r.stderr
rows=[]
for name in ['default','wrong-platform','system','mobileglues','missing-library','wrong-origin','missing-pointer','angle']:
 r=subprocess.run([str(exe),name],capture_output=True,text=True,timeout=10);(out/(name+'.txt')).write_text(r.stdout+r.stderr);assert r.returncode==0,(name,r.stdout,r.stderr);rows.append({'fixture':name,'status':'PASS'})
pins={str(f.relative_to(cpp)):hashlib.sha256(f.read_bytes()).hexdigest() for f in [cpp/'pojav/ctxbridges/egl_provider_test.c',cpp/'pojav/ctxbridges/egl_provider_test.h',cpp/'pojav/ctxbridges/egl_loader.c']}
result={'status':'PASS','fixtures':rows,'sourceSha256':pins,'scope':'Production native provider/loader code with explicit host EGL/GLES/JNI/dlopen doubles; no GPU or headset validation.'};(out/'result.json').write_text(json.dumps(result,indent=2));print(json.dumps({'status':'PASS','fixtures':len(rows)}))
