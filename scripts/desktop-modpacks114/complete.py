from pathlib import Path
import hashlib,json
root=Path(__file__).resolve().parents[2];report=root/'Reports/desktop-modpacks114'
def read(name):return json.loads((report/name).read_text(encoding='utf-8-sig'))
ready=read('PUBLISHER-READY.json');assert ready['version']=='1.1.4' and ready['signatureVerified'] and not ready['uploaded'] and not ready['published']
ready.update(automaticPackInstance=True,bootVideoIncluded=True,nativeReopenCycles=5,publisherWindowProcessId=368,publisherWindowTitle='SPUDZWARE Windows Update Publisher')
(report/'PUBLISHER-READY.json').write_text(json.dumps(ready,indent=2),encoding='utf-8')
with (root/'public/spudzware-boot.mp4').open('rb') as f:clip=hashlib.file_digest(f,'sha256').hexdigest()
result={'status':'ready','version':'1.1.4','coreTests':{'passed':228,'ignoredOptionalBenchmarks':4,'failed':0},'desktopTests':{'passed':15,'failed':0},'modpackUiFlows':7,'browseRegressionFlows':13,'reviewRegressionChecks':11,'bootVideoChecks':4,'nativeCloseReopenCycles':5,'nativeForcedCleanupNeeded':False,'nativeScope':'This PC only; one isolated WebView profile, four existing-profile cycles; real Home and release notes observed with Computer Use. Normal close, no Minecraft/server launch.','bootClipSha256':clip,'installerSha256':'1c2329eefcee972487b97f83fdc2f52821358860ab74c08a1c5143c345630bcd','signatureVerified':True,'installed':False,'uploaded':False,'published':False,'preservedFiles':len(read('PRESERVED.json')),'limitations':['No live modpack download/full installation or Minecraft game launched during these checks; provider/archive/install flow covered by fixtures and native core tests.','No claim of identical shutdown behaviour on every Windows installation.','Metadata-free generic ZIPs still require explicit version and loader choices; manifest pins are never replaced with an arbitrary newer game or loader.']}
(report/'FINAL-VERIFICATION.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
(report/'CONTINUATION.md').write_text('''COMPLETE: Windows 1.1.4 local signed candidate ready.

Delivered: D:\\SPUDZWARE\\New\\Output\\desktop-ready-1.1.4\\SPUDZWARE-setup.exe
SHA256 1c2329eefcee972487b97f83fdc2f52821358860ab74c08a1c5143c345630bcd
Matching .exe.sig verified with original trusted key. Publisher package has matching versioned installer+signature; settings preselected1.1.4, Stable required, original encrypted credentials retained. Opened interactive Windows Update Publisher (observed process368 / window title SPUDZWARE Windows Update Publisher). No install/upload/publication.

Changes: recognised packs auto-create and fully install own instance with exact manifest Minecraft/loader; newest supported stable pack default, older choice retained; no Home-version inheritance or redundant pinned-loader UI query; double-click protection; generic ZIP/warning/update/server checks retained. Backend rehash/manifest checks unchanged.
Own-profile/current-host browser handles captured before controller.Close/destroy. UI and single-instance gate retained while a worker waits graceful exit; exact held-handle fallback is bounded. Other apps, Java, games, hosting guards and profile data preserved. Explicit Restart uses same path; concurrent reopen can queue. Actual native proof covers five normal closes/reopens, not every Windows installation or separate explicit-Restart UI end-to-end.
User boot clip copied exactly into local startup HTML and React screen; muted looping/no waiting; official logo static/error/reduced-motion fallback. Game launch and rendering unchanged.

PASS:228core (4 optional explicit benchmarks ignored),15desktop,7new modpack UI,13browse regression,11review regression,4video checks. Five real native Home opens and normal Alt+F4 exits; all captured browser handles signalled, forced=0 each time. Existing account and instance displayed. No game/server launched, no actual live pack installed. Full source199 inputs frozen and1629 preserved native/server/launch/prior-output files validated.
Source remains dirty on existing desktop/library-home-1.1.0 checkout; do not reset or copy over it. Old and previous deliveries untouched. Mobile4043 and Meta4113 remain files-only. No live-server work occurred.
Reports:FINAL-VERIFICATION.json, NATIVE-REOPEN.json, MODPACK-UI.json, BOOT-UI.json, REVIEW-REGRESSION.json, browse-regression/UI-TESTS.json, build/core-tests/app-tests logs, DELIVERY.json, PUBLISHER-READY.json.
Memory177-185 UUID01a14cc8-cc0c-7bc1-aa1a-400fb42e02d0 used for existing workflow and Publisher preference. Official WebView2 process-lifetime docs consulted for UI-pump-safe waiting.
''',encoding='utf-8')
print(json.dumps({'status':'complete','version':'1.1.4','signed':True,'nativeReopenCycles':5,'installed':False,'uploaded':False,'published':False}))
