"""Verify the signed phone candidate and immutable graphics payload before delivery/installation."""
from pathlib import Path
import subprocess,json,hashlib,zipfile,re,shutil,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];D=R/'Reports/mobile-touch4034';B=R/'Build/mobile-hosting4020'
apk=B/'android/outputs/apk/release/android-release.apk';old=R/'Output/SPUDZWARE-ANDROID-4033-HOLD-AND-LOOK-SIGNED.apk'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
identity=json.loads((R/'native/android/signing-identity.json').read_text(encoding='utf-8'))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe')
signature=run(java,'-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',apk);assert identity['certificate_sha256'] in signature
badging=run(sdk/'aapt2.exe','dump','badging',apk);assert "name='net.spudzware.launcher.mobile' versionCode='4034'" in badging;assert 'application-debuggable' not in badging
alignment=run(sdk/'zipalign.exe','-c','-v','4',apk)
for name,data in [('APK_SIGNATURE.txt',signature),('APK_BADGING.txt',badging),('APK_ALIGNMENT.txt',alignment)]: (D/name).write_text(data,encoding='utf-8')
def contract(p):return '\n'.join(x for x in run(sdk/'aapt2.exe','dump','xmltree','--file','AndroidManifest.xml',p).splitlines() if 'android:versionCode' not in x and 'android:versionName' not in x)
assert contract(apk)==contract(old),'Unexpected window/activity/service manifest changes'
allowed={'lib/arm64-v8a/libspudzware_java.so','lib/x86_64/libspudzware_java.so'}
changes=[];libs=[];runnerPins=json.loads((R/'Build/mobile-touch4034/HOST_RUNNER_MANIFEST.json').read_text())
with zipfile.ZipFile(apk) as z,zipfile.ZipFile(old) as previous:
    assert z.testzip() is None
    for n in sorted(set(z.namelist())|set(previous.namelist())):
        if n.endswith('/'):continue
        same=n in z.namelist() and n in previous.namelist() and z.read(n)==previous.read(n)
        if n.startswith('lib/') and n.endswith('.so'):
            if n.endswith('/libspudzware_java.so'):assert hashlib.sha256(z.read(n)).hexdigest()==runnerPins[n.split('/')[1]]['sha256'],n
            else:assert same,n
            libs.append(n)
        if not same:changes.append(n);assert n in allowed or n=='AndroidManifest.xml' or re.fullmatch(r'classes\d*\.dex',n) or n.startswith('META-INF/'),n
    assert len(libs)==36
    manifest=json.loads(z.read('assets/spudzware-runtime.json'))
    for path,changed in [('runtime/lwjgl34/android-lwjgl34.jar','org/lwjgl/sdl/SDLEvents.class'),('runtime/lwjgl-glfw-classes.jar','org/lwjgl/glfw/GLFW.class')]:
        import io
        with zipfile.ZipFile(io.BytesIO(z.read('assets/'+path))) as new,zipfile.ZipFile(io.BytesIO(previous.read('assets/'+path))) as before:
            diff={n for n in set(new.namelist())|set(before.namelist()) if n not in new.namelist() or n not in before.namelist() or new.read(n)!=before.read(n)}
            assert diff==set(),diff
    assert hashlib.sha256(z.read('assets/runtime/phone-sdl-mobileglues/libmobileglues.so')).hexdigest()=='35504ed09efa0f437edb9f989eacea8bec272fb47ead36925dfa8eb5e9fa86e4'
    (D/'APK_ENTRY_HASHES.json').write_text(json.dumps({n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if not n.endswith('/')},indent=2),encoding='utf-8')
tests=[]
for module in ['android','shared']:
    for p in (B/module/'test-results/testReleaseUnitTest').glob('TEST*.xml'):
        x=ET.parse(p).getroot();
        if x.get('name') not in {'net.spudzware.nativecore.runtime.PhoneTouch4031Test','net.spudzware.nativecore.runtime.PhoneControlsTest','net.spudzware.nativecore.runtime.PhoneSdlInputModeTest','net.spudzware.launcher.mobile.PhonePlayPreparationTest','net.spudzware.launcher.mobile.hosting.HostingTest'}:continue
        row={'suite':x.get('name'),**{k:int(x.get(k,'0')) for k in ['tests','failures','errors','skipped']}};assert row['failures']==row['errors']==0,row
        if row['skipped']:assert row['suite'].endswith('ModDependencyGraphRecoveredTest') and [t.get('name') for t in x.findall('testcase') if t.find('skipped') is not None]==['publisherPackPassesUsingItsExactLoaderAndMinecraft']
        tests.append(row)
        dest=D/'final-tests'/module;dest.mkdir(parents=True,exist_ok=True);shutil.copy2(p,dest/p.name)
