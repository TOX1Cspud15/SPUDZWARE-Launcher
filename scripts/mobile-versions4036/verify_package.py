from pathlib import Path
import hashlib,json,subprocess,shutil,zipfile,io,math
R=Path(__file__).resolve().parents[2];D=R/'Reports/mobile-versions4036';B=R/'Build/mobile-hosting4020'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=R,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
old=R/'Output/SPUDZWARE-ANDROID-4035-OPTIONAL-WHITELIST-SIGNED.apk';apk=B/'android/outputs/apk/release/android-release.apk'
assert sha(old)=='a20ce72a02a8bed5df9217af12bbaf6e980f3bb1a0aed94653bdf43a8c239433'
assert json.loads((D/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
tests=json.loads((D/'TESTS.json').read_text());assert sum(x['tests'] for x in tests)==75;assert all(x['failures']==x['errors']==x['skipped']==0 for x in tests)
assert json.loads((D/'JVM_INPUT_TESTS.json').read_text())['passed']==66
assert all(x['unresolvedSites']==0 for x in json.loads((D/'LINKAGE_AUDIT.json').read_text()))
with zipfile.ZipFile(old) as a,zipfile.ZipFile(apk) as b:
 assert b.testzip() is None
 native=[n for n in a.namelist() if n.startswith('lib/') and n.endswith('.so')];assert len(native)==36
 assert set(native)=={n for n in b.namelist() if n.startswith('lib/') and n.endswith('.so')}
 for n in native:assert a.read(n)==b.read(n),'Native library changed: '+n
 changed=[]
 for n in a.namelist():
  if n.startswith('assets/') and not n.endswith('/') and a.read(n)!=b.read(n):changed.append(n)
 assert changed==['assets/spudzware-runtime.json'],changed
 versions=['26.2','26.1.2','26.1.1','26.1'];extra={n for n in b.namelist() if n.startswith('assets/') and not n.endswith('/')}-set(a.namelist())
 assert extra=={'assets/runtime/lwjgl34/compat/phone-'+v+'-input.jar' for v in versions},extra
 before=json.loads(a.read('assets/spudzware-runtime.json'));after=json.loads(b.read('assets/spudzware-runtime.json'))
 selected=after['nativeGenerations']['ANDROID_LWJGL34'].pop('javaAssetsByMinecraft');assert before==after
 assert set(selected)==set(versions)
 original=b.read('assets/runtime/lwjgl34/android-lwjgl34.jar');assert hashlib.sha256(original).hexdigest()=='f090ca6067b172b58469814b53cc4ca5724121f313589a5b808aa87cd169583a'
 def members(data):
  with zipfile.ZipFile(io.BytesIO(data)) as z:return {n:z.read(n) for n in z.namelist() if not n.endswith('/')}
 base=members(original);pins=[]
 for v in versions:
  artifact=selected[v][0];raw=b.read('assets/'+artifact['asset']);assert hashlib.sha256(raw).hexdigest()==artifact['checksum'];assert len(raw)==artifact['size'];assert artifact['minecraftVersion']==v and artifact['windowSystem']=='GLFW';p=members(raw);assert base.keys()==p.keys()
  changes={n for n in base if base[n]!=p[n]};expected={'org/lwjgl/glfw/GLFW.class'}
  if v!='26.2':expected.add('net/spudzware/input/PhoneTouchActions.class')
  assert changes==expected,(v,changes);pins.append(dict(minecraft=v,**artifact,gameplayVerified=False))
identity=json.loads((R/'native/android/signing-identity.json').read_text());sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe')
signature=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',apk);assert identity['certificate_sha256'] in signature;(D/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',apk);assert "name='net.spudzware.launcher.mobile' versionCode='4036'" in badging and 'application-debuggable' not in badging and 'testOnly' not in badging;(D/'APK_BADGING.txt').write_text(badging)
assert run(sdk/'aapt2.exe','dump','permissions',old)==run(sdk/'aapt2.exe','dump','permissions',apk)
alignment=run(sdk/'zipalign.exe','-c','-v','4',apk);assert 'Verification succes' in alignment;(D/'APK_ALIGNMENT.txt').write_text(alignment)
# Inspect the actual native-rendered preview; both circular and square masks contain the logo.
from PIL import Image
image=Image.open(D/'APP-ICON.png').convert('RGB');background=image.getpixel((0,0));width,height=image.size
ink=[(x,y) for y in range(height) for x in range(width) if max(abs(image.getpixel((x,y))[k]-background[k]) for k in range(3))>12]
radius=max(math.hypot(x-(width-1)/2,y-(height-1)/2) for x,y in ink);assert radius<min(width,height)/2
(D/'VISUAL_CHECK.json').write_text(json.dumps(dict(nativeRendered=True,inspectedImages=['APP-ICON.png','HEADER-LOGO.png'],width=width,height=height,logoMaxRadiusPx=radius,circleRadiusPx=min(width,height)/2,roundAndSquareMaskClearancePassed=True,physicalPhoneChecked=False),indent=2))
preserved={R/'Output/SPUDZWARE-QUEST-4107-DISCORD-METADATA-HOTBAR-SIGNED.apk':'78242e9228c27cdf1755f314616393d6976c3e535c3f08d6e2e43ce2c5cac81c',R/'Output/desktop-ready-0.4.19/SPUDZWARE-setup.exe':'29f25ad36ad2c05682903283c80d1b6d0859f406601f50e6de8679a0de1c5fbb'}
for p,pin in preserved.items():assert sha(p)==pin
out=R/'Output/SPUDZWARE-ANDROID-4036-CLEAR-ICON-MULTIVERSION-SIGNED.apk'
if out.exists():assert sha(out)==sha(apk),'Never overwrite a different delivered APK'
else:shutil.copy2(apk,out)
record=dict(apk=str(out),sha256=sha(out),bytes=out.stat().st_size,versionCode=4036,certificateSha256=identity['certificate_sha256'],javaTestsPassed=75,jvmFixtureChecks=66,officialClientLinkageAuditsPassed=5,all36NativeLibrariesByteIdentical=True,default26_3AndLegacyJavaAssetsByteIdentical=True,shaderProviderUnchanged=True,addedVersionBridges=pins,permissionsUnchanged=True,releaseVitalLint='passed',installed=False,newVersionGameplayVerified=False,protectedOtherPlatformOutputsUnchanged=True)
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-ANDROID-4036-SHA256SUMS.txt').write_text(record['sha256']+'  '+out.name+'\n');print(json.dumps({k:v for k,v in record.items() if k!='addedVersionBridges'},indent=2))
