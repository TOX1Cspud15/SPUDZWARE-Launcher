# Resume phone4028 shader correction

Current branch: android/shader4028. Baseline and rollback tag:
checkpoint/android4027-before-shader4028 (9ceb33232259f1ce4ab993f5ae37372e6640f9b4).

Preparation is complete. Read scripts/mobile-shader4028/README.md and
Reports/mobile-shader4028/RESULT.md/APK_VERIFICATION.json for exact artifacts,
checks, scope and limitations. The prior pause is revoked by the user's continue.
No build/capture is running. No phone installation or setting change was performed.

Final signed phone4028 APK:
D:/SPUDZWARE/New/Output/SPUDZWARE-ANDROID-4028-SHADER-PLAY-SIGNED.apk
SHA256: 20f2067d9e39ffa1af359518b379399a1fb91b7e3d81417d1235765bedeb1045
Phone4027 remains installed on R5CX927HTPX (Samsung SM_S721W).
App ID net.spudzware.launcher.mobile. Certificate unchanged (fbb39f...a5f0).
The additional phone SDL ARM64 provider hash is35504ed09efa0f437edb9f989eacea8bec272fb47ead36925dfa8eb5e9fa86e4.
The corrected Java bridge remains e088c3da...; do not revert its Play preparation.

170 selected Java checks pass,24 actual-resource ESSL failures compile after the
correction,771 numeric attachment-routing comparisons are bit-exact,10 guards
and2 uniform-error reproductions pass. Real phone gameplay remains UNVERIFIED.
The new actual compiled-Activity test rejects the previous null manifest/cache
phone path and accepts the corrected route before JVM entry.

Ask before installing this exact APK and collecting ONE normal Play26.3 launch.
No approval for uninstall, data reset, account removal, RAM/diagnostic-setting
changes, server start or any Quest installation/test. Preserve original4065 ZIP/APK,
all historical finished deliveries and New/Old. Never overwrite these artifacts.
If approval arrives: recheck correct phone/version/process, avoid interrupting a
running game save, install -r, capture sanitized text, then prompt one normal Play.
Check exact provider hash/path, shader loading and physical menu/gameplay. Capture
baseline failures independently of later process restarts. No saved images.

The earlier capture helper is under the task workspace work/capture_phone4027.py,
with the common original collector capture_4088_26_3.py. Adapt version/report path
and preserve redaction; never print raw work/run_gradle.py (signing secrets).
SDK tools, NDK and one-worker build settings are documented in README.md.
