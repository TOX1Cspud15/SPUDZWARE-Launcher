# Quest 4092 — 26.1.2 audio startup and launcher entry behavior

Baseline source: `929a1f21eda030246ea4efdc66f7c061f38a3bf2` (4091).
Branch: `quest/openal-events4092`. No original checkpoint is overwritten.

## Confirmed failure

On Quest 3S, 4091 launched Minecraft 26.1.2 / Fabric 0.19.5 / Vivecraft
26.1.2-1.3.15-spudzware-android1 in PID 22751, session
`20261020-180823-503c25f2-5ee8-43c2-8d31-07034c5566b0`.

- 18:08:47.546 MDT: JLI entered.
- 18:08:49.390 MDT: Fabric and Java main reached.
- 18:09:01.666 MDT: `Initializing game` crash, `NullPointerException` in
  `Checks.check -> SOFTSystemEvents.alcEventIsSupportedSOFT ->
  CallbackDeviceTracker.isSupportedForPlaybackDevice -> SoundEngine`.
- Runtime exit hook recorded -1; game OpenXR was not requested.

The actual packaged query reads the function address and calls `Checks.check`.
The actual official client calls that optional query without first checking
extension availability. Its `Library.createDeviceTracker` already implements
`PollingDeviceTracker` when the query reports unsupported. This is an audio
startup failure, not evidence of the earlier compositor black-screen issue.

The `/sys/devices/system/cpu/bw_prof` access warnings occur earlier during system
reporting. They are not the initializing-game exception in this attempt. Old
sessions replayed after launcher reopening are not new game startups.

Primary specification and binding references:

- https://openal-soft.org/openal-extensions/SOFT_system_events.txt
- https://raw.githubusercontent.com/LWJGL/lwjgl3/master/modules/lwjgl/openal/src/generated/java/org/lwjgl/openal/SOFTSystemEvents.java

## Small correction

`OpenAlEventsPatch.java` derives a separate compatibility JAR from the exact
working 4090/4091 bridge (SHA-256
`988016b524f7f4fed3e44b75f8fa6d1e6e236ce35162d2de4cec500d58a65e79`).
Only `SOFTSystemEvents.alcEventIsSupportedSOFT(II)I` gains a zero-function-address
guard returning `ALC_EVENT_NOT_SUPPORTED_SOFT` (0x19DA), with a numeric-free
diagnostic marker. Available functions retain their original check/dispatch
behavior. Callback registration/control methods remain unchanged.

`openal-events.gradle` produces a Quest-only asset and manifest override selected
only for actual Minecraft metadata ID 26.1.2 / GLFW. It does not overwrite the
original bridge or shared phone assets. No Minecraft/Vivecraft class is changed.
Existing LWJGL copyright/license entries remain intact in the derived JAR;
native libraries and their licenses are unchanged.

`MinecraftVersionFamily` retains the actual Minecraft ID in a separate field;
its existing family ID and window/native classification remain unchanged.
`NativeRuntimeSelection` validates the exact per-version/window override.
The existing managed receipt migration replaces only the owned Java classpath
slot after checksum, size, path, version/window and generation validation. It
retains old files/receipt generations. Normal Play refreshes the bridge; no
manual Repair or account/world changes are required.

## Requested launcher behavior

`QuestActivity.refreshIntegrity(false)` no longer queues a full startup scan or
resumes validation merely because Home is drawn. A matching saved receipt can
display Installed/Play, with an explicit note that checks run on Play. This
display is not a new integrity proof: the existing launch preparation and runtime
verification methods still validate the files before Java starts. Explicit
Repair/Verify/Resume controls remain available.

Historical launch recovery still reconciles exit evidence, keeps logs available
through Runtime logs, and may show a brief notice. It no longer changes the
page to the previous launch log. Its posted callback refuses to replace an
already-active new launch. Live launch progress remains as before.

## Verification and limits

`run_host_checks.py` uses the actual original/fixed binding bytes and extracts
only the two actual Minecraft audio-query methods into a host-only fixture.
Controlled providers reproduce seven original zero-function failures, verify
six unavailable-query cases, and preserve six nonzero forwarding cases. It also
checks the actual Minecraft support decision returns false for polling fallback.
Nothing from this fixture is packaged or installed. Full Android sound output
and physical VR still need headset testing.

`QuestOpenAl4092Test` covers version selection, untouched phone selection,
invalid overrides, existing receipt migration/corruption, deferred startup
validation, manual history and recovery racing a new launch. Existing selected
loading/host/admission/version/receipt tests are also required.

Build with existing external private signing inputs and the same 4091 properties,
one worker and `native-staging.gradle`; do not expose credentials. Reuse the
exact frozen 18 native libraries. Run tests, `run_host_checks.py`, assemble the
release, then `verify.py`. Verification compares every old APK asset/native/
resource, manifest except version, compiled production classes and normalized
launcher/runtime methods against 4091. Any unrelated change must fail.

## Installation and rollback

4092 is not approved for installation merely because it builds. Request exact
APK hash approval, check Minecraft is closed, update in place, and capture one
26.1.2 launch. Verify the audio fallback marker, game OpenXR, both-eye menu,
sound/input and normal exit. Also check reopening stays on Home without an
automatic validation scan or previous log page. Do not claim gameplay stability
from a menu or local tests.

Preserve original 4065, working 4090, tested 4091, phone 4029, Old, all accounts,
instances/worlds/mods and baseline/surfaceLifetimeTest settings. No renderer,
EGL, OpenXR, SurfaceView, launcher handoff, native dependencies or RAM change.
If rollback is needed, use the baseline commit/artifacts with separate approval;
never uninstall or clear data to bypass a downgrade refusal.
