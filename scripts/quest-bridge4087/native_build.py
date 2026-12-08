from pathlib import Path
import subprocess,json
r=Path(__file__).resolve().parents[2];d=r/'Reports/bridge-abi4087';b=r/'Build/bridge4087';sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');cmake=sdk/'cmake/3.22.1/bin/cmake.exe';prefab=r/'Build/surfacelifetime4065/cxx/shared/RelWithDebInfo/34n2b3x2/prefab/arm64-v8a/prefab'
assert prefab.is_dir();build=b/'cmake';out=b/'native-libs/arm64-v8a';out.mkdir(parents=True,exist_ok=True)
args=[str(cmake),'-S',str(r/'native/shared/src/main/cpp'),'-B',str(build),'-G','Ninja','-DCMAKE_MAKE_PROGRAM='+str(sdk/'cmake/3.22.1/bin/ninja.exe'),'-DCMAKE_TOOLCHAIN_FILE='+str(sdk/'ndk/27.2.12479018/build/cmake/android.toolchain.cmake'),'-DANDROID_ABI=arm64-v8a','-DANDROID_PLATFORM=android-26','-DANDROID_STL=c++_shared','-DCMAKE_BUILD_TYPE=RelWithDebInfo','-DSPUDZWARE_QUEST_COPY_AB=ON','-DCMAKE_FIND_ROOT_PATH='+str(prefab),'-DCMAKE_LIBRARY_OUTPUT_DIRECTORY='+str(out)]
for name,cmd in [('native-configure.txt',args),('native-build.txt',[str(cmake),'--build',str(build),'--target','pojavexec','--','-j1'])]:
 p=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8',errors='replace');(d/name).write_text(p.stdout+p.stderr,encoding='utf-8');print(name+' exit='+str(p.returncode),flush=True)
 if p.returncode:print((p.stdout+p.stderr)[-7000:]);raise SystemExit(p.returncode)
assert (out/'libpojavexec.so').is_file();print(str(out/'libpojavexec.so'))
