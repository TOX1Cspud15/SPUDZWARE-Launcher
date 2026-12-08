"""Apply only the reproduced token fix after the unmodified baseline has built."""
from pathlib import Path
import subprocess,hashlib,shutil,json,importlib.util,difflib
R=Path(__file__).resolve().parents[2];B=R/'Build/shader-token4089';D=R/'Reports/shader-token4089';native=B/'native'
source=B/'vendor/MobileGlues-fbc4e412e353302607ba36489b2dd573b5becb25/MobileGlues-cpp';target=source/'gl/glsl/glsl_for_es.cpp';lib=native/'libmobileglues.so'
def sha(p):return hashlib.sha256(Path(p).read_bytes()).hexdigest()
assert lib.is_file(),'Complete original baseline build first'
baseline=B/'baseline';baseline.mkdir(exist_ok=True);shutil.copy2(lib,baseline/lib.name)
before={p.relative_to(native).as_posix():sha(p) for p in native.rglob('*.o')};original=target.read_text(encoding='utf-8')
spec=importlib.util.spec_from_file_location('token_patch',Path(__file__).with_name('patch_uniform.py'));module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module);patched=module.patch_source(original)
target.write_text(patched,encoding='utf-8');(D/'mobileglues-uniform-token.patch').write_text(''.join(difflib.unified_diff(original.splitlines(True),patched.splitlines(True),fromfile='a/MobileGlues-cpp/gl/glsl/glsl_for_es.cpp',tofile='b/MobileGlues-cpp/gl/glsl/glsl_for_es.cpp')),encoding='utf-8')
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk');cmake=sdk/'cmake/3.22.1/bin/cmake.exe'
with (D/'native-fixed-build.txt').open('w',encoding='utf-8') as out:code=subprocess.call([str(cmake),'--build',str(native),'--target','mobileglues','--parallel','1'],stdout=out,stderr=subprocess.STDOUT)
assert code==0,'See native-fixed-build.txt'
after={p.relative_to(native).as_posix():sha(p) for p in native.rglob('*.o')};assert before.keys()==after.keys();changed=[p for p in before if before[p]!=after[p]];assert changed==['CMakeFiles/mobileglues.dir/gl/glsl/glsl_for_es.cpp.o'],changed
llvm=sdk/'ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin';provider=B/'provider';provider.mkdir(exist_ok=True);shutil.copy2(lib,provider/lib.name)
subprocess.check_call([str(llvm/'llvm-strip.exe'),'--strip-unneeded',str(provider/lib.name)])
root=source.parent;licenseFile=next(p for p in root.iterdir() if p.is_file() and p.name.lower().startswith('license'))
shutil.copy2(licenseFile,provider/'LICENSE.txt');(provider/'SOURCE.txt').write_text('MobileGlues source fbc4e412e353302607ba36489b2dd573b5becb25 with uniform keyword token-boundary repair and isolated shader-cache key. LGPL-2.1-only. Adapted by SPUDZWARE, 2026-10-20. Corresponding complete source/patch/dependency archives: SPUDZWARE-QUEST-4089-MOBILEGLUES-SOURCE.zip. Original provider remains packaged for legacy/phone; this library is selected only for Quest SDL. See scripts/quest-shader4089 and Reports/shader-token4089.\n',encoding='utf-8')
def symbols(path):
 text=subprocess.check_output([str(llvm/'llvm-nm.exe'),'-D','--defined-only',str(path)],text=True,encoding='utf-8');return sorted(line.split()[-1] for line in text.splitlines() if len(line.split())>=3)
assert symbols(baseline/lib.name)==symbols(provider/lib.name),'Shader correction changes exported ABI'
old=R/'Build/sdl4088/frozen-libs/arm64-v8a/libmobileglues.so';missing=sorted(set(symbols(old))-set(symbols(provider/lib.name)))
record={'baselineObjects':len(before),'changedObjects':changed,'unchangedObjects':len(before)-len(changed),'baselineSha256':sha(baseline/lib.name),'fixedUnstrippedSha256':sha(lib),'fixedStrippedSha256':sha(provider/lib.name),'fixedBytes':(provider/lib.name).stat().st_size,'sameExportsAsRebuiltBaseline':True,'missingOriginalExports':missing,'sourcePatch':'mobileglues-uniform-token.patch','physicalGameplayVerified':False}
(D/'NATIVE_VERIFICATION.json').write_text(json.dumps(record,indent=2),encoding='utf-8');print(json.dumps(record,indent=2));assert not missing,missing
