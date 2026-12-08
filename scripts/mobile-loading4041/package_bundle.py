"""Compare the AAB with delivered 4041; deliver only the checked original-signer bundle."""
from pathlib import Path
import hashlib, json, os, shutil, subprocess, zipfile

root = Path(__file__).resolve().parents[2]
report = root/'Reports/mobile-loading4041/aab'
assert json.loads((report/'BUILD.json').read_text())['exitCode'] == 0
aab = root/'Build/mobile-hosting4020/android/outputs/bundle/release/android-release.aab'
apk = root/'Output/SPUDZWARE-ANDROID-4041-LOADING-POLISH-SIGNED.apk'
def sha(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()
def payload(z, prefix):
    return {name[len(prefix):]: hashlib.sha256(z.read(name)).hexdigest()
            for name in z.namelist() if name.startswith(prefix) and not name.endswith('/')}
assert sha(apk) == '084fc6ee3dded9fd31fec5daaa07dd9e67c7de38e143cc470f3d1a339c6b2a53'
with zipfile.ZipFile(apk) as previous, zipfile.ZipFile(aab) as bundle:
    assert bundle.testzip() is None
    assets = payload(previous,'assets/')
    libs = payload(previous,'lib/')
    assert assets == payload(bundle,'base/assets/'), 'Bundled game assets differ'
    assert libs == payload(bundle,'base/lib/'), 'Native game libraries differ'
    assert len(libs) == 36
    dex = {n:hashlib.sha256(previous.read(n)).hexdigest() for n in previous.namelist() if n.endswith('.dex') and '/' not in n}
    assert dex == payload(bundle,'base/dex/'), 'Compiled application code differs from delivered 4041'
    assert 'BundleConfig.pb' in bundle.namelist()
    assert 'base/manifest/AndroidManifest.xml' in bundle.namelist()

cache = Path.home()/'.gradle/caches/modules-2/files-2.1'
jars = []
for group, artifact in [('com.android.tools.build','aapt2-proto'),('com.google.protobuf','protobuf-java')]:
    candidates = sorted((cache/group/artifact).glob('*/*/*.jar'))
    assert candidates, 'Reuse existing Gradle protobuf tools'
    jars.append(str(candidates[-1]))
cp = os.pathsep.join(jars)
jdk = root.parent/'TOOLS/jdk17/bin'
classes = root/'Build/mobile-loading4041/aab-verifier'
classes.mkdir(exist_ok=True)
subprocess.run([str(jdk/'javac.exe'),'-J-Xmx128m','-cp',cp,'-d',str(classes),
                str(root/'scripts/mobile-loading4041/VerifyBundle.java')],check=True,capture_output=True)
identity = json.loads((root/'native/android/signing-identity.json').read_text())
check = subprocess.run([str(jdk/'java.exe'),'-Xmx128m','-cp',str(classes)+os.pathsep+cp,
                       'VerifyBundle',str(aab),identity['certificate_sha256']],check=True,capture_output=True,text=True)
verified = json.loads(check.stdout)
destination = root/'Output/SPUDZWARE-ANDROID-4041-LOADING-POLISH-SIGNED.aab'
if destination.exists():
    assert sha(destination) == sha(aab), 'Never overwrite different delivered bytes'
else:
    shutil.copy2(aab,destination)
result = {**verified,'aab':str(destination),'bytes':destination.stat().st_size,'sha256':sha(destination),
          'all36NativeLibrariesMatchDeliveredApk':True,'gameAssetCount':len(assets),
          'allGameAssetsMatchDeliveredApk':True,'allCompiledDexMatchDeliveredApk':True,
          'originalApkPreserved':True,'installed':False,'uploaded':False,'published':False,
          'googlePlayAcceptanceVerified':False,'physicalGameplayRetested':False}
(report/'VERIFIED.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
(root/'Output/SPUDZWARE-ANDROID-4041-AAB-SHA256SUMS.txt').write_text(result['sha256']+'  '+destination.name+'\n',encoding='utf-8')
print(json.dumps(result,indent=2))
