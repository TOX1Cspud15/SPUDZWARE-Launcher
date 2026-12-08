from pathlib import Path
import hashlib,json,subprocess,shutil,xml.etree.ElementTree as ET,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/quest-confirmed4106';B=R/'Build/loader-readiness'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],cwd=R,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
prior=R/'Output/SPUDZWARE-QUEST-4105-CONFIRMED-FABRIC-REVIEW-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(prior)=='7a1d2ab4a7112e3ab3b915102f4ae371d6fffd19c840cb50d8d9763089792f68'
assert json.loads((D/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
    assert new.testzip() is None
    def payload(z):return {n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith(('lib/','assets/')) and not n.endswith('/')}
    before=payload(old);after=payload(new);assert before.keys()==after.keys()
    changed={n for n in before if before[n]!=after[n]};assert changed=={'assets/quest-confirmed-play.json'},changed
    assert len([n for n in before if n.startswith('lib/')])==18
    a=json.loads(old.read('assets/quest-confirmed-play.json'));b=json.loads(new.read('assets/quest-confirmed-play.json'))
    assert b['profiles'][:5]==a['profiles'] and len(b['profiles'])==6
    pin=b['profiles'][-1];assert pin['minecraftVersion']=='26.1' and pin['loaderType']=='fabric' and pin['loaderVersion']=='0.19.5' and pin['testedBuild']==4105 and pin['userConfirmed']
    assert len(new.read('assets/quest-confirmed-play.json'))<1024*1024
    assert new.read('assets/quest-vr-profiles.json')==old.read('assets/quest-vr-profiles.json')
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe');cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4106'" in badging;assert 'testOnly' not in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
def manifest(p):return '\n'.join(x for x in run(sdk/'aapt2.exe','dump','xmltree',p,'--file','AndroidManifest.xml').splitlines() if 'android:versionCode' not in x and 'android:versionName' not in x)
assert manifest(prior)==manifest(built)
rows=[];primary=D/'primary-test-results';primary.mkdir(exist_ok=True)
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
    a=ET.parse(p).getroot().attrib;assert int(a['failures'])==int(a['errors'])==int(a['skipped'])==0,a
    rows.append(dict(suite=a['name'],passed=int(a['tests'])));shutil.copy2(p,primary/p.name)
assert sum(x['passed'] for x in rows)==115,rows
assert any(x['suite'].endswith('QuestFabricReview4105Test') and x['passed']==7 for x in rows)
assert any(x['suite'].endswith('QuestConfirmation4105Test') and x['passed']==5 for x in rows)
(D/'TESTS.json').write_text(json.dumps({'passed':115,'failed':0,'suites':rows},indent=2))
target=R/'Output/SPUDZWARE-QUEST-4106-VERIFIED-26.1-FAMILY-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Never replace a different delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),versionCode=4106,bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,testsPassed=115,
    nativeLibrariesByteIdenticalTo4105=18,allGameAssetsByteIdenticalExceptConfirmedCatalog=True,previous5PhysicalRecordsUnchanged=True,
    newPhysicalConfirmation='26.1/Fabric0.19.5; user confirmed world playable in both physical eyes on Quest3S with4105',
    reviewedMetadataCorrection='4105 corrected review retained unchanged; no new game or launch edits',
    manifestSameExceptVersion=True,installed=False,hardwareBoundary='26.1 and26.1.1 physically confirmed;4106 catalog-only release not installed; held-item reference remains separate unfinished work')
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2));(R/'Output/SPUDZWARE-QUEST-4106-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n');print(json.dumps(record,indent=2))
