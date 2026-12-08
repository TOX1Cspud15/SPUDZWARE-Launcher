# Current handoff changes

- Preserve newest compiled 26.3 mobile Vivecraft checkpoint and all current Quest/Android/Windows source.
- Preserve replayed NATIVE_FML resolver/adapter/runtime-contract work, modern APK dispatcher validation and fixture/test changes; these latest edits have not been compiled after recovery.
- Record byte differences from the checkpoint, reset losses, exact component hashes and practical continuation steps.
- Create a preservation bundle; no new feature implementation, build or large test suite in this handoff.

The historical changelog below remains unchanged. Earlier completion statements refer only to their named revisions.

---

Task 2 / revision 4016 is IN PROGRESS. Latest compiled 26.3 checkpoint restored. The following revision 4015 and earlier material is historical; it does not declare current Task 2 complete. No final revision 4016 APK build has started.

## Revision 4015 — ordinary installable Quest APK

- Remove IDE device ABI injection that set the delivered APK's testOnly flag; replace it with the ordinary spudzwareQuestArm64Only build property. Preserve the phone's default ABI settings.
- Bump Quest app version to 4015 without changing package identity, SDK levels or retained current signing key.
- Add fail-closed final delivery validation for test-only/split flags, parsing, resources, DEX checksums, native architecture/dependencies, asset/descriptor preservation, signing and alignment.
- Preserve all version/loader/Vivecraft/runtime/UI/auth/voxel/audio implementations; pass seven focused metadata/policy tests. Perform one clean final Quest assembly.
- Document legacy signing differences and lack of physical installation; package a complete current Quest safety bundle.

## Revision 4014 — version-aware Quest VR runtime

- Add SpudzwareVrRuntime, QuestVrRuntimeProfile, VivecraftResolver, five distinct VR adapters, typed stage failures, file/config validation and selective repair.
- Compose the exact instance Minecraft/loader/version with metadata-derived Java, mobile natives, MobileGlues, Vivecraft, OpenXR and Touch bindings. Preserve the existing version browser, pinned profiles, voxel scene and audio.
- Use the real Forge/NeoForge installers with explicit publisher-pinned Connector/required Forgified Fabric API; validate actual nested platform ranges. Never replace the selected FML loader with Fabric. Only the exact managed Vivecraft checksum receives runtime translation permission.
- Strip desktop payloads from approved publisher Vivecraft jars without modifying gameplay classes. Retain source/license/pin and adaptation receipts.
- Stage and merge the actual Vivecraft OPENXR/VR-enabled configuration, preserving other options. Validate immutable runtime files before atomic READY. PLAY uses the selected receipt; REPAIR preserves valid files and user content.
- Retain an exact loader-version draft recipe, offer the newest experimental VR choice explicitly when no verified choice exists, preserve local known-good evidence, and require experimental modpack acceptance.
- Compile shared/Quest source, pass five focused tests and actual artifact checks, and build/inspect Quest revision 4014 once. Preserve prior Android/Windows deliverables. Physical gameplay remains unverified.

## Revision 4013 — multiversion and multiloader runtime

- Implemented independent Vanilla/Fabric/Quilt/Forge/NeoForge native runtime resolver adapters with upstream version selection and checksum-pinned artifacts.
- Added programmatic Forge/NeoForge client processors in a separate managed Java process; retained Maven layout/module paths; verify patched clients, official mappings and generated outputs before activation.
- Integrated loader/Java/profile/renderer/install-validation records into the selected instance, preserving manual loader choices, worlds, existing transaction/resume logic, mods and modpack ownership.
- Replaced blanket pending/unsupported loader labels with actual upstream/mobile/VR status and reasons. Enabled Forge/NeoForge modpack runtime routing through their own adapters.
- Added the complete official version index, snapshot opt-in, filters, pagination, lazy metadata and local compatibility cache.
- Added complete experimental Quest Fabric/Quilt profiles for 1.21.11, 1.21.10 and 1.21.9, retaining 1.21.8 Fabric and known-good fallback rules. Added explicit Newest Experimental VR Profile and lazy public recipe assembly with approved native/OpenXR ABI checks.
- Preserved the voxel scene, audio, hosting runner and Windows source. Debug APKs retain the prior signing certificate.
- No Minecraft launch or physical VR gameplay claims were added.

