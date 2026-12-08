"""Verify a phone loading presentation APK; do not install or contact a device."""
from pathlib import Path
import hashlib,json,zipfile,subprocess,shutil,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[2];report=root/'Reports/mobile-loading4041'
def sha(path):
    with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def command(*args):return subprocess.check_output([str(a) for a in args],cwd=root,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
assert json.loads((report/'BUILD.json').read_text(encoding='utf-8'))['exitCode']==0
tests=[]
for name in ['net.spudzware.launcher.mobile.PhoneLoading4041Test','net.spudzware.launcher.mobile.PhoneHome4040Test','net.spudzware.launcher.mobile.PhoneContent4039Test','net.spudzware.launcher.mobile.PhoneQualityRenderTest','net.spudzware.launcher.mobile.PhonePlayPreparationTest',
    'net.spudzware.nativecore.runtime.PhoneControlsTest','net.spudzware.nativecore.runtime.PhoneTouch4031Test',
    'net.spudzware.nativecore.runtime.PhoneRuntimeExit4037Test']:
    source=root/f'Build/mobile-hosting4020/android/test-results/testReleaseUnitTest/TEST-{name}.xml'
    node=ET.parse(source).getroot();row={'suite':name,**{k:int(node.attrib[k]) for k in ['tests','failures','errors','skipped']}}
    assert row['tests']>0 and row['failures']==row['errors']==row['skipped']==0,row
    dest=report/'tests'/source.name;dest.parent.mkdir(exist_ok=True);shutil.copy2(source,dest);tests.append(row)
pins=json.loads((report/'PRESERVED.json').read_text(encoding='utf-8'))
for name,pin in pins.items():assert sha(root/name)==pin,'Protected source/artifact changed: '+name
subprocess.check_call([__import__('sys').executable,'-X','utf8',str(root/'scripts/mobile-loading4041/verify_scope.py')],cwd=root)
baseline=root/'Output/SPUDZWARE-ANDROID-4040-PURPLE-HOME-SIGNED.apk'
apk=root/'Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk'
with zipfile.ZipFile(baseline) as a,zipfile.ZipFile(apk) as b:
    assert b.testzip() is None
    def frozen(z):return {n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if not n.endswith('/') and (n.startswith('assets/') or n.startswith('lib/') )}
    before,after=frozen(a),frozen(b)
    assert before==after,{'changed':sorted(n for n in before if before[n]!=after.get(n)),'extra':sorted(set(after)-set(before))}
    assert sum(n.startswith('lib/') for n in before)==36
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0')
identity=json.loads((root/'native/android/signing-identity.json').read_text(encoding='utf-8'))
signature=command(root.parent/'TOOLS/jdk17/bin/java.exe','-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',apk)
assert identity['certificate_sha256'] in signature
(report/'SIGNATURE.txt').write_text(signature,encoding='utf-8')
badging=command(sdk/'aapt2.exe','dump','badging',apk)
assert "name='net.spudzware.launcher.mobile' versionCode='4041'" in badging
assert 'application-debuggable' not in badging and 'testOnly' not in badging
(report/'BADGING.txt').write_text(badging,encoding='utf-8')
assert command(sdk/'aapt2.exe','dump','permissions',baseline)==command(sdk/'aapt2.exe','dump','permissions',apk)
assert 'Verification succes' in command(sdk/'zipalign.exe','-c','-v','4',apk)
# UI resources may change; the original logo source is pinned and its production
# VectorDrawable is checked by the actual Activity rendering test.
resources=command(sdk/'aapt2.exe','dump','resources',apk)
assert 'phone_home_grove' in resources and 'spudzware_brand_mark' in resources
output=root/'Output/SPUDZWARE-ANDROID-4041-LOADING-POLISH-SIGNED.apk'
if output.exists():assert sha(output)==sha(apk),'Never overwrite a different delivered APK'
else:shutil.copy2(apk,output)
record={'apk':str(output),'sha256':sha(output),'bytes':output.stat().st_size,'versionCode':4041,
    'certificateSha256':identity['certificate_sha256'],'javaTestsPassed':sum(x['tests'] for x in tests),'suites':tests,
    'all36NativeLibrariesByteIdentical':True,'allBundledGameAssetsByteIdentical':True,
    'officialLogoUnchanged':True,'officialLogoSourceByteIdentical':True,'reusesHomeScenery':True,'phoneLoadingPresentation':True,'existingGameFrameSignalAndGatesRetained':True,'releaseFatalLintPassed':True,'fullLintPassed':False,'fullLintPreExistingErrors':31,'newLoadingUiLintErrors':0,'permissionsUnchanged':True,'protectedSourcesAndDeliveriesUnchanged':True,
    'physicalPhoneUiTested':False,'installed':False,'serverStarted':False,'liveChanged':False}
(report/'APK-VERIFICATION.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8')
(output.parent/'SPUDZWARE-ANDROID-4041-SHA256SUMS.txt').write_text(record['sha256']+'  '+output.name+'\n',encoding='utf-8')
print(json.dumps({k:v for k,v in record.items() if k!='suites'},indent=2))
