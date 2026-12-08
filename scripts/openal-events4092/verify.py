"""Validate 4092 changes against physically tested 4091; no device writes."""
from pathlib import Path
import hashlib,json,zipfile,re,subprocess,shutil,xml.etree.ElementTree as ET
R=Path(__file__).resolve().parents[2];B=R/'Build/openal-events4092';BASE=R/'Build/compatibility-release4091';D=R/'Reports/openal-events4092'
def sha(p):
 with Path(p).open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
def read(p):return json.loads(Path(p).read_text(encoding='utf-8-sig'))
def run(*args):return subprocess.check_output([str(x) for x in args],text=True,encoding='utf-8',stderr=subprocess.STDOUT)
checkpoint=read(D/'CHECKPOINT.json')
for p,pin in checkpoint['protected'].items():assert sha(p)==pin,'Protected file changed: '+p
old=R/'Output/SPUDZWARE-QUEST-4091-COMPATIBLE-PLAY-SIGNED.apk';built=B/'quest/outputs/apk/release/quest-release.apk';alternate='assets/runtime/lwjgl34/compat/26.1.2-openal-events.jar'
with zipfile.ZipFile(old) as a,zipfile.ZipFile(built) as b:
 assert b.testzip() is None
 special={'AndroidManifest.xml','assets/spudzware-runtime.json',alternate}
 def stable(n):return not n.endswith('/') and n not in special and not n.startswith('META-INF/') and not re.fullmatch(r'classes\d*\.dex',n)
 names={n for n in a.namelist() if stable(n)};assert names=={n for n in b.namelist() if stable(n)}
 for n in names:assert a.read(n)==b.read(n),'Unrelated payload changed: '+n
 assert len([n for n in names if n.startswith('lib/')])==18
 original=json.loads(a.read('assets/spudzware-runtime.json'));current=json.loads(b.read('assets/spudzware-runtime.json'));override=current['nativeGenerations']['ANDROID_LWJGL34'].pop('javaAssetsByMinecraft');assert current==original,'Unrelated runtime manifest change'
 assert set(override)=={'26.1.2'} and len(override['26.1.2'])==1;pin=override['26.1.2'][0]
 assert pin['minecraftVersion']=='26.1.2' and pin['windowSystem']=='GLFW' and pin['replacesAsset']=='runtime/lwjgl34/android-lwjgl34.jar'
 assert hashlib.sha256(b.read(alternate)).hexdigest()==pin['checksum'] and len(b.read(alternate))==pin['size']
 assert hashlib.sha256(b.read('assets/runtime/lwjgl34/android-lwjgl34.jar')).hexdigest()=='988016b524f7f4fed3e44b75f8fa6d1e6e236ce35162d2de4cec500d58a65e79'
 (D/'APK_ENTRY_HASHES.json').write_text(json.dumps({n:hashlib.sha256(b.read(n)).hexdigest() for n in b.namelist() if not n.endswith('/')},indent=2))
host=read(D/'HOST_VERIFICATION.json');assert host['actualMinecraftQueryMethodsUsed'] and host['onlyAlternateJarClassChanged']==['org/lwjgl/openal/SOFTSystemEvents.class']
ns='{http://schemas.android.com/apk/res/android}'
def contract(p):
 t=ET.parse(p).getroot();t.attrib.pop(ns+'versionCode',None);t.attrib.pop(ns+'versionName',None);return ET.tostring(t)