# SPUDZWARE Launcher 4012 — current runtime/playability source and final builds

2026-10-11 UTC. Android/Quest 0.6.0-playability-dev12 / versionCode 4012.
Continued the saved current source and kept all completed Windows, Microsoft,
hosting, instance/version/loader picker, touch/controller, UI and music work.

- Corrected mobile Vivecraft OpenXR automatic initialization; introduced an
  original forwarding monitor for actual GLES sessions, stereo frames and both
  tracked controller actions. Local VERIFIED acceptance requires the installed
  generation, real run evidence and explicit physical-test acceptance.
- Added complete pinned ARM64 Java 21/Fabric/MobileGlues/OpenXR/mobile Vivecraft
  recipes for 1.21.8 and 1.21.10. They remain EXPERIMENTAL until device acceptance.
  Latest VR Compatible uses only VERIFIED recipes and retains full known-good
  recipes; Quest automatic modpacks require the same exact verified stack.
- Added Android DNS/cache environment handling and the network-state permission.
- Automatic modpacks select the latest stable compatible archive, create or
  reuse a dedicated exact-version/loader instance, install runtime plus actual
  client mods/configs, verify files and select only after READY. Open/PLAY,
  Update and Create Another remain separate choices. Ownership gates creation.
- Fixed premature PLAY for partial new packs. Interrupted installs save a
  bounded plan and resume the exact partial instance without duplicate creation
  or changing Minecraft/loader versions. Existing worlds/selection are retained.
- Added separate Minecraft render/simulation presets and custom controls,
  preserving unrelated option keys and bindings. Launcher-world draw distance
  remains a different setting.
- Expanded the original Quest world to 192/320/512/768 metre distance tiers:
  forests and varied trees, mountains/cliffs, water/lake/waterfall, caves,
  vegetation, near/mid/far LOD, exposed faces, batches and per-eye frustum culling.
  Corrected the old approximately 50 metre projection clip and GLES precision.
  Mesh rebuilds run off the VR frame thread; panels/input/music remain retained.
- Saved a tested source checkpoint before APK assembly. Focused checks pass;
  Android and Quest each assembled once in one 82.89-second build, inspected and
  signed with the retained 4011 key. No Windows/hosting rebuild or emulator run.

Minecraft gameplay, physical VR/controllers and headset FPS remain UNTESTED.
26.3/26.2 and unsupported runtime families are PENDING, not falsely enabled.

---

## Historical record retained

# SPUDZWARE Launcher 4011 — install/runtime and Quest environment update

2026-10-11 UTC. Native apps: 0.6.0-install-dev11. Continued the saved complete
4010 source and kept the completed Windows, authentication, ServerPC, hosting,
instance selection, version/loader pickers, controllers and ambient music work.

- Shared version-family profiles use official Java/library/window-system metadata.
  Minecraft 26.3 and 26.2 are explicitly PENDING on Android and Quest.
- Added persistent install states, direct INSTALL/RESUME/REPAIR/UPDATE actions,
  integrity-gated PLAY, actual component/download progress and cancellation.
- Added resumable checksum-pinned artifacts, verified cache reuse, Java staging/
  recovery, atomic runtime generation activation and managed-content rollback.
- Added conservative storage estimates, local verification, unused cache review
  and runtime-only removal that preserves valuable user data. Whole-instance
  deletion requires an explicit destructive confirmation.
- Mods/dependencies now enter the selected instance's actual game/mods folder.
  Client eligibility and dependency metadata are checked; desktop/native-only
  binaries are rejected and unknown mobile/VR compatibility is clearly labeled.
- Real Modrinth client .mrpack files import pinned client downloads, general and
  client overrides, configs/resources, with explicit compatible-instance choices.
