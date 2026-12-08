SPUDZWARE QUEST4031 — BUILD_TEST_REPORT
Generated UTC: 2026-10-15T07:24:53.151184+00:00
STATUS: SIGNED TEST CANDIDATE. THE REQUIRED HEADSET GAMEPLAY RESULT IS NOT VERIFIED.
No physical Quest/ADB device or emulator is connected. Minecraft reaching its actual
menu, remaining playable and returning without destroyTimeout have NOT been tested.
198 host tests, actual HOST JLI fixtures and a valid APK are not headset acceptance.

QUEST ARTIFACT
Build: PASS (Quest only)
Signed: YES — SAME existing quest-debug.keystore, alias androiddebugkey
apksigner verify --verbose --print-certs: PASS; existing RSA2048 certificate, APK v3
Structural validation: PASS
Package ID: net.spudzware.launcher.quest
Version Code: 4031
Version Name: 0.7.0-quest-launcher-flow-dev31
minSdk:29; targetSdk:32; ABI:arm64-v8a only
Certificate SHA-256: fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0
APK SHA-256: 5128ab757799915654214abcc110b680c81ebf64244aea62e212172b1c642f41
APK bytes: 164543662
Physical install tested: NO
Install: NOT TESTED
Physical startup tested: NO
Startup / Minecraft menu / playable VR: NOT TESTED
Existing-instance PLAY / RETURN: NOT TESTED ON HEADSET
No premature launcher return / remove-root-task / destroyTimeout: NOT VERIFIED ON HEADSET
Exact terminal JLI/JVM result in the NEW supplied device recording: UNKNOWN
First actual Java exception in that recording: NOT VISIBLE / NOT PROVIDED
STRUCTURALLY VALIDATED — PHYSICAL QUEST INSTALL TEST REQUIRED.

NEW DEVICE EVIDENCE — WHAT IT ACTUALLY SHOWS
Read the entire new pasted text and inspected the15.8333-second1920x1080 recording,
including the complete1fps sequence and full-resolution views at0.8/4.5/9.5/14.5s.
The recording starts AFTER failure and stays on the recovered QuestActivity launch
history page. It shows FAILED, last milestone JLI_Launch entered, a lifecycle tail,
Copy Error saying no Java exception, and OPENXR_HOME_START messages. It does not
show PLAY, the runtime handoff, process PID, package build version, actual terminal
classification, JLI return value, exit hook value or a first fatal Java exception.
No SPUDZWARE-QUEST-LOGS launch-export ZIP accompanied this upload. Older text captures
are from earlier runs and cannot establish the terminal event of this attempt.
Therefore it would be a guess to identify a mod, Java failure, remove-task caller
or exact ten-second blocked stack from this recording alone.

SOURCE-PROVEN DEFECTS CORRECTED
1. Separate task/window behavior:
RuntimeGameActivity.intent(...,true) added FLAG_ACTIVITY_NEW_TASK, and Quest's manifest
assigned it the distinct net.spudzware.launcher.quest.minecraft task affinity with
singleTask. That deliberately created a separate runtime task with the same app icon.
RuntimeGameActivity.returnForRetry also called getLaunchIntentForPackage/startActivity,
which could bring the launcher/task forward again. These are actual code paths;
the video itself does not prove that a second QuestActivity or instance record existed.

Quest PLAY now changes the existing QuestActivity's route to Minecraft Launch, then
starts the private RuntimeGameActivity FOR RESULT in the ORIGINAL task. Both use the
launcher affinity and singleTop; runtime stays in its dedicated :minecraft PROCESS.
There is no NEW_TASK, CLEAR_TASK, CLEAR_TOP, MULTIPLE_TASK or NO_HISTORY runtime flag.
No new log Activity exists. The runtime-owned spatial view mirrors the SAME launch
attempt and state while the original launcher Activity is background. It remains
necessary to give the embedded JVM/SDL/OpenXR a real Activity in its separate process.
Retry returns the UUID/session in an Activity result to its original caller; it no
longer starts QuestActivity or a package launch Intent. Returning from a genuine exit
reveals the original Activity naturally. The existing artwork-picker result731 remains
intact; runtime results use4031. A result/focus callback alone never declares exit.
The real Meta task transition is still subject to the required headset acceptance.

