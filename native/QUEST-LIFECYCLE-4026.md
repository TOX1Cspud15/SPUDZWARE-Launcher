# Quest 4026 lifecycle and JVM diagnostics

Continue the current 4025 source. This is a Quest-only build. Canonical path,
receipt/recovery, literal placeholder parser, game data, loaders, runtime inputs,
Vivecraft, OpenXR, MobileGlues and signing identity remain in place.

## Device evidence and limits

All four supplied files were decoded as UTF-16 and scanned in full:
SPUDZWARE-QUEST-LOGCAT.txt (14,299 lines), SPUDZWARE-QUEST-FULL-CRASH.txt (6,503),
SPUDZWARE-QUEST-CRASH-BUFFER.txt (36), SPUDZWARE-MINECRAFT-CRASH.txt (910).
The crash buffer proves launcher PID 29512 throws NetworkOnMainThreadException
from TLS socket close during QuestActivity.onDestroy -> NativeStartup.close ->
ServiceConnection.close -> HttpTransport.close -> OkHttp pool eviction.
The earlier logcat shows launcher PID 24896 killed at 19:51:49.779 for that crash.
Separately the full log records game PID 29879 killed at 20:00:03.626 for
RuntimeGameActivity destroyTimeout. No blocked-thread stack identifies precisely
which individual native call stalled that destruction. The old callbacks contain
synchronous SDL surface teardown, input/native calls and resource close operations;
those blocking candidates now run off the Android UI thread.
A later game PID 30720 reaches Found JLI lib / Calling JLI_Launch at 20:00:17.658.
That is neither a Java exception nor proof that Minecraft reaches its menu.
No managed mod has been identified as the cause. No mod was disabled/replaced.
The logs do not establish that the launcher crash caused a particular JLI exit.

## Targeted correction

- ServiceConnection marks itself closed and invalidates pending results immediately.
  Cleanup runs on the process-scoped AsyncCleanup executor. HttpTransport also
  protects its own close/cancel entry points: call publication and close are guarded,
  close is once-only, cancellation snapshots its call, and dispatcher/pool/socket
  work runs only on a cleanup worker. Pool eviction is followed by dispatcher
  shutdown even if cleanup throws. No StrictMode bypass is used.
- NativeStartup marks closed synchronously and stops scheduling/late callbacks;
  catalog cancellation runs off-thread. Quest onDestroy invalidates UI work,
  closes the startup/updater gates, queues ordered resource cleanup, and returns.
  Each resource cleanup is attempted even if a previous resource fails; errors
  remain visible under SPUDZWARE-CLEANUP.
- Launcher OpenXR nativeStart/nativeStop are serialized on a separate lifecycle
  executor. PLAY waits asynchronously for the home VR session to stop before
  starting RuntimeGameActivity. Ownership prevents an old Activity's late cleanup
  from stopping a newer home session. No game PID is targeted by launcher cleanup.
- RuntimeGameActivity pause/surface/destroy cleanup runs off-thread. Its JLI worker
  is never joined by onDestroy. A separate coordinator allows five seconds for
  resource cleanup and records a separate shutdown timeout if native teardown is
  stuck. This is a cleanup deadline, not a fixed sleep. Then only the exact
  current package's :minecraft process may exit; the launcher process is rejected.
  The old unconditional 500-ms SIGKILL is removed. The final native _exit(0)
  bypasses the embedded JVM's atexit hook after cleanup, without SIGKILL and
  without pretending this controlled process exit was a natural Java return.
  Stop remains an explicit runtime/process close; save worlds in Minecraft first.
- Updater close separates UI dialog disposal from network disconnect/lease cleanup.
  This is required because it participates in Quest Activity shutdown.

## Diagnostics and outcomes

The existing stdout/stderr pipe is retained. Failure to redirect descriptors or
start the reader now throws a concrete capture error before JLI, restoring the
original descriptors. Complete lines are redacted before both disk and logcat.
SPUDZWARE-JVM carries Java output, first exceptions/Caused by lines, selected
runtime paths/environment, and actual JLI return values. JNI also logs its actual
JLI_Launch return value. Secrets are never intentionally sent as raw logcat text.

last-run.json distinguishes JAVA_EXIT, NATIVE_SIGNAL, LAUNCH_EXCEPTION,
JVM_LAUNCH_STALL, ACTIVITY_CLOSED and RUNTIME_SHUTDOWN_TIMEOUT. Actual Java exit
codes and signal numbers are distinct fields. exitSource distinguishes an actual
JLI_RETURN from JVM_EXIT_HOOK notification; the dialog uses those exact labels. The first terminal outcome is
preserved against subsequent generic errors or late frames. Shutdown has its
own additional status and cannot overwrite an earlier Java/signal outcome.
A signal 9/Android kill cannot be caught by the killed process. The Runtime Logs
view therefore shows Android ApplicationExitInfo records separately on API 30+,
including process name, PID, reason, status and description. This distinguishes
launcher Activity crashes from Minecraft process exits without guessing cause.

Runtime Logs reads data off the UI thread. It shows the earliest captured error
excerpt instead of only the last 24 KB, plus current version/loader, receipt Java
profile/main class, latest.log, newest crash report and Android exit history.
The error dialog also includes the captured first-error excerpt. It does not
recommend disabling an unspecified managed mod.

## Tests, build and signing

See CheckpointEvidence/SPUDZWARE-QUEST-4026-LIFECYCLE for JUnit XML and verification.
Host regressions exercise blocked cleanup/non-blocking close, repeated close,
late callbacks, partial Activity destruction, independent timeout coordination,
continued cleanup after failure, typed outcomes, terminal-state preservation,
log redaction/first-error retention and the clear Android logcat tag. Existing
receipt recovery/61 complete transfers -> 11/11 READY, canonical paths and shared
placeholder/loader launch-plan tests remain selected.
Host tests do not execute the ARM64 embedded JVM or actual OpenXR/SDL teardown.

Build only :quest:assembleRelease with the existing Quest signing environment
(alias androiddebugkey, certificate SHA-256
fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0).
The established targetSdk32 lint-only init script remains necessary; it does not
replace signing when the accepted signing environment is configured. Never pass
the canvas host-test minSdk override to release builds. Verify the exact release
APK with apksigner verify --verbose --print-certs and zipalign -c -P 16 -v 4.
The private keystore/passwords stay outside source.

No physical headset is connected in this environment. Install, launcher->PLAY,
menu/game, RETURN/CLOSE, absence of device destroyTimeout and post-fix JLI progress
require a fresh device run. No physical PASS or Minecraft startup success is claimed.
