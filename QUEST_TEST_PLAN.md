# Quest VR acceptance — headset required

Current evidence: 15 native C++ interaction scenarios passed; actual ARM64
OpenXR APK compiles and passes signature/manifest/library checks. **All physical
headset scenarios below remain NOT RUN**. Input tests cover front-only finite
ray geometry, bounds, capture, matching release exactly once, missed press,
drag off, tracking/focus/page cancellation, both hands and focus navigation.

Install SPUDZWARE-Quest-debug.apk with adb install -r on a developer-mode headset.
Quest 2/Pro/3/3S are declared test targets, not certified supported models.

- Launch/resume/recenter: stereo valley, glass cards and brand visible at a
  comfortable distance; no black-frame/shader errors, crash or stuck lifecycle.
- Each hand: aim shows ray/endpoint; hover highlights correct current-page
  button; hold trigger visibly depresses; release activates once. Rapid releases,
  both hands releasing together, drag-off and misses must not double-activate.
- Capture then change page, lose tracking, open system menu or remove headset:
  release must not activate stale/behind-panel targets. No miss → focused click.
- A/X confirm, B/Y/Menu back, horizontal thumbstick focus; vertical scrolling
  for long Instances/New Instance/VR Settings lists. No grip critical binding.
- Select instance/version by card or Instances; save/restart restores selection.
  Mod Manager/Modpacks/Servers explain integration limits without fake installs.
- Account: existing Device Code shows returned Microsoft URI/code/countdown;
  Cancel stops old auth flow. Missing Client ID blocks request. Do not rewrite
  the pending external Minecraft AppID approval failure as a launcher bug.
- VR Settings: scale/distance/left-right-both/haptics/Home graphics persist and
  immediately affect launcher. Stored turn/vignette/performance settings are
  not claimed to apply to an absent game runtime.
- Local Hosting Info: exact unavailable-on-Quest message; unchanged platform
  capability false; no hosting service, runner or secret override in the APK.
- Play: clear ownership/auth check and absent-game-runtime message; no fake
  Minecraft VR success or automatic incompatible Vivecraft install.
- Measure frame time/rate on device at Low/Balanced/Quality. Verify limited
  particles and opaque terrain do not impair comfort. No FPS claim before data.

Capture actual headset screenshots/logs without tokens; use those results to
fix demonstrated failures only. No phone screenshot counts as Quest VR proof.
