"""Package LGPL corresponding vendor source, exact dependencies and build recipe."""
from pathlib import Path
import json,zipfile,hashlib,ast
R=Path(__file__).resolve().parents[2];B=R/'Build/shader-token4089';D=R/'Reports/shader-token4089'
out=R/'Output/SPUDZWARE-QUEST-4089-MOBILEGLUES-SOURCE.zip'
assert not out.exists(),'Never overwrite a delivered source archive'
deps=json.loads((D/'DEPENDENCIES.json').read_text(encoding='utf-8'))
for d in deps['dependencies']:d['archive']=Path(d['archive']).name
readme='''SPUDZWARE Quest4089 MobileGlues corresponding source

MobileGlues fbc4e412e353302607ba36489b2dd573b5becb25, LGPL-2.1-only.
Adapted by SPUDZWARE on2026-10-20. All upstream notices/licenses remain in
the complete original archives. The four gitlink source archives retain their
own license notices; see each archive and DEPENDENCIES.json for exact pins.
Profiling is disabled; Perfetto is not linked or needed for this build.

The adaptation changes only gl/glsl/glsl_for_es.cpp: uniform keyword boundaries
and an isolated cache key so previously corrupted converted shaders cannot be
reused. Existing cache data is not removed. It does not suppress compiler errors.
See mobileglues-uniform-token.patch and patch_uniform.py for the complete change.

To build on Windows, install Python3.12 or later, Android NDK27.2.12479018,
CMake3.22.1 and Ninja. Extract this ZIP, then run:
python build_corresponding.py --ndk C:/Android/ndk/27.2.12479018 --cmake C:/Android/cmake/3.22.1/bin/cmake.exe --ninja C:/Android/cmake/3.22.1/bin/ninja.exe --out C:/Build/mobileglues4089
Choose paths matching your SDK and a NEW output directory. All source dependencies
are included; the builder performs no network operations and uses one worker.
CMake flags: arm64-v8a, android-26, c++_static, RelWithDebInfo. Strip with
llvm-strip --strip-unneeded. Build paths/toolchain metadata may affect byte identity.
The original baseline and adapted builds have the same exported ABI; only the
shader-conversion object changes. See NATIVE_VERIFICATION.json.

This archive is required vendor corresponding source, not a replacement launcher
or backup of accounts/worlds. It contains no Minecraft proprietary assets or
signing secrets. The application selects this provider only for Quest SDL
(ANDROID_LWJGL34). Legacy GLFW/1.21.11 and phone retain the original provider.
Native object tests do not establish physical Quest gameplay success.
'''
files={
 'archives/mobileglues-source.tar.gz':R/'native/third-party/runtime/mobileglues-source.tar.gz',
 'LICENSE.txt':B/'provider/LICENSE.txt',
 'patch_uniform.py':Path(__file__).with_name('patch_uniform.py'),
 'build_corresponding.py':Path(__file__).with_name('build_corresponding.py'),
 'mobileglues-uniform-token.patch':D/'mobileglues-uniform-token.patch',
 'NATIVE_VERIFICATION.json':D/'NATIVE_VERIFICATION.json',
 'UNIFORM_HOST_TESTS.json':D/'UNIFORM_HOST_TESTS.json',
}
for d in deps['dependencies']:files['archives/'+d['archive']]=B/'dependency-archives'/d['archive']
for name in ['build_corresponding.py','patch_uniform.py']:ast.parse(files[name].read_text(encoding='utf-8'))
with zipfile.ZipFile(out,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=1) as z:
    for name,path in files.items():z.write(path,name)
    z.writestr('DEPENDENCIES.json',json.dumps(deps,indent=2));z.writestr('README.txt',readme)
with zipfile.ZipFile(out) as z:
    assert z.testzip() is None
    for name,path in files.items():assert z.read(name)==path.read_bytes()
with out.open('rb') as f:pin=hashlib.file_digest(f,'sha256').hexdigest()
with (R/'Output/SPUDZWARE-QUEST-4089-SHA256SUMS.txt').open('a',encoding='utf-8') as f:f.write(pin+'  '+out.name+'\n')
(D/'CORRESPONDING_SOURCE.json').write_text(json.dumps({'path':str(out),'sha256':pin,'bytes':out.stat().st_size,'license':'LGPL-2.1-only; dependency licenses retained in archives','fullVendorSourceAndFourPinnedDependencies':True,'noSigningSecretsOrMinecraftAssets':True},indent=2),encoding='utf-8')
print(out,pin)
