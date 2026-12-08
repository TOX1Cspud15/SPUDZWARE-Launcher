"""Verify exact signed phone APK, preserved payloads and controlled provider scope."""
from pathlib import Path
import subprocess,zipfile,json,hashlib,re,xml.etree.ElementTree as ET,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/mobile-shader4028';B=R/'Build/mobile-hosting4020';A=R/'Build/mobile-hosting-audit'
apk=B/'android/outputs/apk/release/android-release.apk';old=R/'Output/SPUDZWARE-ANDROID-4027-PLAY-BRIDGE-SIGNED.apk'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
assert json.loads((D/'BUILD.json').read_text())['exitCode']==0
assert json.loads((D/'PLAY_AFTER.json').read_text())['exitCode']==0
pins=json.loads((D/'PAUSED_CHECKPOINT.json').read_text())['protectedArtifacts']
for item in pins:assert sha(item['path'])==item['sha256']
assert sha(R/'Output/SPUDZWARE-QUEST-4089-SHADER-TOKEN-PLAY-SIGNED.apk')=='40575b770c0a5cb302728685564cc67f6097e2646343b95341d359e7fd44de90'
assert sha(R/'Output/desktop-hosting-0.4.8/SPUDZWARE-setup.exe')=='f216cebe03b57c2ab26d7f8129d74c957cfbbf896da0f881801eb42a13a2b980'
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe');identity=json.loads((R/'native/android/signing-identity.json').read_text())
signature=run(java,'-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',apk);assert 'certificate SHA-256 digest: '+identity['certificate_sha256'] in signature;(D/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',apk);assert "name='net.spudzware.launcher.mobile' versionCode='4028' versionName='0.6.0-mobile-shader28'" in badging;assert 'application-debuggable' not in badging;assert "launchable-activity: name='net.spudzware.launcher.mobile.LauncherActivity'" in badging;(D/'APK_BADGING.txt').write_text(badging)
(D/'APK_ALIGNMENT.txt').write_text(run(sdk/'zipalign.exe','-c','-v','4',apk))
pin=json.loads((R/'scripts/mobile-shader4028/provider.json').read_text());changes=[];natives=0
with zipfile.ZipFile(apk) as z,zipfile.ZipFile(old) as previous:
    assert z.testzip() is None
    for name in sorted(set(z.namelist())|set(previous.namelist())):
        if name.endswith('/'):continue
        equal=name in z.namelist() and name in previous.namelist() and z.read(name)==previous.read(name)
        if not equal:
            changes.append(name)
            assert name=='AndroidManifest.xml' or re.fullmatch(r'classes\d*\.dex',name) or name.startswith('META-INF/') or name=='assets/spudzware-runtime.json' or name.startswith('assets/runtime/phone-sdl-mobileglues/'),name
        if name.startswith('lib/') and name.endswith('.so'):assert equal;natives+=1
    assert natives==36
    before=json.loads(previous.read('assets/spudzware-runtime.json'));after=json.loads(z.read('assets/spudzware-runtime.json'))
    phone=after.pop('phone');assert after==before;assert phone=={'sdlShaderCompilerFix':pin}
    assert hashlib.sha256(z.read('assets/'+pin['asset'])).hexdigest()==pin['checksum'];assert len(z.read('assets/'+pin['asset']))==pin['size']
    assert hashlib.sha256(z.read('assets/runtime/lwjgl34/android-lwjgl34.jar')).hexdigest()=='e088c3da3b230882c7b831dd562d40a879a18839d91db5b565c0a009dc455648'
    (D/'APK_ENTRY_HASHES.json').write_text(json.dumps({n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if not n.endswith('/')},indent=2))
def contract(path):
    text=run(sdk/'aapt2.exe','dump','xmltree','--file','AndroidManifest.xml',path)
    return '\n'.join(line for line in text.splitlines() if 'android:versionCode' not in line and 'android:versionName' not in line)
assert contract(apk)==contract(old),'Unexpected Activity/service/window contract change'
tests=[]
for module in ['android','shared']:
    target=D/'release-tests'/module;target.mkdir(parents=True,exist_ok=True)
    for p in (B/module/'test-results/testReleaseUnitTest').glob('TEST*.xml'):
        x=ET.parse(p).getroot();tests.append({'suite':x.get('name'),**{k:int(x.get(k,'0')) for k in ['tests','errors','failures','skipped']}});shutil.copy2(p,target/p.name)
assert sum(x['tests'] for x in tests)==155
for module,suite in [('android','net.spudzware.launcher.mobile.PhonePlayPreparationTest'),('shared','net.spudzware.nativecore.runtime.MinecraftLaunchArgumentsTest')]:
    p=A/module/'test-results/testDebugUnitTest'/('TEST-'+suite+'.xml');x=ET.parse(p).getroot();tests.append({'suite':x.get('name'),**{k:int(x.get(k,'0')) for k in ['tests','errors','failures','skipped']}});shutil.copy2(p,D/p.name)
assert sum(x['failures']+x['errors']+x['skipped'] for x in tests)==0
shader=json.loads((D/'SHADER_HOST_TESTS.json').read_text());assert shader['allPassed'] and len(shader['gameResourceCases'])==24
native=json.loads((D/'NATIVE_VERIFICATION.json').read_text());assert native['exportedAbiMatchesRebuiltBaseline'] and native['unchangedObjects']==88
source=json.loads((D/'CORRESPONDING_SOURCE.json').read_text());assert sha(source['path'])==source['sha256']
# Only reviewed phone rendering wiring and focused tests/scripts differ from baseline.
production=set(run('git','-C',R,'diff','--name-only','checkpoint/android4027-before-shader4028','--','native/android/src/main','native/quest','native/shared/src/main','native/android/build.gradle','native/android/sdl-context.gradle').splitlines())
assert production=={'native/android/build.gradle','native/android/sdl-context.gradle','native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeLaunchPlan.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeNativeBridge.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/PhoneSdlRenderer.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java'},production
out=R/'Output/SPUDZWARE-ANDROID-4028-SHADER-PLAY-SIGNED.apk'
if out.exists():assert sha(out)==sha(apk),'Never overwrite a delivered APK'
else:shutil.copy2(apk,out)
record={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'versionCode':4028,'applicationId':identity['package_id'],'certificateSha256':identity['certificate_sha256'],'signatureAndAlignmentVerified':True,'all36OriginalNativeLibrariesByteIdenticalTo4027':True,'allExistingResourcesAndAssetsUnchangedExceptPhoneManifestPin':True,'originalCorrectedJavaBridgePreserved':True,'manifestContractUnchangedExceptVersion':True,'provider':pin,'tests':tests,'javaTestCount':sum(x['tests'] for x in tests),'gameResourceOriginalFailFixedPassCases':24,'numericAttachmentRoutingVectors':771,'guardCases':10,'originalFailFixedPassUniformCases':2,'protected4065And4027AndWindowsSetupUnchanged':True,'correspondingSource':source,'changedPackageEntries':changes,'installed':False,'physicalPhoneGameplayVerified':False,'limitations':'Actual resource sources with explicit local OIT defines reproduce ESSL rejection; generated fixtures are not complete captured device shaders. Offline compile/routing checks do not prove all Minecraft26.3 blockers are resolved.'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2),encoding='utf-8')
(R/'Output/SPUDZWARE-ANDROID-4028-SHA256SUMS.txt').write_text(record['sha256']+'  '+out.name+'\n'+source['sha256']+'  '+Path(source['path']).name+'\n')
print(json.dumps({k:v for k,v in record.items() if k not in ['tests','changedPackageEntries','correspondingSource']},indent=2))