- Android Home and instance cards show real install state/actions and mod count;
  five phone navigation tabs and the existing touch/controller work are preserved.
- Quest install/progress, runtime/cache/removal and pack choices use spatial
  Canvas/controller pages. VERIFIED-only latest/known-good fallback policy remains.
- Replaced the small old environment with an original voxel overlook, valley,
  forests, water, cave, village/bridge, waterfall, mountains, moving clouds and
  warm sky. Added procedural block materials, batching, terrain LOD, frustum
  culling and LOW/BALANCED/HIGH geometry budgets; all seven audio assets preserved.
- Task 5: 73 focused checks PASS / one optional fixture SKIP; both APKs built once
  in one successful 1m58s invocation and inspected. No full suite or Windows build.

These are debug builds. Hardware Minecraft/VR startup, controller gameplay and
Quest FPS are untested; no production Quest recipe is VERIFIED. New debug
certificates differ from 4010. Preserve/export worlds before replacing an app;
the original key is needed for an in-place update of a prior installation.

Earlier changelog entries below remain unchanged.

---

# Native version / loader / compatibility fix — 4009 — 2026-10-10

- Home version/loader controls, explicit Quest loader choice and change-required prompt.
- Multi-loader recipe model, truthful available/unsupported states, verified-only auto,
  complete global/per-instance fallback retention and offline/corrupt-cache recovery.
- Persistent manual modes and safe UUID isolation; dynamic loader validation and filters.
- Android native version/loader dialogs, profile-only labels and conditional VR filtering.
- 122 native checks, 19 C++ controller scenarios and world checks; one APK build.
- Preserved completed source/native/audio/auth/hosting/Windows; new debug certificate
  because the original key was unavailable. Actual Minecraft game remains incomplete.

# Native Quest instances/runtime preparation update — 4008 — 2026-10-10

- Simple selected-instance Home, persistent selection, large instance cards,
  name/version/loader/OpenXR/performance creation and isolated VR preferences.
- Central pinned Quest candidates, dynamic official release statuses, manual
  persistence and VERIFIED-only automatic/fallback policy with synthetic tests.
- Bounded checksum-managed Android Java/Mojang/Fabric/Quest Vivecraft preparation
  and honest Details/pre-Play checks. Minecraft renderer/native game bridge and
  headset acceptance are incomplete; no profile is falsely certified.
- Selected-instance mod filters/review identity protection and Android Play /
  Change instance. Windows/auth/hosting/controllers/world/audio preserved.
- 95 native checks, 19 C++ scenarios, native Canvas/artwork inspection; one APK
  build invocation, 4008 package/signature/native/audio verification.
- Source/build/report/review/checksum delivery; see QUEST_INSTANCES_RUNTIME_4008.md.

# Native services / artwork / block-world update — 4007 — 2026-10-10

- Native-only 0.4.2-native-dev7; Windows stays 0.4.1 unchanged.
- Bundled validated production API/public Microsoft ID/consumers; real startup
  status, bounded ServerPC reconnect/backoff, separate Microsoft authentication.
- Metadata-provided mod/pack artwork, visual phone/Quest cards, bounded cache,
  fallback/retry and retained installed artwork metadata.
- Dynamic official release/snapshot/Java metadata, age/manual refresh and stale
  offline data; no compiled Minecraft list or invented Quest runtime support.
- Original grass/dirt block terrain, cuboid trees/mountains/clouds, lake/cave,
  procedural pixel shading; simple Home/input/original music preserved.
- Current Android APK + ARM64 OpenXR Quest APK, full source and focused evidence.
  See docs/NATIVE_SERVICES_4007.md for validation, limits and debug signing.

# Quality update — 0.4.1 / native 4006 — 2026-10-10 UTC

- Refined Windows visual tokens, hierarchy, selected-instance Play card,
  navigation, separate accounts and actual backend-task preparation feedback.
