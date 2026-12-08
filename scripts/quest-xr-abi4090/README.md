# Quest4090 Android OpenXR Java ABI recovery

4089 failed on the connected Quest3S in session
20261020-164459-4c1a2d62-ad74-45a8-94b5-850fbd388307, PID8021.
At16:45:54.416MDT on2026-10-20, Vivecraft reported NoSuchFieldError for
XrLoaderInitInfoAndroidKHR.UNSAFE:Lsun/misc/Unsafe; while initializing the
Android OpenXR loader. No game XR session or submitted game stereo frames was
established. User saw no Minecraft display and quit through Meta. Historical
08:06 records replayed by the launcher are not evidence of this new session.

The modern SDL LWJGL core removed the protected inherited Pointer.Default.UNSAFE
field. Five original QuestCraft Android extras still reference that binary ABI:
loader initialization, Android instance creation, GLES graphics binding,
GLES requirements, and GLES swapchain image structures. The regular patched
LWJGL3.4.1 OpenXR JAR does not reference this field. The packaged legacy runtime
used by1.21.11 contains the inherited field, initialized from MemoryUtil.UNSAFE.

Those five classes also call the removed MemoryUtil.memCopy(long,long,int)
overload. Real full-class host tests reproduce five NoSuchMethodErrors from
their set(struct) methods. This was found during the follow-up ABI audit, not
observed on the headset, which stopped at the earlier missing-field error.

The recovery restores that field and its singleton assignment plus the exact
legacy integer-length copy forwarding method in an app-scoped generated modern
Quest Java JAR. Existing Pointer/MemoryUtil methods, address
layout, copy behavior, GL/context workaround, genuine Vivecraft, native libraries,
surfaces, loading/handoff, EGL, OpenXR ownership/submission, accounts and settings
are unchanged. It does not replace the modern SDL renderer with legacy GLFW.
Original shared/phone/legacy JARs stay untouched. The five Android binding classes
are also untouched. This is a correction to a reproduced linkage defect, not a
claim that the remaining headset display is fixed.

prepareQuestSdlContextAssets retains4088's context overlay and4089's shader
provider, then adds the two-class ABI correction. The managed Java asset pin and
size change; the existing receipt refresh stages the checked new bridge during
normal Play, keeps old cached files, validates a candidate and activates it through
the existing generation mechanism. No manual Repair is needed. Source/tool inputs
are pinned and an unreviewed input or initializer refuses the build.

Verification includes original-fail/fixed-pass accessor-bytecode probes, full
unmodified Android binding class memory tests on the host, real superclass field
resolution, managed receipt preservation/rejection tests, unchanged launcher
class checks, and existing host/loading regression tests. Host probes initialize
the actual packaged MemoryUtil and use the cached official Windows LWJGL3.4.3
core DLL:20 field round-trips and5 complete struct copies pass. All23,761 scanned
OpenXR-to-core member references resolve, versus10 missing references before.
This scan covers the core Java ABI, not optional extension-to-XRCapabilities
references or native function execution. It does not start OpenXR or substitute
for Android Java25/Quest testing.
Initial local fixture/build errors are retained in reports and logs; they are
not headset failures. verify.py checks the exact APK against4089, including every
native library/asset/resource, the window manifest contract and existing signing
certificate. Delivered APKs are immutable.

Baseline is quest/shader-token4089 atfd34b4331921cf611237d18ad78e655b17f33387.
Phone4029 source remains on android/landscape-controller4029, its signed working
APK is preserved, and no phone APK is rebuilt here. Protected4065 source/APK and
Old remain untouched. Rollback uses Git and retained APKs; Android downgrade
restrictions require separate approval for an alternative, never an uninstall.

Next requires exact-APK approval. Install4090 in place only after game shutdown;
capture one26.3 normal Play and physical left/right observation. Verify the new
bridge pin, absence of the observed linkage error, actual game XR session/frame
entry, menu/world usability, tracking/controllers, exit and repeatability. If a
later blocker appears, diagnose that measured failure. No headset change is
authorized merely by running this build or its checks.

Licensing: LWJGL is BSD licensed; original notices/licenses remain packaged and
complete upstream source remains in native/third-party/runtime/lwjgl34-source.zip.
QuestAndroidXrAbiPatch.java specifies the entire small adaptation, including exact
field descriptor, access flags, initialization and forwarding instructions.
No QuestCraft binary is copied
from another APK. The MobileGlues provider is byte-identical to4089; its existing
LGPL corresponding-source delivery remains applicable and unchanged.
