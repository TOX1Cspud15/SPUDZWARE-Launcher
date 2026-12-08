#!/usr/bin/env python3
"""Run the actual GLFW EGL bridge with explicit host EGL/Android doubles."""
from pathlib import Path
import argparse,subprocess,shutil,os,json,re
p=argparse.ArgumentParser();p.add_argument('--output',type=Path,required=True);p.add_argument('--ndk',type=Path,required=True);p.add_argument('--bridge',type=Path);a=p.parse_args()
here=Path(__file__).resolve().parent;n=here.parents[1];cpp=n/'shared/src/main/cpp';out=a.output.resolve();out.mkdir(parents=True,exist_ok=True);stubs=out/'stubs';stubs.mkdir(exist_ok=True)
inc=a.ndk/'toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/include'
for name in ['EGL','KHR']:shutil.copytree(inc/name,stubs/name,dirs_exist_ok=True)
(stubs/'android').mkdir(exist_ok=True)
(stubs/'android/native_window.h').write_text('#pragma once\n#include <stdint.h>\ntypedef struct ANativeWindow ANativeWindow;\nvoid ANativeWindow_acquire(ANativeWindow*);\nvoid ANativeWindow_release(ANativeWindow*);\nint32_t ANativeWindow_setBuffersGeometry(ANativeWindow*,int32_t,int32_t,int32_t);\n')
(stubs/'android/native_window_jni.h').write_text('#include <android/native_window.h>\n')
(stubs/'android/log.h').write_text('#pragma once\n#define ANDROID_LOG_INFO 4\n#define ANDROID_LOG_ERROR 6\n#define ANDROID_LOG_WARN 5\n#define ANDROID_LOG_DEBUG 3\nint __android_log_print(int,const char*,const char*,...);\n')
header=(cpp/'pojav/ctxbridges/egl_loader.h').read_text()
(out/'egl_pointers.inc').write_text('\n'.join(re.findall(r'extern ([\s\S]*?;)',header)))
bridge=a.bridge.resolve() if a.bridge else cpp/'pojav/ctxbridges/gl_bridge.c'
(out/'fixture.c').write_text('#include "'+str(bridge)+'"\n'+(here/'egl_fixture.c').read_text())
jdk=Path(os.environ.get('JAVA_HOME','/usr/lib/jvm/java-17-openjdk-amd64'))
cmd=['gcc','-D__ANDROID__','-std=gnu11','-g','-O0','-I'+str(stubs),'-I'+str(out),'-I'+str(cpp/'pojav'),'-I'+str(cpp/'pojav/ctxbridges'),'-I'+str(jdk/'include'),'-I'+str(jdk/'include/linux'),str(out/'fixture.c'),'-o',str(out/'egl_fixture')]
if "spudzware_egl_snapshot" in bridge.read_text():cmd.insert(1,"-DCHECK_4048_SNAPSHOT")
subprocess.run(cmd,check=True)
rows=[]
for mode in ['quest','phone','quest-rebind','quest-surface-failure','quest-context-failure','quest-swap-failure']:
 r=subprocess.run(['/lib64/ld-linux-x86-64.so.2',str(out/'egl_fixture'),mode],capture_output=True,text=True,timeout=5)
 (out/(mode+'.txt')).write_text(r.stdout+r.stderr);rows.append({'mode':mode,'exit':r.returncode,'status':'PASS' if r.returncode==0 else 'FAIL','scope':'Host doubles, not a Quest device'})
(out/'result.json').write_text(json.dumps(rows,indent=2));print(json.dumps(rows,indent=2));raise SystemExit(any(x['exit'] for x in rows))