2. Unproven process absence could produce FAILED and reclaim VR:
QuestActivity.checkRuntimeOwnership used getRunningAppProcesses as its sole liveness
source. An omitted runtime row became alive=false. After an earlier observation,
QuestRuntimeOwnership.reconcile could release the guard; recoverLaunchSession then
called LaunchSession.processEnded, which appended PROCESS_ENDED. LaunchStateMachine
changed to FAILED / ANDROID_PROCESS_EXIT while retaining the last JLI_Launch stage.
That is the exact source path capable of the shown combination without a Java error.
It is NOT proven to be the terminal event of THIS video because its classification
and saved events were not provided. A real native exit/signal could also retain that
last stage. The exact failed attempt's export is needed to choose between them.

QuestProcessLiveness now combines AM identity with known runtime PID evidence:
Os.kill(pid,0) is a signal0 existence probe, NOT a delivered signal or process kill.
The /proc/<pid>/cmdline identity is checked. ESRCH or proven different PID identity
establishes end; an omitted AM row with a live matching PID remains ALIVE. Unavailable
or inconclusive evidence stays UNKNOWN and retains ownership. A pending dispatch with
no observed PID is not declared dead. Recovery and retry use the same resolver.
Actual process absence stays separate from a Java/JLI return code. Matching Android
exit history (same PID/process and timestamp after this attempt) is saved separately;
it can expose signal/status/destroyTimeout/ANR descriptions without inventing Java1.
A stale exit record cannot be blamed for the current run.

3. Native argv boundary was malformed:
The existing utils.c convert_to_char_array allocated argc*sizeof(char*) with no
argv[argc]=NULL. It also retained borrowed ART GetStringUTFChars buffers across JLI.
Quest JNI now bypasses that helper: allocate argc+1 zeroed slots, copy each argument
into owned memory, release UTF chars/local refs before HotSpot entry, reject missing
arguments, retain the vector throughout JLI, then free owned storage after real return.
Argument bytes, special characters and paths are not interpreted as a regex.
This corrects the C boundary; it is not proof that this caused the recorded device exit.
The non-Quest/loader path is preserved and Android was not rebuilt.

4. Process-wide signal erasure was unsafe for live Android Activity threads:
launchJVM reset every signal handler from SIGHUP through NSIG, including ART/Android
handlers, immediately before the embedded JVM entered. Signal disposition is process
wide, so this affected the Activity/OpenXR threads as well as the JLI worker. Quest
now preserves existing handlers instead of erasing them; the JVM installs its own
handlers normally. The existing bounded fatal-SIGABRT observer remains. This is a
real unsafe lifecycle boundary in the source, but the video contains no ART/native
stack proving it was the historical destroyTimeout blocker. No exact blocker is invented.

5. Failure display lost the useful evidence:
The recovered launch page prepended classification/error and then auto-scrolled to
the END of the combined lifecycle log, hiding that classification/error. It also
selected the runtime-log tail, which could lose the first error after later output.
The terminal summary is now pinned until VIEW FULL LOG is selected. COPY ERROR
contains classification, actual code if known, the OTHER proven failure reason and
first Java error if available. The original launcher page also shows the actual
instance/version/loader/Quest identity. The existing design is retained.
Native capture preserves first-error.log plus context at the time of the first real
error, before a later tail can displace it. Arguments/environment metadata are not
selected as an exception. While still starting, the page says exactly:
No Java exception has been captured yet.
Failure requires a real recorded terminal/init event, not quiet output or a JLI call
that is legitimately still blocking while the JVM runs.

SAME INSTANCE / SAME TASK / ONE ATTEMPT
QuestLaunchIdentity records selectedInstanceId, launchInstanceId and runtimeInstanceId.
All must equal the captured existing instance UUID; launcherTaskId/runtimeTaskId must
also match. A mismatch fails before native/JVM entry with its exact reason. Dispatch
metadata writes occur on the preparation worker, not Android's UI thread.
NativeInstances.add/create/clone/import is not used by PLAY or retry. Retry reads the
failed attempt's captured UUID, even if another profile is now selected, and never
reinstalls or recreates it. The runtime can only OPEN the launch session created by
the original PLAY; its fallback that created another session when the ID was absent
has been removed. A missing ID fails without creating an attempt or user instance.
A new per-PLAY evidence directory is intentional history, not another launcher UI
session or duplicate Minecraft instance. Both Activities read the same attempt.

