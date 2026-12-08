"""Phone controls-only release gate. Never installs or overwrites a delivered APK."""
from pathlib import Path
import hashlib,json,zipfile,subprocess,shutil,re,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];D=R/'Reports/mobile-controls4029';B=R/'Build/mobile-hosting4020';A=R/'Build/mobile-hosting-audit'
apk=B/'android/outputs/apk/release/android-release.apk';old=R/'Output/SPUDZWARE-ANDROID-4028-SHADER-PLAY-SIGNED.apk'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],encoding='utf-8',stderr=subprocess.STDOUT)
assert json.loads((D/'BUILD.json').read_text())['exitCode']==0
assert json.loads((D/'PLAY_AFTER.json').read_text())['exitCode']==0
assert sha(old)=='20f2067d9e39ffa1af359518b379399a1fb91b7e3d81417d1235765bedeb1045'
for item in json.loads((R/'Reports/mobile-shader4028/PAUSED_CHECKPOINT.json').read_text())['protectedArtifacts']:assert sha(item['path'])==item['sha256']
assert sha(R/'Output/SPUDZWARE-QUEST-4089-SHADER-TOKEN-PLAY-SIGNED.apk')=='40575b770c0a5cb302728685564cc67f6097e2646343b95341d359e7fd44de90'
assert sha(R/'Output/desktop-hosting-0.4.8/SPUDZWARE-setup.exe')=='f216cebe03b57c2ab26d7f8129d74c957cfbbf896da0f881801eb42a13a2b980'
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe');identity=json.loads((R/'native/android/signing-identity.json').read_text())
signature=run(java,'-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',apk);assert 'certificate SHA-256 digest: '+identity['certificate_sha256'] in signature;(D/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',apk);assert "name='net.spudzware.launcher.mobile' versionCode='4029' versionName='0.6.0-mobile-controls29'" in badging;assert 'application-debuggable' not in badging;assert "launchable-activity: name='net.spudzware.launcher.mobile.LauncherActivity'" in badging;(D/'APK_BADGING.txt').write_text(badging)
(D/'APK_ALIGNMENT.txt').write_text(run(sdk/'zipalign.exe','-c','-v','4',apk))
changes=[];natives=0
with zipfile.ZipFile(apk) as z,zipfile.ZipFile(old) as previous:
    assert z.testzip() is None
    for name in sorted(set(z.namelist())|set(previous.namelist())):
        if name.endswith('/'):continue
        equal=name in z.namelist() and name in previous.namelist() and z.read(name)==previous.read(name)
        if not equal:
            changes.append(name);assert name=='AndroidManifest.xml' or re.fullmatch(r'classes\d*\.dex',name) or name.startswith('META-INF/'),name
        if name.startswith('lib/') and name.endswith('.so'):assert equal;natives+=1
    assert natives==36
    assert hashlib.sha256(z.read('assets/runtime/phone-sdl-mobileglues/libmobileglues.so')).hexdigest()=='35504ed09efa0f437edb9f989eacea8bec272fb47ead36925dfa8eb5e9fa86e4'
    assert hashlib.sha256(z.read('assets/runtime/lwjgl34/android-lwjgl34.jar')).hexdigest()=='e088c3da3b230882c7b831dd562d40a879a18839d91db5b565c0a009dc455648'
    (D/'APK_ENTRY_HASHES.json').write_text(json.dumps({n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if not n.endswith('/')},indent=2))
def contract(path):return '\n'.join(line for line in run(sdk/'aapt2.exe','dump','xmltree','--file','AndroidManifest.xml',path).splitlines() if 'android:versionCode' not in line and 'android:versionName' not in line)
assert contract(apk)==contract(old),'Unexpected Activity/service/window manifest change'
tests=[]
for module in ['android','shared']:
    target=D/'release-tests'/module;target.mkdir(parents=True,exist_ok=True)
    for p in (B/module/'test-results/testReleaseUnitTest').glob('TEST*.xml'):
        x=ET.parse(p).getroot();tests.append({'suite':x.get('name'),**{k:int(x.get(k,'0')) for k in ['tests','errors','failures','skipped']}});shutil.copy2(p,target/p.name)
assert sum(x['tests'] for x in tests)==155
for name in ['CONTROLS_18_PASS.xml','PLAY_PASS.xml','LAUNCH_ARGUMENTS_PASS.xml']:
    p=D/name;x=ET.parse(p).getroot();tests.append({'suite':x.get('name'),**{k:int(x.get(k,'0')) for k in ['tests','errors','failures','skipped']}})
p=D/'FIRST_FRAME_PASS.xml';x=ET.parse(p).getroot()
assert int(x.get('tests'))==1 and x.find('testcase').get('name')=='actualFirstGameFrameCannotReshowTouchButtonsOverConnectedController'
tests.append({'suite':x.get('name')+'.FirstFrameIntegration',**{k:int(x.get(k,'0')) for k in ['tests','errors','failures','skipped']}})
p=A/'android/test-results/testDebugUnitTest/TEST-net.spudzware.nativecore.runtime.PhoneSdlInputModeTest.xml';x=ET.parse(p).getroot();assert int(x.get('tests'))==3
tests.append({'suite':x.get('name'),**{k:int(x.get(k,'0')) for k in ['tests','errors','failures','skipped']}});shutil.copy2(p,D/'SDL_MODE_AFTER.xml')
before=ET.parse(D/'SDL_MODE_BEFORE.xml').getroot();assert int(before.get('tests'))==3 and int(before.get('failures'))==1 and int(before.get('errors'))==0
assert sum(x['errors']+x['failures']+x['skipped'] for x in tests)==0
controls=next(x for x in tests if x['suite'].endswith('PhoneControlsTest'));assert controls['tests']==18
production=set(run('git','-C',R,'diff','--name-only','checkpoint/android4028-user-reported-working','--','native/android/src/main','native/quest','native/shared/src/main','native/android/build.gradle','native/android/sdl-context.gradle').splitlines())
assert production=={'native/android/build.gradle','native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/PhoneGamepad.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/PhoneControllerUi.java','native/shared/src/main/java/org/libsdl/app/SDLActivity.java'},production
out=R/'Output/SPUDZWARE-ANDROID-4029-LANDSCAPE-CONTROLLER-SIGNED.apk'
if out.exists():assert sha(out)==sha(apk),'Never overwrite a delivered APK'
else:shutil.copy2(apk,out)
record={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'applicationId':identity['package_id'],'versionCode':4029,'certificateSha256':identity['certificate_sha256'],'signatureAndAlignmentVerified':True,'all36OriginalNativeLibrariesByteIdenticalTo4028':True,'allResourcesAndAssetsIncludingCorrectedShaderProviderByteIdenticalTo4028':True,'manifestContractUnchangedExceptVersion':True,'protected4065And4027And4028AndQuest4089AndWindowsSetupUnchanged':True,'tests':tests,'javaTestCount':sum(x['tests'] for x in tests),'phoneControllerAndLandscapeTests':controls['tests']+4,'changedPackageEntries':changes,'installed':False,'landscapePhysicallyVerified':False,'controllerPhysicallyVerified':False,'previous4028MenuPhysicallyVerified':True,'worldGameplayVerified':False,'notes':'Phone-only landscape constraint prevents SDL temporary320x480 portrait request. Xbox-style game/menu mapping uses existing input bridge; hot-plug hides touch HUD and restores it after last controller disconnect. Successful SDL mouse-mode commands now update only the phone input flag; Quest and generic SDL behavior stay unchanged. No renderer, runtime asset, auth, hosting, instance or saved touch layout change. Tests use synthetic Android events/devices; real Xbox hardware remains to be tested.'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2),encoding='utf-8');(R/'Output/SPUDZWARE-ANDROID-4029-SHA256SUMS.txt').write_text(record['sha256']+'  '+out.name+'\n')
print(json.dumps({k:v for k,v in record.items() if k not in ['tests','changedPackageEntries']},indent=2))