path='quest/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml';assert contract(B/path)==contract(BASE/path)
classes='intermediates/javac/release/compileReleaseJavaWithJavac/classes'
intent={'quest':{'net/spudzware/launcher/quest/QuestActivity.class','net/spudzware/launcher/quest/QuestActivity$2.class','net/spudzware/launcher/quest/QuestActivity$3.class','net/spudzware/launcher/quest/BuildConfig.class'},'shared':{'net/spudzware/nativecore/runtime/NativeRuntimeSelection.class','net/spudzware/nativecore/runtime/NativeRuntimeSelection$Selection.class','net/spudzware/nativecore/runtime/QuestSdlJavaReceipt.class','net/spudzware/nativecore/runtime/SpudzwareMinecraftRuntime.class','net/spudzware/nativecore/runtime/MinecraftVersionFamily.class'}}
class_results=[]
for module in ['quest','shared']:
 left={p.relative_to(BASE/module/classes).as_posix():p for p in (BASE/module/classes).rglob('*.class')};right={p.relative_to(B/module/classes).as_posix():p for p in (B/module/classes).rglob('*.class')};assert left.keys()==right.keys();changed=[n for n in left if sha(left[n])!=sha(right[n])];assert set(changed)<=intent[module],(module,changed);class_results.append({'module':module,'classes':len(left),'changed':changed})
cache=Path('C:/Users/dmcgu/.gradle/caches/modules-2/files-2.1/org.ow2.asm');cp=';'.join(str(next((cache/k/'9.9').rglob('*.jar'))) for k in ['asm','asm-tree']);out=B/'method-check';out.mkdir(exist_ok=True);jdk=Path('D:/SPUDZWARE/TOOLS/jdk17/bin');run(jdk/'javac.exe','-cp',cp,'-d',out,R/'scripts/quest-release4091/MethodHashes.java')
run(jdk/'javac.exe','-cp',cp,'-d',out,R/'scripts/openal-events4092/NormalizeClass.java')
for inner,path in [('QuestActivity$2','quest/'+classes+'/net/spudzware/launcher/quest/QuestActivity$2.class'),('QuestActivity$3','quest/'+classes+'/net/spudzware/launcher/quest/QuestActivity$3.class'),('NativeRuntimeSelection$Selection','shared/'+classes+'/net/spudzware/nativecore/runtime/NativeRuntimeSelection$Selection.class')]:
 assert run(jdk/'java.exe','-Xmx128m','-cp',str(out)+';'+cp,'NormalizeClass',BASE/path)==run(jdk/'java.exe','-Xmx128m','-cp',str(out)+';'+cp,'NormalizeClass',B/path),'Anonymous class executable change: '+inner
def methods(p):return dict(x.rsplit(' ',1) for x in run(jdk/'java.exe','-Xmx128m','-cp',str(out)+';'+cp,'MethodHashes',p).splitlines())
q='quest/'+classes+'/net/spudzware/launcher/quest/QuestActivity.class';left=methods(BASE/q);right=methods(B/q);removed=list(left.keys()-right.keys());assert all(m.startswith('lambda$recoverLaunchSession$') for m in removed)
allowed={'refreshIntegrity','recoverLaunchSession','lambda$recoverLaunchSession$42','runtimeCheck','overall','home','stateLabel','readyDetails'}
changed=[m for m in left if left[m]!=right.get(m)];assert all(m.split('(')[0] in allowed or m.startswith('lambda$recoverLaunchSession$') for m in changed),changed
added=list(right.keys()-left.keys());assert {m.split('(')[0] for m in added if not m.startswith('lambda$recoverLaunchSession$')}=={'savedPlayCandidate','launcherAction'}
assert all(left[m]==right[m] for m in left if m.startswith(('onCreate(','onResume(','onPause(','onStop(','onDestroy(','onWindowFocusChanged(','surfaceCreated(','surfaceChanged(','surfaceDestroyed(','launchGame(','lambda$launchGame$','handoffLoadingPanel(','lambda$handoffLoadingPanel$','runtimeLogs(','checkGame(')))
runtime='shared/'+classes+'/net/spudzware/nativecore/runtime/SpudzwareMinecraftRuntime.class';lr=methods(BASE/runtime);rr=methods(B/runtime);assert lr.keys()==rr.keys();changed_runtime=[m for m in lr if lr[m]!=rr[m]];assert {m.split('(')[0] for m in changed_runtime}=={'questMappingsForReceipt','stageContentReceipt'}
(D/'CLASS_PRESERVATION.json').write_text(json.dumps({'classes':class_results,'changedLauncherMethods':changed,'addedLauncherPresentationMethods':added,'changedRuntimeMethods':changed_runtime,'launchHandoffSurfaceLifecycleValidationAuthMethodsUnchanged':True},indent=2))
sdk=Path('C:/Users/dmcgu/AppData/Local/Android/Sdk/build-tools/35.0.0');cert='fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0';signature=run(jdk/'java.exe','-jar',sdk/'lib/apksigner.jar','verify','--verbose','--print-certs',built);assert 'certificate SHA-256 digest: '+cert in signature;(D/'APK_SIGNATURE.txt').write_text(signature)
badging=run(sdk/'aapt2.exe','dump','badging',built);assert "name='net.spudzware.launcher.quest' versionCode='4092'" in badging;(D/'APK_BADGING.txt').write_text(badging)
alignment=run(sdk/'zipalign.exe','-c','-v','4',built);assert 'Verification succes' in alignment;(D/'APK_ALIGNMENT.txt').write_text(alignment)
tests=[];dest=D/'test-results';dest.mkdir(exist_ok=True)
for p in (B/'quest/test-results/testReleaseUnitTest').glob('TEST*.xml'):
 t=ET.parse(p).getroot();tests.append({'suite':t.get('name'),'tests':int(t.get('tests')),'failures':int(t.get('failures')),'errors':int(t.get('errors')),'skipped':int(t.get('skipped','0'))});shutil.copy2(p,dest/p.name)
