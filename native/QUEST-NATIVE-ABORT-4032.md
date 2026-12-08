# Quest4032 native abort diagnostic candidate

SPUDZWARE QUEST4032 — BUILD_TEST_REPORT
Generated: 2026-10-15T08:24:19.234002+00:00

STATUS: DIAGNOSTIC CANDIDATE. POINTER ROOT CAUSE UNRESOLVED.
Minecraft headset startup/playability: NOT VERIFIED. This is not a claim that
the invalid pointer, SIGABRT, or Minecraft launch has been fixed on Quest.

EXACT DEVICE FINDING (INPUT IS4031, NOT A4032 TEST)
Read every file in the supplied14-entry ZIP; all CRCs pass. selected/launch/
runtime instance UUID e85da37b-86fd-4744-a81b-b346d9da5eda; task26939 for both
Activities; runtime PID9287. Validation and classpath preflight pass (53 entries,
0 duplicate entries, KnotClient, Java21 ARM64, Minecraft1.21.11/Fabric0.19.5).
Native JLI argc63; JLI_LAUNCH_ENTER at1792050282158; NATIVE_SIGNAL6 at
1792050282700 (542ms later). No Java main/bootstrap output, no Java exception,
OpenXR game state NOT_REQUESTED. stderr records exactly:
Pointer tag for 0x7947167bc0 was truncated, see 'https://source.android.com/devices/tech/debug/tagged-pointers'.
No NetworkOnMainThreadException, destroyTimeout or remove-root-task occurs in
this exported session. This does not prove their absence on every device run.

WHAT IS AND IS NOT KNOWN
Bionic rejected a pointer tag during an allocator operation. The original
crashing thread/component/PC/backtrace is NOT present in this export.
abort_waiter_thread observes the signal; it is not demonstrated to cause it.
The exact pointer-invalidating operation and component remain UNKNOWN. No
mod/loader/Vivecraft/OpenXR blame, replacement or removal is justified.
There is no captured native backtrace to symbolize. No invented backtrace is
provided. Native test aborts are explicitly synthetic host fixtures.

CONFIRMED SPUDZWARE DIAGNOSTIC DEFECT REMOVED
Quest startup unconditionally installed legacy abort_waiter_setup. Its signal
handler sleeps250ms and calls _exit(128+signal), bypassing normal debuggerd
reporting. Thus native-exit.json method=_exit status134 reflects SPUDZWARE's
abort fallback, not a Java return134. Android records REASON_EXIT_SELF/status134.
4032 leaves the existing platform SIGABRT handler untouched on Quest, so Android
can record the original thread, abort message, module PCs and symbols. No unsafe
unwind/logging/allocation is introduced inside a signal handler. No StrictMode,
heap-tagging, memory-tagging, pointer masks or safety checks are disabled.

EXACT CHANGES
1. pojav/jre_launcher.c: no legacy abort waiter for the Quest capture branch;
   per-entry pointer/length audit plus argc/slots/NULL sentinel/lifetime check
   before the real JLI call. No credential/argument values are logged.
2. java_output_capture.cpp: separate bounded native-fatal.log retains pointer
   tag/FORTIFY/Scudo/JNI-fatal text, independently from Java first-error.log.
3. NativeCrashTrace.java (new): bounded4MiB AOSP protobuf reader imports only
   matchingPID/process native crash diagnostics and original-thread backtrace.
   Raw memory/register dumps, environment/command args/log buffers/FDs excluded.
4. RuntimeProcessEvidence.java: matching Android native-crash history obtains
   the API31+ tombstone; unavailability/malformed/oversize errors remain explicit.
   File read/parse happens on the existing worker, never a lifecycle callback.
5. LaunchStateMachine/LaunchSession: keep signal, libc/Android status and Java
   status separate; native signal takes precedence over the captured134.
   Retain/export native-crash.txt/json/status and native-fatal.log; redact
   before persistence/export and log native frames with a clear tag.
6. RuntimeDiagnostics: recognize native abort text independently of Java errors.
7. QuestActivity: recovered/native failure summary uses the same classifier;
   EXPORT LOGS retries lookup of the matching dead process's native tombstone.
   It captures the selected attempt without changing tasks/instances/downloads.
8. RuntimeGameActivity: version log reads the installed package's actual version
   instead of a stale hardcoded4031. No lifecycle/shutdown implementation change.
9. Quest build metadata4032; focused native/parser/device-replay/UI regressions.
Full exact changed-file list and source diff are attached in TEST-EVIDENCE.zip.

UI NOW SHOWS
Stage: Starting JVM / JLI_Launch
Classification: NATIVE_SIGNAL
Signal: SIGABRT(6)
Process status:134 for the supplied4031 _exit evidence
Java exception: None captured; native abort before observed Java main output
Abort message: the actual Bionic pointer-tag text
New Android signal status may be6 rather than134: report the OS value and source,
never invent a Java134/1 from a signal. Host-rendered panels were inspected;
they are labelled HOST TEST DATA, not headset screenshots or gameplay proof.

