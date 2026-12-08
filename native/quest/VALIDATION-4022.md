# Quest 4022 validation runtime correction

This continues the current 4021 source. Windows, Android artifacts, UI styling,
package ID, runtime asset pins, APK signing configuration and signing key are unchanged.
Only Quest is rebuilt. The accepted Quest certificate remains:
FBB39F83706149A84E2272DC963DC5A97CF43B0883D5A8B5D98798CF3B96A5F0.

## Confirmed source defects and evidence limits

The final verification called `MobileModPolicy.inspect` to recursively inflate
Vivecraft and nested JARs without a wall-clock deadline. OpenXR ABI ZIP/class
inspection and Java filesystem traversal also lacked local deadline checks.
The four-minute outer verifier deadline was checked by hashes and the asset
loop, not by those nested operations. A blocking nested operation could therefore
hold the installer in VALIDATING. The old UI exposed only generic managed-file
progress and stopped reporting specific checks once those hashes were complete.

The Quest coordinator additionally called the entire verifier immediately after
`prepare` had already fully validated and activated the installation. Home could
schedule another full check. Receipt entries could hash an identical asset again.

Restart retry had a separate definite bug: it wrote current.json without the
pending runtime transaction token or transaction cleanup. A later recovery could
roll back the managed mods/config even after reporting successful validation.

No device trace was supplied. These are confirmed code defects, not proof that
one particular nested operation was the exact stall on the user's headset.
The user reports that signed 4021 installs and launches; 4022 hardware execution
must still be retested. No Minecraft/VR gameplay success is claimed.

## Correction

Quest validation now runs as an isolated READ-ONLY task with a 90-second current
operation budget and eight-minute total budget. The caller monitors its Future
and fails explicitly on timeout, even if the particular operation never returns.
Only the caller can activate a generation after all validation returns success.
Timeout/cancellation closes the validation session, cancels the Future, interrupts
the worker, and prevents subsequent checkpoints from publishing successful state.
Existing IO loops now observe cancellation/deadlines, including checksums,
recursive archive decompression, OpenXR bindings and Java directory walks.

Every receipt file is still verified. Identical duplicate path/size/hash receipts
reuse that pass's proof; contradictory rows fail. No validation checks are skipped.
Java, APK natives, selected LWJGL generation, client/loader entrypoints, assets,
Vivecraft ABI/archive safety/compatibility components and OpenXR configuration
still run. Missing/corrupt components fail with the exact app-private path.

A just-completed installation's current successful verification is reused by the
coordinator; launch and restart still perform local validation. Restart detects a
completed staged installation with interrupted validation, validates the SAME
UUID/generation without download or replacement, then activates and finalizes its
pending transaction with the matching token. Failed validation remains recoverable.

## Diagnostics and paths

Existing Installation / Details displays the active check and any error. Logcat:

    adb logcat -v threadtime SPUDZWARE-VALIDATION:I '*:S'

Private diagnostic files (the log is capped at 4 MiB plus final outcome):

    <getFilesDir()>/native-content/<instance UUID>/runtime4010/validation-status.json
    <getFilesDir()>/native-content/<instance UUID>/runtime4010/validation-diagnostics.jsonl

Records include operation, actual path, elapsed time and PASS/FAIL/CANCELLED.
Runtime generations live under that same runtime4010/generations/<generation UUID>.
The game and mods/config live in <getFilesDir()>/native-content/<instance UUID>/game.
Assets and managed Java live in <getFilesDir()>/minecraft-runtime-cache. APK-owned
native libraries use ApplicationInfo.nativeLibraryDir. No Windows or shared
external-storage path is substituted; app-private files need no shared-storage grant.

## Focused verification

23 tests passed: 4 deadline/cancellation tests, 6 progress/state tests, 6 existing
VR component/selection/config tests, 3 existing repair tests, and 4 actual Quest
verifier/recovery tests. The latter exercise READY, missing assets, corrupt client,
and rejection of a Windows-style path using Android host-private directories.
The full verifier runs with synthetic client/ELF fixtures, not Minecraft execution.
The timeout test deliberately blocks an operation that ignores interruption, then
checks that the owner still fails in bounded time and cannot activate the result.
Restart preserves the same generation, client mtime and user configuration and
completes the pending transaction before a subsequent local verification.

Host tests use cached API 28 with the isolated test-only minSdk override. That
override rejects release tasks and is not used for the Quest release build.
Production Quest minSdk stays 29, targetSdk stays 32 and ARM64/OpenXR remain intact.
