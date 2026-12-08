SPUDZWARE QUEST 4027 — RUNTIME SHUTDOWN / JAVA OUTPUT / EXCEPTION SELECTION
Generated: 2026-10-15T03:28:29.407723+00:00
Status: SIGNED CANDIDATE; PHYSICAL QUEST ACCEPTANCE REQUIRED.
This is not a claim that Minecraft now reaches its menu.

EXACT DELIVERY
File: SPUDZWARE-QUEST-4027-ARM64-SIGNED.apk
Bytes: 164411343
APK SHA-256: 48b5a507379f7967909ed239d64482ee8afe29a4817701881e7a2f372e94e697
Package: net.spudzware.launcher.quest
VersionCode: 4027
VersionName: 0.7.0-quest-launcher-flow-dev27
minSdk29 / targetSdk32 / ARM64-v8a only
Certificate SHA-256: fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0
Alias: androiddebugkey. Same supplied quest-debug.keystore; no identity change.
Build: PASS (:quest:assembleRelease only, 41.46s)
Signature: PASS (apksigner verify --verbose --print-certs; one signer; v3).
ZIP integrity / duplicate entries / DEX checksum / 16KiB native alignment: PASS.
Standalone APK, no split requirement, no android:testOnly: PASS.
OpenXR declarations and isolated :minecraft process: PRESERVED.
Install tested: NO. Launch tested on headset: NO. Menu/gameplay verified: NO.
ADB devices -l returned an empty list. No emulator substituted for a Quest test.

WHAT THE NEW DEVICE FILE PROVES
Read all 14652 UTF-16 lines of SPUDZWARE-QUEST-JVM.txt locally.
Original SHA-256: 73fc8a1b85bd6ca5b198c4ebe615cadfab4ee577290c7af4e48147a25093d711
The supplied crash buffer contains no reported QuestActivity fatal crash for this run.
Events show PID8682, RuntimeGameActivity creation/resume, libjli25/libjvm25 access,
and destroy at20:39:57.524 followed by destroyTimeout kill at20:40:07.529.
The retained MAIN buffer starts20:59:30.104, after that failure window.
Therefore this file cannot establish why Java exited1 or which native instruction
blocked Activity teardown. No main-thread stack/tombstone for that event is retained.
The JVM-exit-hook1 popup is user-provided evidence. No managed mod is implicated.
Selected app timeline and buffer-retention ranges are included, not unrelated device data.

1. SHUTDOWN DEFECTS FOUND AND CHANGED
RuntimeGameActivity.stop/onDestroy called worker.shutdownNow on the UI thread.
shutdownNow interrupts workers, including the ART Java thread inside JLI; this was
not a join but still synchronous thread cancellation during native JVM shutdown.
onDestroy also called stop(), which called finish() again during framework destroy.
The prior stop completion invoked a native _exit(0), including on cleanup timeout.

A second unsafe path was native_hooks/exit_hook.c -> custom_atexit -> nominal_exit:
it called into ART and then pthread_exit from a process atexit handler, rather than
letting libc exit complete. JLI was executing on an ART-managed executor thread.
This left a partly exited process and bypassed normal Java worker return/cleanup.
Source establishes these operations; the rolled-out device logs do NOT prove which
one held the headset main thread. They are corrected candidates, not a fabricated
exact device backtrace.

Changes:
- Split stop/request-finish from beginShutdown/framework onDestroy. Atomic once gate,
  closed/nativeReady callback gates, no Activity monitor, no finish in onDestroy.
- No shutdownNow, interrupt, join, Future.get, socket call or native teardown onDestroy.
  JLI worker shutdown (no interrupt) runs off UI. JVM is never joined.
- Native resize/pause/resume/surface release also run off the lifecycle thread.
- Async five-second cleanup coordinator records timeouts, never kills the process.
  No System.exit/killProcess/finishProcess fallback remains in this runtime close path.
- Request graceful quit via SDL nativeSendQuit, or older GLFW window-should-close.
  A GLFW worker attaches to the embedded JVM only if needed and detaches afterward.
  No nativeQuit/join loop is used in the Activity close path.
- Quit/input/SDL surface/bridge/account/runtime cleanup has BEGIN/END timings.
  onDestroy has BEGIN and RETURN ms tags, even with partial initialization.
- Cleanup timeout does not falsely claim Java exited or Minecraft stopped; it records
  RUNTIME_SHUTDOWN_TIMEOUT. A stuck native operation may continue off UI; it is not
  forcibly freed while the JVM might still own it.

