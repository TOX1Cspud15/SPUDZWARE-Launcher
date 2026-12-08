"""Verify the signed Quest-only SDL context correction against4087. Never touches a headset."""
from pathlib import Path
import hashlib,json,zipfile,subprocess,re,shutil,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];B=R/'Build/sdl4088';D=R/'Reports/sdl-context4088'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
checkpoint=json.loads((D/'CHECKPOINT.json').read_text(encoding='utf-8'))
for name,pin in checkpoint['protected'].items():assert sha(name)==pin,'Protected artifact changed: '+name
allowed={'native/quest/build.gradle','native/shared/src/main/java/net/spudzware/nativecore/runtime/SpudzwareMinecraftRuntime.java'};changed=[]
for name,pin in checkpoint['source'].items():
 if sha(R/name)!=pin:changed.append(name);assert name in allowed,'Unexpected existing source change: '+name
original=R/'Output/SPUDZWARE-QUEST-4087-BRIDGE-ABI-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
with zipfile.ZipFile(original) as old,zipfile.ZipFile(built) as new:
 assert new.testzip() is None
 special={'AndroidManifest.xml','assets/runtime/lwjgl34/android-lwjgl34.jar','assets/spudzware-runtime.json'}
 def stable(n):return not n.endswith('/') and n not in special and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 names={n for n in old.namelist() if stable(n)};assert names=={n for n in new.namelist() if stable(n)}
 for name in names:assert old.read(name)==new.read(name),'Unrelated packaged data changed: '+name
 native=[n for n in names if n.startswith('lib/')];assert len(native)==18
 assets=B/'quest/generated/quest-sdl-context/assets'
 for item in ['runtime/lwjgl34/android-lwjgl34.jar','spudzware-runtime.json']:assert new.read('assets/'+item)==(assets/item).read_bytes()
 entries={n:hashlib.sha256(new.read(n)).hexdigest() for n in new.namelist() if not n.endswith('/')};(D/'APK_ENTRY_HASHES.json').write_text(json.dumps(entries,indent=2),encoding='utf-8')
ns='{http://schemas.android.com/apk/res/android}'
def contract(p):
 tree=ET.parse(p).getroot();tree.attrib.pop(ns+'versionCode',None);tree.attrib.pop(ns+'versionName',None);return ET.tostring(tree)
manifest='quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
assert contract(B/manifest)==contract(R/'Build/bridge4087'/manifest),'Activity/window/session contract changed'
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe')
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
signature=run(java,'-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0';assert 'certificate SHA-256 digest: '+cert in signature
(D/'APK_SIGNATURE.txt').write_text(signature,encoding='utf-8')
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4088'" in badging
(D/'APK_BADGING.txt').write_text(badging,encoding='utf-8')
alignment=run(sdk/'zipalign.exe','-c','-v','4',built);assert 'Verification succes' in alignment;(D/'APK_ALIGNMENT.txt').write_text(alignment,encoding='utf-8')
tests=[]
for module in ['shared','quest']:
 for p in (B/module/'test-results/testReleaseUnitTest').glob('TEST*.xml'):
  node=ET.parse(p).getroot();tests.append({'suite':node.get('name'),'tests':int(node.get('tests')),'failures':int(node.get('failures')),'errors':int(node.get('errors')),'skipped':int(node.get('skipped','0'))})
assert sum(t['tests'] for t in tests)==99 and sum(t['failures']+t['errors']+t['skipped'] for t in tests)==0,tests
host=json.loads((D/'CONTEXT_HOST_TESTS.json').read_text(encoding='utf-8'));assert host['count']==12 and host['failures']==0
out=R/'Output/SPUDZWARE-QUEST-4088-SDL-CONTEXT-PLAY-SIGNED.apk'
if out.exists():assert sha(out)==sha(built),'Never overwrite a different delivered APK'
else:shutil.copy2(built,out)
result={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'versionCode':4088,'certificateSha256':cert,'signatureVerified':True,'alignmentVerified':True,'nativeLibrariesByteIdenticalTo4087':18,'manifestIdenticalExceptVersion':True,'otherNonDexAssetsByteIdentical':True,'onlyRuntimeJarEntryChanged':'org/lwjgl/opengl/GL.class','changedExistingSourceFiles':changed,'tests':tests,'extractedMethodCases':12,'sharedOriginalRuntimeSha256':host['originalSha256'],'questRuntimeSha256':host['patchedSha256'],'sourceBaseline':checkpoint['commit'],'installed':False,'headsetSettingsChanged':False,'physicalGameplayVerified':False,'existing26_3ReceiptRequiresRefresh':True,'normalPlayRefreshesVerifiedReceipt':True,'nextTest':'With separate approval: in-place install, normal Play on existing26.3, verify staged receipt/classpath points to new checksum before interpreting launch; no manual Repair, RAM or diagnostic changes.'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(result,indent=2),encoding='utf-8');(R/'Output/SPUDZWARE-QUEST-4088-SHA256SUMS.txt').write_text(result['sha256']+'  '+out.name+'\n',encoding='utf-8');print(json.dumps(result,indent=2))