- Refined Android native surfaces/touch feedback and five-tab navigation;
  preserved Host/content views, improved Back/insets/landscape, removed automatic
  account-field focus and fixed the first device-code callback display.
- Retained simple Quest Home and controller behavior; added an original static
  twilight-valley environment, efficient fog/shimmer/particles and clearer panels.
- Added original ambient compositions/UI cues with async music playback,
  crossfades, quiet defaults, separate volume/mute, focus/lifecycle pause and
  future game handoff hooks. No Minecraft soundtrack redistributed.
- Preserved existing authentication protocols/configuration/storage/refresh;
  strengthened native ready/expiry guards, verified-profile confirmation and
  distinct safe entitlement/application/network/service error presentation.
- Built current Windows installer/portable, Android APK/AAB and true ARM64
  OpenXR Quest APK. Inspected actual package metadata/signatures, fixture/native
  local renders and source previews; added focused regression evidence.
- Preserved all 539 original paths and protected hosting/content/capability
  engines. Hardened source packaging exclusions and retained historical reports.

Live credentials/hardware acceptance and actual Android/Quest Minecraft gameplay
remain pending; see the current build report for explicit boundaries.

---

## Historical changes — retained for continuity

# Native bug-fix package — 0.4.0-native-dev5 / 4005 — 2026-10-10 UTC

- Built fresh Android and true ARM64 OpenXR Quest debug APKs with automatic public
  Microsoft Client ID, consumers authority and production API origin; inspected
  DEX configuration, package/version, signatures and native libraries.
- Simplified Quest Home/Account and real Device Code view; added one-page Back,
  operation hitbox gating, larger cursors and cross-controller/target debounce.
- Replaced obsolete-package fixed-version behavior with live Mojang + official
  Vivecraft usable-version filtering and Use Latest VR Compatible. No standalone
  version is falsely selected without an actual Minecraft/Quest game VR bridge.
- Preserved real service email/session login; separate SPUDZWARE Link and Microsoft
  Connect actions. Added safe Minecraft Services 403/AppID approval guidance.
- Fixed only the demonstrated shared Gradle input leak using exact copies of the
  existing three service adapters. Windows and Android hosting engine unchanged.
- 19 controller and 15 navigation/config/policy host checks passed; real provider
  Device Code request and official feed lookups passed. Hardware/full authenticated
  acceptance and actual mobile Minecraft gameplay remain pending. See PROGRESS.

---

## Historical checkpoint / prior evidence

# 0.4.0-native-dev4 source checkpoint — 2026-10-10 UTC

- Corrected Android/Quest SPUDZWARE account screens to existing /api/auth/login;
  reused encrypted service sessions for existing ServerPC clients. No /link page
  assumed; unavailable native website-link flow gated off, old source retained.
- Added masked Android form and Quest spatial controller keyboard/cancel cleanup.
- Added bounded public Mojang/Vivecraft metadata cache with labeled offline use;
  live stable Vivecraft version/loader selection and honest Quest runtime resolver.
- Preserved Windows, Microsoft ownership/auth, native hosting and Quest C++ input.
- 46 compiled focused policy checks and 10 changed-file syntax checks passed.
  Toolchains remain unavailable; no new packages or live/device acceptance claimed.

---

# 0.4.0-native-dev3 source checkpoint — 2026-10-10 UTC

- Added official public Microsoft Client ID defaults for Windows and native apps;
  build/development overrides and legitimate authentication chain remain.
- Reused existing secure SPUDZWARE account helpers for Quest and added spatial
  linking and read-only ServerPC route lists on both native apps.
- Added native Mojang release/Java metadata, Modrinth search/filter/dependency
  review and verified managed download/update/toggle/uninstall source.
- Added Quest spatial search keyboard, content review and list navigation.
- Modpack archives can be prepared; full import/game/runtime integration absent.
- Preserved Windows feature code, Quest C++ input/rendering and Android hosting.
- 15 focused policy checks and 40-file Java syntax parse passed. Native build
  blocked before compilation by missing Gradle/network/toolchains; Windows not
  built. Existing dev2 binaries retained and explicitly labeled older.

