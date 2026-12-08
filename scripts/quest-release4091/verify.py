"""Verify release admission/catalog only, with the complete working 4090 runtime frozen."""
from pathlib import Path
import hashlib,json,zipfile,subprocess,re,shutil,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];D=R/'Reports/compatibility-release4091';B=R/'Build/compatibility-release4091';BASE=R/'Build/quest-xr-abi4090'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def read(p):return json.loads(Path(p).read_text(encoding='utf-8-sig'))
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
checkpoint=read(D/'CHECKPOINT.json')
for p,pin in checkpoint['protected'].items():assert sha(p)==pin,'Protected file changed: '+p
old=R/'Output/SPUDZWARE-QUEST-4090-ANDROID-XR-ABI-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk'
with zipfile.ZipFile(old) as a,zipfile.ZipFile(built) as b:
 assert b.testzip() is None
 special={'AndroidManifest.xml','assets/quest-confirmed-play.json','assets/quest-vr-profiles.json'}
 def stable(n):return not n.endswith('/') and n not in special and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 names={n for n in a.namelist() if stable(n)};assert names=={n for n in b.namelist() if stable(n)}
 for n in names:assert a.read(n)==b.read(n),'Working payload changed: '+n
 native=sorted(n for n in names if n.startswith('lib/'));assert len(native)==18
 jar_pin=hashlib.sha256(b.read('assets/runtime/lwjgl34/android-lwjgl34.jar')).hexdigest();assert jar_pin=='988016b524f7f4fed3e44b75f8fa6d1e6e236ce35162d2de4cec500d58a65e79'
 original=json.loads(a.read('assets/quest-vr-profiles.json'));overlay=json.loads(b.read('assets/quest-vr-profiles.json'));acceptance=json.loads(b.read('assets/quest-confirmed-play.json'))
 assert len(original['profiles'])==19 and len(overlay['profiles'])==33 and len(acceptance['profiles'])==2
 key=lambda p:(p['minecraftVersion'],p['loaderType'])
 indexed={key(p):p for p in overlay['profiles']}
 for p in original['profiles']:assert indexed[key(p)]==p,'Original recipe changed'
 assert all(p['status']=='EXPERIMENTAL' and not p['validation']['headsetPassed'] for p in overlay['profiles'])
 assert {p['minecraftVersion'] for p in acceptance['profiles']}=={'26.3','1.21.11'}
 assert all(p['loaderVersion']=='0.19.5' and p['userConfirmed'] and p['testedDevice']=='Quest3S' for p in acceptance['profiles'])
 (D/'APK_ENTRY_HASHES.json').write_text(json.dumps({n:hashlib.sha256(b.read(n)).hexdigest() for n in b.namelist() if not n.endswith('/')},indent=2))
ns='{http://schemas.android.com/apk/res/android}'
def contract(p):
 t=ET.parse(p).getroot();t.attrib.pop(ns+'versionCode',None);t.attrib.pop(ns+'versionName',None);return ET.tostring(t)
manifest='quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
assert contract(B/manifest)==contract(BASE/manifest),'Window/activity/capability contract changed'
classes='intermediates/javac/release/compileReleaseJavaWithJavac/classes'
intentional={'quest':{'net/spudzware/launcher/quest/QuestActivity.class','net/spudzware/launcher/quest/QuestReleasePolicy.class','net/spudzware/launcher/quest/BuildConfig.class'},'shared':{'net/spudzware/nativecore/runtime/QuestHostVersionAdmission.class'}}
class_results=[]
for module in ['quest','shared']:
 before=BASE/module/classes;after=B/module/classes
 left={p.relative_to(before).as_posix():p for p in before.rglob('*.class')};right={p.relative_to(after).as_posix():p for p in after.rglob('*.class')}
 assert left.keys()==right.keys(),'Unexpected production class added/removed'
 changed=[n for n in left if sha(left[n])!=sha(right[n])]
 assert set(changed)<=intentional[module],('Unrelated class changed',module,changed)
 class_results.append({'module':module,'classes':len(left),'byteChanged':changed,'allOtherClassesByteIdentical':True})
