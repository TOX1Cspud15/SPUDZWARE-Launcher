"""Build only the pinned shader translator's host CLI, one compiler at a time."""
from pathlib import Path
import os, subprocess, json
R=Path(__file__).resolve().parents[2]
B=R/'Build/mobile-shader4028'; D=R/'Reports/mobile-shader4028'
V=R/'Build/shader-token4089/vendor/MobileGlues-fbc4e412e353302607ba36489b2dd573b5becb25/MobileGlues-cpp'
msvc=Path('D:/SPUDZWARE/TOOLS/desktop-rust/msvc/VC/Tools/MSVC/14.44.35207')
sdk=Path('D:/SPUDZWARE/TOOLS/desktop-rust/sdk'); inc=sdk/'microsoft.windows.sdk.cpp/c/Include/10.0.26100.0'; libs=sdk/'microsoft.windows.sdk.cpp.x64/c'
env=os.environ.copy(); env['PATH']=str(msvc/'bin/Hostx64/x64')+os.pathsep+env['PATH']
env['INCLUDE']=';'.join(str(x) for x in [msvc/'include',inc/'ucrt',inc/'shared',inc/'um'])
env['LIB']=';'.join(str(x) for x in [msvc/'lib/x64',libs/'ucrt/x64',libs/'um/x64'])
tools=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/cmake/3.22.1/bin'); cmake=tools/'cmake.exe'
args=[cmake,'-S',V/'3rdparty/SPIRV-Cross','-B',B/'cross-host','-G','Ninja',
      '-DCMAKE_MAKE_PROGRAM='+str(tools/'ninja.exe'),'-DCMAKE_C_COMPILER='+(msvc/'bin/Hostx64/x64/cl.exe').as_posix(),
      '-DCMAKE_CXX_COMPILER='+(msvc/'bin/Hostx64/x64/cl.exe').as_posix(),'-DCMAKE_BUILD_TYPE=Release','-DCMAKE_POLICY_DEFAULT_CMP0091=NEW','-DCMAKE_MSVC_RUNTIME_LIBRARY=MultiThreaded','-DCMAKE_EXE_LINKER_FLAGS=/NODEFAULTLIB:OLDNAMES.lib /alternatename:fileno=_fileno /alternatename:setmode=_setmode','-DCMAKE_CXX_FLAGS_RELEASE=/Od /DNDEBUG','-DCMAKE_C_FLAGS_RELEASE=/Od /DNDEBUG',
      '-DCMAKE_C_FLAGS=/MT','-DCMAKE_CXX_FLAGS=/MT','-DCMAKE_RC_COMPILER='+(sdk/'microsoft.windows.sdk.cpp/c/bin/10.0.26100.0/x64/rc.exe').as_posix(),'-DCMAKE_MT='+(sdk/'microsoft.windows.sdk.cpp/c/bin/10.0.26100.0/x64/mt.exe').as_posix(),
      '-DSPIRV_CROSS_ENABLE_TESTS=OFF','-DSPIRV_CROSS_ENABLE_HLSL=ON','-DSPIRV_CROSS_ENABLE_MSL=ON',
      '-DSPIRV_CROSS_ENABLE_CPP=ON','-DSPIRV_CROSS_ENABLE_REFLECT=ON','-DSPIRV_CROSS_ENABLE_UTIL=ON']
for name,cmd in [('cross-configure.txt',args),('cross-build.txt',[cmake,'--build',B/'cross-host','--target','spirv-cross','--parallel','1'])]:
    with (D/name).open('w',encoding='utf-8') as out:
        code=subprocess.call([str(x) for x in cmd],env=env,stdout=out,stderr=subprocess.STDOUT)
    if code: raise RuntimeError(str(D/name))
print('Pinned SPIRV-Cross host translator built; no Android changes.')
