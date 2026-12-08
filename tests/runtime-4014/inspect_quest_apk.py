"""Inspect the one produced Quest APK; all subprocesses are bounded."""
import hashlib, json, os, re, shutil, struct, subprocess, zipfile
from pathlib import Path

source = Path(__file__).resolve().parents[2]
workspace = source.parent
tools = workspace / 'tools4013'
apk = source / 'native/quest/build/outputs/apk/debug/quest-debug.apk'
if not apk.is_file():
    apk = source / 'native/quest/build/intermediates/apk/debug/quest-debug.apk'
destination = workspace / 'deliverables/4014/SPUDZWARE-Quest-debug.apk'
env = os.environ.copy()
env.update(JAVA_HOME=str(tools/'jdk'))
env['PATH'] = str(tools/'jdk/bin') + ':' + env['PATH']
badging = subprocess.check_output([str(tools/'sdk/build-tools/35.0.0/aapt'), 'dump', 'badging', str(apk)], env=env, timeout=15, text=True)
assert "package: name='net.spudzware.launcher.quest' versionCode='4014'" in badging
assert "sdkVersion:'29'" in badging and "targetSdkVersion:'32'" in badging
signature = subprocess.check_output([str(tools/'sdk/build-tools/35.0.0/apksigner'), 'verify', '--verbose', '--print-certs', str(apk)], env=env, timeout=15, text=True)
certificate = re.search(r'certificate SHA-256 digest: ([0-9a-f]+)', signature).group(1)
identity = subprocess.check_output([str(tools/'jdk/bin/keytool'), '-list', '-v', '-keystore', '/root/.android/debug.keystore', '-storepass', 'android', '-alias', 'androiddebugkey'], env=env, timeout=10, text=True)
assert re.search(r'SHA256: ([0-9A-F:]+)', identity).group(1).replace(':', '').lower() == certificate
with zipfile.ZipFile(apk) as archive:
    assert archive.testzip() is None
    names = archive.namelist()
    assets = {}
    for name in ['spudzware-runtime.json', 'quest-vr-profiles.json', 'quest-vivecraft-components.json']:
        data = archive.read('assets/'+name)
        assert data == (source/'native/shared/src/main/assets'/name).read_bytes()
        assets[name] = json.loads(data)
    runtime = assets['spudzware-runtime.json']
    assert runtime['revision'] == 4014
    profiles = assets['quest-vr-profiles.json']['profiles']
    assert len(profiles) >= 7 and not any(p['status'] == 'VERIFIED' for p in profiles)
    assert any(p['minecraftVersion'] == '1.21.8' for p in profiles)
    catalog = assets['quest-vivecraft-components.json']
    assert len(catalog['components']) == 6
    abi = {n.split('/')[1] for n in names if n.startswith('lib/') and n.endswith('.so')}
    assert abi == {'arm64-v8a'}
    libraries = []
    for name in names:
        if not name.startswith('lib/') or not name.endswith('.so'): continue
        data = archive.read(name)
        assert data[:4] == b'\x7fELF' and data[4] == 2 and struct.unpack_from('<H', data, 18)[0] == 183
        libraries.append(name.rsplit('/', 1)[1])
    required = {'libpojavexec.so','libvloader.so','libspudzware_openxr.so','libopenxr_loader.so','libmobileglues.so','liblwjgl.so','liblwjgl_opengl.so','libopenal.so'}
    assert required.issubset(libraries)
    pinned = []
    for library in profiles[0]['nativeLibraries']:
        if not library.get('checksum'): continue
        data = archive.read('lib/arm64-v8a/'+library['filename'])
        assert hashlib.sha256(data).hexdigest() == library['checksum'] and len(data) == library['size']
        pinned.append(library['filename'])
    bootstrap = archive.read('assets/runtime/loader-processor-bootstrap.jar')
    assert hashlib.sha256(bootstrap).hexdigest() == archive.read('assets/runtime/loader-processor-bootstrap.jar.sha256').decode().strip()
    dex = b''.join(archive.read(n) for n in names if re.fullmatch(r'classes\d*\.dex', n))
    classes = ['SpudzwareVrRuntime','QuestVrRuntimeProfile','VivecraftResolver','QuestVrValidator','VrArchivePort','VrRepairPlanner','VrRuntimeFailure','VrLoaderAdapters']
    for name in classes: assert ('Lnet/spudzware/nativecore/runtime/vr/'+name+';').encode() in dex
    adapters = ['VanillaVrAdapter','FabricVrAdapter','QuiltVrAdapter','ForgeVrAdapter','NeoForgeVrAdapter']
    for name in adapters: assert ('Lnet/spudzware/nativecore/runtime/vr/VrLoaderAdapters$'+name+';').encode() in dex
destination.parent.mkdir(parents=True, exist_ok=True)
shutil.copy2(apk, destination)
report = dict(status='PASSED', apk=str(destination), bytes=destination.stat().st_size, sha256=hashlib.sha256(destination.read_bytes()).hexdigest(), package='net.spudzware.launcher.quest', versionCode=4014, minSdk=29, targetSdk=32, abi=sorted(abi), certificateSha256=certificate, preservedProfiles=len(profiles), componentRecipes=len(catalog['components']), nativeLibraries=libraries, verifiedNativePins=pinned, vrClasses=classes, vrAdapters=adapters, processorBootstrapPinVerified=True, filesInspected=True, physicalVrGameplayVerified=False)
(source/'tests/runtime-4014/quest-apk-inspection.json').write_text(json.dumps(report, indent=2))
(source/'tests/runtime-4014/quest-apk-signature.txt').write_text(signature)
print(json.dumps(report, indent=2))
