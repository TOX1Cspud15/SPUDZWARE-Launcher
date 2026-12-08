# SPUDZWARE Launcher quality update — 0.4.1 / native 4006

2026-10-10 UTC. Continued from the supplied CURRENT COMPLETE SOURCE. No project
restart, older checkpoint restore, or replacement of the working authentication,
mod, hosting, updater, or VR compatibility engines. All 539 original source
paths are retained. The supplied archive has no Git metadata, so preservation is
measured against its path/SHA-256 inventory rather than an invented Git diff.

## Delivered behavior

| Area | Current result |
| --- | --- |
| Windows | Near-black/charcoal/violet theme, quieter surfaces and motion, prominent selected-instance Play card with actual version/loader/mod count/VR state, direct Hosting and Account navigation, separate SPUDZWARE and Microsoft/Minecraft sections, and reviewable launch preparation driven by current backend tasks. Existing instance, mod, pack, server, download, hosting, updater, settings and PCVR routes remain. |
| Android | Native Android Views and touch cards, five bottom tabs (Home, Instances, Mods, Host, Account), clearer selected profile and runtime requirements, separate account cards, first device-code display fixed, keyboard-safe account entry, bounded Back history and usable landscape navigation. Existing branded adaptive/recent icon and splash remain; dark bars and system insets are respected. Existing HostScreen/ContentScreen inherit the revised native surfaces. |
| Quest | Recognizable simple Home preserved: one large Play action, Mods/Modpacks/Servers/Instances, Account and Settings. Spatial panels, larger readable labels, shortened header status, restrained hover/press feedback and separate account sections. UI scale/distance, pointer hand, scrolling, B Back and optional haptics remain. |
| Quest environment | Original block-inspired purple twilight valley with distant mountain forms, stepped terrain, trees, cave entrance, bridge, clouds, opaque water, distance fog, subtle water shimmer and bounded fireflies. A deterministic 4,006-triangle static mesh is uploaded once; no copied Mojang textures, dynamic lights or expensive transparent terrain. |
| Quest controllers | Existing both-hand rays, pointer endpoints, trigger-release capture, one action per frame, cross-controller debounce, blocked click-through, scrolling, Back and haptics preserved. 19 host C++ scenarios pass; actual controller/headset acceptance remains pending. |
| Metadata and content | Existing Mojang/Vivecraft metadata, bounded public cache, version/loader/VR resolver, mod dependency review, verified downloads, staging, toggles and updates retained. No new hardcoded Minecraft/Vivecraft version or fabricated compatibility. |
| Hosting and ServerPC | Production https://api.spudzware.net and service port 25566 retained. Windows and Android hosting engines retained. Quest remains Platform.QUEST(false), with no hosting service or Java server runner in its APK. |

The shared visual identity is implemented in desktop design tokens/CSS and native
DesignTokens, with platform-specific layouts. Desktop motion respects reduced
motion; native press feedback is short and bounded. Progress uses real emitted
task stages/counts rather than timers that imply completed work.

## Minecraft account and ownership result

The existing Microsoft → Xbox Live → XSTS → Minecraft Services → Java entitlement
→ Minecraft profile chain remains. The public client ID is
`bc47c2df-bfa1-4ae4-8968-51e5a424ac21`; the authority is `consumers`. No tenant-ID
substitution, client secret, borrowed application identity or offline/cracked
authentication was added. Desktop browser/PKCE and device-code fallback, native
direct device code, secure storage, cancellation and refresh handling remain.

Only a saved account produced by entitlement AND valid profile verification can
show Java owned/account ready. Native snapshots additionally require completed
Microsoft, ownership and profile flags plus an unexpired session. Expired,
incomplete, malformed and missing sessions cannot show ready. Restored verified
sessions are labeled according to their expiry. Username and dashed UUID come
from the actual provider profile; a profile-initial monogram is used instead of
inventing a skin or player identity. SPUDZWARE service sessions remain separate.

