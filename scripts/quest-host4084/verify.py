"""Verify the actual signed APK against4082 before delivery. No headset operations."""
from pathlib import Path
import json,hashlib,subprocess,zipfile,re,xml.etree.ElementTree as ET,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/host-admission4084';B=R/'Build/host4084'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
checkpoint=json.loads((D/'CHECKPOINT.json').read_text())
for name,pin in checkpoint['protected'].items():assert sha(name)==pin, 'Protected file changed: '+name
original=R/'Output/SPUDZWARE-QUEST-4083-VERSION-DISCOVERY-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
with zipfile.ZipFile(original) as old,zipfile.ZipFile(built) as new:
 assert new.testzip() is None
 entries={n:hashlib.sha256(new.read(n)).hexdigest() for n in new.namelist() if not n.endswith('/')}
 protected=lambda n:n!='AndroidManifest.xml' and not re.fullmatch(r'classes\d*\.dex',n) and not n.startswith('META-INF/')
 names={n for n in old.namelist() if not n.endswith('/') and protected(n)}
 assert names=={n for n in new.namelist() if not n.endswith('/') and protected(n)}
 assert all(old.read(n)==new.read(n) for n in names), 'Non-code payload changed'
 libs=[n for n in names if n.startswith('lib/')];assert len(libs)==18
 (D/'APK_ENTRY_HASHES.json').write_text(json.dumps(entries,indent=2))
ns='{http://schemas.android.com/apk/res/android}'
def contract(p):
 tree=ET.parse(p).getroot();tree.attrib.pop(ns+'versionCode',None);tree.attrib.pop(ns+'versionName',None);return ET.tostring(tree)
relative='quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
assert contract(B/relative)==contract(R/'Build/version4083'/relative), 'Activity/window/session contract changed'
allowed={'native/quest/build.gradle','native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/QuestRuntimeHost.java'}
changes=[]
for name,pin in checkpoint['sourceHashes'].items():
 if sha(R/name)!=pin:changes.append(name);assert name in allowed,'Unexpected source change: '+name
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe')
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
signature=run(java,'-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0';assert 'certificate SHA-256 digest: '+cert in signature
(D/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4084'" in badging
(D/'APK_BADGING.txt').write_text(badging,encoding='utf-8')
align=run(sdk/'zipalign.exe','-c','-v','4',built);assert 'Verification succes' in align
(D/'APK_ALIGNMENT.txt').write_text(align)
tests=[]
for module in ['shared','quest']:
 for p in (B/module/'test-results/testReleaseUnitTest').glob('TEST*.xml'):
  node=ET.parse(p).getroot();row={'suite':node.get('name'),'tests':int(node.get('tests')),'failures':int(node.get('failures')),'errors':int(node.get('errors')),'skipped':int(node.get('skipped','0'))};tests.append(row)
assert sum(x['tests'] for x in tests)>=80 and sum(x['failures']+x['errors'] for x in tests)==0, tests
out=R/'Output/SPUDZWARE-QUEST-4084-HOST-ADMISSION-SIGNED.apk'
if out.exists():assert sha(out)==sha(built),'Never overwrite a delivered different APK'
else:shutil.copy2(built,out)
result={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'versionCode':4084,'certificateSha256':cert,'signatureVerified':True,'alignmentVerified':True,'nativeLibrariesByteIdenticalTo4083':18,'allNonDexPayloadByteIdenticalTo4083':True,'androidManifestIdenticalExceptVersion':True,'changedExistingSourceFiles':changes,'tests':tests,'installed':False,'headsetSettingsChanged':False,'physicalGameplayVerified':False,'sourceBaseline':checkpoint['commit']}
(D/'APK_VERIFICATION.json').write_text(json.dumps(result,indent=2))
print(json.dumps(result,indent=2))
