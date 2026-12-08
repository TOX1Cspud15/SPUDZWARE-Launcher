from pathlib import Path
import subprocess,sys,json,time,shutil,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[2];dest=root/'Reports/mobile-runtime4037';dest.mkdir(exist_ok=True)
assert shutil.disk_usage(root).free>3*1024**3
shared=['PhoneVersionReceipt4036Test','PhoneSdlRendererTest','NativeRuntimeSelectionTest','PhoneSdlJavaReceiptTest.onlyOwnedBridgeChangesInCandidateAndOldBytesRemain','PhoneSdlJavaReceiptTest.rejectsCorruptReplacementWithoutChangingReceipt','PhoneSdlJavaReceiptTest.rejectsMissingOwnershipProof','PhoneSdlJavaReceiptTest.rejectsWorldPathAsBridgeProof','PhoneSdlJavaReceiptTest.rejectsQuestAndLegacyGeneration','PhoneSdlJavaReceiptTest.questEntryStillRejectsPhoneReceipt']
android=['net.spudzware.launcher.mobile.PhoneBranding4036Test','net.spudzware.launcher.mobile.PhoneVersionChoices4036Test','net.spudzware.launcher.mobile.PhoneVersionBridge4036Test','net.spudzware.launcher.mobile.PhonePlayPreparationTest','net.spudzware.nativecore.runtime.PhoneControlsTest','net.spudzware.nativecore.runtime.PhoneSdlInputModeTest','net.spudzware.nativecore.runtime.PhoneTouch4031Test','net.spudzware.nativecore.runtime.PhoneRuntimeExit4037Test','net.spudzware.nativecore.runtime.PhoneInstallPreflight4037Test']
args=[sys.executable,str(root/'scripts/mobile-versions4036/build.py'),':shared:testReleaseUnitTest']
for name in shared:args+=['--tests','net.spudzware.nativecore.runtime.'+name]
args+=[':android:testReleaseUnitTest']
for name in android:args+=['--tests',name]
args+=[':android:assembleRelease'];start=time.monotonic()
with (dest/'BUILD_AND_TESTS.log').open('wb') as output:
    process=subprocess.Popen(args,cwd=root,stdout=output,stderr=subprocess.STDOUT,creationflags=subprocess.CREATE_NO_WINDOW)
    (dest/'BUILD_PROCESS.json').write_text(json.dumps({'pid':process.pid,'startedUtc':__import__('datetime').datetime.now(__import__('datetime').timezone.utc).isoformat()}))
    while process.poll() is None:
        if shutil.disk_usage(root).free<768*1024**2:
            subprocess.run(['taskkill','/PID',str(process.pid),'/T','/F'],capture_output=True)
            raise RuntimeError('Stopped only owned build: low disk')
        time.sleep(2)
record={'exitCode':process.returncode,'seconds':round(time.monotonic()-start,1),'workers':1,'sharedSuites':shared,'androidSuites':android}
(dest/'BUILD_AND_TESTS.json').write_text(json.dumps(record,indent=2))
results=[]
for module,names in [('shared',['net.spudzware.nativecore.runtime.'+x.split('.')[0] for x in shared]),('android',android)]:
    for name in sorted(set(names)):
        source=root/f'Build/mobile-hosting4020/{module}/test-results/testReleaseUnitTest/TEST-{name}.xml'
        if source.is_file():
            item=ET.parse(source).getroot();results.append({'suite':name,**{key:int(item.attrib[key]) for key in ['tests','failures','errors','skipped']}})
(dest/'TESTS.json').write_text(json.dumps(results,indent=2))
print('Phone4037 build and tests exit',process.returncode,'test count',sum(x['tests'] for x in results),flush=True)
raise SystemExit(process.returncode)
