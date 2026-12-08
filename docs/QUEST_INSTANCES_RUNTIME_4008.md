# SPUDZWARE native 4008 — focused Quest/Android update

2026-10-10 UTC. VersionCode **4008**, versionName **0.4.3-quest-dev8**.
Continued the exact native 4007 workspace. There was no running build/test to
stop. No Git metadata was supplied, so preservation uses the 738-file source
inventory. Windows stays 0.4.1; no Windows rebuild or authentication/hosting
rewrite. The 4007 deliverables and historical evidence remain intact.

**Task 4 (focused tests/build/inspection) and artifact preparation are complete.
The new standalone Minecraft VR goal remains PARTIAL: this APK does not start
Minecraft.** It must not be represented as a working Quest game release.

## Current status

| Requested area | Result | Evidence and limit |
| --- | --- | --- |
| Quest Home | PASS | Production Canvas renders the selected instance, large Play and simple actions. Opens Home directly; no headset startup claim. |
| Selected instance card | PASS | Name, Minecraft version, loader, managed mod count, VR compatibility, account state and Change Instance are visible. |
| Quest Instances page | PASS | Large cards, selected marker, selection and five-step creation dispatch tested. |
| Multiple Quest instances | PASS | UUID selection persists; separate mods, VR settings and game directories survive reopening. |
| Multiple installed game versions | PARTIAL | Profiles and isolated directories coexist; two actual Minecraft installations/game launches were not run. |
| Manual version selection | PASS | 1.21.10 / 1.21.8 experimental candidates selectable; MANUAL persisted. Other official releases cannot silently replace them. |
| Latest VR Compatible | PARTIAL | Only VERIFIED stacks qualify. Policy tests pass; no production stack is VERIFIED yet. |
| Known-good fallback | PARTIAL | Synthetic new release / broken update / missing feed tests retain the previous VERIFIED recipe. No real validated fallback exists yet. |
| Standalone Quest runtime | PARTIAL | Managed Java, Mojang files/assets, Fabric, Quest Vivecraft and mod preparation implemented. Mobile renderer, Android-native LWJGL/JVM/ART bridge and handoff are missing; Play cannot start Minecraft. |
| Desktop Vivecraft removed | YES | Removed from the automated Quest runtime selection/install path. The recipe pins the Quest OpenXR build. Historical desktop metadata utilities remain in shared source. |
| OpenXR integration | PARTIAL | Existing ARM64 standalone launcher loader/session/stereo/input preserved. Minecraft OpenXR provider is researched/pinned but game integration is incomplete. |
| Launcher controllers | PARTIAL | 19 C++ scenarios and current Java Canvas action/navigation checks pass. Physical controllers not attached. |
| Minecraft controllers | FAIL | No Minecraft JVM/renderer handoff runs; real movement, turning, jump, inventory, hotbar, break/place/use and pause are not accepted in this app. |
| Block-world background | PASS | Original 7,398-triangle world/shader preserved byte-for-byte; current source preview rendered. |
| Quest music | PARTIAL | Original tracks, crossfade/focus/volume/mute/handoff hooks and APK audio hashes preserved. Headset listening/game handoff not run. |
| Quest mod/modpack images | PASS | Actual Quest Canvas renders cached public icon/banner metadata with fallback. Controlled public replay, not a headset capture. |
| Android mod/modpack images | PASS | Existing native artwork/render/cache tests pass; provider images retained. |
| Android instances | PASS | Persistent selected name/version/loader/mod count, Play and Change instance; selected page marker tested. |

## Selected instance, versions and isolation

Quest Home has a selected-instance card and one clickable overall status:
EVERYTHING READY, SETTING UP, ACTION NEEDED or OFFLINE. Ready requires every
account/ownership, service, files, Java, loader, renderer, VR and mods check.
Technical checks and Prepare/Repair/Change Version live in Details. Play with
an unverified account opens Microsoft verification; missing game components
remain blocked and do not fade the menu or imply game startup.

Change Instance opens the large-card Instances page. Create follows Name →
Version → Fabric → Quest OpenXR → optional recommended performance mods.
The stack is resolved from shared/src/main/assets/quest-vr-profiles.json.
Manual version choices persist. A different version creates a separate instance,
retaining the old one, its files, mods and settings. Metadata refresh cannot
automatically rewrite a MANUAL instance. Per-instance turn/snap/vignette and
performance settings persist separately; launcher display/audio preferences
remain global. Download reviews snapshot UUID/version/loader, and reject a
changed selection or recipe. Filters follow the selected instance.