---

# Source handoff — 2026-10-09

Packaged the latest saved complete dev2 workspace, including unfinished Android,
Quest, shared code, all Windows systems, tests and documentation. Updated only
handoff/configuration documentation and added a safe public environment template.
No application code, tests, dependencies or build logic changed; no builds/tests
rerun. Existing packages remain unchanged. See PROGRESS.md for actual limitations
and NEXT CODEX SESSION — START HERE.

---

# Hosting / native UI continuation — 0.4.0-native-dev2

2026-10-09. Added Android foreground server supervision, pinned Android OpenJDK
runtime management, official Vanilla/experimental Paper server preparation,
SPUDZWARE-only encrypted linking and existing v1 outbound multi-player tunnel.
Added native Host creation/console/files/settings/players/backups/import/export,
resource checks, automatic backups and service/child world locks. These source
features compile; real Android/public-relay acceptance remains pending.

Replaced the native phone scaffold layout with branded adaptive icons/splash,
mobile cards/navigation/insets and separate service account controls. Existing
instance/touch-control/auth systems are retained. Native mods/directory/client
game integration still reports its limitations; no fake install or launch.

Fixed Quest trigger activation to capture a valid hover and activate once on
matching release, without stale focus fallback. Added shared dynamic hitboxes,
both-hand rays, feedback/haptics, confirmation/back/scrolling, spatial glass Home,
original procedural environment and comfort preferences. Physical headset
acceptance remains pending. Quest hosting remains hard-disabled.

Windows and shared Microsoft auth/config source are unchanged. Microsoft AppID
approval is externally pending per user. Central ServerPC port 25566 unchanged.
Built development Android APK/AAB/device-test APK and true ARM64 OpenXR Quest
APK. No publisher signing keys or Microsoft client secrets used or included.
17 hosting tests and 15 Quest interaction scenarios passed; no old large suites
or Windows builds repeated.

---

## Previous checkpoint history

# Changelog

## 0.4.0-native-dev1 — real Android/Quest build checkpoint (2026-10-09)

- Added separate Gradle 8.11.1 / AGP 8.9.2 native targets with actual packages
  `net.spudzware.launcher.mobile` and `net.spudzware.launcher.quest`.
- Added native direct Microsoft Device Code, full legitimate Xbox/XSTS/Minecraft
  entitlement/profile chain, Keystore encryption, cancellation/timeouts and refresh.
  Existing publisher variables are reused; no ServerPC proxy or client secret.
- Added Android account/device/instance UI and saved touch-layout editor.
- Added a real ARM64 OpenXR Quest stereo launcher, world-space auth panel and
  controller input. Quest Local Hosting is hard-denied in platform logic.
- Built debug Android APK/AAB and distinct Quest APK; signatures inspected.
  All 22 focused native tests passed. Existing 139 Windows native / 38 UI checks
  and all Windows application/build code are preserved without rerunning them.
- Recorded limitations: no mobile Minecraft JVM/game launch, Android server/
  tunnel, native SPUDZWARE linking or certified Quest Minecraft VR yet. Live login
  and device/headset execution remain untested; packages are development builds.

## 0.4.0 delivery — current source and Windows packages (2026-10-09)

- Packaged the complete existing workspace and documentation; retained all 350 inherited paths. No launcher implementation, dependency lock, build script or embedded publisher-guide changes.
- Reused the verified Microsoft Phase 1 Windows x64 installer and matching runnable app from the exact supplied source. Both are unsigned development packages; no updater signature is available and runtime signature requirements remain enabled.
- Confirmed the current Device Code handler already accepts provider-returned `https://www.microsoft.com/link`; the UI displays and opens the returned verification URI. No authentication rewrite or live-login claim.
- Attempted one locked Tauri Android build: Cargo is unavailable. The native Android project, MSAL/Keystore adapters, Minecraft runtime and hosting service are also absent. Quest preflight found no native VR project/build entrypoint. No APK/AAB was produced or represented as working.
- Added platform build blockers, acceptance plans, architecture boundaries, build/test report and exact packaging delta. Existing 139 native / 38 UI test results remain unchanged and were not rerun.

