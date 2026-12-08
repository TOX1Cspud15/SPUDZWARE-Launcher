SPUDZWARE QUEST 4029 — BUILD_TEST_REPORT
Generated UTC: 2026-10-15T04:59:03.510083+00:00
STATUS: SIGNED TEST CANDIDATE. HEADSET ACCEPTANCE REQUIRED.
The premature foreground return / remove-root-task / destroyTimeout are NOT claimed
fixed on hardware. No physical Quest or Android emulator/device is connected.

QUEST
Build: PASS
Signature verification: PASS (apksigner verify --verbose --print-certs)
APK structural validation: PASS
Package ID: net.spudzware.launcher.quest
Version Code: 4029
Version Name: 0.7.0-quest-launcher-flow-dev29
Minimum SDK: 29; target SDK: 32
ABI: arm64-v8a only
Certificate SHA-256: fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0
APK SHA-256: 058020cd512b441a72a06fa78299ff401973f460bab2eb9cfa8f12a8d6c0d856
Physical install tested: NO
Physical startup tested: NO
Physical existing-instance PLAY/RETURN tested: NO
Minecraft real menu reached: NOT TESTED
No premature foreground return: NOT VERIFIED ON HEADSET
No remove-root-task: NOT VERIFIED ON HEADSET
No destroyTimeout / forced am_kill: NOT VERIFIED ON HEADSET
JLI_Launch farther than previous device run: NOT VERIFIED ON HEADSET
First actual Java-side error on headset: UNKNOWN; not present in supplied capture.
STRUCTURALLY VALIDATED — PHYSICAL QUEST INSTALL TEST REQUIRED.

SUPPLIED TRACE — WHAT IS PROVEN
Read the entire local UTF-16 SPUDZWARE-QUEST-LAUNCH-FAIL.txt (1777 lines).
Only 'radio' and 'events' buffers are retained. There is no main/system/crash
application output, callback stack, native/ANR thread dump, app build version or
Java exception from which to identify the exact crashing/blocking operation.
The source/hash inventory and selected app timeline accompany this report.

20:39:34.327: RuntimeGameActivity created in task26760/root26759.
20:39:34.441-.452: onCreate/onStart/onResume/top-resumed complete, PID8682.
20:39:34.560: FocusPlaceholder takes top-resumed; this does not mean game exit.
20:39:36.714: runtime regains top-resumed.
20:39:36.718: QuestActivity regains top-resumed; game still exists.
20:39:37.381: runtime again regains top-resumed.
20:39:41.004-.071: SDL3/libjli/libjvm execute from the managed ARM64 paths.
20:39:47.546: FocusPlaceholder app-request finish.
20:39:47.549-.554: root26751 moves up; QuestActivity top-resumed again.
20:39:47.566: PID8682 memory sample proves :minecraft is still alive.
20:39:57.013: OS finishes runtime activity, reason remove-root-task.
20:39:57.524: OS requests destruction.
20:40:07.529: OS kills :minecraft for destroyTimeout.
There is NO QuestActivity onResume event at20:39:47, only top-resumed gain.
Therefore the trace does not prove onResume was the caller responsible for this
specific return. It also does not identify the Binder/caller that removed the root.
A remove-root-task event is not a Java exit, and no exit code is invented here.
No managed mod, Java25, Fabric, Vivecraft or renderer is blamed without an exception.

SOURCE DEFECTS FOUND / TARGETED CHANGES
1. QuestActivity.onResume previously unconditionally did:
 if(gameLaunching){gameLaunching=false; ...;startVrHome();}
This was a source-proven incorrect 'resume means game ended' rule.
Also surfaceCreated always started the launcher's native OpenXR home.
A temporarily resumed/recreated launcher could reclaim the exclusive VR session.

QuestRuntimeOwnership now starts guarded, retains ownership through a pending PLAY
handoff and observes the actual same-package :minecraft process on an IO worker.
A live nonterminal runtime keeps launcher OpenXR/audio/drawing guarded, including
onResume, onNewIntent and surface recreation. Missing focus/top-resume is never exit.
The final nativeStart executor callback checks the guard again, preventing a queued
start from overtaking PLAY. A second PLAY is blocked while the runtime owns VR.
An actual observed process death or a matching current last-run terminal/user-return
record permits home. A pending handoff with no exit evidence stays guarded rather
than inventing a timeout exit. Failed startActivity dispatch is explicitly reported.
The selected current runtime's PID/start time must match available run evidence.