JLI / CAPTURE / TERMINAL EVIDENCE
The existing native fd1/fd2 pipe reader was already the correct low-level design;
it has not been replaced with post-start Java wrappers. Its native reader stays free
of ART/JNI after JVM entry, forwards continuously to runtime.log, stdout.log,
stderr.log, console.log and SPUDZWARE-JAVA-OUT / SPUDZWARE-JAVA-ERR logcat tags.
Both native stream probes must reach the reader before JLI; failure is a specific
capture-initialization error and JLI is not entered. Capture timeout750ms applies to
our small pipe/barrier probe, not quiet Minecraft boot or a startup watchdog.
The selected libjli is loaded by the validated ABSOLUTE runtime path; no accidental
same-name library can override the selected Java home. True native milestones:
JLI_ARGUMENTS_READY, JLI_LIBRARY_LOADED, JLI_ENTRY_RESOLVED, JVM_OUTPUT_ACTIVE,
JLI_LAUNCH_ENTER and JLI_LAUNCH_RETURN with its exact integer status/source.
JAVA_MAIN_STARTING/REACHED are emitted only after real loader/client Java output
proves code execution, with that source line attached. These are output observations,
not injected bytecode/JVMTI main-entry breakpoints. No Java-main milestone is faked
when a JVM dies before producing that evidence. Loader selection stays metadata-driven.

The existing exit observer now covers imported exit, _exit and _Exit paths and records
the actual native method, code, calling OS thread ID, timestamp and last native milestone.
This proves a libc exit hook, not whether the original caller was System.exit,
Runtime.halt or a native component. Direct syscalls/SIGKILL cannot be intercepted this
way; matching Android exit history is the separate source for OS forced termination.
A pre-JLI library/symbol/capture initialization failure throws a controlled exception;
it cannot masquerade as an actual JLI return or invented JVM exit1.
Every FAILED route records its source event, reason, previous stage, JVM/JLI state,
Activity/OpenXR/process facets in failure-transition.json and SPUDZWARE-LAUNCH-STATE.
UNKNOWN liveness, focus loss, onPause/onStop, Meta FocusPlaceholder and output silence
never create FAILED. No Quest180-second boot timer forces a return. A new real run
is still required to establish the actual remaining Minecraft/JVM failure, if any.

FINAL LAUNCH CONFIGURATION CHECK
A read-only pre-JLI gate verifies Java root/bin/java identity; game/native/assets/index
paths; every Android colon-separated classpath entry; readable ZIP/JARs; installed
metadata-selected loader main class and its presence in the classpath. It reports
entry count, duplicate count, main class and sanitized missing/broken file paths.
It rejects Windows/empty/malformed paths, null/NUL arguments, corrupt/missing JARs,
wrong loader entrypoint and missing asset index BEFORE entering JLI. No network fetch,
repair, instance creation or download occurs in this check. Existing core pin/hash,
receipt and path security validation still runs first and remains unchanged.
Fabric is resolved from installed loader metadata, not hardcoded per version. The
same Quest boundary applies to current26.x/1.21.x/1.20.1/1.19.2 profiles where supported
by the existing component catalog. This is code applicability, not per-version headset QA.
New Quest launch plans/capture redact the actual Minecraft token and auth UUID;
Microsoft/refresh/Xbox tokens/password patterns are sanitized. The explicit internal
instance UUIDs requested for identity diagnostics are retained, not auth identifiers.

LIFECYCLE / REMOVE-ROOT-TASK / DESTROYTIMEOUT
The app no longer asks for a separate runtime task or starts the launcher during retry.
Root VR ownership cannot be released solely because AM omitted a process. These are
concrete corrections to premature takeover paths. No app removeTask call exists.
The EXACT historical external remove-root-task caller remains UNKNOWN: the supplied
old events did not name its Binder/caller and the new clip starts after failure.
The EXACT historical ten-second blocked stack also remains UNKNOWN. The new clip
contains no onDestroy stack or ANR trace; claiming a particular join/lock would be a guess.
RuntimeGameActivity.onDestroy continues to return after queuing asynchronous cleanup,
without joining/waiting for JLI, OpenXR, SDL, sockets or network on the main thread.
Prior bounded five-second worker cleanup observation, pre-JVM cancellation/drain,
native ownership guards, main-thread stack probe, finish/return caller logging,
temporary SDL surface detach and runtime-owned OpenXR handoff remain. Focus loss
still does not run terminal cleanup. No normal lifecycle path manually kills the JVM;
force stop/retry requires the existing explicit confirmation and targets :minecraft.
QuestActivity's NetworkOnMainThreadException fix and async transport close are preserved.

