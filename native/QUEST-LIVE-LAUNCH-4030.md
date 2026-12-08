SPUDZWARE QUEST 4030 — BUILD_TEST_REPORT
Generated UTC: 2026-10-15T06:14:43.257458+00:00
STATUS: SIGNED QUEST TEST CANDIDATE. PRIMARY GAMEPLAY GOAL IS NOT VERIFIED.
Minecraft reaching its actual menu and remaining playable has NOT been tested here.
No physical Quest, Android device or emulator is connected. A live log panel, host
regressions and successful compilation do not establish that Minecraft now works.
The historical remove-root-task caller and ten-second blocking stack remain UNKNOWN.

EXACT ARTIFACT
Build: PASS (Quest only)
Signed: YES; apksigner verify --verbose --print-certs: PASS
APK structural validation: PASS
Package: net.spudzware.launcher.quest
Version Code: 4030
Version Name: 0.7.0-quest-launcher-flow-dev30
minSdk: 29; targetSdk: 32; ABI: arm64-v8a only
APK: SPUDZWARE-QUEST-4030-ARM64-SIGNED.apk
APK bytes: 164526118
APK SHA-256: 8c80a7d82287c9f2228d8bb4134ce92eb19516ef58ee2bddc54ffd2a4f17c890
Certificate SHA-256: fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0
Signer: SAME existing quest-debug.keystore / androiddebugkey, RSA2048.
No new identity, package change, uninstall or signing configuration change.
APK v3 signature verifies for this minSdk. No split-only packaging, no testOnly.
Physical install tested: NO
Physical startup tested: NO
Existing-instance READY / PLAY / RETURN: NOT TESTED ON HEADSET
JLI_Launch farther than previous device run: NOT VERIFIED ON HEADSET
Minecraft menu/gameplay/controllers: NOT TESTED ON HEADSET
No premature return / remove-root-task / destroyTimeout / forced kill: NOT VERIFIED
First actual Java error from a NEW headset run: UNKNOWN; no new device run exists.
STRUCTURALLY VALIDATED — PHYSICAL QUEST INSTALL TEST REQUIRED.

VIDEOS / EVIDENCE LIMITS
Both supplied local videos and the complete pasted instructions were reviewed.
The current SPUDZWARE clip shows flat validation/loading followed by repeated VR-home
returns; no readable Java fatal exception or playable menu. Its selected instance is
1.21.11 / Fabric0.19.5 / Java21 ARM64. A browser download name4029 does not prove the
installed package version. The reference shows continuing Java/loader/Vivecraft output;
its55-second clip also ends before an actual playable menu. It is a behavioral reference,
not acceptance evidence for either app. No external branding, assets, names, source or
implementation were copied. The spatial panel uses SPUDZWARE's existing renderer,
logo/environment, purple controls and newly written SPUDZWARE Canvas/session code.
Only our labelled HOST TEST UI images accompany this handoff, not reference-video frames.

WHAT THE SOURCE PROVES / WHAT IT DOES NOT
1. VR ownership gap: QuestActivity stops its native home session before dispatching
RuntimeGameActivity. Previously that Activity had only a flat loading View until the
Minecraft/Vivecraft OpenXR instance appeared, potentially much later. There was no
runtime-owned VR session across validation/JVM boot. This is a source-proven gap and
consistent with the video; the supplied events do NOT establish the exact OS decision
that returned QuestActivity or who issued remove-root-task.

RuntimeGameActivity now starts an ORIGINAL SPUDZWARE live spatial launch panel using
its own actual Activity, process and Android OpenXR binding. It remains through real
validation/Java boot. The forwarding layer intercepts game xrCreateInstance through
BOTH direct calls and xrGetInstanceProcAddr. Before game instance creation it performs
a pure-native handoff: stop panel, acknowledge actual release, then create game instance.
The acknowledgement waits at most5 seconds on the game/native worker, NEVER the UI.
Failure returns XR_ERROR_INITIALIZATION_FAILED plus OPENXR_HANDOFF_TIMEOUT evidence;
it does not create competing XR sessions or pretend success. Handoff skips terminating
the shared default EGL display, preserving the game's concurrently initialized EGL.
This architecture MUST still be verified against the actual Meta/OpenXR runtime.

2. Competing validation race: QuestActivity.onResume/refreshIntegrity could queue
verifyLocal and acquire the same RuntimeLease the game needs. Runtime launch also
validates and immediately fails lease acquisition if the launcher wins. The background
launcher no longer starts integrity work during PLAY/live ownership. PLAY creates its
own visible session immediately, then passes through the existing launcher worker as
a barrier so already-queued work releases its lease before runtime dispatch. Runtime
validation remains mandatory. No validation, hash, receipt or traversal check is skipped.

