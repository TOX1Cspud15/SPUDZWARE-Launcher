# Quest4035 visual handoff diagnostic

This continues4034 in-place. It does not establish the cause of the reported dark
headset or prove a playable game. The only new device evidence is the user's
report of Minecraft music and no usable image. No post-handoff4034 logs or
connected Quest are available in this environment. Do not call this fixed.

## Handoff

The existing runtime Activity and session stay in the same task. The runtime-owned
SPUDZWARE panel remains active while Java, Fabric, Minecraft resources and audio
load. The game adapter's actual xrInitializeLoaderKHR call (xrCreateInstance
fallback for older clients) requests exclusive ownership through the4034 callback.
The panel worker posts ENTERING MINECRAFT to its existing Activity. The UI renders
and uploads that bitmap, then acknowledges without waiting. The XR render loop
interpolates a500ms black overlay over both environment eyes and the panel. No
new Activity, fixed general startup delay, sleep or UI-thread wait is introduced.

Only a submitted black frame permits normal fade completion. If the runtime says
the panel should not render, or no panel session is running, the trace explicitly
records that fact and releases without claiming a visible fade. This avoids
waiting forever for an invisible bootstrap panel during a Quest shell transition.
The worker requests exit, pumps STOPPING, calls xrEndSession, and destroys owned
swapchains/spaces/session/instance. A1500ms STOPPING observation bound is recorded;
if exceeded, checked xrDestroySession/Instance provide the existing final release.
The game loader can proceed only after actual handle release, JNI cleanup and
worker completion. The complete loader boundary is bounded to5seconds; it fails
closed if release is unconfirmed. Other JVM work is not globally paused.
The game and panel share an EGLDisplay; the panel does not eglTerminate it during
transfer, and releases only its own context/surface.

## Real visual evidence

The game proc table observes API BEGIN and exact returned result for system,
session, reference space, view configuration, swapchain/images, session begin/end,
wait/begin/locate/acquire/wait-image/release/end-frame. Existing loader/instance
observations remain. First four calls, periodic summaries, and first/repeated
bounded result changes are logged, avoiding per-frame log floods. Calls currently
in flight remain available even if the underlying driver never returns.

A frame qualifies only with a running VISIBLE/FOCUSED session, shouldRender,
successful wait/begin, two located views, two distinct in-bounds projection
subimages released in this frame, and the matching actual EGL display/context.
Empty layers, stale/unreleased images, invalid rectangles, wrong context and
non-success results do not count. Bootstrap events never establish game readiness.
Audio and EGL window swaps never establish Quest XR presentation.

In this diagnostic build only, bounded real-GLES probes sample five pixels from
acquired/waited XR images BEFORE release, preserving read-FBO/PBO and pixel-pack
state. At most64 probes per swapchain, initially8 then every120th frame. They
record texture existence, framebuffer completeness, sample hash/nonblack content,
real driver renderer/version, context and viewport. No texture writes, glGetError,
MobileGlues option changes or renderer replacement. Earlier sampled nonblack
content per eye is distinguished from compositor acceptance; these samples cannot
prove that the full menu is correct or that a person sees the image. Pixel evidence
plus valid stereo submissions permit the diagnostic running milestone after30
accepted frames. Physical visibility/controller/gameplay acceptance is still required.

System libGLESv3/libEGL entry points are explicitly resolved by their own library
handles, avoiding MobileGlues symbol interposition in the diagnostic itself.
GL/EGL inspection executes on the real XR caller with its current context, never
on an Android lifecycle callback or watchdog thread. Snapshot reads do not perform
driver operations. There is no new fatal-signal/abort interception.

## Automatic recovery evidence

The existing per-launch stdout/stderr/runtime/console/event files remain continuous.
A cached visual snapshot is atomically persisted once a second to
`<instance>/launches/<session>/xr-visual-state.json`. After20seconds of a running
session without a qualified stereo frame, `xr-visual-attention.json` and an event
record the last successful milestone, exact API result, in-flight calls, session,
views, layers, images, renderer and context. The runtime is NOT killed or moved.
The ordinary session snapshot also retains distinct Java/Fabric/client/resources,
audio/Vivecraft and controller-pose/action-sync observations.

On the next launcher entry after process ownership permits home rendering, abnormal
or frameless attempts show PREVIOUS MINECRAFT LAUNCH NEEDS ATTENTION, VIEW LAST
LAUNCH LOG, EXPORT LAST LAUNCH LOGS and RETRY. Exports include both visual JSON
files. Retry retains the same instance, requires existing process ownership rules,
and never installs or redownloads content. No controller shortcut was added.

## Build and signing

Use the existing release-signing.gradle and original quest-debug.keystore,
androiddebugkey alias. Expected certificate SHA256:
fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0
Supply the existing SPUDZWARE_QUEST_* signing environment variables. No replacement
key or package ID. Build only:

```
gradle :quest:assembleRelease -PspudzwareQuestArm64Only=true -PspudzwareQuestNativeDiagnostics=true -PspudzwareQuestHeapTagging=off
```

This intentionally retains the user's known-working diagnostic tagging-OFF path.
It is not a production tagged-pointer runtime fix. Production defaults remain
tagging ON and diagnostics OFF. No Windows/phone APK is built in this pass.

## Required headset acceptance

Update in place with the same signer; preserve app data and existing instance.
Watch the same live launch session through actual Java/Fabric/resource output,
ENTERING MINECRAFT and the fade. Verify game instance/session/swapchains, visible
left/right images, controller input, menu and sustained gameplay. If still dark,
return to the launcher when safe and use the automatic previous-launch export.
Report the last successful game visual milestone and first API failure. Do not
substitute audio, an XR instance, a host test, or compilation for this acceptance.
