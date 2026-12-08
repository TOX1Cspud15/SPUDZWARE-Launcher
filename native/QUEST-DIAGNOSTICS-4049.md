# Quest 4049 diagnostic run and rebuild

This update improves evidence collection. The physical black-screen cause is unresolved. No 4049 APK was built in this environment. No device was installed, launched, reset, or changed.

The existing 4048 installation can be used for the first capture. Its older events do not carry the new clock/session fields; the analyzer labels that weaker attribution. The 4049 source reserves the next versionCode and adds correlation after a proper rebuild. The 4048 GLFW pbuffer change is already present and has not been reapplied.

## Evidence needed now

The instructions reference `com.oculus.vrshell-20261017-181738-0.mp4`; that video and the matching new Quest session log ZIP/logcat were not among the uploaded files. The described black transition around 2m50s cannot be aligned to a PID, JLI entry, EGL call or XR frame without those files and a recording-start time anchor.

Collect the following from one attempt, preserving its session ID:

1. Start the read-only desktop capture below **before** Test Unverified VR. Leave the existing instance, loader, mods and installed files intact.
2. Start a Quest recording and note its actual start relative to the device clock/capture. Do not derive the recording start solely from an unverified filename. A near-simultaneous device `date`/uptime sample is an approximate anchor with command latency and one-second uncertainty, not millisecond precision.
3. Launch the selected Minecraft **1.21.11 / Fabric 0.19.5** instance using the existing developer test flow. Public Play gating stays in place.
4. At the black transition, check the physical headset: left eye, right eye, any menu/world, motion/audio, controller response, and whether the recording alone is black. State what you actually saw; sound or a successful API call is not image proof.
5. If an image appears during exit, note whether it is recognizably the Minecraft menu/world, the launcher or unknown. Record its timing. Use the ordinary quit/recovery controls. Save any live world first.
6. Export that attempt with the existing Runtime/launch log export. If the isolated game process died, reopen the launcher and export the same failed session so its matching Android exit history/native tombstone can be collected. A tombstone may be unavailable; retain the explicit status file and crash-buffer trace.
7. Provide the video, matching session ZIP, capture folder and physical observations together. Retain any exact `INSTALL_FAILED_*` output if you independently test an update.

## Read-only desktop capture

Use Python 3 and Android platform-tools on your own computer with a Quest already authorized for ADB. From this source tree's `native` directory:

```sh
python tools/capture_quest_4049.py --seconds 360 --output quest-capture-4048-run1
```

For multiple connected devices, add `--serial YOUR_QUEST_SERIAL`. The collector refuses ambiguous/offline/unauthorized targets. Stop with Ctrl+C after reproducing and returning. Each output directory must be new.

The collector reads scoped logcat main/system/crash buffers, process lists, task/window state, matching surface names, package-filtered ActivityManager exit information, model and Android version. It does not install/launch/kill the app, clear logcat or app data, change settings, root the headset, copy credentials, or capture screenshots. Its only terminated process is its own desktop ADB logcat client when capture ends.

Text is filtered and redacted in memory before writing. Debuggerd capture retains identity/signal/abort/backtrace lines only after identifying this package; unrelated apps, registers and memory hexdumps are omitted. Capture limits are explicit. A developer must still check whether the available logs contain the original failure; missing/timed-out/truncated evidence remains missing. No on-device run of this collector has been tested here.

## Analyze a session export

```sh
python tools/quest_handoff_4049.py path/to/SPUDZWARE-QUEST-LOGS-session.zip --output analysis-4048-run1
```

The output is a JSON timeline and a Markdown stage/category table. ZIP files are read without extraction. Duplicate session metadata, cross-session observations, other-process terminal events and old events are rejected. Legacy 4048 events are attributed only through the single selected export's PID/start time and receive an explicit warning. `HISTORICAL/` logs are never promoted into a current launch timeline.

For physical observations, create a separate JSON file using the exact session ID from the export:

```json
{
  "sessionId": "REPLACE_WITH_THE_EXACT_SESSION_ID",
  "leftEye": "unknown",
  "rightEye": "unknown",
  "recording": "unknown"
}
```

Allowed eye values: `minecraft_menu`, `minecraft_world`, `black`, `launcher`, `unknown`. Recording values: `black`, `visible`, `unknown`. Use `black` for the recorded failure interval. Add `--observation observations.json` to the analysis command. Human observations are labelled USER_REPORTED; they do not write acceptance state into the launcher.

If a recording-start time anchor was actually measured, add numeric `recordingStartedAtDeviceEpochMs` and `recordingBlackOffsetSeconds`. The analyzer adds per-event recording offsets and distance from that transition using device CLOCK_REALTIME. Verify wall-clock continuity and capture uncertainty. It does not invent an anchor from the stated approximate 2m50s or from a filename.

## Interpreting the frame boundary

Follow these independent observations in order:

| Evidence | What it establishes | What still needs evidence |
| --- | --- | --- |
| RECEIPT_VALIDATED / LAUNCH_PREFLIGHT | Managed verification and final path/classpath checks completed | Native Java entry |
| JLI_LAUNCH_ENTER with runtime PID/tid | The native call boundary was entered | Fabric/Vivecraft initialization and live JVM health |
| Fabric/Vivecraft output | Real loader/client output reached capture | Actual installed JAR identity, source-eye content |
| EGL_CONTEXT_CURRENT | A bridge context is current on the logged thread | Correct game FBO content and transfer |
| XR swapchain acquire/wait/release + pixel samples | Recorded API sequence and sampled XR images | That the samples originate from the expected Minecraft source-eye FBO |
| Qualified stereo / xrEndFrame success | Compositor accepted a valid observed submission under the existing observer rules | Physical left/right visibility and interaction |
| Physical Minecraft in both eyes while recording is black | User-reported capture-only black at that time | The recording mechanism causing it |
| Composition snapshots and exit events | Layer/frame state around teardown and actual exits | Whether a reported flash was a fresh, identifiable game frame |

The current observer sees XR destination images. It does not trace the genuine source-eye FBO inside the selected Vivecraft binary. Stages 07 and 10 retain that limitation. No forced blit, framebuffer replacement, alpha change, session restart, artificial game frame or renderer substitution has been introduced without evidence.

The early JNI snapshot path now includes schema/runtime PID even before the game XR library loads. Previously those fields were absent, so LaunchSession.visual discarded otherwise useful EGL/in-flight counters. The fallback is marked XR_NOT_INITIALIZED and cannot count as game XR or gameplay. The real XR root is retained unchanged when available.

The existing developer-only known-color probe remains available under its previous safeguards. It is not enabled by this patch and cannot qualify as gameplay. A controlled probe comparison needs both matching, buildable reference/runtime paths and headset access, which were unavailable here.

Java/native launch events now use the existing session ID plus `monotonicMs` with `clock=CLOCK_BOOTTIME`; Java uses SystemClock.elapsedRealtime and native uses clock_gettime. Visual snapshot duration fields retain `CLOCK_MONOTONIC` and are labelled separately. `receivedAtMonotonicMs/receivedClock` records Java receipt of the native sample. Never subtract two different clocks across device suspend. Wall-clock timestamps are retained for video/logcat alignment.

## Build with the original signing identity

Required build inputs: JDK 17 with javac, Gradle 8.11.1, Android SDK/compileSdk/build-tools 35, Android NDK 27.2.12479018, CMake 3.22.1, the declared Maven dependencies and the original Quest signing key. Runtime Java 21 ARM64 is a separate on-device dependency; the host JDK17 tests are not its verification.

The unchanged `release-signing.gradle` expects secure `SPUDZWARE_QUEST_KEYSTORE`, `SPUDZWARE_QUEST_KEYSTORE_PASSWORD`, `SPUDZWARE_QUEST_KEY_ALIAS`, `SPUDZWARE_QUEST_KEY_PASSWORD` and `SPUDZWARE_QUEST_CERT_SHA256`. Do not put passwords or private keys in source or logs. Required certificate SHA-256:

`fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0`

From `native` after configuring those inputs:

```sh
bash gradlew --no-daemon -PspudzwareQuestArm64Only=true -PspudzwareQuestNativeDiagnostics=true -PspudzwareQuestHeapTagging=off :quest:assembleRelease
```

This preserves the earlier explicitly diagnostic heap-tagging setting; it is not a production certification. The package ID stays `net.spudzware.launcher.quest`; target versionCode is **4049**, versionName `0.7.0-quest-diagnostics-dev49`. Phone/Windows versions are unchanged. No replacement signing key was generated. Do not claim this source is an installable APK.

Before independently installing a built update, verify its manifest/version, arm64 ELF payloads and dependency closure, ZIP integrity/alignment and all signature schemes applicable to its declared SDK range. Compare its certificate with the actual installed app. Then use a data-preserving update only after the user authorizes device installation. Installation has not been performed here.

## Tests and rollback

Run the new Python tests from the project directory:

```sh
python -m unittest discover -s native/tests/quest-runtime-4049 -v
python native/tests/quest-runtime-4049/run_host_regressions.py --output new-host-correlation-results
python native/tests/quest-runtime-4049/run_java_checks.py --output new-java-check-results
python native/tests/quest-runtime-4049/run_snapshot_regression.py --output new-snapshot-results
```

The native test needs g++; the Java check needs a JDK17 compiler. Existing actual-host-JLI and graphics observer fixtures are also retained. See the top-level test report for commands, host header/stub provenance, scope and the Android checks that could not run.

The original 4048 source/chunks remain unchanged outside this new archive. `SOURCE-CHANGES-4049.patch` contains only this revision's project edits/additions. To roll back a development source checkout, first inspect local changes, then reverse this patch in the intended source checkout; do not reset or replace unrelated work. Do not apply an older APK over a newer versionCode using downgrade/uninstall flags: that risks the data-preserving upgrade path. If a device build needs rollback, rebuild the prior behavior with the same certificate/package and a versionCode higher than the installed one. Keep worlds, instances, mods and credentials intact.