2. Both singleTask activities inherited net.spudzware.launcher.quest task affinity.
The trace already shows DIFFERENT tasks, so affinity alone is not asserted to have
caused removal. The shared identity was nevertheless ambiguous on subsequent task
reuse/relaunch. Quest's manifest now gives only RuntimeGameActivity the affinity
net.spudzware.launcher.quest.minecraft, with an explicit NEW_TASK Quest handoff and
VR category. No CLEAR_TOP, CLEAR_TASK, MULTIPLE_TASK or NO_HISTORY flag is used.
Runtime stays private/exported=false, singleTask, :minecraft. Reparenting,
finishOnTaskLaunch and clearTaskOnLaunch are explicitly false. Recents remain enabled.
Quest immersive configChanges now cover density/screenLayout/smallestScreenSize/
uiMode as well as the existing changes, handling those configuration transitions
without requiring Activity recreation. Other OS task-removal causes remain possible.
This is preventive task ownership repair, not proof that a Meta shell/system request
can never remove a task. No Android system task-removal logging was suppressed.

3. RuntimeGameActivity.surfaceDestroyed previously called QuestSdlRuntime.destroy,
which set enabled=false and discarded the binding, even for a TEMPORARY surface loss.
Later surfaceChanged then could not reconnect the same SDL binding. Temporary
surface detach now preserves SDL identity; resize recreates the surface attachment.
Terminal cleanup retains destroy. Pause/resume/detach/resize native requests use an
ordered worker instead of racing on independent cleanup workers. None finishes the
Activity or declares JVM exit. Controller look ticks and Escape native delivery are
also off the UI thread. No runtime component/mod was removed or replaced.

4. The CURRENT source already had async RuntimeShutdown and no JLI joins in onDestroy.
The supplied events do not show whether onDestroy was entered, or if the UI thread
was blocked earlier in native input/surface/init work. It would be inaccurate to name
a particular mutex/join as the confirmed ten-second blocker without a stack.
The existing nonblocking cleanup stays intact: request quit / input / SDL / window /
auth/runtime close run off UI with a5-second observation deadline. No interrupt or
join of the ART JLI worker; no normal process-kill fallback; no StrictMode bypass.
New main-thread heartbeat diagnostics emit the ART main stack after a4-second stall,
with its last callback marker. This can distinguish 'callback never entered' from
'a native cleanup step started but never returned'. It neither kills nor finishes.
RuntimeGameActivity onDestroy still returns without waiting for JVM, SDL or OpenXR.
The actual headset destroyTimeout remains UNRESOLVED/UNVERIFIED pending that trace.

5. RuntimeLifecycleLog records lifecycle, PID, taskID, flags, config-change/finishing
status, JLI state, OpenXR progress and the reason/caller stack for every app finish,
finishAffinity, finishAndRemoveTask and moveTaskToBack call. Both Activities log
create/start/resume/pause/stop/destroy/top-resumed/focus changes; runtime also logs
configuration changes, native initialization and surface transitions. No app call to
removeTask or finishAndRemoveTask was found in the existing launch flow.
A framework removal does not call the Java finish override; finishReason=NONE on
destroy explicitly identifies that distinction without inventing an external caller.

JAVA OUTPUT AND EXIT EVIDENCE
The existing Quest FD1/FD2 capture is retained: separate native POSIX pipes, a reader
that never enters ART after JLI starts, redaction, continuous runtime.log/logcat
line writes, and bounded partial-output drain at real exit.
Additional native probes emit a stdout line AND stderr line before JLI_Launch and
log SPUDZWARE-RUNTIME JLI entry/PID, actual return/code and exit-hook invocation.
Tags: SPUDZWARE-LIFECYCLE, SPUDZWARE-RUNTIME, SPUDZWARE-OPENXR,
SPUDZWARE-JAVA-OUT, SPUDZWARE-JAVA-ERR, SPUDZWARE-JAVA-EXIT.
A buffer export containing only events/radio cannot contain these application tags.
Use tools/capture-quest-lifecycle.py to capture ALL buffers before PLAY, with current
package version, tasks, process list and Android exit history. It does not clear logs,
stop Minecraft, uninstall, recreate instances or modify app data.
An old crash buffer is labelled retained; match PID/time/version before attributing.
Error excerpt filtering is unchanged and tested: launch arguments are not exceptions;
if none exists, 'No Java exception was captured before JVM exit 1.' is retained.
Java exit, native signal, launch stall, Activity cleanup and forced OS kill stay distinct.

TEST RESULTS
128 JUnit tests: PASS,0 failures/errors.
 -11 QuestTaskTransitionTest: pending handoff, repeated placeholder/focus observation,
  recreated launcher with a live process, actual terminal/user exit, observed process
  death, rejected dispatch, NEW_TASK/no-clear flags, actual runtime pause/stop/focus
  callbacks, surface guard, finish caller logging and actual launcher resume guard.
 -5 existing lifecycle/network/redaction tests, including blocked executor cleanup,
  repeated/partial destroy with no UI wait, no interrupt and no process kill.
 -24 receipt/validation/reopen cases: existing61 files, READY and safe metadata/path
  migration; corrupted/missing metadata and containment failures remain controlled.
 -88 shared tests:40 managed paths,16 native migration,12 literal argument parsing,
  11 async lifecycle,8 exit/exception evidence and1 native generation selection case.
