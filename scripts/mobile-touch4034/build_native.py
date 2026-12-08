from pathlib import Path
import subprocess,json,hashlib,struct
r=Path(__file__).resolve().parents[2];ndk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64');src=r/'native/android/src/main/cpp/java_runner.cpp';out=r/'Build/mobile-touch4034/runner';rows={}
for abi,target,machine in [('arm64-v8a','aarch64-linux-android26',183),('x86_64','x86_64-linux-android26',62)]:
 p=out/abi/'libspudzware_java.so';p.parent.mkdir(parents=True,exist_ok=True)
 cmd=[str(ndk/'bin/clang++.exe'),'--target='+target,'--sysroot='+str(ndk/'sysroot'),'-std=c++17','-O2','-fPIE','-pie','-static-libstdc++','-Wl,-z,max-page-size=16384',str(src),'-ldl','-o',str(p)]
 subprocess.run(cmd,check=True);b=p.read_bytes();assert b[:4]==b'\x7fELF' and struct.unpack_from('<H',b,18)[0]==machine
 info=subprocess.check_output([str(ndk/'bin/llvm-readelf.exe'),'-h','-d',str(p)],text=True);assert 'libc++_shared.so' not in info
 (r/('Reports/mobile-touch4034/RUNNER-'+abi+'.txt')).write_text(info,encoding='utf-8')
 rows[abi]={'path':str(p),'sha256':hashlib.sha256(b).hexdigest(),'bytes':len(b),'machine':machine}
(r/'Build/mobile-touch4034/HOST_RUNNER_MANIFEST.json').write_text(json.dumps(rows,indent=2),encoding='utf-8');print(json.dumps(rows,indent=2))