The official Mojang manifest is dynamic, including current releases that have
no Quest stack. A new official release receives SUPPORT PENDING. The resolver
uses official release order, accepts only VERIFIED for automatic mode, keeps
an immutable knownGoodStack when available, and retains it on missing/changed
feeds. Synthetic acceptance records test this policy; they do not certify a
real game. Production VERIFIED versions: **none**. EXPERIMENTAL recipe
candidates: **1.21.10 and 1.21.8**. Latest official **26.3**, snapshot
**26.4-snapshot-3**, observed 2026-10-10 08:58:59 UTC; 26.3 Quest support is
pending. All other official versions without a profile are shown as pending.

## Standalone runtime work and remaining blocker

The assembler uses bounded public requests, pinned artifact hashes, atomic
managed downloads, UUID-isolated runtime/game directories, ARM64 ELF checks,
Java archive integrity and version checks, Fabric profile/library checksums,
Minecraft client/libraries/assets, and Quest OpenXR Vivecraft plus required
Fabric API and optional Sodium. Standard desktop LWJGL/JNA natives are not
installed as Android substitutes; their replacement requirements are recorded.
Only missing/corrupt managed Java files are repaired. Worlds, screenshots,
configs and unrelated mods are never cleared. Full preparation is bounded to
five minutes and can be resumed; pre-Play file validation has an eight-second
budget and uses previously verified private-file size/mtime receipts, rehashing
changed files. Interrupted preparation keeps successfully verified components.

Actual selected Java artifact: **Android OpenJDK 21.0.3 ARM64**. The upstream
JRE-21.zip was downloaded on the host, fully CRC/SHA-256 checked, and its JVM
inspected: ARM64 ELF and Bionic libc.so/libdl.so/libm.so dependencies. The generic
upstream release file describes Java 22; it is deliberately not used as the
identity of the separately inspected Java 21 archive. The JRE is downloaded
on device after ownership verification; it is not bundled in the APK/source.
No Java/Minecraft runtime execution on a Quest was verified.

Fabric recipe: **0.19.5**, exact per-version profile and library hashes pinned.
Quest component: QuestCraftPlusPlus/VivecraftMod OpenXR **1.21.10-1.3.4**
(and the 1.21.8 experimental counterpart), not the normal desktop Modrinth
Vivecraft installer. The 1.21.10 artifact SHA matches GitHub's published digest;
its Fabric identity and Mobile/OpenXR provider classes were inspected. The
provider uses Android OpenXR loader/activity/VM interop, GLES binding, stereo,
poses and Vivecraft action bindings. None of those in-game features were
executed by this launcher.

**Actual Minecraft renderer: not integrated. Actual game JVM/ART and Android
LWJGL bridge: not integrated. Actual game handoff/return: not implemented.**
The existing launcher uses GLES3 and Khronos OpenXR Android loader 1.1.53;
launcher rays are not Minecraft controls. A downloaded JRE/mod jar cannot fill
these gaps. Both profiles are explicitly incomplete and EXPERIMENTAL.

