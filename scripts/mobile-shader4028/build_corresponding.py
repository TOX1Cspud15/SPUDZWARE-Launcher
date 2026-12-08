"""Standalone corresponding-source builder. Requires Python3.12+, Android NDK27.2,
CMake3.22.1 and Ninja; no credentials, downloads, launcher or headset access.
Run from the extracted source delivery, not the application source checkout.
"""
from pathlib import Path
import argparse,tarfile,json,hashlib,shutil,subprocess,importlib.util
root=Path(__file__).resolve().parent
parser=argparse.ArgumentParser();parser.add_argument('--ndk',type=Path,required=True)
parser.add_argument('--cmake',type=Path,required=True);parser.add_argument('--ninja',type=Path,required=True)
parser.add_argument('--out',type=Path,required=True);args=parser.parse_args()
out=args.out.resolve();assert not out.exists(),'Choose a new output directory; existing files will not be overwritten'
pins=json.loads((root/'DEPENDENCIES.json').read_text(encoding='utf-8'))
def digest(p):
    with p.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def extract(path,destination,pin):
    assert digest(path)==pin,'Source archive checksum mismatch: '+str(path)
    destination.mkdir(parents=True,exist_ok=False)
    with tarfile.open(path) as archive:
        roots={Path(m.name).parts[0] for m in archive.getmembers()};assert len(roots)==1
        archive.extractall(destination,filter='data')
    return destination/next(iter(roots))
source=extract(root/'archives/mobileglues-source.tar.gz',out/'source',pins['sourceArchiveSha256'])
for index,dependency in enumerate(pins['dependencies']):
    archive=root/'archives'/Path(dependency['archive']).name
    dep=extract(archive,out/'dependencies'/str(index),dependency['sha256'])
    target=source/dependency['installedAt'];target.mkdir(parents=True,exist_ok=True)
    shutil.copytree(dep,target,dirs_exist_ok=True)
spec=importlib.util.spec_from_file_location('uniform_patch',root/'patch_provider.py')
patch=importlib.util.module_from_spec(spec);spec.loader.exec_module(patch)
cpp=source/'MobileGlues-cpp/gl/glsl/glsl_for_es.cpp'
cpp.write_text(patch.patch_source(cpp.read_text(encoding='utf-8')),encoding='utf-8')
build=out/'native'
def run(*args):subprocess.check_call([str(x) for x in args])
run(args.cmake,'-S',source/'MobileGlues-cpp','-B',build,'-G','Ninja',
    '-DCMAKE_MAKE_PROGRAM='+str(args.ninja.resolve()),
    '-DCMAKE_TOOLCHAIN_FILE='+str(args.ndk.resolve()/'build/cmake/android.toolchain.cmake'),
    '-DANDROID_ABI=arm64-v8a','-DANDROID_PLATFORM=android-26','-DANDROID_STL=c++_static',
    '-DCMAKE_BUILD_TYPE=RelWithDebInfo')
run(args.cmake,'--build',build,'--target','mobileglues','--parallel','1')
library=out/'libmobileglues.so';shutil.copy2(build/library.name,library)
strip=args.ndk/'toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-strip.exe'
run(strip,'--strip-unneeded',library)
print('Built ARM64 library:',library,'SHA256:',digest(library))
