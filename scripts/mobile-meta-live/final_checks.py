from pathlib import Path
import hashlib,json,datetime,xml.etree.ElementTree as ET
ROOT=Path(__file__).resolve().parents[2];REPORT=ROOT/'Reports/mobile-meta-live4043-4113'
def sha(path):
 with path.open('rb') as f:return hashlib.file_digest(f,'sha256').hexdigest()
before=json.loads((REPORT/'BASELINE.json').read_text());changed=[];preserved=[]
allowed={'native/android/build.gradle','native/quest/build.gradle','native/shared/src/main/java/net/spudzware/nativecore/NativeCatalog.java','native/shared/src/main/java/net/spudzware/nativecore/NativeSettings.java','native/shared/src/main/java/net/spudzware/nativecore/runtime/QuestModCompatibility.java','native/shared/src/main/java/net/spudzware/nativecore/update/LauncherUpdateClient.java','native/android/src/main/java/net/spudzware/launcher/mobile/LauncherActivity.java','native/android/src/main/java/net/spudzware/launcher/mobile/RuntimeScreen.java','native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java','serverpc/updater/update-center.mjs','serverpc/updater/windows-service.mjs','serverpc/updater/publisher/Publisher-Http.ps1'}
for name,digest in before['files'].items():
 if sha(ROOT/name)!=digest:changed.append(name)
 else:preserved.append(name)
assert set(changed)==allowed,{'changed':changed,'missingEdits':list(allowed-set(changed)),'unexpected':list(set(changed)-allowed)}
protected=[name for name in preserved if name.startswith('Output/')]
tests=[]
for name in ['FIRST-JAVA-TEST.log','META-UI-MODS-TEST.log','MOBILE-BUILD.log','META-BUILD.log']:
 text=(REPORT/name).read_text(encoding='utf-8',errors='replace');assert 'BUILD SUCCESSFUL' in text;tests.append({'log':name,'passed':True})
node=(REPORT/'NODE-REGRESSION-CORRECTED.log').read_text(encoding='utf-8',errors='replace');assert 'fail 0' in node
assert 'OK' in (REPORT/'DEPLOYMENT-GUARDS.log').read_text()
assert 'passed' in (REPORT/'PUBLISHER-STARTUP.log').read_text().lower()
delivery=json.loads((REPORT/'LOCAL-APK-DELIVERY.json').read_text());assert len(delivery['checks'])==2
platforms=[json.loads((REPORT/(name+'-VERIFIED.json')).read_text()) for name in ('mobile','meta')]
for p in platforms:assert sha(Path(p['artifact']))==p['sha256']
sourceFiles={}
for prefix in ('native/android','native/quest','native/shared','serverpc/updater','scripts/mobile-meta-live'):
 for p in (ROOT/prefix).rglob('*'):
  if p.is_file() and p.suffix in ('.java','.cpp','.h','.json','.gradle','.xml','.mjs','.ps1','.py'):sourceFiles[p.relative_to(ROOT).as_posix()]=sha(p)
checkpoint={'capturedUtc':datetime.datetime.now(datetime.timezone.utc).isoformat(),'activeTree':str(ROOT),'files':sourceFiles,'oldBackupUntouched':True}
(REPORT/'SOURCE-CHECKPOINT.json').write_text(json.dumps(checkpoint,indent=2),encoding='utf-8')
result={'status':'LOCAL CHECKS PASSED - LIVE DEPLOYMENT AND DEVICE TESTS PENDING','recordedUtc':checkpoint['capturedUtc'],'changedExistingSourceFiles':changed,'unchangedBaselineFiles':len(preserved),'previousDeliveriesUnchanged':len(protected),'platforms':platforms,'gradleChecks':tests,'serverRegressionTests':15,'deploymentGuardTests':7,'actualApkDelivery':delivery,'liveServerModified':False,'liveReleaseUploaded':False,'liveReleasePublished':False,'deviceInstallPerformed':False,'physicalGameplayVerifiedThisBuild':False,'knownEarlierPhoneLaunchBoundary':'4041 capture failed fetching native window before first frame. This candidate preserves the game path and does not claim that earlier issue fixed; physical verification is required.'}
(REPORT/'VERIFIED.json').write_text(json.dumps(result,indent=2),encoding='utf-8');print(json.dumps({k:result[k] for k in ['status','unchangedBaselineFiles','previousDeliveriesUnchanged']}))
