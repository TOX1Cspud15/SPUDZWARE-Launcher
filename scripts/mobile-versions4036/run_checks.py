from pathlib import Path
import subprocess,sys,json,time,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/mobile-versions4036';D.mkdir(exist_ok=True)
assert shutil.disk_usage(R).free>3*1024**3
shared=['PhoneVersionReceipt4036Test','PhoneSdlRendererTest','NativeRuntimeSelectionTest','PhoneSdlJavaReceiptTest.onlyOwnedBridgeChangesInCandidateAndOldBytesRemain','PhoneSdlJavaReceiptTest.rejectsCorruptReplacementWithoutChangingReceipt','PhoneSdlJavaReceiptTest.rejectsMissingOwnershipProof','PhoneSdlJavaReceiptTest.rejectsWorldPathAsBridgeProof','PhoneSdlJavaReceiptTest.rejectsQuestAndLegacyGeneration','PhoneSdlJavaReceiptTest.questEntryStillRejectsPhoneReceipt']
android=['net.spudzware.launcher.mobile.PhoneBranding4036Test','net.spudzware.launcher.mobile.PhoneVersionChoices4036Test','net.spudzware.launcher.mobile.PhoneVersionBridge4036Test','net.spudzware.launcher.mobile.PhonePlayPreparationTest','net.spudzware.nativecore.runtime.PhoneControlsTest','net.spudzware.nativecore.runtime.PhoneSdlInputModeTest','net.spudzware.nativecore.runtime.PhoneTouch4031Test']
args=[sys.executable,str(R/'scripts/mobile-versions4036/build.py'),':shared:testReleaseUnitTest']
for name in shared:args+=['--tests','net.spudzware.nativecore.runtime.'+name]
args+=[':android:testReleaseUnitTest']
for name in android:args+=['--tests',name]
args+=[':android:assembleRelease'];start=time.monotonic()
with (D/'BUILD_AND_TESTS.log').open('wb') as output:
 p=subprocess.Popen(args,cwd=R,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
 while p.poll() is None:
  if shutil.disk_usage(R).free<768*1024**2:
   subprocess.run(['taskkill','/PID',str(p.pid),'/T','/F'],capture_output=True);raise RuntimeError('Stopped owned build: low disk')
  time.sleep(2)
(D/'BUILD_AND_TESTS.json').write_text(json.dumps({'exitCode':p.returncode,'seconds':round(time.monotonic()-start,1),'workers':1,'sharedSuites':shared,'androidSuites':android},indent=2))
print('Phone4036 build + tests exit',p.returncode);raise SystemExit(p.returncode)
