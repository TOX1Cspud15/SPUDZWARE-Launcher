"""Compile only the independent Discord adapter; never rebuild the game libraries."""
from pathlib import Path
import hashlib,json,subprocess,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/discord-presence';B=R/'Build/discord-presence';A=R/'native/quest/libs/discord_partner_sdk.aar'
assert hashlib.sha256(A.read_bytes()).hexdigest()=='b1b2491f1e1848c79fd6f1986d5aa1e0c8019e88a6e62c7be06b89e8e4870933'
out=B/'native/arm64-v8a';out.mkdir(parents=True,exist_ok=True);include=B/'sdk/prefab/modules/discord_partner_sdk/include';include.mkdir(parents=True,exist_ok=True)
with zipfile.ZipFile(A) as z:
    assert z.testzip() is None
    (out/'libdiscord_partner_sdk.so').write_bytes(z.read('jni/arm64-v8a/libdiscord_partner_sdk.so'))
    (include/'cdiscord.h').write_bytes(z.read('prefab/modules/discord_partner_sdk/include/cdiscord.h'))
ndk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/ndk/27.2.12479018/toolchains/llvm/prebuilt/windows-x86_64/bin')
args=[str(ndk/'clang++.exe'),'--target=aarch64-linux-android29','-shared','-fPIC','-std=c++17','-fno-exceptions','-fno-rtti','-nostdlib++','-O2','-Wall','-Wextra','-Werror','-Wl,--no-undefined','-Wl,-z,max-page-size=16384','-Wl,-soname,libspudzware_discord.so','-I'+str(include),str(R/'native/quest/src/main/cpp/discord_presence.cpp'),str(out/'libdiscord_partner_sdk.so'),'-llog','-o',str(out/'libspudzware_discord.so')]
p=subprocess.run(args,cwd=R,capture_output=True,text=True);(D/'ADAPTER_BUILD.log').write_text(p.stdout+p.stderr);assert p.returncode==0,p.stderr
libraries=[]
for name in ['libdiscord_partner_sdk.so','libspudzware_discord.so']:
    path=out/name;elf=subprocess.check_output([str(ndk/'llvm-readelf.exe'),'-h','-d',str(path)],text=True)
    (D/(name+'.elf.txt')).write_text(elf);assert 'AArch64' in elf
    if name=='libspudzware_discord.so':
        for forbidden in ['OpenXR','libEGL','libGLES','libSDL','libspudzware_quest']:assert forbidden not in elf
    libraries.append(dict(file=str(path),bytes=path.stat().st_size,sha256=hashlib.sha256(path.read_bytes()).hexdigest()))
(D/'ADAPTER_BUILD.json').write_text(json.dumps(dict(exitCode=0,sdkVersion='1.10.19337',aarSha256=hashlib.sha256(A.read_bytes()).hexdigest(),libraries=libraries,existingGameLibrariesRebuilt=False),indent=2))
print('Separate ARM64 Discord adapter compiled; original game libraries untouched.')