Friendly messages distinguish not-owned, interrupted verification, application
access/possible approval pending, expired/declined sign-in, network failures and
Minecraft Services/profile errors. A 403 does not prove the reason is pending
approval, so the message says approval *may* still be pending. Technical detail
is optional and redacted on desktop. Native messages omit raw provider prose.

Controlled protocol, account-state and UI tests PASS. **Live full-chain sign-in,
actual Java entitlement/profile retrieval, deployed AppID approval status and
real-account Minecraft launch were NOT RUN:** no owning test credentials or
physical device were supplied. Screenshots with a verified desktop account use
clearly labeled test data. This report does not claim live ownership success.

## Quest audio

Two original deterministic synthesizer compositions are bundled: Violet Valley
(78 seconds) and Quiet Horizon (84 seconds), plus five quiet original hover,
select, back, success and error cues. No Minecraft soundtrack, sampled music or
third-party recordings are included. Generation/provenance and safe track
replacement instructions are in `scripts/generate_quest_audio.py` and
`native/quest/src/main/assets/audio/README.md` / `playlist.txt`.

Music defaults to ON at 25%; UI sounds default to 20%, with separate 0–100%
controls, mute and optional haptics. Two asynchronous MediaPlayers provide a
soft entrance, six-second constant-sum track crossfades and a soft mute/launch
envelope. Zero volume pauses the music players. Activity backgrounding, OpenXR
focus loss and Android audio-focus loss pause playback; returning to eligible
launcher focus resumes softly. Hover cues are rate limited; players are released
at teardown. Local WAV/OGG playlist names are validated and assets are stored
uncompressed for descriptor playback.

Preparation/handoff fade and game-start pause hooks exist. Because the actual
Quest Minecraft runtime is absent, blocked Play preflight does not pretend to
start a game or fade away the menu. An actual game handoff/return, MediaPlayer
mixing on hardware and headset listening/mastering still require acceptance.
All seven audio files passed duration/format/peak checks with zero clipped samples.

## Builds and verification

| Output/check | Result and scope |
| --- | --- |
| Windows x64 installer | Built with Tauri/cargo-xwin/MSVC target/LLVM/NSIS; actual AMD64 PE and NSIS bundle marker verified. Unsigned development build, Linux cross-build; Windows startup/install NOT RUN. |
| Windows x64 portable ZIP | Current standalone executable plus usage README; ZIP CRC and byte equality with the built executable checked. Requires Windows x64 and WebView2. Uses the launcher's normal data/credential locations. |
| Android debug APK | Built native phone target; package net.spudzware.launcher.mobile, versionCode 4006, versionName 0.4.1-quality-dev6; debug signature verified. Phone hosting runner retained. |
| Android debug AAB | Built from current source and signed with the standard development/debug key outside source; jarsigner verification passes. Development artifact, not a Play Store release. |
| Quest debug APK | Built actual ARM64 OpenXR target net.spudzware.launcher.quest, versionCode 4006, versionName 0.4.1-quality-dev6; debug signature verified. Includes libspudzware_quest.so, real OpenXR loader and libc++_shared.so; no phone hosting service/runner. |
| Frontend | TypeScript/Vite production build PASS; production output excludes test fixtures. Existing dependency versions retained. |
| Rust core | 139 tests PASS (98 unit, 11 hosting, 13 packs, 17 stability) before the final error-classification adjustment. Final focused authentication suite: 20 PASS, including two added classification cases. These counts overlap; they are not 159 unique tests. |
| Desktop UI | 9 smoke + 11 authentication + 9 hosting + 8 new quality checks PASS. Actual React components with controlled native-bridge fixtures; no live game/server/account. |
| Native JVM/UI | 22 protocol + 10 account/audio-policy + 17 hosting + 3 opt-in Robolectric render/navigation tests PASS (52 total, zero failures/errors). |
| Quest geometry/input | 19 controller scenarios PASS; exported source mesh is deterministic/finite with bounded colors/partitions and 4,006 triangles under the 6,000 budget. No headset FPS claim. |
| Preservation | All 539 original source paths retained; 20 protected content/hosting/capability/resolver modules remain byte-identical. Final source archive CRC, excluded private/generated paths and hashes are checked separately. |

