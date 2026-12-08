# Resume phone4029

Active source D:/SPUDZWARE/New, branch android/landscape-controller4029.
Baseline commit3c2989575a2080dbe679e0db945e9b82be1bc1c0 and tag
checkpoint/android4028-user-reported-working. The original signed4028 APK stays
immutable. User confirmed its26.3 menu is visible/usable, not world gameplay.

4029 is built and verified, NOT installed. Read Reports/mobile-controls4029/
APK_VERIFICATION.json and RESULT.md, plus README.md beside this file.
D:/SPUDZWARE/New/Output/SPUDZWARE-ANDROID-4029-LANDSCAPE-CONTROLLER-SIGNED.apk
SHA256: 935ecaf2a1b50e7f5a28c3b611699ed37e11688eacad129dcbfa1bc840a01290
192 local checks pass, including22 controller/landscape/input-mode cases.
All36 original native libraries and every asset/resource match4028 exactly.

Await permission for this exact APK and one phone landscape/Xbox/HUD test.
No install, data reset, account removal, RAM/diagnostic setting change, server
start or Quest test is authorized by preparing this build. Phone R5CX927HTPX was
disconnected from USB at last check;4028 was its last verified installed version.
Recheck device/app/version/runtime process after approval. Ask the user to save
and quit a running game normally before update. Install in place only, never
uninstall/reset. Capture sanitized text; don't inject fake controller input or
claim hardware acceptance from automated tests. No images required.

No build/capture is running after completion. Old4028 capture finished normally:
Reports/mobile-shader4028/device-26.3-20261020-142644/CAPTURE_COMPLETE.json.
The existing capture wrapper is task workspace work/capture_phone4028.py; adapt
its report/version for the next approved test and preserve redaction/serial scope.
Do not print work/run_gradle.py: it holds private signing input. Existing approved
signing identity is net.spudzware.launcher.mobile, certificate fbb39f...a5f0.

Preserve original4065 ZIP/APK, New/Old, signed4027/4028/Quest4089 and PC setup.
No Quest native provider or lifecycle behavior was replaced. Successful SDL
mouse-mode requests now update only the phone ART input flag, without duplicate
pointer capture; Quest/generic behavior is checked unchanged. Landscape is
phone-Activity-only, controller code is phone-only, and saved touch layout is
never rewritten. Physical landscape, Xbox controls and world gameplay still need
user verification. Do not expand scope or clear experimental runtime settings.