# Hash each launcher method independently; even synthetic handoff callbacks must match.
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm')
asm=next((cache/'asm/9.7').rglob('*.jar'));tree=next((cache/'asm-tree/9.7').rglob('*.jar'));host=B/'method-check';host.mkdir(exist_ok=True)
jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');cp=str(asm)+';'+str(tree)
run(jdk/'javac.exe','-cp',cp,'-d',host,R/'scripts/quest-release4091/MethodHashes.java')
activity='net/spudzware/launcher/quest/QuestActivity.class'
def methods(p):return dict(line.rsplit(' ',1) for line in run(jdk/'java.exe','-Xmx128m','-cp',str(host)+';'+cp,'MethodHashes',p).splitlines())
left=methods(BASE/'quest'/classes/activity);right=methods(B/'quest'/classes/activity);assert left.keys()==right.keys()
changed_methods=[m for m in left if left[m]!=right[m]]
allowed={'publicPlayAllowed','releasePlayAllowed','optionalVersionTesting','latestProfile','availableQuestProfiles','filteredVersions','runtimeCheck','overall','runtimeSummary','lambda$launchGame$39'}
assert all(m.split('(')[0] in allowed for m in changed_methods),changed_methods
protected=[m for m in left if m.startswith(('onCreate(','onResume(','onPause(','onStop(','onDestroy(','onWindowFocusChanged(','surfaceCreated(','surfaceDestroyed(','surfaceChanged(','runtimeActivityResult(','dispatchRuntime','lambda$dispatchRuntime'))]
assert protected and all(left[m]==right[m] for m in protected)
(D/'CLASS_PRESERVATION.json').write_text(json.dumps({'modules':class_results,'changedLauncherMethods':changed_methods,'protectedLifecycleAndSurfaceMethods':protected,'otherLauncherMethodsUnchanged':len(left)-len(changed_methods)},indent=2))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0'
signature=run(jdk/'java.exe','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built);assert 'certificate SHA-256 digest: '+cert in signature;(D/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4091'" in badging;(D/'APK_BADGING.txt').write_text(badging)
alignment=run(sdk/'zipalign.exe','-c','-v','4',built);assert 'Verification succes' in alignment;(D/'APK_ALIGNMENT.txt').write_text(alignment)
tests=[];dest=D/'test-results';dest.mkdir(exist_ok=True)
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST*.xml'):
 t=ET.parse(p).getroot();tests.append({'suite':t.get('name'),'tests':int(t.get('tests')),'failures':int(t.get('failures')),'errors':int(t.get('errors')),'skipped':int(t.get('skipped','0'))});shutil.copy2(p,dest/p.name)
assert len(tests)==9 and all(t['tests']>0 and t['failures']+t['errors']+t['skipped']==0 for t in tests),tests
assert any(t['suite'].endswith('QuestRelease4091Test') and t['tests']==10 for t in tests)
components=read(D/'COMPONENT_AUDIT.json');abi=read(D/'JAVA_ABI_MATRIX.json');recipes=read(D/'PRODUCTION_RECIPE_MATRIX.json')
assert abi['components']==20 and all(p['exitCode']==0 and not p['missingReferences'] for p in abi['rows'])
assert recipes['count']==21 and all(p['recipeValidated'] and not p['hardwareVerified'] for p in recipes['rows'])
out=R/'Output/SPUDZWARE-QUEST-4091-COMPATIBLE-PLAY-SIGNED.apk'
if out.exists():assert sha(out)==sha(built),'Do not overwrite a different delivered APK'
else:shutil.copy2(built,out)
result={'apk':str(out),'sha256':sha(out),'bytes':out.stat().st_size,'versionCode':4091,'applicationId':'net.spudzware.launcher.quest','certificateSha256':cert,'signatureAndAlignmentVerified':True,'all18NativeLibrariesByteIdenticalToWorking4090':True,'allRuntimeJarsVivecraftGraphicsAndLoadingPayloadsByteIdenticalTo4090':True,'manifestUnchangedExceptVersion':True,'modernJavaBridgeSha256':jar_pin,'classPreservation':'CLASS_PRESERVATION.json','testSuites':tests,'javaTests':sum(t['tests'] for t in tests),'reviewedComponentsAudited':20,'realFabricRecipesResolved':21,'newRawFabricProfiles':14,'rawProfilesHardwareVerified':False,'normalPlayExactUserConfirmedVersions':['1.21.11','26.3'],'settingsChanged':False,'installed':False,'candidatePhysicalGameplayVerified':False,'baselineSource':checkpoint['baseline'],'limits':'Only the two exact confirmed Fabric0.19.5 combinations gain normal Play. Recipe/checksum/Java core ABI checks do not certify other versions on hardware. Existing saved settings and all graphics payloads are preserved.'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(result,indent=2));(R/'Output/SPUDZWARE-QUEST-4091-SHA256SUMS.txt').write_text(result['sha256']+'  '+out.name+'\n')
print(json.dumps({k:v for k,v in result.items() if k!='testSuites'},indent=2))
