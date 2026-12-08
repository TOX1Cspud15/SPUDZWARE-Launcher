"""One-worker build of the exact existing provider source/dependency pins. No headset operations."""
from pathlib import Path
import subprocess,os,json
R=Path(__file__).resolve().parents[2];B=R/'Build/shader-token4089';D=R/'Reports/shader-token4089'
sdk=Path(os.environ.get('LOCALAPPDATA','C:/Users/dmcgu/AppData/Local'))/'Android/Sdk';cmake=sdk/'cmake/3.22.1/bin/cmake.exe';ndk=sdk/'ndk/27.2.12479018'
source=B/'vendor/MobileGlues-fbc4e412e353302607ba36489b2dd573b5becb25/MobileGlues-cpp';build=B/'native'
def run(name,args):
    with (D/name).open('w',encoding='utf-8') as out:
        code=subprocess.call([str(x) for x in args],stdout=out,stderr=subprocess.STDOUT)
    assert code==0,'Native build failed: '+str(D/name)
run('native-configure.txt',[cmake,'-S',source,'-B',build,'-G','Ninja','-DCMAKE_MAKE_PROGRAM='+str(sdk/'cmake/3.22.1/bin/ninja.exe'),'-DCMAKE_TOOLCHAIN_FILE='+str(ndk/'build/cmake/android.toolchain.cmake'),'-DANDROID_ABI=arm64-v8a','-DANDROID_PLATFORM=android-26','-DANDROID_STL=c++_static','-DCMAKE_BUILD_TYPE=RelWithDebInfo'])
print('Original provider configure complete; building baseline one worker.',flush=True)
run('native-baseline-build.txt',[cmake,'--build',build,'--target','mobileglues','--parallel','1'])
print('Baseline provider built. No source patch applied yet.',flush=True)
