"""Build only the launcher-scene library with the already installed NDK/OpenXR."""
from pathlib import Path
import os,subprocess,shutil,json,time
root=Path(__file__).resolve().parents[2];report=root/'Reports/quest-living4111';build=root/'Build/quest-living4111/native';build.mkdir(parents=True,exist_ok=True)
assert shutil.disk_usage(root).free>3*1024**3
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');cmake=sdk/'cmake/3.22.1/bin/cmake.exe'
prefab=root/'Build/surfacelifetime4065/cxx/quest/RelWithDebInfo/4j19s3f1/prefab/arm64-v8a/prefab/lib/aarch64-linux-android/cmake/OpenXR'
assert (prefab/'OpenXRConfig.cmake').is_file()
# An isolated build driver avoids rebuilding the unchanged Discord/game libraries.
driver=build/'driver';driver.mkdir(exist_ok=True)
(driver/'CMakeLists.txt').write_text('''cmake_minimum_required(VERSION 3.22.1)
project(spudzware_scene LANGUAGES CXX)
find_package(OpenXR REQUIRED CONFIG)
add_library(spudzware_quest SHARED "'''+(root/'native/quest/src/main/cpp/vr_home.cpp').as_posix()+'''")
target_compile_features(spudzware_quest PRIVATE cxx_std_17)
target_compile_definitions(spudzware_quest PRIVATE XR_USE_PLATFORM_ANDROID XR_USE_GRAPHICS_API_OPENGL_ES)
target_link_libraries(spudzware_quest PRIVATE OpenXR::openxr_loader android log dl EGL GLESv3)
''',encoding='utf-8')
commands=[[str(cmake),'-S',str(driver),'-B',str(build),'-G','Ninja',
 '-DCMAKE_MAKE_PROGRAM='+str(sdk/'cmake/3.22.1/bin/ninja.exe'),
 '-DCMAKE_TOOLCHAIN_FILE='+str(sdk/'ndk/27.2.12479018/build/cmake/android.toolchain.cmake'),
 '-DANDROID_ABI=arm64-v8a','-DANDROID_PLATFORM=android-29','-DANDROID_STL=c++_shared',
 '-DCMAKE_BUILD_TYPE=RelWithDebInfo','-DOpenXR_DIR='+str(prefab)],
 [str(cmake),'--build',str(build),'--parallel','1']]
env=dict(os.environ,TEMP=str(root/'Build/tmp'),TMP=str(root/'Build/tmp'));Path(env['TEMP']).mkdir(exist_ok=True)
start=time.monotonic()
with (report/'NATIVE-BUILD.log').open('wb') as log:
    for command in commands:
        result=subprocess.run(command,cwd=root,env=env,stdout=log,stderr=subprocess.STDOUT,timeout=180,creationflags=subprocess.CREATE_NO_WINDOW)
        if result.returncode:raise RuntimeError('Scene build failed; see NATIVE-BUILD.log')
(report/'NATIVE-BUILD.json').write_text(json.dumps({'passed':True,'seconds':round(time.monotonic()-start,2),'library':str(build/'libspudzware_quest.so'),'workers':1,'gameLibrariesRebuilt':False},indent=2)+'\n',encoding='utf-8')
print('Launcher/loading scenery library built; game libraries not rebuilt.')