FOCUSED TEST RESULTS
198 JUnit/Robolectric cases PASS,0 failures/errors:131 shared +67 Quest.
New boundary cases cover missing/corrupt classpath JARs, dynamic/wrong/missing main,
Windows/empty paths, missing asset index, wrong Java root, null arguments, real terminal
provenance, quiet JLI/focus behavior, stale Android exit records, first-error retention,
process/PID journal recovery and missing-session refusal without new attempt creation.
Quest cases exercise actual Activity/canvas callbacks, original-task Intent flags,
identity/task mismatch rejection, unchanged instance count, retrying the captured
instance after selection changes, returning retry as an Activity result without
starting a launcher, pinned failure summary and the kernel-liveness policy matrix.
Existing61-file receipt/reopen/path migration, literal-regex parsing, async network
close, task/focus guards, ARM64 native selection, export/provider and control tests pass.
UI images use controlled HOST TEST DATA labels and are not headset screenshots.

Native tests PASS: four preserved capture fixtures and bounded production panel-handoff
helper; six new production-capture/HOST-JLI fixtures (healthy Java main/exit0,
unrecognized VM option before main/exit1, missing main/exit1, real exception/Caused by,
explicit _exit observer/code23, first error retained after10000 later context lines).
Production owned-argv/signal helper passes AddressSanitizer/UBSan checks including
NULL sentinel, literal data, invalid/partial cleanup and preservation/delivery of a
preinstalled signal handler. LeakSanitizer alone is disabled for that host fixture
because this environment's ptrace/proc task scanning is unsupported; no app check or
Android StrictMode policy is disabled. These do NOT execute Android ARM64/Meta shell,
actual Java21/25, ByteHook interception on Quest, Minecraft, Vivecraft or controllers.

EXACT APK INSPECTION
ZIP CRC, duplicate-entry check, DEX checksums, manifest, package/version and alignment
PASS.16KiB native page/4-byte ZIP alignment PASS. Native DT_NEEDED closure PASS for18
JNI libraries. Runtime pins PASS:23 assets,13 catalog JNI,11 asset ELF architectures,
loader-processor JAR pin/CRC and bundled Vivecraft contracts.
110/113 asset/native/resource entries are BYTE-IDENTICAL to4030. Changed native entries
are our libpojavexec.so, libexithook.so and relinked libspudzware_openxr.so. The OpenXR
forwarding SOURCE and native handoff remain unchanged; Khronos loader/MobileGlues/
Java/runtime/Vivecraft/controller assets and SPUDZWARE's spatial renderer stay intact.
Packaged DEX confirms no NEW_TASK runtime Intent, no package-launch retry, no runtime
LaunchSession.create fallback, exact instance/task guards, kernel liveness, final
classpath gate, failure provenance and prior async destroy/path/regex fixes.
The final package step was retried after a transient generated .rsync-tmp DEX copy
was seen alongside its counterpart. It had disappeared by inspection; no source or
cache file was deleted. The same final source packaged successfully on retry.

PRESERVATION / CURRENT SOURCE HANDOFF
All10,029 baseline source paths remain; no clone/reset/old source restoration.
The exact prior4030 APK remains unchanged. Windows0.4.6 and Android4019 artifacts
were hash-checked unchanged. Their platform source/configuration is unchanged and
no Windows/Android build task was run. Required shared runtime changes are Quest-gated.
ManagedRuntimePaths, NativeRuntimeSelection, MinecraftMetadata literal argument parsing,
SpudzwareMinecraftRuntime installer/receipt logic and release-signing.gradle are
byte-identical to4030. No Java25, Fabric, Vivecraft, OpenXR, MobileGlues, controller,
ARM64 runtime or managed mod was removed/disabled/reselected.
No instance/download/runtime/world directory was wiped, copied or redownloaded. Actual
headset file preservation cannot be physically inspected here; the patch makes no
mass-download/delete operation, and synthetic existing-file/reopen tests pass.
The latest complete source bundle contains all platform/shared source, required runtime
assets, build/config/scripts, documentation and reports. Generated outputs/caches/SDK
copies are omitted. Your existing signing keystore remains external as configured.

