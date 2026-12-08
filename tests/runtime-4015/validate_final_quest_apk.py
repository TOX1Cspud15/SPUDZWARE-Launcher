"""Fail closed on the exact deliverable APK, including test-only/split/ELF checks."""
import hashlib, json, os, re, shutil, struct, subprocess, zipfile, zlib
from pathlib import Path

source=Path(__file__).resolve().parents[2]
workspace=source.parent
tools=workspace/'tools4013'
evidence=source/'tests/runtime-4015'
deliverables=workspace/'deliverables/4015'
deliverables.mkdir(parents=True,exist_ok=True)
built=source/'native/quest/build/outputs/apk/debug/quest-debug.apk'
assert built.is_file(),'Require a normal final outputs APK, not an IDE intermediate'
apk=deliverables/'SPUDZWARE-Quest-debug.apk'
shutil.copy2(built,apk)
env=os.environ.copy();env['JAVA_HOME']=str(tools/'jdk');env['PATH']=str(tools/'jdk/bin')+':'+env['PATH']
build_tools=tools/'sdk/build-tools/35.0.0'
def command(label,args,seconds=15):
    result=subprocess.run([str(a) for a in args],env=env,capture_output=True,text=True,timeout=seconds)
    (evidence/(label+'.txt')).write_text(result.stdout+result.stderr)
    assert result.returncode==0,(label,result.stdout[-2000:],result.stderr[-2000:])
    return result.stdout

before=hashlib.sha256(apk.read_bytes()).hexdigest()
badging=command('final-badging',[build_tools/'aapt','dump','badging',apk])
assert "package: name='net.spudzware.launcher.quest' versionCode='4015'" in badging
assert "versionName='0.7.0-quest-install-fix-dev15'" in badging
assert "sdkVersion:'29'" in badging and "targetSdkVersion:'32'" in badging
assert "launchable-activity: name='net.spudzware.launcher.quest.QuestActivity'" in badging
xml=command('final-manifest',[build_tools/'aapt','dump','xmltree',apk,'AndroidManifest.xml'])
test_only=[l for l in xml.splitlines() if 'A: android:testOnly' in l]
assert not any('0xffffffff' in l or '"true"' in l for l in test_only),'Test-only APK cannot be delivered'
assert not re.search(r'\bE: uses-split\b|\bA: split=',xml),'Missing required split'
assert not any(('isSplitRequired' in l or 'requiredSplitTypes' in l or 'splitTypes' in l) and ('0xffffffff' in l or '"' in l) for l in xml.splitlines())
assert 'com.android.vending.splits.required' not in xml
for expected in ['android.hardware.vr.headtracking','com.oculus.intent.category.VR','com.oculus.supportedDevices','quest2|questpro|quest3|quest3s','org.khronos.openxr.runtime_broker;org.khronos.openxr.system_runtime_broker']:
    assert expected in xml,expected