Evidence is under `tests/quality-2026-10-10/`. The successful Windows release log,
combined native build, final Quest packaging log, XML results, signatures,
metadata, artifact hashes and visual captions identify current evidence. Earlier
failed setup/incremental attempts are retained as diagnostics, not final results.
Package inspection caught a stale Quest binary version label after an incremental
build; the packaging step was forced and the final APK manifest checked directly.

Publisher private signing keys were unavailable. A bundle-only development
override disabled creation of updater publishing artifacts; the shipped app's
public-key/signed-version updater enforcement remains intact. No unsigned OTA
release was published. Compiler-family/PDB and Gradle deprecation warnings are
recorded; dependency versions and gameplay/hosting engines were not rewritten.

## Visual review

Twelve captures are supplied in the review ZIP and source evidence. Desktop Home,
Account and preparation are actual React renders with labeled bridge fixtures.
Android Home, Account, Host, landscape Home and initial device code render actual
production Activity/View code with Robolectric native graphics; these are local
renders, not physical-device or live-account screenshots. Quest Home, Account,
version picker and mods use the actual exported environment mesh/fog shader and
source panel coordinates in a labeled browser preview, with approximate browser
font rasterization; they are **not headset captures**.

Visual inspection found and fixed the Android first-device-code rendering issue,
unwanted account-field autofocus/scrolling, and a Quest header/status overlap.
The local Android emulator did not become usable without KVM. No emulator, phone
or headset startup result is inferred from the local renders.

## Remaining acceptance and functionality gaps

- Android and standalone Quest still lack an actual Minecraft client JVM,
  graphics integration and (Quest) certified VR game bridge. Play accurately
  reports that requirement; no standalone Quest version is falsely certified.
- Native modpack archives can be reviewed/staged; complete native `.mrpack`
  import/game integration remains unfinished. Existing usable content features
  were retained, but are not a claim of mobile gameplay support.
- Live owning-account OAuth/Xbox/XSTS/Minecraft verification, Windows install and
  game/PCVR launch, physical phone/Quest startup, controller comfort/FPS/audio,
  real Android dedicated-server execution/public relay, and authenticated
  production ServerPC acceptance are NOT RUN in this environment.
- Windows code signing, production APK/AAB signing and signed updater release
  publishing require publisher-owned keys; these delivered builds are development
  artifacts. Native browser MSAL/PKCE remains a prior gap; direct device code is
  the existing supported native sign-in method.

## Continue development from this source

Use Node 22+, Rust stable/MSVC and Windows C++ tools/WebView2 for desktop. Use JDK
17, SDK/Build Tools 35.0.0, NDK 27.2.12479018, CMake 3.22.1 and the pinned Gradle
8.11.1 wrapper for native builds. Toolchains/caches and private keys are excluded
from the source ZIP. Lockfiles, wrapper, build scripts, original assets, new
audio generator/provenance, tests and all historical source are included.

```sh
npm ci
npm run build
cargo test --locked -p launcher-core
node tests/ui_smoke.mjs
node tests/ui_auth.mjs
node tests/ui_hosting.mjs
node tests/ui_quality.mjs
cd native
./gradlew :shared:testDebugUnitTest :android:testDebugUnitTest
./gradlew :android:assembleDebug :android:bundleDebug :quest:assembleDebug
# Optional local rendering; adds Robolectric only in this opt-in test mode:
./gradlew -PspudzwareVisualTests=true -Pandroid.useAndroidX=true \
  :android:testDebugUnitTest --tests '*PhoneQualityRenderTest'
```

Build/install/test commands should have external time limits in automation. Use
`SPUDZWARE_BROWSER_PATH` for a compatible Chromium if the default is unavailable.
On the publisher Windows machine use the existing signed-release workflow in
BUILDING.md/AUTO_UPDATE.md; do not substitute a different OAuth identity.