For Quest ONLY, native output configuration enables an exit observer before hooks.
custom_exit drains output (maximum750ms), writes a same-run native-exit.json and
continues the JVM's original libc exit. No ART callback or pthread_exit in this path,
and no JVM exit is initiated merely by destroying the Activity.
The old atexit reporting path is retained for the unmodified phone/processor modes.
Native SIGABRT handling was not redesigned; Android exit-history diagnostics remain
separate from Java exit status. No new artificial signal/Java code1 mapping added.

The launcher resumes and reads the journal off UI. PID, schema, start/finish time and
source are validated against last-run.json, so stale exits are not shown as this run.
The actual exit code is preserved and its error excerpt can survive game process death.
A normal JVM exit ends only the already-isolated :minecraft process. Launcher stays separate.

2. JAVA STDOUT / STDERR
The old pipe reader attached to ART, converted arbitrary chunks with NewStringUTF,
called a Java log listener, and cleared callback exceptions. It merged both streams.

New Quest-only beginCapture uses the shared native POSIX core before JLI_Launch:
- Separate stdout/stderr pipes. Dedicated native reader has no ART/JNI/JVM dependency.
- Complete UTF-8 lines go directly to runtime.log (O_APPEND, write-through OS writes),
  SPUDZWARE-JAVA-OUT or SPUDZWARE-JAVA-ERR logcat. No shutdown-only accumulation.
- Java-side metadata also uses O_APPEND so it cannot overwrite captured native output.
- Known credentials plus token/authorization fields are redacted before either sink,
  even when known tokens or UTF-8 characters arrive in separate reads.
-64KiB line limit; oversized lines are explicitly omitted. Existing4MiB runtime-log
  disk limit retained; logcat remains live. Capture errors fail before JLI.
- Bounded dual-stream sentinel barrier drains trailing output, including no final
  newline, before natural JVM exit; outputDrained=false is shown if deadline expires.
- Actual JLI return drains capture and is labeled JLI_RETURN. Native exit observation
  is JVM_EXIT_HOOK; Android signal/crash/ANR/kill history remains separate evidence.
- Reader still operates if the ART Java callback infrastructure cannot execute.

3. ERROR EXCERPT SELECTION
Old substring matching accepted 'error ' in a single JVM argument line, notably
-XX:-HeapDumpOnOutOfMemoryError followed by a space. -XX:ErrorFile was on that same
line, not itself the direct 'error ' match. An earlier commentary imprecisely named it.
The old fallback also dumped an arbitrary log tail under exception context.

Now skip -X/-D/-XX/classpath/launch/environment metadata and bare path rows first.
Recognize anchored real Throwable/Exception in thread/Caused by/VM launcher/main-class/
Fabric incompatibility messages after conventional logger prefixes. Start the excerpt
at the error itself, not four prior argv lines. Plain runtime context has its own
explicit label in Runtime Logs. No exception is inferred from exit1.
If no actual error is captured for exit1, display exactly:
No Java exception was captured before JVM exit 1.
Other observed exit codes use that actual code; unknown status never invents1.

4. FOCUSED VALIDATION (NOT HEADSET ACCEPTANCE)
93 JUnit tests PASS, failures0/errors0:
- QuestLifecycleShutdownTest5 (Robolectric API28): partial/idempotent Activity destroy;
  main-looper close with blocked cleanup; JLI executor shutdown deliberately blocked
  on a worker while onDestroy returns under500ms; no shutdownNow/join/recursive finish;
  prior launcher transport close and redacted tagged log behavior preserved.
- QuestValidationFlowTest17: existing61-file receipt recovery,10/11->11/11 READY,
  reopening/offline/no-network paths and controlled missing-component failure.
- QuestRuntimeEvidenceTest8: actual ErrorFile/HeapDump argv false positive, real first
  error/Caused by/Fabric/VM markers, no-error exact message, same-run journal recovery,
  stale PID/time/schema/source rejection, zero exit retained as STOPPED.
- AsyncLifecycleTest11: bounded off-UI cleanup, idempotency/late callback guards,
  actual signal/exit types, redaction and first-exception retention.
- ManagedRuntimePathsTest40: previous canonical/private-path and receipt fixes retained.
- MinecraftLaunchArgumentsTest12: literal parameter/regex fix and supported-version/
  loader fixtures retained (26.x,1.21.x,1.20.1,1.19.2 where supported).