Primary source study: [Pojlib](https://github.com/QuestCraftPlusPlus/Pojlib),
[Quest Vivecraft](https://github.com/QuestCraftPlusPlus/VivecraftMod),
[QCXR wrapper](https://github.com/QuestCraftPlusPlus/QCXR-XR-Wrapper),
[Android JRE builds](https://github.com/QuestCraftPlusPlus/android-openjdk-build-multiarch).
Pojlib/wrapper and Vivecraft identify LGPL-3.0; downloaded JRE legal notices
are preserved. Pojlib's current README identifies its default LightThinWrapper
as PolyForm Shield, and its linked renderer/license pages returned 404. That
renderer and Unity wrapper binaries were not copied. No branding/artwork or
Minecraft game binary is redistributed. Research source/licenses are retained
with attribution; see native/THIRD_PARTY_NOTICES.md. A legitimate compatible
mobile graphics implementation still needs integration and headset acceptance.

## Services, authentication and protected work

Production defaults remain https://api.spudzware.net, public Microsoft client
bc47c2df-bfa1-4ae4-8968-51e5a424ac21 and consumers/personal accounts. No secret,
borrowed ID, tenant substitution, ownership bypass or normal-user manual setup.
Microsoft → Xbox → XSTS → Minecraft Services → Java entitlement/profile and
secure storage/refresh are unchanged. Quest Device Code and Android's existing
Device Code fallback remain; Android browser PKCE is still not configured.
The AppID approval request is submitted according to the user; its external
approval/full owning-account result was not verified here.

Live read-only API probe: **401 SIGN_IN_REQUIRED**, expected for an
unauthenticated request, not proof of service/account readiness. /link still
returns **404**; the app retains the real native SPUDZWARE sign-in form instead
of inventing a website-link flow. Existing reconnect/backoff/offline handling
remains. Quest hosting is hard false; Android hosting stays true and includes
the exact preserved ARM64/x86_64 runner. Central service port 25566 is unchanged.

## Validation and deliverables

**95 unique native checks pass**: 61 shared policy/auth/account/metadata checks,
27 Android hosting/UI/artwork checks, 7 Quest production Canvas/action checks.
**19 C++ controller scenarios pass.** Actual source world plus transparent Quest
Canvas was rendered locally; native Android/Quest artwork and Home/Instances/
Version/Create/Details captures are included. Fixtures are labeled and are not
live account, physical phone/headset, FPS/audio or Minecraft captures. adb found
no attached device. No desktop suite or platform rebuild was repeated.

Both APKs assembled in one final Gradle invocation, under a 240-second timeout
(completed in 19 seconds). Actual manifest version/package, v2 debug signature,
production DEX configuration, central profile asset, CRC, ARM64 OpenXR libraries,
hosting presence/absence and audio/source equality pass. Every existing native
library in both APKs is byte-identical to 4007. Both use the **same debug signing
certificate as 4007**; 4006 used a different key. No private key is distributed.

- SPUDZWARE-Android-debug.apk: 3332654 bytes; SHA-256 `0ab04019132508ec101114171a869441dff76b5d8989071df945dc12ba85fb3c`.

- SPUDZWARE-Quest-debug.apk: 14253092 bytes; SHA-256 `09762b4d1836e21544db882cbdbe23c4df1ab0acd065fc0d3e79f19b27ea6c5e`.

The CURRENT COMPLETE SOURCE ZIP contains all current project source, preserved
Windows code, tests, original assets and evidence; it means complete source,
not complete gameplay support. Review ZIP contains current labeled captures and
verification summaries. Separate SHA256SUMS covers all final deliverables.
Evidence: tests/quest-runtime-4008/. Earlier failed compilation attempts are
retained as diagnostics; results-final.json and final XML counts identify passes.

## The 22 requested final facts

1. Selected area: name/version/loader/mod count/VR and account status with Change Instance.
2. Instances: large selectable cards plus a five-step creation flow.
3. Versions coexist: separate UUID metadata, runtime/game/mod/config directories; actual two-game installation not run.
4. Manual: Details → Change Version → select an experimental supported candidate; MANUAL persists.
5. Latest VR: only newest VERIFIED in official order; currently none.
6. Known-good: retained recipe survives new/pending/broken releases; synthetic policy tested, real validated fallback absent.
7. Desktop Vivecraft: automated Quest recipe uses the Quest OpenXR build; no desktop installer/SteamVR requirement.
8. Actual assembled recipe: Mojang files, Android Java, Fabric, Quest Vivecraft, Fabric API/optional Sodium; renderer/native bridge/handoff incomplete.
9. Renderer: launcher GLES3; Minecraft mobile renderer missing.
10. Java: pinned Android OpenJDK 21.0.3 ARM64; host binary/archive inspected, Quest execution not run.
11. OpenXR: launcher Khronos Android 1.1.53; game recipe Mobile/OpenXR provider requires interop integration.
12. Vivecraft: Quest OpenXR 1.21.10-1.3.4 / 1.21.8-1.3.4 experimental components.
13. VERIFIED versions: none.
14. EXPERIMENTAL candidates: 1.21.10 and 1.21.8.
15. Official pending: current 26.3 and every listed release without a Quest profile.
16. Actual Minecraft VR startup: no.
17. Actual in-game controller acceptance: no.
18. World: original grass/dirt terraces, cuboid trees/mountains/clouds, lake/bridge/cave, pixel grain and twilight fog preserved.
19. Artwork: real metadata icons/banners rendered on Android/Quest; original fallback/retry preserved.
20. Quest build: deliverables/native-4008/SPUDZWARE-Quest-debug.apk.
21. Android build: deliverables/native-4008/SPUDZWARE-Android-debug.apk.
22. Source: deliverables/native-4008/SPUDZWARE-Launcher-CURRENT-COMPLETE-SOURCE.zip.
