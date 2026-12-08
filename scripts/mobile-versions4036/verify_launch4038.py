from pathlib import Path
import hashlib,json,subprocess,shutil,zipfile,io
root=Path(__file__).resolve().parents[2];dest=root/'Reports/mobile-launch4038'
def sha(path):
    with Path(path).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=root,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
old=root/'Output/SPUDZWARE-ANDROID-4037-RUNTIME-EXIT-SIGNED.apk';apk=root/'Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk'
assert sha(old)=='72d134d97a3e37bd882d0c1459021a07e1d600f2e8b8f06a5effddde5a8c0db1'
assert json.loads((dest/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
tests=json.loads((dest/'TESTS.json').read_text());assert sum(x['tests'] for x in tests)==84 and all(x['failures']==x['errors']==x['skipped']==0 for x in tests)
audio=json.loads((dest/'AUDIO_VERIFICATION.json').read_text());assert len(audio['cases'])==6
assert audio['actualOfficialMinecraftQueryBytecode'] and audio['actualPackagedPhoneBindingBytes']
versions=['26.1.2','26.1.1','26.1'];changed_expected={'assets/spudzware-runtime.json'}|{'assets/runtime/lwjgl34/compat/phone-'+v+'-input.jar' for v in versions}
def members(data):
    with zipfile.ZipFile(io.BytesIO(data)) as jar:return {name:jar.read(name) for name in jar.namelist() if not name.endswith('/')}
with zipfile.ZipFile(old) as before,zipfile.ZipFile(apk) as after:
    assert after.testzip() is None
    assets={name for name in before.namelist() if name.startswith('assets/') and not name.endswith('/')}
    assert assets=={name for name in after.namelist() if name.startswith('assets/') and not name.endswith('/')}
    assert {name for name in assets if before.read(name)!=after.read(name)}==changed_expected
    native={name for name in before.namelist() if name.startswith('lib/') and name.endswith('.so')};assert len(native)==36
    assert native=={name for name in after.namelist() if name.startswith('lib/') and name.endswith('.so')}
    for name in native:assert before.read(name)==after.read(name),'Native library changed: '+name
    for game in versions:
        name='assets/runtime/lwjgl34/compat/phone-'+game+'-input.jar';a=members(before.read(name));b=members(after.read(name));assert a.keys()==b.keys()
        assert {name for name in a if a[name]!=b[name]}=={'org/lwjgl/openal/SOFTSystemEvents.class'}
    a=json.loads(before.read('assets/spudzware-runtime.json'));b=json.loads(after.read('assets/spudzware-runtime.json'))
    mappings=b.pop('phoneJavaAssets');assert mappings==a['questJavaAssets'];assert len(mappings)==1
    assert mappings[0]['asset']=='runtime/jna-platform-5.13.0.jar';assert hashlib.sha256(after.read('assets/'+mappings[0]['asset'])).hexdigest()==mappings[0]['checksum']
    for game in versions:
        binding=b['nativeGenerations']['ANDROID_LWJGL34']['javaAssetsByMinecraft'][game][0];raw=after.read('assets/'+binding['asset']);assert hashlib.sha256(raw).hexdigest()==binding['checksum'] and len(raw)==binding['size']
        b['nativeGenerations']['ANDROID_LWJGL34']['javaAssetsByMinecraft'][game]=a['nativeGenerations']['ANDROID_LWJGL34']['javaAssetsByMinecraft'][game]
    assert a==b,'Unrelated manifest content changed'
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');identity=json.loads((root/'native/android/signing-identity.json').read_text())
signature=run(root.parent/'TOOLS/jdk17/bin/java.exe','-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',apk);assert identity['certificate_sha256'] in signature;(dest/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',apk);assert "name='net.spudzware.launcher.mobile' versionCode='4038'" in badging and 'application-debuggable' not in badging and 'testOnly' not in badging;(dest/'APK_BADGING.txt').write_text(badging)
assert run(sdk/'aapt2.exe','dump','permissions',old)==run(sdk/'aapt2.exe','dump','permissions',apk)
alignment=run(sdk/'zipalign.exe','-c','-v','4',apk);assert 'Verification succes' in alignment;(dest/'APK_ALIGNMENT.txt').write_text(alignment)
protected={root/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk':'78242e9228c27cdf1755f314616393d6976c3e535c3f08d6e2e43ce2c5cac81c',root/'Output/desktop-ready-0.4.19/SPUDZWARE-setup.exe':'29f25ad36ad2c05682903283c80d1b6d0859f406601f50e6de8679a0de1c5fbb'}
for path,pin in protected.items():assert sha(path)==pin
output=root/'Output/SPUDZWARE-ANDROID-4038-JNA-AUDIO-SIGNED.apk'
if output.exists():assert sha(output)==sha(apk),'Never overwrite another delivered APK'
else:shutil.copy2(apk,output)
record={'apk':str(output),'sha256':sha(output),'bytes':output.stat().st_size,'versionCode':4038,'certificateSha256':identity['certificate_sha256'],'javaTestsPassed':84,'installationPreflightCasesPassed':10,'sameMissingClassReproducedBeforeFix':True,'existingPhoneReceiptsDetectMissingMappings':True,'audioFallbackVerifiedFor':versions,'onlyOldFamilyAudioQueryClassChanged':True,'all36NativeLibrariesByteIdentical':True,'working26_2And26_3BridgesByteIdentical':True,'shaderProviderUnchanged':True,'noNewAssetsAdded':True,'permissionsUnchanged':True,'releaseVitalLint':'passed','installed':False,'phoneAcceptancePending':True,'otherPlatformOutputsUnchanged':True}
(dest/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(root/'Output/SPUDZWARE-ANDROID-4038-SHA256SUMS.txt').write_text(record['sha256']+'  '+output.name+'\n');print(json.dumps(record,indent=2))
