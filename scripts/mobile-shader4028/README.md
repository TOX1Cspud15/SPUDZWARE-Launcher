# Phone 4028 shader recovery candidate

Baseline: phone 4027, commit9ceb33232259f1ce4ab993f5ae37372e6640f9b4,
tag checkpoint/android4027-before-shader4028. Active branch android/shader4028.
The exact signed 4027 APK and protected original Quest4065 ZIP/APK are retained.
Nothing here grants permission to install an APK, reset data or run a device test.

## Confirmed failure and correction

The approved4027 phone test selected the corrected e088 Java bridge and passed
the earlier zero-PC JNI crash. The user saw Mojang, then Minecraft closed.
PID25485 on October20,2026: graphics initialized13:49:45.140 MDT; fragment shader
errors began13:49:49.327; shader-loading crash13:49:52.595; JVM exit hook-1.
This is neither a menu nor a gameplay success. No OOM attribution was captured.
Exact compiler errors/capture are in Reports/mobile-play4027.

Two shader issues are addressed:

1. The existing MobileGlues uniform parser recognizes the substring `uniform`
   inside generated `_uniform_instance_*` identifiers, corrupting equality and
   inequality expressions. The existing Quest4089 whole-token correction is
   included in this separate phone provider.
2. Actual26.3 OIT game resources copy coefficient values to `coeff[attachmentIndex][i]`.
   The pinned translator preserves that loop in ESSL, where variable fragment-output
   array indices are rejected.24 actual-resource shader variants reproduce the
   desktop-pass/ESSL-fail result offline. The correction expands only the canonical
   bounded copy pattern, after verifying matching explicit output declarations and
   coefficient-array dimensions, into constant attachment/component writes. All
   outputs and the surrounding shader text remain unchanged. Shader errors are
   neither suppressed nor bypassed; unsupported patterns retain normal validation.

The helper is fragment-stage-only. A new cache key prevents reuse of previously
broken translated output; old cache data is retained. No Minecraft JAR or shader
resource is modified or distributed as part of the correction.

## Scope and startup wiring

PhoneSdlRenderer selects the pinned ARM64 asset only for non-Quest ANDROID_LWJGL34.
The original packaged provider stays available for legacy phone GLFW and x86;
Quest provider selection is unchanged. The shared runtime catalogue asset remains
unchanged; only the phone application's generated manifest receives the new pin.
All36 original APK native libraries remain byte-identical to4027. The corrected
provider is an additional private asset staged atomically after ELF/size/hash checks.

The actual RuntimeGameActivity previously passed null manifest/cache arguments
on phone launches. It now supplies the existing runtime manifest and cache for
both platforms; Quest receives exactly the same values as before. An actual
compiled-Activity regression check rejects the original null path and accepts the
corrected constructor call. The real phone launch-plan test verifies the selected
provider, LWJGL binding, RAM argument and unchanged instance/receipt. The existing
SDL GL/EGL/POJAVEXEC_EGL bindings and native basename hook consume that same path.
No Activity, surface, focus, loading-screen, authentication or hosting behavior is
otherwise changed. Normal Play retains4027's prepareForLaunch bridge refresh.

## Verification and limitations

Reports/mobile-shader4028 contains original-fail/fixed-pass shader cases,
bit-exact numeric routing comparisons (257 coefficient vectors each for1/2/4
attachments), negative scope guards, uniform-identifier cases and cache checks.
These use actual compiled conversion helpers and actual game resource sources,
with explicit fixture defines and the SDK glslang front end. They are not complete
captured phone driver-input shaders, and they do not execute the GPU.

The provider uses the original source/dependency pins and NDK27.2/API26/ARM64.
88/89 object files are identical to the previous token-only build; only the shader
translation object changes. Exported ABI matches the rebuilt unmodified baseline
with no older packaged-provider exports missing. That baseline is not claimed
byte-identical to the older packaged binary. The current Samsung reports4096-byte
pages; universal phone/GPU compatibility is not claimed.

The full LGPL corresponding source ZIP includes original vendor source, all four
pinned dependency archives, both patches, license notices and an offline standalone
builder. It excludes proprietary Minecraft assets and signing credentials.

Build uses the existing native Gradle project, established external signing input,
one worker,1024MiB host build heap and384MiB test heap; phone RAM remains1536MiB.
The source/build helpers reuse cached vendor dependencies rather than cloning the
project. Delivered files are never overwritten with different bytes.

After all checks pass, exact APK permission is required before installing in place
and collecting one normal Play26.3/Fabric launch. Confirm selected provider checksum,
required shader loading and physical menu/world/input/exit. No build or successful
shader compile establishes playable phone Minecraft, or fixes historical Quest
compositor problems. Further Quest changes need their own evidence and approval.

Rollback: retain4027 source checkpoint and signed APK. If Android prohibits an
in-place downgrade, ask before any alternative. Never uninstall or clear accounts,
worlds, instances or mods. No device/settings changes occur during preparation.
