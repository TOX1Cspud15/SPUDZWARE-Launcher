"""Deliver only a signed Quest candidate with the4102 game/native/environment payload intact."""
from pathlib import Path
import hashlib,json,re,shutil,subprocess,xml.etree.ElementTree as ET,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/quest-responsive4104';B=R/'Build/loader-readiness'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(x) for x in args],cwd=R,text=True,encoding='utf-8',stderr=subprocess.STDOUT)
prior=R/'Output/SPUDZWARE-QUEST-4103-26.1-FAMILY-UPRIGHT-GRIP-SIGNED.apk'
built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(prior)=='d0ae07c58f0b251741cebd8e2a0c486fac2d6d70731f456ccf5fcfdd9ab13283'
assert json.loads((D/'BUILD_AND_TESTS.json').read_text())['exitCode']==0
with zipfile.ZipFile(prior) as a,zipfile.ZipFile(built) as b:
    assert b.testzip() is None
    def payload(z):return {n:hashlib.sha256(z.read(n)).hexdigest() for n in z.namelist() if n.startswith(('assets/','lib/')) and not n.endswith('/')}
    old=payload(a);new=payload(b)
    changes={n for n in old.keys()|new.keys() if old.get(n)!=new.get(n)}
    assert not changes,('Game/environment assets or native libraries changed',changes)
    assert len([n for n in new if n.startswith('lib/')])==18
    assert a.read('assets/quest-confirmed-play.json')==b.read('assets/quest-confirmed-play.json')
    profiles=json.loads(b.read('assets/quest-vr-profiles.json'))['profiles']
    family=[]
    for mc in ['26.1.1','26.1']:
        p=next(x for x in profiles if x['minecraftVersion']==mc and x['loaderType']=='fabric')
        assert p['complete'] and p['status']=='EXPERIMENTAL' and not p.get('headsetPassed',False)
        artifact=p['questVivecraft'];data=b.read('assets/'+artifact['asset'])
        assert hashlib.sha256(data).hexdigest()==artifact['checksum'] and len(data)==artifact['size']
        family.append(dict(minecraft=mc,loader='fabric',loaderVersion=p['loaderVersion'],localChecks='PASSED',headsetVerified=False))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');java=Path('D:/SPUDZWARE/TOOLS/jdk17/bin/java.exe')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
sig=run(java,'-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in sig;(D/'SIGNATURE.txt').write_text(sig)
badging=run(sdk/'aapt2.exe','dump','badging',built)
assert "name='net.spudzware.launcher.quest' versionCode='4104'" in badging
assert 'testOnly' not in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
tests=[]
primary=D/'primary-test-results'
for p in (primary if primary.is_dir() else B/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
    x=ET.parse(p).getroot().attrib
    assert int(x['failures'])==int(x['errors'])==int(x['skipped'])==0,x
    tests.append(dict(suite=x['name'],tests=int(x['tests'])))
assert any(x['suite'].endswith('QuestItemGrip4103Test') and x['tests']==6 for x in tests)
assert any(x['suite'].endswith('QuestVersionFamily4103Test') and x['tests']==3 for x in tests)
assert len(tests)>=16
(D/'TESTS.json').write_text(json.dumps(dict(passed=sum(x['tests'] for x in tests),suites=tests),indent=2))
target=R/'Output/SPUDZWARE-QUEST-4104-RESPONSIVE-REVIEWED-PLAY-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Never overwrite a different delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,
    versionCode=4104,nativeLibrariesByteIdenticalTo4103=18,allGameAssetsAndPhysicalPinsByteIdentical=True,
    family=family,grip='4103 upright pose preference retained; no game code changes',fixes=['Nonblocking menu requirements and latest hints','One exact reviewed launch attempt survives menu consent consumption; fresh post-preparation checks'],
    testsPassed=sum(x['tests'] for x in tests),installed=False,
    hardwareStatus='26.1.1 retry and menu responsiveness need physical headset confirmation')
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2))
(R/'Output/SPUDZWARE-QUEST-4104-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps(record,indent=2))
