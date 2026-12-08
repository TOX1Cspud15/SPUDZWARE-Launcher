"""Deliver LGPL corresponding source and all exact build dependencies; no game assets."""
from pathlib import Path
import json,zipfile,hashlib,ast
R=Path(__file__).resolve().parents[2];S=Path(__file__).parent;D=R/'Reports/mobile-shader4028';B=R/'Build/mobile-shader4028'
out=R/'Output/SPUDZWARE-ANDROID-4028-MOBILEGLUES-SOURCE.zip'
assert not out.exists(),'Never overwrite delivered corresponding source'
deps=json.loads((R/'Reports/shader-token4089/DEPENDENCIES.json').read_text())
files={'archives/mobileglues-source.tar.gz':R/'native/third-party/runtime/mobileglues-source.tar.gz','LICENSE.txt':B/'provider/LICENSE.txt','patch_uniform.py':R/'scripts/quest-shader4089/patch_uniform.py','NATIVE_VERIFICATION.json':D/'NATIVE_VERIFICATION.json','SHADER_HOST_TESTS.json':D/'SHADER_HOST_TESTS.json','mobileglues-phone4028.patch':D/'mobileglues-phone4028.patch'}
for name in ['patch_provider.py','fragment_output.cpp.inc','build_corresponding.py','provider.json']:files[name]=S/name
for dep in deps['dependencies']:
    src=Path(dep['archive']);dep['archive']=src.name;files['archives/'+src.name]=src
for name,path in files.items():
    if name.endswith('.py'):ast.parse(path.read_text(encoding='utf-8'))
readme='''SPUDZWARE Android phone4028 MobileGlues corresponding source

MobileGlues commit fbc4e412e353302607ba36489b2dd573b5becb25, LGPL-2.1-only.
Adapted by SPUDZWARE on October20,2026. Original notices/licenses are retained
in the complete vendor archive and four pinned source dependency archives.
Dependencies retain their respective licenses, including SPIRV-Cross's
Apache-2.0/MIT terms. Profiling is disabled; Perfetto is neither required nor linked.

The only changed vendor source file is MobileGlues-cpp/gl/glsl/glsl_for_es.cpp:
whole-token uniform keyword recognition; expansion of the canonical bounded
OIT coefficient-copy loop into constant output-array/component indices; new
shader-cache namespace preserving old cache data. All output values, attachment
locations, component routing and surrounding shader calculations are preserved.
Unsupported shader shapes continue through normal compiler validation unchanged.
This does not disable transparency, swallow errors or replace the graphics backend.

Build on Windows with Python3.12+, NDK27.2.12479018, CMake3.22.1 and Ninja:
python build_corresponding.py --ndk C:/Android/ndk/27.2.12479018 --cmake C:/Android/cmake/3.22.1/bin/cmake.exe --ninja C:/Android/cmake/3.22.1/bin/ninja.exe --out C:/Build/phone4028-provider
Use paths matching your installation and a NEW output directory. The builder
checks archive hashes, extracts original source/dependencies, applies both
patches and compiles ARM64/API26/c++_static/RelWithDebInfo with one worker.
No network, signing credentials, launcher checkout or phone is required.
Path/toolchain metadata may affect byte identity. See NATIVE_VERIFICATION.json
for object-level comparison:88/89 objects match the prior token-corrected build;
the rebuilt baseline exported ABI is unchanged, with no original exports missing.

The launcher selects this provider only for Android phone ARM64 SDL.
Legacy phone GLFW and all Quest provider selections remain unchanged.
Local compiler/routing tests do not establish physical gameplay success.
This archive intentionally includes no Minecraft proprietary assets, account
data, worlds, APK signing keys or user logs.
'''
with zipfile.ZipFile(out,'w',compression=zipfile.ZIP_DEFLATED,compresslevel=1) as z:
    for name,path in files.items():z.write(path,name)
    z.writestr('DEPENDENCIES.json',json.dumps(deps,indent=2));z.writestr('README.txt',readme)
with zipfile.ZipFile(out) as z:
    assert z.testzip() is None
    for name,path in files.items():assert z.read(name)==path.read_bytes()
with out.open('rb') as f:pin=hashlib.file_digest(f,'sha256').hexdigest()
(D/'CORRESPONDING_SOURCE.json').write_text(json.dumps({'path':str(out),'sha256':pin,'bytes':out.stat().st_size,'completeOriginalVendorSourceAndPinnedDependencies':True,'fullPatchAndStandaloneBuilder':True,'containsMinecraftAssetsOrSigningSecrets':False},indent=2),encoding='utf-8')
print(out,pin)
