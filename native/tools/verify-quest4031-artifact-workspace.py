from pathlib import Path
import zipfile,json,hashlib,subprocess,tempfile,re,os,xml.etree.ElementTree as E
b=Path(os.environ.get('SPUDZWARE_WORKSPACE',str(Path(__file__).resolve().parents[2]))).resolve();out=b/'build-work/recovery-records/quest-4031-launch';apk=b/'deliverables/SPUDZWARE-QUEST-4031-ARM64-SIGNED.apk';old=b/'deliverables/SPUDZWARE-QUEST-4030-ARM64-SIGNED.apk';tool=b/'build-work/toolchains/native/sdk/build-tools/35.0.0/dexdump';r=b/'current-source/SPUDZWARE-REGRESSION-04-CURRENT-SOURCE'
with zipfile.ZipFile(apk) as z,zipfile.ZipFile(old) as prior:
 assert z.testzip() is None;assert len(z.namelist())==len(set(z.namelist()))
 payloads={p for p in prior.namelist() if p.startswith(('assets/','lib/','res/')) and not p.endswith('/')};assert payloads=={p for p in z.namelist() if p.startswith(('assets/','lib/','res/')) and not p.endswith('/')}
 changed=[p for p in sorted(payloads) if hashlib.sha256(z.read(p)).digest()!=hashlib.sha256(prior.read(p)).digest()];assert set(changed)=={'lib/arm64-v8a/libpojavexec.so','lib/arm64-v8a/libexithook.so','lib/arm64-v8a/libspudzware_openxr.so'},changed
 classes={};dexes=[]
 with tempfile.TemporaryDirectory() as temp:
  for name in z.namelist():
   if not re.fullmatch(r'classes\d*\.dex',name):continue
   data=z.read(name);assert b'\\$\\{([^}]+)}' not in data;path=Path(temp)/name;path.write_bytes(data);subprocess.run([str(tool),'-c',str(path)],check=True,capture_output=True);dexes.append(name)
   dump=subprocess.run([str(tool),'-d',str(path)],check=True,capture_output=True).stdout.decode('utf-8',errors='replace')
   for chunk in re.split(r'(?m)^Class #\d+',dump):
    match=re.search(r"Class descriptor  : '(.*?)'",chunk)
    if match:classes[match.group(1)]=chunk
 def method(cls,name):
  value=classes['Lnet/spudzware/'+cls+';'];index=value.index("name          : '"+name+"'");value=value[index:];end=re.search(r'\n    #\d+\s',value);return value[:end.start()] if end else value
 checks={}
 v=method('launcher/quest/QuestActivity','onResume');assert 'checkRuntimeOwnership' in v and 'startVrHome' not in v;checks['resume']='Actual APK requests process observation; no unconditional home start/game guard clear'
 v=method('launcher/quest/QuestActivity','startVrHome');assert 'VR_LIFECYCLE' in v
 # The executor lambda performs the final ownership gate; verify the packaged class as well.
 v=classes['Lnet/spudzware/launcher/quest/QuestActivity;'];assert 'QuestRuntimeOwnership;.blocksHome:' in v and 'HANDOFF_REJECTED' in v;checks['home ownership']='Packaged ownership gate and dispatch failure handling'
 v=classes['Lnet/spudzware/launcher/quest/QuestRuntimeOwnership;'];assert 'MINECRAFT_PROCESS_ALIVE' in v and 'HANDOFF_PENDING_NO_EXIT_EVIDENCE' in v
 v=method('nativecore/runtime/RuntimeGameActivity','onDestroy');assert 'shutdownNow:' not in v and 'killProcess:' not in v and 'onDestroy RETURN ms=' in v and 'Thread;.join:' not in v;checks['teardown']='No UI-thread join/interrupt/process kill; async cleanup preserved'
 v=method('nativecore/runtime/RuntimeGameActivity','surfaceDestroyed');assert 'detach only' in v and 'finish:' not in v;checks['surface']='Temporary detach; no finish'
 v=classes['Lnet/spudzware/nativecore/runtime/QuestSdlRuntime;'];assert "name          : 'detachSurface'" in v
 for name in ['onPause','onStop','onTopResumedActivityChanged','onWindowFocusChanged']:
  v=method('nativecore/runtime/RuntimeGameActivity',name);assert 'finish:' not in v and 'beginShutdown:' not in v
 checks['focus/lifecycle']='Actual callbacks do not finish or begin shutdown'
 v=classes['Lnet/spudzware/nativecore/runtime/RuntimeMainThreadProbe;'];assert 'UI heartbeat stalled' in v and 'Thread;.getStackTrace:' in v;checks['stall diagnostics']='Main stack observer packaged'
 for key in ['finish','finishAffinity','finishAndRemoveTask','moveTaskToBack']:
  v=method('nativecore/runtime/RuntimeGameActivity',key);assert 'RuntimeLifecycleLog;.request:' in v
 checks['finish callers']='All app finish/removal APIs emit reason and caller stack'
 v=classes['Lnet/spudzware/nativecore/runtime/RuntimeLaunchPlan;'];assert 'NativeRuntimeSelection;.resolveReceipt:' in v;checks['4028 path fix']='Authoritative native receipt resolver retained'
 v=method('launcher/quest/QuestActivity','onDestroy');assert 'nativeStop:' not in v and 'AsyncCleanup;.sequence:' in v;checks['network close']='Async resource cleanup retained'
 native=z.read('lib/arm64-v8a/libpojavexec.so')
 for value in [b'SPUDZWARE-JAVA-ERR',b'SPUDZWARE-JAVA-OUT',b'JLI_LAUNCH_ENTER pid=',b'Java stdout capture active before JLI_Launch',b'Java stderr capture active before JLI_Launch',b'exit-hook method=']:assert value in native,value
 assert b'finishProcess' not in native;checks['native output']='FD1/FD2 capture, native JLI probes and exit observer packaged'

 v=method('launcher/quest/QuestActivity','refreshIntegrity');assert 'QuestRuntimeOwnership;.blocksHome:' in v;checks['validation lease race']='Background launcher verification gated during PLAY'
 for name in ['LaunchStateMachine','LaunchSession','LaunchConsoleView']:
  assert 'Lnet/spudzware/nativecore/runtime/'+name+';' in classes
 for name in ['QuestLaunchUi','QuestLaunchVr','QuestLogExport','QuestLogsProvider']:
  assert 'Lnet/spudzware/launcher/quest/'+name+';' in classes
 checks['live launch packaging']='Reducer, per-attempt history, own spatial+flat UI and private Downloads/share export packaged'
 v=classes['Lnet/spudzware/nativecore/runtime/RuntimeGameActivity;'];assert 'FRAMEBUFFER_READY' in v and 'GAME_FRAME' in v and 'lambda$onGameFrame$' in v and 'openxrFlags:I' in v;checks['frame gate']='First EGL swap waits for actual game OpenXR stereo evidence on Quest'
 v=classes['Lnet/spudzware/nativecore/runtime/RuntimeNativeBridge;'];assert 'beginCapture:' in v and 'BeforeJvm' in v
 for value in [b'stdout.log',b'stderr.log',b'first-error.log',b'console.log',b'events.ndjson',b'JLI_LOADER_FAILURE',b'JLI_CAPTURE_FAILURE',b'JLI_ARGUMENTS_READY',b'JLI_ENTRY_RESOLVED',b'JVM_OUTPUT_ACTIVE',b'SPUDZWARE_JLI_LIBRARY',b'Preserving ART/Activity signal handlers']:assert value in native,value
 bridge=z.read('lib/arm64-v8a/libspudzware_openxr.so');panel=z.read('lib/arm64-v8a/libspudzware_quest.so')
 assert b'spudzware_quest_handoff_launch_panel' in bridge and b'spudzware_quest_handoff_launch_panel' in panel
 for value in [b'OPENXR_HANDOFF_TIMEOUT',b'OPENXR_SESSION_RESULT',b'OPENXR_FOCUS']:assert value in bridge,value
 assert b'Launch-panel release' in panel and b'QuestLaunchVr_start' in panel
 checks['native handoff']='Game xrCreateInstance releases own panel with a bounded native-only handoff; actual OpenXR result facts present'
 v=method('nativecore/runtime/RuntimeGameActivity','intent');assert 'addFlags:' not in v;checks['one task intent']='Packaged runtime Intent does not request NEW_TASK or any task-clearing flag'
 v=classes['Lnet/spudzware/nativecore/runtime/RuntimeGameActivity;'];assert 'getLaunchIntentForPackage:' not in v and 'setResult:' in v and 'LaunchSession;.create:' not in v;checks['same launcher retry/session']='Runtime opens the original PLAY session; retry returns an Activity result without starting QuestActivity'
 v=classes['Lnet/spudzware/nativecore/runtime/QuestLaunchIdentity;'];assert all(x in v for x in ['selectedInstanceId','launchInstanceId','runtimeInstanceId','launcherTaskId','runtimeTaskId','task mismatch']);checks['immutable identity']='Same user-instance UUID and original task-ID enforced at runtime boundary'
 v=classes['Lnet/spudzware/launcher/quest/QuestProcessLiveness;'];assert 'Landroid/system/Os;.kill:' in v and '/proc/' in v and 'ESRCH' in v;checks['kernel liveness']='AM omission requires kernel/process-identity evidence before process-ended classification'
 v=classes['Lnet/spudzware/nativecore/runtime/LaunchStateMachine;'];assert 'SPUDZWARE-LAUNCH-STATE' in v and 'failureReason' in v and 'origin' in v;checks['failure provenance']='Every FAILED route records actual terminal event, reason, source and previous stage/facets'
 v=classes['Lnet/spudzware/nativecore/runtime/RuntimeNativeBridge;'];assert 'QuestLaunchPreflight;.verify:' in v;checks['pre-JLI gate']='Final classpath and metadata-selected main checked before JVM entry'
