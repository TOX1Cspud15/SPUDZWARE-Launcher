# SPUDZWARE launcher polish continuation

This work continues the exact verified REGRESSION-04 archive, SHA-256
`0b97e34c54a13be249144d0d54a01ea4118f6a50273fda95b70cd4b12e943e97`.
No source tree was cloned, replaced or rolled back.

## Changes

- Four bundled voxel landscape covers (Meadow, Violet Peaks, Ember Mesa and
  Frozen Valley) extend the existing launcher artwork. Windows, Android and
  standalone Quest expose the same choices and persist the selected image.
- Custom image upload, pack artwork and reset remain available. Missing or
  corrupt custom images fall back to the bundled default. Quest offers built-in
  choices even when the device has no external image picker.
- The Windows account list now uses the existing cached Minecraft skin head
  and actual Minecraft profile UUID. Existing profile retrieval/caching and
  offline fallbacks remain intact. Quest now draws a matching initials fallback
  while its cached Minecraft head is loading or unavailable.
- Publisher Microsoft setup is removed from the production web bundle through
  a compile-time development gate. Native release gates remain in place. Normal
  sign-in and internal configuration loading are retained.
- Existing persistent modpack instance registration and real pause/cancel/resume
  controls remain intact, with focused regression checks against the current
  implementation. No duplicate install or replacement runtime was introduced.

- Artifact validation discovered that the supplied Forge 26.2 runtime asset was
  truncated at 7 MiB. The complete current component was already present under
  `ContinuationWork/fml/packaged`; its existing checksum, size, JAR CRC and
  adapter contract passed before copying it to the app assets. Catalog pins and
  component versions were not changed. Android/Quest packages include the
  complete component, and packaging checks enforce the existing pins.

Versions: Windows 0.4.5; Android 4017 / 0.6.0-launcher-flow-dev17;
Quest 4020 / 0.7.0-quest-launcher-flow-dev20. Package IDs are unchanged.

## Build and test notes

Use the existing build instructions, pinned dependency locks and signing
configuration. `npm ci` followed by `npm run build` builds the desktop frontend.
The included PNG files are build inputs; regenerating them with
`python tools/render_instance_covers.py` optionally requires CairoSVG.

Focused checks added in this update:

- `cargo test --locked -p launcher-core --lib artwork::`
- `cargo test --locked -p launcher-core --lib pack_jobs::`
- `SPUDZWARE_JSDOM_PATH=/path/to/jsdom/lib/api.js node tests/polish_dom.mjs`
  (run after `npm run build`; validated using jsdom 26.1.0)
- The existing `tests/posttest_lifecycle_dom.mjs` with the same JSDOM setting.
- Gradle `:android:testDebugUnitTest --tests
  net.spudzware.launcher.mobile.PolishArtworkTest -PspudzwareVisualTests=true`.
- Existing native `PosttestMobileRecoveryTest` exercises active worker controls
  and preservation of world files.

The source bundle contains all Windows, Android and Quest code, shared runtime,
required source assets and bundled native runtime inputs, build scripts, locks,
tests and documentation. It excludes generated output/cache directories and
machine-specific `local.properties`. Native SDK/NDK/CMake, JDK and Rust tools are
external build prerequisites. `tools/build_source_bundle.py` records every
included file's SHA-256 and every omitted generated directory.

Original publisher signing credentials were not supplied. No replacement key
or package identity was created. Unsigned native validation packages are for
inspection and need the original publisher identity before normal installation.
The separate existing Quest unsigned-validation lint exception is only for
inspection, not store publication. Physical-device gameplay, live Microsoft
sign-in, Windows UI execution and Quest OpenXR/controller acceptance require
their respective devices/accounts and are not certified by host-side tests.

See the workspace's latest CURRENT-CHECKPOINT.txt and final reports for actual
build results and artifact checksums; historical evidence is retained as history.