4 native capture fixtures: PASS. The same C++ core runs with actual HOST JDK17 JLI:
 stdout/stderr tee, split secret redaction, UTF8, real exception/Caused by, missing main,
 partial final stderr/real code1 journal, and capture-start failure/descriptor rollback.
These are Linux/Robolectric fixtures, NOT Java25 ARM64/Meta shell/Quest gameplay.
The supplied actual Quest trace remains the only on-headset evidence in this task.

EXACT APK VERIFICATION
apksigner: PASS, one existing RSA2048 signer; v3 signature verifies for minSDK29.
ZIP CRC / duplicate entries / DEX checksums: PASS.
16KiB native page alignment and4-byte ZIP alignment: PASS.
Standalone manifest: PASS; no split requirement, no testOnly, correct private runtime.
ARM64 dependency closure: PASS,18 packaged JNI libraries.
Pinned payloads: PASS,23 assets/13 catalog JNI/11 asset ELF architectures.
Bundled Vivecraft contracts: PASS(static), Java25/MobileGlues/OpenXR remain present.
112/113 asset/native/resource payload entries are BYTE-IDENTICAL to4028.
Only lib/arm64-v8a/libpojavexec.so changes for the native JLI/capture diagnostic markers.
APK DEX inspection confirms the guard, temporary detach, no lifecycle-finish calls,
nonblocking destroy, caller logs and4028 native resolver are actually packaged.

PRESERVATION / SOURCE CONTINUITY
Continued exact4028 workspace, no clone/reset/older restoration. Only Quest was built.
No Android or Windows build task ran. Their existing deliverables were hash-checked
unchanged. Their platform source/build configuration is unchanged.
Shared runtime lifecycle/helper code was necessarily updated; mobile APK was not rebuilt.
No Java25, Fabric, Vivecraft, OpenXR, MobileGlues, ARM64 payload, runtime download,
loader/mod selection or install/receipt validator was changed.
No device data was touched; install/runtime files are not deleted by these changes.
Preservation of the ACTUAL downloaded files on your headset cannot be physically
confirmed here. All61-file retry/reopen synthetic cases pass without a downloader.
The4028 APK and complete pre-change source remain preserved; current source bundle
includes the final4029 implementation, tests, scripts, docs and reports for all platforms.
Keystore/key passwords stay external; the same quest-debug.keystore/identity was used.

REQUIRED HEADSET ACCEPTANCE — NOT PERFORMED HERE
Update with the attached same-signer APK using adb install -r (preserve app data).
Open the EXISTING affected instance, validate to READY, PLAY, allow FocusPlaceholder
transitions, confirm QuestActivity does not reclaim OpenXR, :minecraft remains alive,
JLI probes and Java output appear, then confirm the actual Minecraft menu.
RETURN/CLOSE: confirm native steps finish, onDestroy RETURN appears promptly and no
remove-root-task-induced premature return, destroyTimeout or forced am_kill occurs.
If it fails, capture the all-buffer log plus tasks/exit history using the included tool;
use finish reason/caller and heartbeat stack to name the actual remaining operation.
No instruction to uninstall, reset, recreate or redownload the healthy instance.

TECHNICAL REFERENCES (manifest/task choices; not device-test evidence)
https://developer.android.com/guide/components/activities/tasks-and-back-stack
https://developer.android.com/reference/android/app/Activity
https://developers.meta.com/vr/documentation/native/android/mobile-native-manifest/
https://developers.meta.com/vr/documentation/spatial-sdk/add-spatial-sdk-to-app/

EXACT CHANGED IMPLEMENTATION FILES (native/ prefix)
quest/build.gradle
quest/src/main/AndroidManifest.xml
quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java
quest/src/main/java/net/spudzware/launcher/quest/QuestRuntimeOwnership.java (new)
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java
shared/src/main/java/net/spudzware/nativecore/runtime/QuestSdlRuntime.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeLifecycleLog.java (new)
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeMainThreadProbe.java (new)
shared/src/main/java/net/spudzware/nativecore/runtime/GameRunState.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeNativeBridge.java
shared/src/main/cpp/pojav/jre_launcher.c
shared/src/main/cpp/java_output_capture.cpp
quest/src/visualTest/java/net/spudzware/launcher/quest/QuestTaskTransitionTest.java (new)
tools/capture-quest-lifecycle.py (new)
Plus current checkpoint/documentation/evidence. No app signing configuration change.
