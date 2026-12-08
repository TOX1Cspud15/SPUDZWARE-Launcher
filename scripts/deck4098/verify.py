"""Verify the launcher-only boundary and deliver a unique signed4098 candidate."""
from pathlib import Path
import difflib,hashlib,json,re,shutil,subprocess,xml.etree.ElementTree as ET,zipfile
R=Path(__file__).resolve().parents[2];D=R/'Reports/deck4098';B=R/'Build/loader-readiness'
BASE='checkpoint/quest4097-fml12111-candidate'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def run(*args):return subprocess.check_output([str(a) for a in args],cwd=R,encoding='utf-8',stderr=subprocess.STDOUT)
def original(path):return run('git','show',BASE+':'+path)
prior=R/'Output/SPUDZWARE-QUEST-4097-FORGE-NEOFORGE-12111-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
assert sha(prior)=='b660431edf547fb3d278ff84b2b7e885c8c60a75d052138433e0954ddf82af68'
home='lib/arm64-v8a/libspudzware_quest.so'
with zipfile.ZipFile(prior) as old,zipfile.ZipFile(built) as new:
 assert new.testzip() is None
 def stable(n):return not n.endswith('/') and n!='AndroidManifest.xml' and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 before={n for n in old.namelist() if stable(n)};after={n for n in new.namelist() if stable(n)}
 assert before==after,sorted(before^after)
 changed=[n for n in before if old.read(n)!=new.read(n)]
 assert changed==[home] or set(changed)=={home},changed
 natives={n:hashlib.sha256(new.read(n)).hexdigest() for n in before if n.startswith('lib/')}
 assert len(natives)==18
 assert hashlib.sha256(new.read(home)).hexdigest()==sha(R/'Build/deck4098/native/libspudzware_quest.so')
 all_assets=[n for n in before if n.startswith('assets/')]
 (D/'NATIVE_HASHES.json').write_text(json.dumps(natives,indent=2))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin')
cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-Xmx128m','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built)
assert 'certificate SHA-256 digest: '+cert in signature;(D/'SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4098'" in badging;(D/'BADGING.txt').write_text(badging)
assert 'Verification succes' in run(sdk/'zipalign.exe','-c','-v','4',built)
def manifest(p):
 x=ET.parse(p).getroot()
 for k in list(x.attrib):
  if k.endswith('versionCode') or k.endswith('versionName'):x.attrib.pop(k)
 return ET.tostring(x)
assert manifest(R/'Reports/fml12111/BASELINE_MANIFEST.xml')==manifest(B/'quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml')
classes=json.loads((R/'Reports/fml12111/BASELINE_CLASSES.json').read_text());class_changes=[]
prefix='net/spudzware/launcher/quest/'
for module,baseline in classes.items():
 folder=B/module/'intermediates/javac/release/compileReleaseJavaWithJavac/classes'
 current={p.relative_to(folder).as_posix():sha(p) for p in folder.rglob('*.class')}
 assert baseline.keys()<=current.keys()
 changed=[n for n in baseline if baseline[n]!=current[n]];added=sorted(current.keys()-baseline.keys())
 allowed={prefix+n+'.class' for n in ['BuildConfig','QuestActivity','QuestLauncherVisuals','QuestHomeAppearance','QuestPlayConsent']}
 # javac's Activity nest/anonymous-class metadata changes when new outer methods are added.
 assert all(n in allowed or module=='quest' and re.fullmatch(re.escape(prefix)+r'QuestActivity\$\d+\.class',n) for n in changed+added),(module,changed,added)
 assert module!='shared' or not changed+added
 class_changes.append(dict(module=module,unchanged=len(baseline)-len(changed),changed=changed,added=added))

allowed_source={
 'native/quest/build.gradle','native/quest/src/main/cpp/vr_environment.h','native/quest/src/main/cpp/vr_home.cpp',
 'native/quest/src/main/cpp/vr_player_mesh.h','native/quest/src/main/cpp/vr_player_renderer.h',
 'native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java',
 'native/quest/src/main/java/net/spudzware/launcher/quest/QuestLauncherVisuals.java',
 'native/quest/src/visualTest/java/net/spudzware/launcher/quest/QuestHostBoundaryTest.java'}
changed_sources=run('git','diff','--name-only',BASE,'--','native').splitlines()
assert set(changed_sources)<=allowed_source,changed_sources
assert not run('git','diff',BASE,'--','native/shared','native/phone','native/quest/src/main/AndroidManifest.xml').strip()
# Parse every existing Activity method: only the ordinary Play/menu presentation entries may differ.
activity='native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java'
old_source=R/'Build/deck4098/host/QuestActivity.java';old_source.write_text(original(activity))
def methods(p):return dict(line.split('\t') for line in run(jdk/'java.exe','-Xmx128m','-cp',R/'Build/deck4098/host','MethodSourceAudit',p).splitlines())
left=methods(old_source);right=methods(R/activity)
changed_methods=sorted(k for k in left if left[k]!=right.get(k));added_methods=sorted(right.keys()-left.keys())
allowed_methods={'runtimeActionAllowed','allowedQuestProfile','createDraft','onVrAction','drawMenuPanel','home','readyDetails','settingsPage'}
assert all(k.split('(')[0] in allowed_methods for k in changed_methods),changed_methods
assert all(k.split('(')[0] in {'nativeAppearance','playOrPrepare','confirmPlayReview','playReviewPage','appearancePage'} for k in added_methods),added_methods
critical={'launchGame','performGame','checkGame','startInstallation','startVrHome','stopVrHome','onCreate','onResume','onPause','onDestroy',
 'surfaceCreated','surfaceChanged','surfaceDestroyed','onActivityResult','computePublicPlayAllowed','releasePlayAllowed','requestExperimentalReview','confirmExperimentalReview'}
assert any(k.startswith('launchGame(') for k in left)
for k in left:
 if k.split('(')[0] in critical:assert left[k]==right.get(k),k

# The native home differs at seven display/appearance sites and the new cosmetic setter only.
cpp='native/quest/src/main/cpp/vr_home.cpp';old=original(cpp);now=(R/cpp).read_text()
suffix='\n// Appearance state is consumed only by the existing launcher character draw.\n'
assert now.count(suffix)==1
now,appearance=now.split(suffix)
assert 'if(launchPanel.load())return;' in appearance and 'pixelsGate' in appearance
prefixes=['std::vector<spudzware::Rect>& buttons=','struct Layout {','Layout layout(){','auto initialLayout=',
 'if(!nextEnvironment.valid()','if(!launchPanel){std::lock_guard<std::mutex> lock(pixelsGate);player.upload','auto drawMesh=[']
lines=now.splitlines();before=old.splitlines()
for text in prefixes:
 a=[i for i,s in enumerate(before) if s.strip().startswith(text)];b=[i for i,s in enumerate(lines) if s.strip().startswith(text)]
 assert len(a)==len(b)==1,text;lines[b[0]]=before[a[0]]
assert '\n'.join(lines).strip()=='\n'.join(before).strip(),'Unrelated native XR/lifecycle/handoff code changed'
source_record=dict(changedSources=changed_sources,existingActivityMethodsUnchanged=len(left)-len(changed_methods),
 changedActivityMethods=changed_methods,newActivityMethods=added_methods,criticalLaunchMethodsUnchanged=True,
 homeNativeChangesRestrictedToSevenAppearanceSitesAndSetter=True,sharedPhoneAndManifestSourcesUnchanged=True)
(D/'SOURCE_BOUNDARY.json').write_text(json.dumps(source_record,indent=2))

tests=[];verified=D/'verified-tests';verified.mkdir(exist_ok=True)
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST-*.xml'):
 a=ET.parse(p).getroot().attrib
 assert int(a['failures'])==int(a['errors'])==int(a['skipped'])==0,a
 shutil.copy2(p,verified/p.name);tests.append(dict(suite=a['name'],tests=int(a['tests'])))
assert sum(x['tests'] for x in tests)==77,tests
assert any(x['suite'].endswith('.QuestDeckRender4098Test') for x in tests)
(D/'TESTS.json').write_text(json.dumps(dict(tests=77,failures=0,skipped=0,suites=tests),indent=2))
assert '12 original runtime-panel environments byte-identical' in (D/'GEOMETRY_CHECKS.txt').read_text()
protected=json.loads((R/'Reports/openal-events4092/CHECKPOINT.json').read_text())['protected']
for p,pin in protected.items():assert sha(p)==pin,p
target=R/'Output/SPUDZWARE-QUEST-4098-CHERRY-DECK-SIGNED.apk'
if target.exists():assert sha(target)==sha(built),'Refusing to overwrite a different delivered APK'
else:shutil.copy2(built,target)
record=dict(apk=str(target),versionCode=4098,bytes=target.stat().st_size,sha256=sha(target),certificateSha256=cert,installed=False,
 gameNativeLibrariesByteIdenticalTo4097=17,onlyChangedNativeLibrary=home,allAssetsProfilesAndPhysicalPinsIdentical=True,
 unchangedAssetCount=len(all_assets),manifestUnchangedExceptVersion=True,productionClasses=class_changes,sourceBoundary=str(D/'SOURCE_BOUNDARY.json'),
 testsPassed=77,geometryChecksPassed=True,loadingPanelGeometryByteIdenticalIn12Configurations=True,protectedBuildsUnchanged=True,
 hardwareAppearanceAndPlayRegression='NOT_TESTED; requires separate installation approval and physical observation')
(D/'APK_VERIFICATION.json').write_text(json.dumps(record,indent=2))
(R/'Output/SPUDZWARE-4098-SHA256SUMS.txt').write_text(record['sha256']+'  '+target.name+'\n')
print(json.dumps(record,indent=2))
