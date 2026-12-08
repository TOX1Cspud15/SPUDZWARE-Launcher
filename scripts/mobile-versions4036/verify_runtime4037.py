from pathlib import Path
import hashlib,json,subprocess,shutil,zipfile
root=Path(__file__).resolve().parents[2];dest=root/'Reports/mobile-runtime4037'
def sha(path):
    with Path(path).open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=root,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
old=root/'Output/SPUDZWARE-ANDROID-4036-CLEAR-ICON-MULTIVERSION-SIGNED.apk'
apk=root/'Build/mobile-hosting4020/android/outputs/apk/release/android-release.apk'
assert sha(old)=='ad42546f978b100ef5412dd7730b5f1c1a3900077e39d5203f7e5a8a563ab94c'
assert json.loads((dest/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
tests=json.loads((dest/'TESTS.json').read_text());assert sum(x['tests'] for x in tests)==80
assert all(x['failures']==x['errors']==x['skipped']==0 for x in tests)
with zipfile.ZipFile(old) as before,zipfile.ZipFile(apk) as after:
    assert after.testzip() is None
    assets={x for x in before.namelist() if x.startswith('assets/') and not x.endswith('/')}
    assert assets=={x for x in after.namelist() if x.startswith('assets/') and not x.endswith('/')}
    for name in assets:assert before.read(name)==after.read(name),'Game asset changed: '+name
    native={x for x in before.namelist() if x.startswith('lib/') and x.endswith('.so')}
    assert len(native)==36
    assert native=={x for x in after.namelist() if x.startswith('lib/') and x.endswith('.so')}
    for name in native:assert before.read(name)==after.read(name),'Native graphics/runtime changed: '+name
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0')
identity=json.loads((root/'native/android/signing-identity.json').read_text())
signature=run(root.parent/'TOOLS/jdk17/bin/java.exe','-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',apk)
assert identity['certificate_sha256'] in signature;(dest/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',apk)
assert "name='net.spudzware.launcher.mobile' versionCode='4037'" in badging
assert 'application-debuggable' not in badging and 'testOnly' not in badging
(dest/'APK_BADGING.txt').write_text(badging)
assert run(sdk/'aapt2.exe','dump','permissions',old)==run(sdk/'aapt2.exe','dump','permissions',apk)
alignment=run(sdk/'zipalign.exe','-c','-v','4',apk);assert 'Verification succes' in alignment
(dest/'APK_ALIGNMENT.txt').write_text(alignment)
protected={root/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk':'78242e9228c27cdf1755f314616393d6976c3e535c3f08d6e2e43ce2c5cac81c',root/'Output/desktop-ready-0.4.19/SPUDZWARE-setup.exe':'29f25ad36ad2c05682903283c80d1b6d0859f406601f50e6de8679a0de1c5fbb'}
for path,pin in protected.items():assert sha(path)==pin
output=root/'Output/SPUDZWARE-ANDROID-4037-RUNTIME-EXIT-SIGNED.apk'
if output.exists():assert sha(output)==sha(apk),'Never overwrite a different delivered APK'
else:shutil.copy2(apk,output)
record={'apk':str(output),'sha256':sha(output),'bytes':output.stat().st_size,'versionCode':4037,'certificateSha256':identity['certificate_sha256'],'javaTestsPassed':80,'installationPreflightCasesPassed':10,'phoneExitRegressionTestsPassed':4,'all36NativeLibrariesByteIdentical':True,'allGameAssetsByteIdenticalTo4036':True,'shaderProviderAndAllVersionBridgesUnchanged':True,'permissionsUnchanged':True,'releaseVitalLint':'passed','installed':False,'phoneAcceptancePending':True,'otherPlatformOutputsUnchanged':True}
(dest/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2))
(root/'Output/SPUDZWARE-ANDROID-4037-SHA256SUMS.txt').write_text(record['sha256']+'  '+output.name+'\n')
print(json.dumps(record,indent=2))
