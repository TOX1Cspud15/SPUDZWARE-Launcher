"""Deliver a new candidate only if its change set is exactly the two new components."""
from pathlib import Path
import hashlib,json,re,shutil,subprocess,xml.etree.ElementTree as ET,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/fml12111';B=R/'Build/loader-readiness'
def sha(p):
    with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],encoding='utf-8',stderr=subprocess.STDOUT)
prior=R/'Output/SPUDZWARE-QUEST-4096-LEGACY-LOADERS-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(prior)=='0e42fab28b69cce9712ed64faed50ea58883d136d162dbd70926dce0da76307e'
records=json.loads((D/'COMPONENTS.json').read_text());new_assets={'assets/'+x['artifact']['asset'] for x in records['components']}
metadata={'assets/quest-vivecraft-components.json','assets/quest-loader-support.json'}
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
    assert new.testzip() is None
    def stable(n):return not n.endswith('/') and n!='AndroidManifest.xml' and n not in metadata and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
    before={n for n in old.namelist() if stable(n)};after={n for n in new.namelist() if stable(n)}
    assert after-before==new_assets and not before-after
    for n in before:assert old.read(n)==new.read(n),'Unrelated asset/library/resource changed: '+n
    natives=[n for n in before if n.startswith('lib/')];assert len(natives)==18
    a=json.loads(old.read('assets/quest-vivecraft-components.json'));b=json.loads(new.read('assets/quest-vivecraft-components.json'))
    assert b['components'][:len(a['components'])]==a['components'] and len(b['components'])==len(a['components'])+2
    for k in ['components','revision']:a.pop(k);b.pop(k)
    assert a==b
    a=json.loads(old.read('assets/quest-loader-support.json'));b=json.loads(new.read('assets/quest-loader-support.json'));changed=[]
    assert len(a['rows'])==len(b['rows'])
    for left,right in zip(a['rows'],b['rows']):
        if left!=right:
            assert right['minecraftVersion']=='1.21.11' and right['status']=='SOURCE_COMPONENT_AVAILABLE' and not right['physicalVerified']
            changed.append(right['loader'])
    assert set(changed)=={'forge','neoforge'} and len(changed)==2
    for k in ['rows','revision']:a.pop(k);b.pop(k)
    assert a==b
    for c in records['components']:assert hashlib.sha256(new.read('assets/'+c['artifact']['asset'])).hexdigest()==c['artifact']['checksum']
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4097'" in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
def manifest(p):
    x=ET.parse(p).getroot()
    for k in list(x.attrib):
        if k.endswith('versionCode') or k.endswith('versionName'):x.attrib.pop(k)
    return ET.tostring(x)
assert manifest(D/'BASELINE_MANIFEST.xml')==manifest(B/'quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml')
baseline=json.loads((D/'BASELINE_CLASSES.json').read_text());changes=[]
for module,old in baseline.items():
    folder=B/module/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
    current={p.relative_to(folder).as_posix():sha(p) for p in folder.rglob('*.class')}
    assert old.keys()==current.keys()
    differences=[n for n in old if old[n]!=current[n]]
    assert set(differences)<=({'net/spudzware/launcher/quest/BuildConfig.class'} if module=='quest' else set()),(module,differences)
    changes.append(dict(module=module,changed=differences,allOtherProductionClassesIdentical=True))
diff=run('git','-C',R,'diff','checkpoint/quest4096-legacy-fml-candidate','--','native/quest/src/main/java','native/shared/src/main/java')
assert not diff.strip(),'Production launcher, bridge or renderer Java source changed'
host=json.loads((D/'HOST_FINAL_CHECKS.json').read_text())['rows']
assert len(host)==2 and all(x['status']=='HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED' and not x['hardwareVerified'] for x in host)
tests=[];verified=D/'verified-tests';verified.mkdir(exist_ok=True)
for module in ['quest','shared']:
    for p in (B/module/'test-results/testReleaseUnitTest').glob('TEST-*.xml'):
        x=ET.parse(p).getroot();a=x.attrib;assert int(a['failures'])==0 and int(a['errors'])==0,a
        skipped=int(a['skipped'])
        if skipped:
            assert a['name']=='net.spudzware.nativecore.runtime.LoaderProcessorJvmArgumentsTest' and skipped==1
            assert [t.attrib['name'] for t in x.findall('testcase') if t.find('skipped') is not None]==['selectedModernOptionsPermitActualHostJava25Startup']
            direct=json.loads((D/'HOST_JAVA25.json').read_text());assert direct['tests']==2 and direct['passed']==2 and direct['exitCode']==0
        shutil.copy2(p,verified/p.name);tests.append(dict(suite=a['name'],tests=int(a['tests']),runnerSkipped=skipped,directHostCheckCoversSkipped=bool(skipped),evidence=str(verified/p.name)))
assert any(x['suite'].endswith('.QuestFml12111Test') and x['tests']==2 for x in tests)
assert any(x['suite'].endswith('.QuestFml12111MetadataTest') and x['tests']==2 for x in tests)
(D/'TESTS.json').write_text(json.dumps(dict(selectedTests=sum(x['tests'] for x in tests),failures=0,suites=tests,optionalHostJava25Evidence=str(D/'HOST_JAVA25.json'),notes='The Gradle runner skips its optional Java25 check without an explicit host path. It was then run directly with the installed Windows Java25; both checks passed. Unique test count does not double count that suite.'),indent=2))
for p,pin in json.loads((R/'Reports/openal-events4092/CHECKPOINT.json').read_text())['protected'].items():assert sha(p)==pin,p
assert sha(records['correspondingSource'])==records['source']['sha256']
target=R/'Output/SPUDZWARE-QUEST-4097-FORGE-NEOFORGE-12111-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Refusing to overwrite a different delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),versionCode=4097,bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,installed=False,
    newChoices=[dict(minecraftVersion=x['minecraftVersion'],loader=x['loader'],loaderVersion=x['loaderVersion']) for x in host],
    nativeLibrariesByteIdenticalTo4096=18,allPriorBinaryAssetsAndRuntimeManifestIdentical=True,allPriorComponentsProfilesAndAcceptancePinsPreserved=True,
    manifestUnchangedExceptVersion=True,productionJavaSourceUnchanged=True,productionClasses=changes,selectedTestsPassed=sum(x['tests'] for x in tests),
    protected4065Unchanged=True,physicalNewLoaderGameplay='UNVERIFIED',correspondingSource=records['correspondingSource'])
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2))
(R/'Output/SPUDZWARE-4097-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps(record,indent=2))
