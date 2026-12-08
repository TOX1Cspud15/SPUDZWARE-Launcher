# Cancellation and socket cleanup follow-up

Both failures were reproduced before applying either fix. No test hung: cancellation failed because Installing remained visible, and socket cleanup failed because an old completion removed a reopened connection. The earlier interrupted compile is recorded as interrupted rather than a proven deadlock.

Checkpoint 1 verified cancellation cleanup using an isolated HTTPS CONNECT fixture that pauses preparation without completing a public request or downloading Paper/Java. Two consecutive abort/retry cycles release RAM, task, and maintenance locks and show a retryable error. Successfully handed-off owned Java processes remain owned.

Checkpoint 2 verified generation-scoped socket cleanup. A queued old completion cannot remove a newer socket with the same wire ID. Replacement player bytes arrive intact; its own later completion removes the socket and releases the byte budget. Internal generation tags do not change the protocol-1 binary wire format.

Both new regressions pass, all nine tunnel unit checks pass, and the owned-process save-before-stop regression passes. Compile commands are bounded to 120 seconds after cache reuse; individual regressions to 30 seconds; the related tunnel group to 45 seconds.

After both checkpoints, all 60 Rust core checks passed (32 unit, 11 hosting integration, 17 stability integration). The production frontend and formatting checks passed. The Windows application was then rebuilt and linked successfully with the MSVC x64 target. The first build returned exit 101 with an incomplete redirected log; a bounded retry reused the compiled dependencies and the same source with live output and succeeded. Its Microsoft CRT debug-symbol warnings do not prevent the release build. Windows desktop and PowerShell execution remain unverified.

No original launcher feature or installer was restarted or rewritten. The existing original installer is retained byte for byte. `cancellation-socket-fixes.patch` records the two Rust changes against the previously saved final source.