## 0.4.0 Task 3 — publisher documentation checkpoint (2026-10-09)

- Finalized the Microsoft publisher action checklist: actual public Application Client ID, consumer audience/authority, Mobile/Desktop `http://localhost`, enabled public client flow, development override, existing signed production build helper and live Windows acceptance.
- Recorded Tasks 1/2 as already complete for the Windows source work and carried forward the 139 native / 38 UI passing checks without rerunning them. Existing test logs and reports remain unchanged.
- Updated progress and exact document-change records; saved the current source/documentation checkpoint. Application source, build scripts, dependencies and existing Windows features are unchanged in this continuation.
- No new installer or APK was built. Publisher registration, live Windows acceptance and native Android/Quest authentication remain pending; large platform work was deferred at the requested Task 3 stopping point.

## 0.4.0 checkpoint — Microsoft setup and ownership protection (2026-10-09)

- Added Settings → Advanced → Microsoft Authentication Setup with status, explicit development override, matching consumer audience, publisher guide, cancellable configuration test, secure-storage probe and safe diagnostics.
- Publisher configuration remains build-time public metadata; disabled development IDs do not override it. Normal configured releases need no player Client ID input. Legacy saved registrations and account data remain readable.
- Aligned browser PKCE with the Mobile/Desktop `http://localhost` registration and root ephemeral loopback callback.
- Device Code displays Microsoft's returned verification URI, code and countdown; preserves provider timing; increases slow_down intervals; separates expiration/decline errors; supports new code generation; and clears pending native grants on cancellation or expiration.
- Recorded Browser/Device Code account methods and added UUID, connected/reauthentication status and sign-out controls. Retained registration-aware refresh and OS-only token storage.
- Required verified account credentials before Minecraft client downloads; rejected unrelated entitlements and invalid Java profiles; added safe Xbox/XSTS error mapping.
- Added focused native and interface regression tests. Current evidence is in MICROSOFT_AUTH_TESTS.md and tests/microsoft-phase1-results.json.
- Android/Quest auth adapters and applications remain pending. No new Windows binary or Android/Quest package is represented by this source checkpoint. Existing Windows product version, updater, loaders, mods/packs, VR, SPUDZWARE services and Local Hosting implementation remain in place.

## 0.4.0 follow-up — Microsoft authentication and signed updater

- Preserved the latest Accounts navigation and selected-instance fixes; all original 0.4.0 source paths remain.
- Added public publisher Application ID/audience defaults with saved overrides, strict consumers/common selection, sanitized bounded responses and registration-aware refresh-token rotation. Browser PKCE and device-code fallback retain Microsoft/Xbox/XSTS/Minecraft ownership verification.
- Added bounded serialized OS-keyring access, a protected credential commit and rollback of unaccepted late writes; revoked grants show Reauthentication Required. No token or Microsoft secret is stored in files.
- Compiled the supplied updater public key and enabled mandatory signed-version enforcement. Preserved the exact Stable Windows endpoint; 404/no release and offline checks leave the launcher usable.
- Added cancellable signed downloads, verification status, prepared-update expiry, separate explicit installation and Stop Hosting & Install / Install Later / Cancel. Native guards protect Minecraft, tasks and hosted worlds.
- Added publisher-only signing/version/manifest helpers and current Microsoft/update guides. The private signing key remains outside the source; ServerPC and port 25566 are unchanged.
- Current verification and rebuilt manual-bootstrap package evidence are recorded in AUTH_UPDATER_VERIFICATION.md. Future OTA releases must be signed on the publisher PC.

## 0.4.0 — Secure SPUDZWARE linking, recovery, loaders and uploaded packs