assert next(x for x in tests if x['suite'].endswith('PhoneTouch4031Test'))['tests']>=18
assert 'PASS 22 JVM input checks' in (D/'JVM_INPUT_TEST.txt').read_text(encoding='utf-8')
assert sum(x['tests'] for x in tests)==70,tests
assert json.loads((D/'NATIVE_RUNNER_FIXTURE.json').read_text())['passed']==8
preserved={
R/'Output/SPUDZWARE-ANDROID-4033-HOLD-AND-LOOK-SIGNED.apk':'a3d72ede26c599f78d2d2f5c4261e507f16c67b7030e3fcdeda11b78ddac6269',
R/'Output/SPUDZWARE-ANDROID-4032-TOUCH-THREAD-FIX-SIGNED.apk':'64810c79a2ebbcceb99c16731efc24fa13bfe3c280a00edec7f3a0ab61a636b5',
R/'Output/SPUDZWARE-ANDROID-4031-TOUCH-CONTROLS-SIGNED.apk':'cc402dc2b23c156a7a520c43d153be873cdf696eda3e65a5662d4df92a1bbcf4',
R/'Output/SPUDZWARE-ANDROID-4029-LANDSCAPE-CONTROLLER-SIGNED.apk':'935ecaf2a1b50e7f5a28c3b611699ed37e11688eacad129dcbfa1bc840a01290',
R/'Output/SPUDZWARE-QUEST-4102-DAY-NIGHT-OPTIMIZED-SIGNED.apk':'6a574ff241b47de66ab6ef3be7173048f3c967f396a131a8283bda9d1d1ced23',
Path('D:/SPUDZWARE/SPUDZWARE-4065-WORKING-SOURCE.zip'):'323b02c172e483c9773af0c27c1e7c28ec2ecb0e571d7c5f5b948b077406a435',
Path('D:/SPUDZWARE/SPUDZWARE-QUEST-4065-SURFACE-LIFETIME-SIGNED.apk'):'2fe5c606550dec14fc9cde393ecd9edd8d0efe2ef9485190e9db57e80a96daa7'}
for p,pin in preserved.items():assert sha(p)==pin,p
out=R/'Output/SPUDZWARE-ANDROID-4034-CONTROLS-HOSTING-SIGNED.apk'
if out.exists():assert sha(out)==sha(apk),'Never overwrite a delivered APK'
else:shutil.copy2(apk,out)
record={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'versionCode':4034,'packageId':identity['package_id'],'certificateSha256':identity['certificate_sha256'],'allGameNativeLibrariesAndShaderProviderUnchanged':True,'unchangedNativeLibraries':34,'onlyHostingNativeAdaptersReplaced':2,'nativeRunnerFixtureChecks':8,'jvmInputChecksReusedFromUnchanged4033Helpers':True,'manifestUnchangedExceptVersion':True,'runtimeAssetsUnchangedFrom4033':True,'phoneTouchTransportUnchanged':True,'tests':tests,'javaTestsPassed':sum(x['tests']-x['skipped'] for x in tests),'javaTestsSkipped':sum(x['skipped'] for x in tests),'jvmInputFixtureChecks':22,'changedApkEntries':changes,'protectedArtifactsUnchanged':{str(p):h for p,h in preserved.items()},'installed':False,'physicalControlsVerified':False,'hostingPhysicallyVerified':False,'lint':'release vital lint disabled by existing local phone staging; not claimed complete'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2),encoding='utf-8');(R/'Output/SPUDZWARE-ANDROID-4034-SHA256SUMS.txt').write_text(record['sha256']+'  '+out.name+'\n',encoding='utf-8')
print(json.dumps({k:v for k,v in record.items() if k not in ['tests','changedApkEntries','protectedArtifactsUnchanged']},indent=2))