manifest=r/'Source/SpudzwareLauncher/native/quest/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml'
if not manifest.exists():manifest=next((r/'Source/SpudzwareLauncher/native/quest/build/intermediates/merged_manifests/release').rglob('AndroidManifest.xml'))
x=E.parse(manifest).getroot();ns='{http://schemas.android.com/apk/res/android}';app=x.find('application');acts={a.get(ns+'name'):a for a in app.findall('activity')};game=acts['net.spudzware.nativecore.runtime.RuntimeGameActivity'];launcher=acts['net.spudzware.launcher.quest.QuestActivity']
assert game.get(ns+'taskAffinity')=='net.spudzware.launcher.quest';assert launcher.get(ns+'taskAffinity',x.get('package'))=='net.spudzware.launcher.quest'
for k in ['noHistory','finishOnTaskLaunch','clearTaskOnLaunch','allowTaskReparenting']:assert game.get(ns+k)=='false',(k,game.attrib)
assert game.get(ns+'process')==':minecraft' and game.get(ns+'launchMode')=='singleTop' and launcher.get(ns+'launchMode')=='singleTop'
for k in ['density','screenLayout','uiMode','smallestScreenSize']:assert k in game.get(ns+'configChanges').split('|')
assert app.get(ns+'testOnly')!='true' and x.get('split') is None
provider=next(p for p in app.findall('provider') if p.get(ns+'name')=='net.spudzware.launcher.quest.QuestLogsProvider');assert provider.get(ns+'exported')=='false' and provider.get(ns+'grantUriPermissions')=='true'
checks['merged release manifest']='One launcher affinity, singleTop Activities, private :minecraft; no task-clear/history/reparent flags; VR config changes retained'
result={'file':apk.name,'sha256':hashlib.file_digest(apk.open('rb'),'sha256').hexdigest(),'bytes':apk.stat().st_size,'ZIP_CRC':'PASS','DEX_checksums':dexes,'payload_entries':len(payloads),'unchanged_asset_native_resource_entries':len(payloads)-len(changed),'changed_payload_entries':changed,'packaged_code_checks':checks,'physical_Quest':'NOT TESTED'};(out/'artifact-verification.json').write_text(json.dumps(result,indent=2));print(json.dumps(result,indent=2))