- Added recommended website-approved SPUDZWARE device linking and retained email/password sign-in. Link secrets stay in Rust; approved sessions use the existing OS credential store.
- Added capability-gated, six-digit password recovery with native-only, short-lived reset grants, confirmation, bounded attempts, cancellation and single-use submission. Google account links and Microsoft authentication remain separate.
- Added official, Minecraft-specific Forge and NeoForge releases and installation processors alongside Vanilla, Fabric and Quilt. Downloads, generated profiles, Java selection, tasks and cancellation reuse the existing native services.
- Added inspected mod-JAR uploads, Forge/NeoForge TOML metadata, side-aware dependency checks, duplicate detection, SHA-256-bound reviews and pre-import snapshots with rollback.
- Added general ZIP, Modrinth and CurseForge-style pack reviews, safe staging, exact missing-reference diagnostics, deliberate compatibility choices, imported-pack updates with ownership inventories and backups, and permission-reviewed ZIP exports. Provider-reference exports remain available.
- Added controlled Vanilla, Fabric, Quilt, Forge and NeoForge Local Hosting preparation and uploaded server-pack creation. Uploaded installers, command files and start scripts never become launcher process entry points. Original Paper hosting and tunnel supervision are retained.
- Built a new 0.4.0 Windows x64 NSIS installer and matching standalone application. Verification and remaining acceptance checks are recorded in V0.4_VERIFICATION.md.
- Kept the product identity, data directory, existing Microsoft authentication and updater modules. The central ServerPC Minecraft port 25566 remains unchanged; no backend deployment or network configuration was performed.

## 0.3.0 — System-browser Microsoft login and Local Hosting completion

- Added recommended Microsoft system-browser authorization-code sign-in with PKCE S256, independent secure state, a strictly loopback callback, bounded response parsing, and explicit deadlines. Kept device-code authentication as an accessible fallback on the existing Accounts page.
- Added scoped authentication cancellation, cancel-before-switch behavior, listener/socket cleanup, retry controls, real sign-in stages, and backward-compatible Reauthentication Required metadata for revoked refresh grants. Reused the legitimate Xbox/Minecraft entitlement and profile chain and OS credential store.
- Removed Minecraft tokens from OS process arguments. A small, source-included Java 8-compatible bootstrap receives the token over private stdin and invokes the existing Mojang/Fabric/Quilt entry point without changing game files.
- Extended credential redaction for OAuth, Xbox, XSTS, Minecraft, SPUDZWARE and tunnel values. Rejected Windows reparse-point paths as well as symbolic links.
- Retained the existing Paper server supervisor, separate SPUDZWARE account, typed ServerPC APIs, EULA gate, physical-RAM limits, reconnect logic, remote commands, actual telemetry, multiplexed binary tunnel, bounded queues, and prior preparation/socket-generation fixes.
- Added isolated mods and backups folders, an absolute tunnel welcome/authentication deadline, settings statistics, and current/recent task steps in Local Hosting. The validated ServerPC WSS response supplies the route; it is not replaced by a hardcoded relay port or path.
- Added Minimize to Tray and tray restore/Exit controls using the existing guarded close and graceful server-save behavior. Navigation and hiding the window retain Rust ownership of hosting.
- Bumped application and package versions to 0.3.0 and prepared a newly built Windows x64 NSIS installer. The old release packaging scripts and historical reports remain in the complete source for reference.
- Preserved the official Tauri updater implementation and signature verification. Installation remains disabled until the publisher supplies its real public signing key and signed update artifacts.
- Added focused PKCE/cancellation/redaction/token-pipe tests and a React authentication fixture. Current validation and acceptance limits are recorded in V0.3_VERIFICATION.md.
- Did not modify the central ServerPC Minecraft service or its port 25566. Local Hosting remains separate, outbound-only infrastructure.

## 0.2.0 — Stability, local hosting, and signed-update integration