3. Premature window readiness: the old first-EGL-swap callback hid startup UI before
there was a real Minecraft OpenXR stereo session. A flat framebuffer is now only
WAITING_FOR_GAME on Quest. Actual game GLES session+30 stereo frames permit the
rendering state. Controller evidence remains distinct; neither state claims the real
menu/playability was seen. No arbitrary180-second Quest boot timer forces a return.

4. Lifecycle main-thread hazards: SDL native preparation and surface activation were
part of the UI binding path. Those native operations now run on the runtime worker;
only actual Android View binding remains on UI with a bounded15-second worker await.
SDL pause/resume/detach is gated until actual SDL main registration. SDL's generic
minimize/HOME path is suppressed only for Quest: it logs window minimization and
keeps runtime ownership. Temporary focus loss, onPause/onStop/surface loss/Meta
FocusPlaceholder never declares JVM death or finishes the Activity.
No call to removeTask exists in this launch path. The exact external remove-root-task
caller and blocked native/UI stack cannot be reconstructed from the supplied events.
No claim is made that the historical headset destroyTimeout is conclusively resolved.

5. Teardown stays asynchronous. RuntimeGameActivity.onDestroy marks closed and queues
cleanup, then returns without a JVM join, native XR join, sleep or socket close on UI.
A five-second observer reports the last BEGIN cleanup phase if it stalls. Pre-JVM
preparation is cancelled and allowed a bounded four-second drain on a cleanup worker;
leases/log are released only after completed preparation or actual JLI return. A failed
bounded drain leaves ownership guarded and logs the error rather than releasing locks
under a still-running worker. Only the owning Activity cleans shared native resources.
Panel native completion is signalled AFTER XR/GL/JNI cleanup. Its thread is detached
so an atexit joinable-thread destructor cannot call std::terminate. Synchronization
objects have process lifetime so normal JVM exit cannot race their static destructors.
No normal lifecycle path manually kills Minecraft, weakens StrictMode or interrupts JLI.
The prior QuestActivity async network transport shutdown remains unchanged.

ONE LAUNCH STATE MACHINE / REAL EXIT FACTS
LaunchStateMachine consumes persisted actual events for PREPARING, VALIDATING,
STARTING_RUNTIME, STARTING_JVM, STARTING_MINECRAFT, STARTING_OPENXR, WAITING_FOR_GAME,
RUNNING, STOPPING, EXITED, FAILED and CANCELLED. Separate facets retain launcher
Activity, runtime Activity, process, JVM and OpenXR state. Focus/session-state facts
do not imply exit. An actual native loader failure is distinct from Java exit, native
signal, process absence, user force-stop, preparation failure and shutdown timeout.
No generic code1 is invented. Recovery marks process-ended only after Android process
observation confirms absence, including when a genuine terminal JVM fact was recorded
while the containing process was still alive. STOPPING remains pending until real exit.
Actual loader/stdout phase messages can advance status; launch arguments/errors cannot.
Every app finish/return/task API keeps reason+caller logging, PID/task/JLI/XR state and
the existing main-thread stall stack probe. A framework removal with no app finish
request is recorded as such; it is not falsely attributed to a particular caller.

LIVE UI / HISTORY / CONTROLS
Runtime-owned spatial console plus accessible flat fallback use actual reducer state,
instance/version/loader identity, stage, process/JVM/OpenXR facets and live tagged output.
Cancel before JVM entry controls real preparation, preserving files. After entry, Stop
requests the existing native quit path. Force stop appears only after an explicit
confirmation; it targets only this verified :minecraft process. Terminal retry confirms
stopping the failed JVM process before fresh native/JVM capture, since HotSpot cannot
be restarted in the same process. The background launcher cannot cancel/reclaim an
already-dispatched runtime. No automatic foreground takeover happens on focus loss.
Auto-scroll pause/resume, scroll-to-bottom, first error, full log, copy error, retry,
export and terminal return are wired. The View Full Log invalidation regression was
caught and tested: it redraws immediately even when follow mode was already enabled.

Each PLAY writes a UUID session under the existing instance's launches directory.
The current pointer and instance identity are checked; atomic JSON uses unique temps
for cross-process writers. Keep at most10 recent sessions /64MiB, excluding unsafe
symlink histories. Retention failure warns without blocking Minecraft. Logs/events
have per-file bounds; history is not overwritten by the next failed PLAY.

