# Quest 4034 — child process ownership and OpenXR handoff

This continues the exact 4033 workspace. It is a development retest candidate,
not a verified playable release. See the full BUILD_TEST_REPORT under
`CheckpointEvidence/SPUDZWARE-QUEST-4034-EXIT-OWNERSHIP-OPENXR-HANDOFF/`.

## Evidence and changes

The genuine 12:36:45 export is 4033 A (heap tagging on). It records a 32-byte
allocation at `0xb4000078da2470e0`, made by libjvm.so at relative return PC
`0xd8717c`, then a free of `0x78da2470e0` from libjvm.so at return PC `0xa0b91c`.
The pre-free trace and Android's truncated-tag abort identify a Java 21 runtime
allocation, not an argv string. These are captured ordinary-thread call sites,
not a fabricated signal-handler backtrace. Vendor libjvm is stripped; an exact
source function and the operation that removed the tag remain unproven.

The genuine 12:38:48 export is 4033 B (development tagging off). Main PID 7523
reaches Java, Fabric, Minecraft, framebuffer, sound and Vivecraft Android. Child
PID 7807's `_exit(127)` was incorrectly recorded as JVM_EXIT and poisoned replay.
Its executable/argv was not captured; proximity to OSHI probing is an inference,
not proof that it was a specific OSHI command. The main process later really dies
by SIGABRT; that abort has no message or native crash stack in this export.

4034 uses an immutable owner PID in the native capture and authoritative
runtimePid in Java replay. Inherited child hooks emit CHILD_PROCESS_EXIT through
bounded POSIX writes, without touching the parent's exit guard, Java/JNI, drain
barrier or native-exit.json. Parent logging continues. Only owner terminal facts
can terminate the session; Android native signal evidence takes precedence over
an exit-hook observation during teardown. ByteHook's own TLS proxy frame is
popped before a final noreturn libc exit only when no downstream proxy needs it.
Legacy Android custom-exit behavior is retained.

The first OpenXR owner inside :minecraft is the temporary launch panel in
`quest/src/main/cpp/vr_home.cpp`, not the launcher Activity in another process.
The exact pinned Vivecraft DeviceCompat.Mobile bytecode initializes the loader
through xrInitializeLoaderKHR before xrCreateInstance. The old adapter handed
off only at xrCreateInstance. Thus its temporary instance was still active
during loader initialization. OPENXR_HOME_STOP in the parent process could not
release the child process's panel.

4034 registers a process-bound native cleanup callback before starting the panel.
The OpenXR adapter releases the panel before forwarding xrInitializeLoaderKHR;
the xrCreateInstance fallback is also protected. Release is serialized and bounded
to five seconds on the game's calling worker, never an Android lifecycle thread.
Missing callbacks, timeout or failed destruction fail closed. Session/instance
destruction results must succeed before handoff completes. Panel cleanup never
destroys Minecraft-owned XR handles. Reinitialization while a game instance is
active is explicitly rejected. Both direct and getProc entry points are wrapped.

Lifecycle logs now identify bootstrap/game ownership, process/thread, safe handle
IDs, release completion, loader init, session/instance creation/destruction and
callers. `native-openxr-trace.txt` contains bounded ordinary-thread API-entry
unwinds and a current module/build-ID snapshot. It is not a tombstone and cannot
identify a later aborting PC by itself. The existing Android native crash/tombstone
collection remains enabled; abort and signal handling are not intercepted.

## LWJGL and production runtime status

The core Java family is 3.3.3-snapshot; the exact Vivecraft Android OpenXR binding
is 3.3.3. All 25 unique org.lwjgl.system.JNI method signatures used by that binding
exist in the selected core JAR and resolve to the ARM64 liblwjgl exports, including
their ELF symbol versions. GLFW is the existing Android Java/bridge port. OpenAL
is the existing OpenAL Soft C library (1.23.1), not a Java LWJGL version number.

The warning's desktop Linux ARM64 SHA1 metadata differs from the selected Android
lwjgl/opengl/openal binaries. This explains the hash-check warning; it neither
proves a runtime ABI failure nor certifies the whole graphics stack. No binaries
were blindly replaced and no warning/hash check was suppressed. Exact hashes,
JNI audit and javap evidence accompany the report.

Source defaults remain heap tagging ON and native diagnostics OFF. The supplied
4034 APK explicitly selects DEVELOPMENT diagnostics and tagging OFF to continue
the proven B boot path while testing the XR correction. It is not a production
pointer-safety fix. Production requires a tag-safe Android Java 21 port: recover
the exact source/toolchain map for the pinned runtime, correct pointer ownership
in the JVM path identified above (or select a verified compatible upstream build),
then run the same instance with tagging ON. Do not retag a pointer at free or
ignore allocator corruption. Do not replace healthy downloaded game files.

## Reproduction and tests

Required build environment: JDK 17, Android SDK 35/build-tools 35, NDK
27.2.12479018, CMake 3.22.1, existing Gradle configuration, and the existing Quest
signer via the unchanged `release-signing.gradle` environment variables. The
private keystore remains separately preserved; it is not embedded in source.

From `native`, the candidate build is:

```sh
./gradlew :quest:assembleRelease -PspudzwareQuestArm64Only=true -PspudzwareQuestNativeDiagnostics=true -PspudzwareQuestHeapTagging=off
```

The focused shared unit tests passed: 124 tests, no failures/errors/skips. New
genuine A/B replay cases verify child 127 does not terminate the live game or hide
the actual main SIGABRT. The native host runner compiles actual production capture,
XR adapter/registry and exit-hook bodies. It exercises real fork/child127 with a
surviving parent, explicit fake XR active-instance failure/handoff/retry/direct
create/failed destroy/missing callback, and five noreturn hook-chain cases. Host
shim/fake API tests do not replace Android ByteHook/Meta testing. Older 63-argument
ownership, path, binding, signal preservation and capture regressions also pass.

```sh
python3 tests/quest-runtime-4034/run_native_regressions.py --openxr-include /path/to/openxr/include --output /tmp/spudzware-4034-native
apksigner verify --verbose --print-certs SPUDZWARE-QUEST-4034-OPENXR-HANDOFF-DIAGNOSTIC-SIGNED.apk
zipalign -c -P 16 -v 4 SPUDZWARE-QUEST-4034-OPENXR-HANDOFF-DIAGNOSTIC-SIGNED.apk
```

No Quest/ADB device is connected to this workspace. Install, live OpenXR handoff,
stereo rendering, controllers, later SIGABRT resolution and playability are NOT
TESTED for 4034. Preserve app data and update in place with the same signer. Use
the same installed instance. Export the resulting launch session; if it aborts,
also collect the real crash buffer/exit info using the preserved helper:

```sh
python3 quest/diagnostics/quest-native-diagnostics.py capture /path/to/4034-device-capture
```

Acceptance remains: owner PID continues after any child127, bootstrap destruction
completes before Vivecraft loader init, one game XR instance, stereo frames and
controllers work, Minecraft stays playable, no SIGABRT/destroyTimeout. Windows,
the phone app, the existing task/instance selection and previous path/regex and
lifecycle corrections were not rolled back or rebuilt.
