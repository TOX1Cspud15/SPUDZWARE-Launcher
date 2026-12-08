# Quest 4033 — native pointer diagnosis, not a proven game-launch repair

Continue the exact 4032 tree. No instance/game/runtime downloads, task flags,
instance identity, package ID, Windows/phone app code or signing identity changed.
The new APKs are explicitly debuggable development builds, not release completion.

## Evidence boundary

The attached ZIP is the 01:44:35 4031 export, SHA256
361e349098f2c5ee05346eb6e86beb32bc71f1b279512d90d52b0116619b2ce4,
task26939 / PID9287 / pointer0x7947167bc0. The screenshot shows the newer
11:39 run / task26957. The requested 11:39:15 export is NOT attached here.
The user's report of pointer0x78adb380e0 and reason2/status6 is recorded as
user-supplied device evidence; it is not an allocation trace or tombstone.
A dead process's heap address cannot establish a library owner by itself.
No Quest or Android emulator is connected to this environment.

## Controlled A/B

Both APKs: net.spudzware.launcher.quest, versionCode4033, same existing Quest
signer, same native/DEX/assets payloads. Only heap-tagging manifest settings differ.
A requests native heap pointer tagging ON. B opts OUT using Android's application
allowNativeHeapPointerTagging attribute, for DEVELOPMENT DIAGNOSIS ONLY.
B is not an architectural fix and must not become the default shipping build.
Source defaults: diagnostics OFF, debuggable false, tagging ON. Gradle rejects
an OFF request without explicit -PspudzwareQuestNativeDiagnostics=true.

Use adb install -r, never uninstall/pm clear. Exit a running game normally before
updating. Both builds have the same versionCode so either can replace the other
without a downgrade or a different package. Keep the SAME existing instance.

1. Install A. Set baseline profile. PLAY the existing installed instance. Export
   that attempt's logs and capture ADB. Record whether real Java/Fabric appears.
2. Install B. Same profile/instance. Repeat. Do not reinstall Minecraft.
3. If A aborts but B reaches Java/Fabric, heap-tag incompatibility is demonstrated
   for this path; allocation/library ownership still requires the captured caller.
4. If B also fails, record its actual first failure. No success is inferred.
5. With A, isolate one change per attempt using the helper below, returning to
   baseline between runs: no_allocator_probe, no_stdio_tee, no_exit_hooks,
   no_sdl_hooks. Do not combine profiles. Signal observer and legacy abort waiter
   remain DISABLED in every Quest profile; no custom SIGABRT interception is added.

Examples (choose your adb executable/device with --adb / --serial):

    python quest/diagnostics/quest-native-diagnostics.py profile baseline
    python quest/diagnostics/quest-native-diagnostics.py profile no_stdio_tee
    python quest/diagnostics/quest-native-diagnostics.py capture ./quest-run-A

The helper uses run-as only on the diagnostic debuggable package and writes a
single private profile JSON. No lifecycle callback, game setting, managed file or
instance receipt is changed. Profiles take effect on the next runtime process.
The stdout-tee isolation deliberately cannot capture Java fd output; native
session/allocator diagnostics remain available and report JVM_OUTPUT_ISOLATED,
not a fake JVM_OUTPUT_ACTIVE. Exit-hook isolation loses Java exit-hook evidence;
Android process-exit facts remain authoritative. SDL isolation is diagnostic and
may prevent later game initialization; do not treat its later failure as the
original pre-main abort. no_allocator_probe controls probe-induced changes.

## Native recorder

Enabled only for explicit development Quest builds. Initialized BEFORE JRE dlopen.
ByteHook PLT hooks are restricted to named JRE/bootstrap/renderer libraries. ART,
Bionic libc, linker and ByteHook internals are excluded. Pointers and return codes
are forwarded unchanged; no pointer is retagged and no allocator failure is hidden.
The diagnostic low-56-bit integer key only correlates addresses; it is never used
as memory or passed to an allocator. Full raw pointer bits remain in records.

Tracks successful malloc/calloc/realloc/aligned/duplicate allocations in a fixed
65536-entry ledger, with bounded256-probe lookup. Before free/realloc/usable-size,
writes PID/TID, monotonic timestamp, full pointer, actual caller LR/module/offset,
and known allocation owner/size/TID/time. Unknown or changed pointers also get a
real _Unwind stack collected BEFORE forwarding the allocator call, on the calling
thread in ordinary execution. No complex work runs in a signal handler.

64 fixed16KiB slots, ~1MiB file, first60 seconds only; stops at observed Java
bootstrap output or JLI return. In-flight ENTERED slots cannot be overwritten by
other threads. COMPLETED means the original operation returned. ENTERED alone
is NOT proof that its thread aborted; correlate TID, abort pointer, Android crash
buffer/tombstone and the actual caller. A pre-call stack is NOT a signal-context
PC/register dump. Allocations made outside hooked PLT callers, before setup, via
unhooked allocators or after the bounded window can remain unknown. Probe status,
dropped records and per-symbol hook results are explicit. Instrumentation adds
overhead; no_allocator_probe is necessary to control for changed behavior.

The export includes native-allocator-trace.txt and native-modules.txt (loaded
module bases/build IDs when present), plus existing stdout/stderr/native-fatal,
Android exit history and debuggerd tombstone if Android makes one available.
Original debuggerd signal ownership is retained. No abort filter, abort override,
StrictMode relaxation, manual process kill or fabricated stack is introduced.
Unstripped SPUDZWARE ELF symbols are delivered separately with APK-matching build
IDs. Vendor Java21 libraries are stripped, without GNU build IDs; archive/file
SHA256 + offsets are the available identity, not invented symbol names.

## Upstream/runtime comparison

The catalog-pinned Java21 archive SHA256 is
8d41ec401ee59f7722df60ed991f81ad146e130452804bfdd8a05d3436f7bbfe.
Verified28675516 bytes; libjli/libjvm are ELF64 AArch64 with Android.ident API21 / 
NDK r27d, depend on Android libc.so/libm.so/libdl.so and have no GLIBC versions.
release says21.0.1-internal, source060c4f7589e7+. OS_NAME=Linux in this Android
OpenJDK release does not make it a glibc Linux JRE. Tag compatibility remains
unproven; the actual headset OS version is not established by the old ZIP.

The related AngelAuraMC/Amethyst-Android upstream manifest explicitly sets
allowNativeHeapPointerTagging=false. That concrete compatibility difference
justifies A/B testing; it does not prove libjvm owns the pointer. Pojav's JLI ABI
and ownership patterns were compared. SPUDZWARE retains its owned argc+1 argv,
NULL sentinel, full-width pointers and safe Quest signal policy. The older upstream
busy-wait abort handler is deliberately not copied. No wholesale bridge swap.

## Tests and acceptance

Host native tests use real malloc/realloc/free, concurrency, a real host SIGABRT,
real unwinder/module inspection, protected ring slots and synthetic INTEGER-only
tag correlation (never dereferenced). ASan/UBSan concurrency tests are host-only.
Preserved real host JLI/pipe capture/63-argument/signal-owner tests also run.
Java tests cover exact Android reason2/status6, exitSelf6 vs SIGKILL, later real
tombstone enrichment, bounded corrupt/foreign-PID ring handling and profile rules.
Previous instance/task/path/receipt/controller/lifecycle tests remain relevant.

HEADSET A/B: NOT RUN. Original pointer owner: UNKNOWN. Native crash origin:
NOT CAPTURED. Minecraft/Fabric/playability: NOT VERIFIED. This is a diagnostic
handoff, not a claim that the pointer abort or game launch has been fixed.