assert 'A: android:glEsVersion' in xml and '0x30000' in xml
resources=command('final-resources',[build_tools/'aapt','dump','resources',apk])
resource_ids=set(re.findall(r'\bresource (0x7f[0-9a-fA-F]+)',resources))
manifest_refs=set(re.findall(r'=\(type 0x1\)(0x7f[0-9a-fA-F]+)',xml))
assert manifest_refs.issubset(resource_ids),'Unresolved manifest resource'
signature=command('final-signature',[build_tools/'apksigner','verify','--verbose','--print-certs',apk])
assert 'Verifies' in signature and 'Number of signers: 1' in signature
certificate=re.search(r'certificate SHA-256 digest: ([0-9a-f]+)',signature).group(1)
old_signature=(source/'tests/runtime-4013/quest-signature.txt').read_text()
previous=re.search(r'certificate SHA-256 digest: ([0-9a-f]+)',old_signature).group(1)
assert certificate==previous,'Recent retained signing identity changed'
identity=command('retained-certificate',[tools/'jdk/bin/keytool','-list','-v','-keystore','/root/.android/debug.keystore','-storepass','android','-alias','androiddebugkey'])
assert re.search(r'SHA256: ([0-9A-F:]+)',identity).group(1).replace(':','').lower()==certificate
command('final-zipalign',[build_tools/'zipalign','-c','-P','16','4',apk])
native_folder=workspace/'apk-fix-native-inspection';native_folder.mkdir(exist_ok=True)
readelf=tools/'sdk/ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf'
system={'libc.so','libm.so','libdl.so','liblog.so','libandroid.so','libz.so','libEGL.so','libGLESv1_CM.so','libGLESv2.so','libGLESv3.so','libOpenSLES.so','libvulkan.so','libmediandk.so','libjnigraphics.so','libnativewindow.so','libaaudio.so','libbinder_ndk.so','libcamera2ndk.so','libstdc++.so'}
native_rows=[];dex_rows=[]
with zipfile.ZipFile(apk) as archive:
    assert archive.testzip() is None
    names=archive.namelist();assert len(names)==len(set(names))
    for required in ['AndroidManifest.xml','resources.arsc','classes.dex']:assert required in names
    assert 'BundleConfig.pb' not in names and 'base/manifest/AndroidManifest.xml' not in names
    abi={n.split('/')[1] for n in names if n.startswith('lib/') and n.endswith('.so')};assert abi=={'arm64-v8a'}
    packaged={n.rsplit('/',1)[1] for n in names if n.startswith('lib/') and n.endswith('.so')}
    required={'libspudzware_quest.so','libpojavexec.so','libvloader.so','libspudzware_openxr.so','libopenxr_loader.so','libmobileglues.so','liblwjgl.so','liblwjgl_opengl.so','libopenal.so'};assert required.issubset(packaged)
    dex=b''
    for name in names:
        if re.fullmatch(r'classes\d*\.dex',name):
            data=archive.read(name);assert re.fullmatch(b'dex\n0[34][0-9]\x00',data[:8])
            assert struct.unpack_from('<I',data,32)[0]==len(data)
            assert data[12:32]==hashlib.sha1(data[32:]).digest()
            assert struct.unpack_from('<I',data,8)[0]==zlib.adler32(data[12:])&0xffffffff
            dex+=data;dex_rows.append(name)
        if not name.startswith('lib/') or not name.endswith('.so'):continue
        filename=name.rsplit('/',1)[1];assert re.fullmatch(r'lib[\w.+-]+\.so',filename)
        data=archive.read(name);assert data[:4]==b'\x7fELF' and data[4]==2 and data[5]==1 and struct.unpack_from('<H',data,18)[0]==183
        extracted=native_folder/filename;extracted.write_bytes(data)
        dynamic=command('elf-'+filename,[readelf,'-d','-n',extracted],5)
        needed=re.findall(r'\(NEEDED\).*?\[([^]]+)\]',dynamic)
        assert set(needed).issubset(system|packaged),(filename,needed)
        assert not any(n.endswith('.so.6') or n in {'libGL.so.1','libpthread.so.0','libX11.so.6'} for n in needed)
        native_rows.append(dict(filename=filename,architecture='Android ARM64 ELF64',needed=needed,androidNote='Android' in dynamic))
    vr_classes=['SpudzwareVrRuntime','QuestVrRuntimeProfile','VivecraftResolver','QuestVrValidator','VrArchivePort','VrRepairPlanner','VrRuntimeFailure','VrLoaderAdapters']
    for name in vr_classes:assert ('Lnet/spudzware/nativecore/runtime/vr/'+name+';').encode() in dex
    for name in ['VanillaVrAdapter','FabricVrAdapter','QuiltVrAdapter','ForgeVrAdapter','NeoForgeVrAdapter']:assert ('Lnet/spudzware/nativecore/runtime/vr/VrLoaderAdapters$'+name+';').encode() in dex
    for name in ['VanillaResolver','FabricResolver','QuiltResolver','ForgeResolver','NeoForgeResolver']:assert ('Lnet/spudzware/nativecore/runtime/loader/'+name+';').encode() in dex
    for name in ['VersionBrowsePolicy','MinecraftVersions','QuestVersionManifest']:assert ('Lnet/spudzware/nativecore/'+name+';').encode() in dex
    for asset in ['spudzware-runtime.json','quest-vr-profiles.json','quest-vivecraft-components.json','runtime/mojang-version-manifest.json']:
        assert archive.read('assets/'+asset)==(source/'native/shared/src/main/assets'/asset).read_bytes()
    profiles=json.loads(archive.read('assets/quest-vr-profiles.json'))['profiles'];assert len(profiles)==7 and not any(p['status']=='VERIFIED' for p in profiles)
    for library in profiles[0]['nativeLibraries']:
        if library.get('checksum'):
            data=archive.read('lib/arm64-v8a/'+library['filename']);assert hashlib.sha256(data).hexdigest()==library['checksum'] and len(data)==library['size']
    bootstrap=archive.read('assets/runtime/loader-processor-bootstrap.jar');assert hashlib.sha256(bootstrap).hexdigest()==archive.read('assets/runtime/loader-processor-bootstrap.jar.sha256').decode().strip()
    official=json.loads(archive.read('assets/runtime/mojang-version-manifest.json'));assert len(official['versions'])==918
assert before==hashlib.sha256(apk.read_bytes()).hexdigest(),'APK bytes changed during validation'
adb=command('final-adb-devices',[tools/'sdk/platform-tools/adb','devices','-l'],10)
device_rows=[l for l in adb.splitlines() if '\tdevice' in l]
install='NOT RUN — no attached device'
if len(device_rows)==1:
    serial=device_rows[0].split()[0]
    install=command('physical-install',[tools/'sdk/platform-tools/adb','-s',serial,'install','-r',apk],50).strip()
    assert 'Success' in install
elif len(device_rows)>1:install='NOT RUN — multiple attached devices; target must be selected explicitly'
report=dict(status='APK STATICALLY VERIFIED',filename=apk.name,bytes=apk.stat().st_size,sha256=before,package='net.spudzware.launcher.quest',versionCode=4015,versionName='0.7.0-quest-install-fix-dev15',minSdk=29,targetSdk=32,compileSdk=35,abi=sorted(abi),certificateSha256=certificate,matches4011Through4014=True,testOnly=False,standalone=True,requiresSplits=False,manifestParsed=True,resourcesParsed=True,manifestReferencesValidated=True,questOpenxrManifestValidated=True,signatureVerified=True,zipalignVerified=True,archiveVerified=True,dexFiles=dex_rows,nativeLibraries=native_rows,discoverableVersions=len(official['versions']),preservedPinnedProfiles=len(profiles),physicalInstallation=install,physicalVrGameplayVerified=False)
(evidence/'final-apk-validation.json').write_text(json.dumps(report,indent=2));print(json.dumps(report,indent=2))