- Retained the original ten pages, visual design, data schema, Minecraft account rules, and existing feature actions.
- Replaced fatal local initialization with visible startup stages, Retry, session-only launcher Safe Mode, previous-session recovery, and isolated handling of damaged database records. Damaged settings and worlds are preserved rather than silently reset.
- Added frontend and backend panic containment, a visible missing-interface recovery screen, early desktop-runtime diagnostics, redacted rotating logs, bounded crash reports, task history, and diagnostic export.
- Added real operation stages, bounded Java inspection, connection/verification/retry download states, cancellation cleanup, and task-aware window closing. Failed world backups retain the original files.
- Added Saved Servers / Local Hosting tabs and a separate SPUDZWARE email account with OS-keyring-only sessions. Microsoft/Minecraft account storage remains separate.
- Added typed ServerPC V1.22.8 capabilities, server management, status, scoped agent credentials, and command dispatch on the exact HTTPS API origin. Mutating HTTP requests do not automatically retry.
- Added isolated Paper servers, official SHA-256-verified downloads, compatible managed Java, explicit local EULA acceptance, physical-RAM admission checks, authoritative settings, and loopback-only Java listeners.
- Added Rust-owned Java and protocol-1 WebSocket agents, real command results and telemetry, fresh credentials on reconnect, bounded multiplexed player sockets, per-player cleanup, graceful world saving, verified process recovery, and Stop Hosting & Exit.
- Fixed cancellation during server preparation leaving Installing stuck: aborted preparation releases capacity and shows a retryable error while preserving owned Java processes. Fixed delayed socket completions closing a replacement connection with the same wire ID; cleanup now checks the internal socket generation.
- Connected the existing official Tauri updater to the Stable Windows metadata endpoint with strict artifact-origin/path checks, real progress, cancellation, and a game/hosting/task installation guard. Installation remains disabled until the publisher supplies a real public signing key and signed release.
- Added reproducible Rust, frontend-fault, hosting-interface, and unchanged-ServerPC contract checks, plus a real Paper artifact probe. Verification results and outstanding acceptance checks are documented in V0.2_STABILITY_REPORT.md.
- Preserved the supplied 0.1.0 installer byte for byte. The Windows update package supplies the new 0.2.0 executable and a checksum-checked manual replacement script with an executable backup; the installer was not rebuilt.

## 0.1.0 — Development release

- Added the original SPUDZWARE charcoal/violet desktop interface and original SVG world artwork.
- Added Rust-backed Minecraft installation, isolated instances, official Fabric/Quilt profiles, Java management, OAuth/OS credential integration, real process launching, logs, and playtime.
- Added Modrinth discovery, reviewed dependency plans, compatible update previews, file toggles/import/removal, pack import/export, snapshots, backups, worlds, screenshots, saved servers, and storage.
- Added live Vivecraft release discovery, dedicated Fabric PCVR installation, SteamVR detection/start, supported VR configuration, and prelaunch checks.
- Added path, archive, hash, argument, version predicate, nested-JAR, database migration, and backup tests.
- Guarded window closing and instance mutation while Minecraft or background work is active.
- Kept unverified loader installers and unconfigured signed updates clearly unavailable.

- Made instance metadata writes transactional with database rejection recovery, and made snapshot restoration preserve safe-mode state.
- Added mod post-install scanning with snapshot rollback, conflicting-loader rejection, safe-mode restore preflight, and screenshot mutation locking.
- Preserved unsaved settings across background refreshes and made duplication cancellation explicit.
- Verified 15 core tests, nine interface checks, nine live service checks, a native desktop window, and the Windows NSIS archive.

## 0.4.0 — Microsoft configuration readiness patch (source-only)

- Added opt-in publisher build-time Microsoft Client ID fallback for new and pre-existing installations; explicit locally saved IDs take precedence.
- Added clear missing-ID messaging in the sign-in modal before a failed OAuth request is attempted.
- Added Windows PowerShell build helper and Microsoft setup/acceptance instructions.
- No changes to Local Hosting, loaders/modpacks, VR, auto-update signing, server port 25566, or SPUDZWARE account linking.
- Live Microsoft login still needs a real app registration and appropriate Minecraft API access; no Windows installer was built in this environment.