Four native capture fixtures PASS, using the exact POSIX core, Linux g++ strict
warnings and actual host JDK17 JLI (NOT Android ARM64 Java25 or actual Fabric):
- Start failure leaves original stdout/stderr usable, aborts before JLI.
- Separate streams, Unicode split across writes, literal special-character secrets,
  split-token redaction, generic credentials, oversized line, live pre-exit output,
  final stderr without newline and exit1 persisted/drained.
- Actual JLI fixture throws IllegalStateException with ClassNotFoundException cause;
  stdout, stderr and first stack trace captured. It is SYNTHETIC, not the headset cause.
- Actual JLI missing-main fixture captures main-class error/Caused by before exit1.
Host exit interposition exercises observer-before-libc-exit semantics; it does not
validate Android ByteHook patching, OpenXR, Vulkan/EGL, headset lifecycle or gameplay.

5. EXACT ARTIFACT / CONTINUITY CHECKS
DEX disassembly confirms the delivered APK contains the native-capture calls,
nonblocking destroy gate, absence text and launcher journal recovery. Old main-thread
network-close fix remains packaged. Manual finishProcess JNI export removed.
110/113 existing assets/JNI/resource entries byte-identical to4026.
Changed native entries: libpojavexec.so (capture/quit), libexithook.so (exit observer),
libvloader.so (relinked against changed native bridge; source identical, original JNI
exports/function sizes and DT_NEEDED unchanged). No VLoader feature was removed.
All source runtime assets byte-identical.23 bundled asset pins,13 JNI catalog entries,
11 asset ELF architecture checks, loader-processor JAR and Vivecraft contracts PASS.
Native DT_NEEDED closure:18 JNI libraries PASS.
Original9586 baseline source files remain present; only targeted Quest/shared code,
version/checkpoint and focused tests changed. No Windows or Android build performed.
Existing Windows EXE/setup, Android APK/AAB and prior Quest artifacts remain unchanged.
Working Quest signing config/key, ARM64, OpenXR, MobileGlues, Java25, Vivecraft,
loaders, controller bindings, downloaded instance data and install logic retained.
No download/repair/install was run against a user's Minecraft instance.

6. REAL DEVICE RESULT / REMAINING WORK
Install: NOT TESTED here. Startup/menu: NOT TESTED here.
No destroyTimeout/am_kill on4027: NOT VERIFIED ON DEVICE.
Java25 ARM64 output capture: NOT VERIFIED ON DEVICE.
Minecraft first Java fatal exception: STILL UNKNOWN from the provided capture.
No managed component/mod was disabled or replaced without an actual exception.
This build is ready for the requested Quest-only device retest, not release-complete.

Start a continuous capture BEFORE pressing PLAY (do not wait20minutes):
adb logcat -v threadtime SPUDZWARE-LIFECYCLE:I SPUDZWARE-JAVA-OUT:I SPUDZWARE-JAVA-ERR:I SPUDZWARE-JAVA-EXIT:I SPUDZWARE-JAVA-CAPTURE:I SPUDZWARE-JVM:I AndroidRuntime:E ActivityTaskManager:I ActivityManager:I am_kill:I wm_destroy_activity:I '*:S'
Use -b main -b system -b events -b crash if selecting buffers explicitly.
The supplied capture-quest-runtime-4027.ps1 keeps those buffers/tags in a UTF-8 file.
It does not clear buffers, uninstall the package, erase data or redownload anything.
Open Runtime Logs after returning to the launcher for persistent runtime.log,
native-exit.json and Android exit-history evidence. The first concrete Java error
must determine any next runtime/component fix.

Expected retest: PLAY, tagged Java output, true exception or exact no-exception text,
clean Activity onDestroy RETURN, no destroyTimeout kill. Then RETURN/CLOSE and
repeat with the same installed instance. A Minecraft menu still requires visual
headset confirmation and working OpenXR/controllers; no host test substitutes for it.

SOURCE HANDOFF
SPUDZWARE-LAUNCHER-LATEST-SOURCE-BUNDLE.zip is generated from this exact current tree,
including all platform sources/assets/configs, new capture core/tests and prior fixes.
Only existing rebuildable-junk exclusions apply. Private signing keystore remains
external; retain the supplied quest-debug.keystore for subsequent Quest updates.
Public expected certificate/config documentation stays in source.
Source bundle/report hashes are in SPUDZWARE-QUEST-4027-SHA256.txt.