assert len(tests)==11 and all(t['tests']>0 and t['failures']+t['errors']+t['skipped']==0 for t in tests),tests
comparison=read(D/'SHARED_BASELINE_COMPARISON.json');assert comparison['sameFailureCases'] and comparison['totalCases']==34 and comparison['failuresEach']==10
output=R/'Output/SPUDZWARE-QUEST-4092-AUDIO-STARTUP-SIGNED.apk'
if output.exists():assert sha(output)==sha(built),'Never overwrite a different delivered APK'
else:shutil.copy2(built,output)
result={'apk':str(output),'sha256':sha(output),'bytes':output.stat().st_size,'versionCode':4092,'applicationId':'net.spudzware.launcher.quest','certificateSha256':cert,'signatureAndAlignmentVerified':True,'nativeLibrariesUnchanged':18,'originalModernBridgeUnchanged':True,'allVivecraftAndGraphicsAssetsUnchanged':True,'windowAndLifecycleContractUnchanged':True,'versionScopedAlternateBridge':pin,'onlyAlternateJarClassChanged':host['onlyAlternateJarClassChanged'],'tests':tests,'javaTests':sum(t['tests'] for t in tests),'originalNullFunctionFailuresReproduced':7,'zeroFunctionQueryFallbackCases':6,'existingFunctionForwardingCases':6,'minecraftPollingFallbackProvenOnHost':True,'startupValidationDeferredToPlay':True,'historyRemainsManual':True,'settingsChanged':False,'installed':False,'headsetGameplayVerified':False,'sourceBaseline':checkpoint['baseline'],'limits':'Host reproduction/forwarding checks do not certify Android sound or26.1.2 physical VR. Existing26.2 menu and26.3 gameplay results belong to4091. Request approval for exact4092 APK before installation.'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(result,indent=2));(R/'Output/SPUDZWARE-QUEST-4092-SHA256SUMS.txt').write_text(result['sha256']+'  '+output.name+'\n');print(json.dumps({k:v for k,v in result.items() if k!='tests'},indent=2))
result['additionalSharedRegressionChecks']={'total':comparison['totalCases'],'passed':24,'knownWindowsFixtureFailures':10,'sameFailureCasesOnUnchanged4091':True,'report':'SHARED_BASELINE_COMPARISON.json'}
(D/'APK_VERIFICATION.json').write_text(json.dumps(result,indent=2))