REQUIRED DEVICE ACCEPTANCE / MISSING EVIDENCE
Update with the same signer while preserving app data. Use the EXISTING instance.
Verify in-place PLAY route, identical instance/task IDs, live streams, JLI/library/
probe milestones, actual loader/Minecraft/Vivecraft/OpenXR progress, real menu,
continued playable game/controllers, and clean exit back to the original launcher.
Confirm no premature takeover, accidental root-task removal, destroyTimeout or forced kill.
If it fails, attach that attempt's EXPORT LOGS ZIP (Downloads/SPUDZWARE or Android share).
It includes the saved terminal event/reason, first-error file, true native exit journal,
streams, instance/task identities and matching Android exit evidence, if available.
The existing failed4030 history is also readable/exportable without recreating its
Minecraft instance. That saved ZIP is required to attribute the failure shown in the
new video. A video of the lifecycle tail alone cannot supply a JVM return code or
first exception. No physical test result or exact on-headset fatal error is fabricated.

CHANGED IMPLEMENTATION / TEST FILES (native/ prefix)
quest/build.gradle
quest/src/main/AndroidManifest.xml
quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java
quest/src/main/java/net/spudzware/launcher/quest/QuestLaunchUi.java
quest/src/visualTest/java/net/spudzware/launcher/quest/QuestLaunchUiTest.java
quest/src/visualTest/java/net/spudzware/launcher/quest/QuestTaskTransitionTest.java
shared/src/main/cpp/java_output_capture.cpp
shared/src/main/cpp/java_output_capture.h
shared/src/main/cpp/pojav/jre_launcher.c
shared/src/main/cpp/pojav/native_hooks/exit_hook.c
shared/src/main/cpp/pojav/stdio_is.h
shared/src/main/java/net/spudzware/nativecore/runtime/LaunchConsoleView.java
shared/src/main/java/net/spudzware/nativecore/runtime/LaunchSession.java
shared/src/main/java/net/spudzware/nativecore/runtime/LaunchStateMachine.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeLaunchPlan.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeNativeBridge.java
quest/src/main/java/net/spudzware/launcher/quest/QuestProcessLiveness.java
quest/src/visualTest/java/net/spudzware/launcher/quest/QuestProcessLivenessTest.java
shared/src/main/cpp/spudzware_jli_boundary.h
shared/src/main/java/net/spudzware/nativecore/runtime/QuestLaunchIdentity.java
shared/src/main/java/net/spudzware/nativecore/runtime/QuestLaunchPreflight.java
shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeProcessEvidence.java
shared/src/test/java/net/spudzware/nativecore/runtime/QuestLaunchBoundaryTest.java
shared/src/test/java/net/spudzware/nativecore/runtime/QuestLaunchSessionRecoveryTest.java
tests/quest-launch-4031/HealthyFixture.java
tests/quest-launch-4031/capture_harness.cpp
tests/quest-launch-4031/jli_boundary_test.cpp
tests/quest-launch-4031/run_native_regressions.py
tools/verify-quest4031-artifact-workspace.py
Plus current checkpoint/docs/evidence. Full focused source patch and baseline delta
are attached in TEST-EVIDENCE and retained in the complete source bundle.

BUILD / REPRODUCTION
Use the existing native Gradle project, JDK17/Gradle8.11.1 and pinned SDK/NDK configuration.
Set SPUDZWARE_QUEST_KEYSTORE, SPUDZWARE_QUEST_KEYSTORE_PASSWORD,
SPUDZWARE_QUEST_KEY_ALIAS=androiddebugkey, SPUDZWARE_QUEST_KEY_PASSWORD,
and SPUDZWARE_QUEST_CERT_SHA256=fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0.
Quest command: :quest:assembleRelease -PspudzwareQuestArm64Only=true
 --init-script quest/unsigned-validation.init.gradle -PspudzwareUnsignedValidation=true
The existing property/init name only exempts old targetSdk/Play lint policy; it does
NOT bypass signing or produce an unsigned delivered APK. Host Canvas init/minSdk
settings must NEVER be used for release. Production minSdk remains29.
Native host fixture command is tests/quest-launch-4031/run_native_regressions.py
 --jdk <host JDK17> --output <separate test output directory>.
The optional APK workspace-inspection helper expects SPUDZWARE_WORKSPACE to name the
workspace containing build-work toolchains and deliverables; it is not a production
runtime dependency. SDKs/caches/private signing material are not source assets.