JAVA OUTPUT / FIRST ERROR
Immediately before actual JLI entry, native FD1/FD2 pipes are armed. Their reader is
pure POSIX/C++, never attaches to ART after JLI starts, and tees redacted text
continuously to runtime.log, separate stdout.log/stderr.log, tagged console.log and
logcat SPUDZWARE-JAVA-OUT / SPUDZWARE-JAVA-ERR. Native events persist separately in
events.ndjson, including real JLI entry/return, return code, exit-hook code, OpenXR
creation/handoff/session results. The real-exit partial-output drain is bounded750ms.
A per-session native-exit journal is checked against PID/time on recovery. Launch
configuration is stored separately and sanitized. Invalid UTF8/partial native event
lines do not corrupt the next read. No JVM argument line is selected as an exception.
If none exists: 'No Java exception was captured before JVM exit1.' (with actual code).
No Fabric/Vivecraft/Java25/mod cause is asserted without its actual first exception.

EXPORT WITHOUT ADB
Export Logs creates a whitelist-only ZIP, bounded16MiB total /4MiB per input. Include
available runtime, Java streams, launch/native events, state, sanitized launch config,
Minecraft latest.log, recent crash reports, OpenXR/Vivecraft/MobileGlues logs and hs_err.
Literal known credentials plus pattern redaction run before capture and again at export.
No vault, arbitrary environment, password, keystore/private key or unrelated file is
included. Canonical containment and read-only grant-only content URIs reject traversal
and symlinks outside the managed export root. Scoped MediaStore Downloads/SPUDZWARE
publishes the exact ZIP only after copying completes; on provider failure delete only
that new partial and offer Android share with a temporary read grant. Provider errors
are shown. This uses no new broad storage permission. Physical Quest Downloads/share
acceptance remains untested; host tests use a controlled Android provider.

FOCUSED VALIDATION — ACTUAL SCOPE
167 JUnit/Robolectric cases PASS,0 failures/errors:
 14 new launch reducer cases: real exit/focus/OpenXR/session and truthful stage behavior.
 12 new session cases: current pointer, native facts/journal, real-error filtering,
    literal/split secrets, ZIP whitelist, UTF8 partial lines, traversal/symlinks,
    malformed facts, retention and observed process death without invented exit codes.
 11 UI/callback cases: actual spatial+flat rendering, controller targets, scroll/copy,
    full-log repaint, real callback stereo gate, background verifier guard,
    dispatched-runtime ownership, provider permissions/containment and HOME suppression.
  2 export cases: production MediaStore path/MIME/exact bytes/publish; partial cleanup
    and grant-only share fallback with a controlled failing provider.
 11 existing task transition cases, with an actual live-process mock rather than a
    race between a fake ownership flag and an empty Android process list.
  5 lifecycle/network close cases;24 existing61-file validation/reopen/receipt cases.
 88 shared preserved path/migration/literal-argument/lifecycle/native selection cases.
4 native capture fixtures plus separate streams/event assertions PASS with actual HOST
JDK17 JLI: real Java exception/Caused by/missing-main, continuous stdout/stderr, partial
final output, true exit1 journal, capture failure rollback and secret redaction.
Production bounded PanelCompletion helper test PASS: deadline, partial cleanup,
completion acknowledgement, repeated stop and restart. These do NOT run Meta/OpenXR,
ARM64 Java21/25, actual Vivecraft or an on-headset Minecraft game.
UI images are explicitly labelled HOST TEST DATA / NOT HEADSET ACCEPTANCE.

EXACT APK CHECKS
ZIP CRC, no duplicate entries, DEX checksums, manifest/package/version,16KiB native
page alignment and4-byte ZIP alignment PASS. Static DT_NEEDED closure PASS for18
packaged JNI libraries. Pinned runtime payloads PASS:23 assets,13 catalog JNI,11 asset
ELF architectures, loader processor pin+CRC and bundled Vivecraft contracts.
110 of113 asset/native/resource entries are byte-identical to4029. Only our compiled
libpojavexec.so, libspudzware_openxr.so and libspudzware_quest.so change. All third-party
runtime/Java/Vivecraft/controller/OpenXR loader/MobileGlues assets are preserved.
Packaged DEX/native inspection confirms the reducer/session/UI/export code, native
handoff/capture symbols, async destroy, task affinity/no-clear flags and4028 resolver.
This does NOT establish physical installation, dynamic library execution or gameplay.
Only Quest was built; no Android/Windows build was invoked. Their current artifacts
were hash-checked unchanged. The exact4029 APK is preserved unchanged as prior evidence.