TESTS PERFORMED
PASS: 103 explicitly selected JUnit tests (61shared,42Quest),0 failures/errors/
skips. Includes six bounded protobuf cases, four actual-device replay/import
checks, existing state/session/preflight/evidence cases, eighteen actual Canvas/
flat UI cases, process liveness, single-task and asynchronous lifecycle cases.
PASS: production jre_launcher.c HOST fixtures, all63 argv entries+NULL sentinel,
real HOST JDK17 invalid-option result1 and controlled native abort resultSIGABRT
(-6), existing platform handler retained, no synthetic SPUDZWARE exit134.
PASS: six preserved real HOST JLI cases, ASAN/UBSAN owned-argv helper, previous
stdio/redaction/drain and bounded handoff regressions. LeakSanitizer is disabled
only for that host helper because this container's /proc/ptrace scan is unsupported.
These tests do not execute Android ARM64 JLI, ART, ByteHook or Meta on a headset.

ACTUAL DELIVERED APK
Build: PASS — :quest:assembleRelease only (42.71s); shared module rebuilt as needed.
Windows rebuilt: NO. Android app rebuilt: NO.
Package: net.spudzware.launcher.quest
Version code:4032
Version name:0.7.0-quest-native-abort-dev32
minSdk29 / targetSdk32 / ARM64-v8a only
Complete standalone APK: PASS; no split-only/testOnly/corruptZIP packaging.
APK alignment: PASS (zipalign -c -P16 -v4).
APK signature verification: PASS (apksigner verify --verbose --print-certs).
Verified APK v3 signature: true; one original signer.
Certificate SHA256: fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0
Existing quest-debug.keystore / androiddebugkey used. No replacement identity.
APK SHA256: 235af2c54444e8a900880c13677d479dc92cddc13e8f9cd39eae32e7f5d3183a
APK size: 164554729 bytes
113asset/native/resource entries compared with4031:112unchanged; only
lib/arm64-v8a/libpojavexec.so differs. All bundled Vivecraft/OpenXR/MobileGlues/
SDL/controller/native assets and existing runtime catalogs are unchanged.
PASS:23pinned assets,13catalog JNI libraries,11asset ELF architectures,18JNI
dependency closures, DEX checksums and packaged implementation/manifest checks.
Prior managed paths/receipt/regex/argv-null-sentinel/async cleanup/same-task/
same-instance/frame gates are retained; protected source hashes are attached.
No installer/repair/download operation or headset data deletion was performed.

DEVICE ACCEPTANCE
Physical Quest connected: NO (adb devices -l has no devices).
4032 install/update tested: NO.
4032 startup tested: NO.
4032 no-SIGABRT proven: NO.
Java/Fabric continuation past JLI on headset: NOT VERIFIED.
Actual playable Minecraft/menu and clean return: NOT VERIFIED.
Exact pointer-tag root cause repaired: NOT YET ESTABLISHED.
STRUCTURALLY VALIDATED — PHYSICAL QUEST INSTALL/LAUNCH TEST REQUIRED.

NEXT REAL TEST
Update using the same signer, preserving app data: adb install -r <4032APK>.
Use the SAME existing instance; PLAY. No reinstallation/redownload of Minecraft
is requested. If it aborts, use EXPORT LOGS after returning to the launcher.
The export will include native-crash.txt/json when AndroidAPI31+ provides the
matching tombstone, or an explicit native-crash-status.txt explaining absence.
If unavailable, capture adb logcat -b crash -b main -b system -v threadtime
and adb shell dumpsys activity exit-info net.spudzware.launcher.quest.
Do not clear logs or uninstall the app. Match session/PID/time/ELF Build ID.
Use the original crashing stack to fix the demonstrated allocation/ownership
defect next; this diagnostic build does not substitute for that repair.

DEVELOPER SYMBOLS
Separate NATIVE-SYMBOLS.zip contains five ARM64 unstripped SPUDZWARE ELFs with
.debug_info and Build IDs verified against the exact packaged counterparts.
The downloaded upstream Java21 libjli/libjvm are already stripped; full upstream
HotSpot/JLI debug symbols are unavailable. No huge symbols were newly added to
the release APK. See POINTER-HOOK-AUDIT.txt and native-symbols.json.

SOURCE HANDOFF
Latest full source bundle continues the exact4031 tree plus these scoped changes.
Includes all platform/shared source, source assets, configs, scripts, tests and
reports. Excludes generated build/cache/SDK/output duplicates; no source rollback.
The user-supplied signing keystore remains external; existing environment-based
release signing config and expected fingerprint are preserved.
