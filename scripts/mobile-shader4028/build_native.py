"""Rebuild one changed translation object using existing pinned source/dependency caches."""
from pathlib import Path
import tarfile,importlib.util,subprocess,shutil,hashlib,json,difflib
R=Path(__file__).resolve().parents[2];B=R/'Build/mobile-shader4028';D=R/'Reports/mobile-shader4028'
V=R/'Build/shader-token4089/vendor/MobileGlues-fbc4e412e353302607ba36489b2dd573b5becb25/MobileGlues-cpp';N=R/'Build/shader-token4089/native'
spec=importlib.util.spec_from_file_location('provider_patch',Path(__file__).with_name('patch_provider.py'));patch=importlib.util.module_from_spec(spec);spec.loader.exec_module(patch)
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
assert json.loads((D/'SHADER_HOST_TESTS.json').read_text())['allPassed']
with tarfile.open(R/'native/third-party/runtime/mobileglues-source.tar.gz') as archive:
    item=next(x for x in archive if x.name.endswith('/gl/glsl/glsl_for_es.cpp'));original=archive.extractfile(item).read().decode('utf-8')
fixed=patch.patch_source(original);target=V/'gl/glsl/glsl_for_es.cpp'
# The source is a disposable vendor build directory; previously delivered APKs,
# provider binaries and corresponding-source ZIPs remain immutable.
(D/'mobileglues-phone4028.patch').write_text(''.join(difflib.unified_diff(original.splitlines(True),fixed.splitlines(True),fromfile='a/MobileGlues-cpp/gl/glsl/glsl_for_es.cpp',tofile='b/MobileGlues-cpp/gl/glsl/glsl_for_es.cpp')),encoding='utf-8')
before={p.relative_to(N).as_posix():sha(p) for p in N.rglob('*.o')}
target.write_text(fixed,encoding='utf-8')
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');llvm=sdk/'ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin'
with (D/'native-build.txt').open('w',encoding='utf-8') as out:
    result=subprocess.call([str(sdk/'cmake/3.22.1/bin/cmake.exe'),'--build',str(N),'--target','mobileglues','--parallel','1'],stdout=out,stderr=subprocess.STDOUT)
assert result==0,'See native-build.txt'
after={p.relative_to(N).as_posix():sha(p) for p in N.rglob('*.o')};assert before.keys()==after.keys()
changed=[p for p in before if before[p]!=after[p]];assert changed==['CMakeFiles/mobileglues.dir/gl/glsl/glsl_for_es.cpp.o'],changed
provider=B/'provider';provider.mkdir(exist_ok=True);lib=provider/'libmobileglues.so';shutil.copy2(N/'libmobileglues.so',lib)
subprocess.check_call([str(llvm/'llvm-strip.exe'),'--strip-unneeded',str(lib)])
def symbols(p):return sorted(l.split()[-1] for l in subprocess.check_output([str(llvm/'llvm-nm.exe'),'-D','--defined-only',str(p)],text=True).splitlines() if len(l.split())>=3)
baseline=R/'Build/shader-token4089/baseline/libmobileglues.so';assert symbols(lib)==symbols(baseline)
original_packaged=R/'Build/sdl4088/frozen-libs/arm64-v8a/libmobileglues.so';assert not (set(symbols(original_packaged))-set(symbols(lib)))
shutil.copy2(R/'Build/shader-token4089/provider/LICENSE.txt',provider/'LICENSE.txt')
(provider/'SOURCE.txt').write_text('MobileGlues fbc4e412e353302607ba36489b2dd573b5becb25, LGPL-2.1-only. SPUDZWARE phone SDL shader adaptation: whole-token uniform parsing, constant-index OIT output copies, isolated shader cache key. Corresponding source: SPUDZWARE-ANDROID-4028-MOBILEGLUES-SOURCE.zip. No game assets are redistributed in the source package. Physical phone gameplay remains unverified.\n',encoding='utf-8')
pin={'asset':'runtime/phone-sdl-mobileglues/libmobileglues.so','abi':'arm64-v8a','checksum':sha(lib),'size':lib.stat().st_size}
Path(__file__).with_name('provider.json').write_text(json.dumps(pin,indent=2)+'\n',encoding='utf-8')
record={'objects':len(before),'changedObjectsComparedToQuest4089':changed,'unchangedObjects':len(before)-len(changed),'exportedAbiMatchesRebuiltBaseline':True,'missingOriginalExports':[],'provider':pin,'phoneGameplayVerified':False}
(D/'NATIVE_VERIFICATION.json').write_text(json.dumps(record,indent=2),encoding='utf-8');print(json.dumps(record,indent=2))