EXISTING DATA / SOURCE CONTINUITY
All9,871 baseline source files remain. Continued exact current4029 source in place;
no clone/reset/old restore. No healthy runtime, Minecraft download, instance or world
was deleted or redownloaded. Prior path, literal-regex, receipt/generation migration,
async network shutdown and task diagnostics remain. No version-specific compatibility
selection was changed: shared Quest flow applies to existing supported versions,
including26.x,1.21.x,1.20.1,1.19.2 where their current component catalog supports them.
This is architectural applicability, NOT a claim that each version passed headset QA.
Actual61 downloaded files on your headset cannot be inspected/preserved by a test here;
the patch performs no mass-delete/redownload operation and synthetic reopen tests pass.
The complete latest source bundle retains Windows, Android, Quest, shared code,
all required source/runtime assets, build scripts/configs, docs and current reports.
Only generated outputs/caches/SDK copies are omitted. Signing material stays external.

HEADSET ACCEPTANCE STILL REQUIRED — PRIMARY GOAL REMAINS OPEN
Update using the SAME signer and preserve app data; no uninstall or instance reset.
Open the existing instance, validate READY, PLAY. Verify runtime-owned live page and
continuous Java output, QuestActivity stays background through FocusPlaceholder,
game OpenXR takes over after bounded panel release, and Minecraft reaches its REAL
menu, remains alive/playable, and both controllers work. Then exit/return and verify
prompt onDestroy RETURN with no destroyTimeout/forced am_kill. A new device trace must
prove the historical lifecycle problem is gone. If startup fails, use Export Logs on
the launch page and provide that ZIP; no ADB is necessary for the normal log handoff.
No first Java error from this new build can be reported until that run exists.

CHANGED IMPLEMENTATION / TEST FILES (native/ prefix)
quest/build.gradle
quest/src/main/AndroidManifest.xml
quest/src/main/cpp/vr_home.cpp
quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java
quest/src/visualTest/java/net/spudzware/launcher/quest/QuestTaskTransitionTest.java
shared/src/main/cpp/java_output_capture.cpp
shared/src/main/cpp/java_output_capture.h
shared/src/main/cpp/pojav/jre_launcher.c
shared/src/main/cpp/spudzware_openxr.cpp
shared/src/main/java/net/spudzware/nativecore/runtime/GameRunState.java
shared/src/main/java/net/spudzware/nativecore/runtime/QuestSdlRuntime.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeNativeBridge.java
shared/src/main/java/org/libsdl/app/SDLActivity.java
shared/src/main/java/org/libsdl/app/SDLSurface.java
QUEST-LIVE-LAUNCH-4030.md
quest/src/main/cpp/vr_launch_handoff.h
quest/src/main/java/net/spudzware/launcher/quest/QuestLaunchUi.java
quest/src/main/java/net/spudzware/launcher/quest/QuestLaunchVr.java
quest/src/main/java/net/spudzware/launcher/quest/QuestLogExport.java
quest/src/main/java/net/spudzware/launcher/quest/QuestLogsProvider.java
quest/src/visualTest/java/net/spudzware/launcher/quest/QuestLaunchUiTest.java
quest/src/visualTest/java/net/spudzware/launcher/quest/QuestLogExportTest.java
shared/src/main/java/net/spudzware/nativecore/runtime/LaunchConsoleView.java
shared/src/main/java/net/spudzware/nativecore/runtime/LaunchSession.java
shared/src/main/java/net/spudzware/nativecore/runtime/LaunchStateMachine.java
shared/src/main/java/net/spudzware/nativecore/runtime/QuestLaunchPresenter.java
shared/src/test/java/net/spudzware/nativecore/runtime/LaunchSessionTest.java
shared/src/test/java/net/spudzware/nativecore/runtime/LaunchStateMachineTest.java
tests/quest-launch-4030/handoff_test.cpp
tests/quest-launch-4030/run_native_regressions.py
tools/verify-quest4030-artifact-workspace.py
Plus current checkpoint/docs/evidence; the source patch and full baseline delta are
included in TEST-EVIDENCE. No signing script, Android platform source/config or Windows
source/config changed. The artifact-inspection helper is a WORKSPACE tool that expects
SPUDZWARE_WORKSPACE to name the workspace containing build-work and deliverables;
production build/test source remains
in native. Rebuild with Gradle :quest:assembleRelease and the existing signing env vars
from release-signing.gradle; run host tests with the test-only canvas init script,
never the host init against release. The existing unsigned-validation init disables
only pre-existing targetSdk/Play lint policy; it does not bypass signature verification
or create an unsigned artifact. Host minSdk overrides are not in the delivered APK.
