"""Compile only the launcher home library using the existing Android SDK/NDK."""
from pathlib import Path
import json,os,shutil,subprocess,time,sys
R=Path(__file__).resolve().parents[2];D=R/'Reports/valley4099';B=R/'Build/valley4099/native';B.mkdir(parents=True,exist_ok=True)
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');cmake=sdk/'cmake/3.22.1/bin/cmake.exe'
subprocess.run([sys.executable,str(R/'scripts/valley4099/prepare_shaders.py')],cwd=R,check=True)
prefab=R/'Build/surfacelifetime4065/cxx/quest/RelWithDebInfo/4j19s3f1/prefab/arm64-v8a/prefab/lib/aarch64-linux-android/cmake/OpenXR'
assert (prefab/'OpenXRConfig.cmake').is_file();assert shutil.disk_usage(R).free>2*1024**3
commands=[ [str(cmake),'-S',str(R/'native/quest/src/main/cpp'),'-B',str(B),'-G','Ninja',
 '-DCMAKE_MAKE_PROGRAM='+str(sdk/'cmake/3.22.1/bin/ninja.exe'),'-DCMAKE_TOOLCHAIN_FILE='+str(sdk/'ndk/27.2.12479018/build/cmake/android.toolchain.cmake'),
 '-DANDROID_ABI=arm64-v8a','-DANDROID_PLATFORM=android-29','-DANDROID_STL=c++_shared','-DCMAKE_BUILD_TYPE=RelWithDebInfo','-DOpenXR_DIR='+str(prefab)],
 [str(cmake),'--build',str(B),'--parallel','1'] ]
start=time.monotonic()
with (D/'NATIVE_BUILD.log').open('wb') as log:
 for command in commands:
  result=subprocess.run(command,cwd=R,stdout=log,stderr=subprocess.STDOUT,timeout=180,creationflags=subprocess.CREATE_NO_WINDOW)
  if result.returncode:raise SystemExit('Launcher native build failed; inspect Reports/valley4099/NATIVE_BUILD.log')
(D/'NATIVE_BUILD.json').write_text(json.dumps(dict(result='PASSED',seconds=round(time.monotonic()-start,2),library=str(B/'libspudzware_quest.so'),scope='Launcher home only; all game libraries frozen'),indent=2))
print('Launcher home library built; no game native library was compiled.')
