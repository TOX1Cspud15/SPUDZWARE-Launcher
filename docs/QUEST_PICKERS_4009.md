# SPUDZWARE native 4009 — focused version / loader / compatibility fix

2026-10-10 UTC. VersionCode **4009**, versionName **0.4.4-picker-dev9**.
Continued the exact saved CURRENT COMPLETE SOURCE native 4008. The temporary
workspace had no project files or running build/test; the latest saved source
and APKs were materialized, checksum-verified, and extracted without overwriting
any files. No re-clone, older checkpoint, Windows rebuild, auth rewrite, hosting
rewrite, world replacement, or music replacement.

**The picker/selection fixes are implemented and tested. Actual standalone
Minecraft VR is still incomplete. No production profile is VERIFIED, and this
APK does not start Minecraft.** Missing game renderer/native bridge/handoff are
engineering work; lack of a headset is not the only blocker.

## What changed and why

4008 accepted only Fabric in its Quest manifest parser and unconditionally wrote
that loader when selecting a recipe. Its creation page displayed Fabric without
another loader choice. The picker was buried in Details and official pending
releases appeared before available experimental candidates. Fallback looked
only at the selected instance, and an official-feed exception prevented the
selection callback from considering saved recipes.

4009 makes Change Version and Change Loader visible on the selected-instance
card. The card still shows name, Minecraft version, loader, managed mod count,
Quest runtime, account state, compatibility and independent version/loader
modes. Play remains the large primary action. Unsupported or mismatched
combinations have no enabled Play hitbox.

The version panel offers Latest VR Compatible and manual candidates. Available
candidates appear first; the newest official release and all other official
releases stay visible with honest statuses. The app continues using Mojang's
live/cache-backed manifest, not a compiled release list. Offline refresh keeps
existing candidate choices and complete verified recipes available. The auto
button is disabled with an explanation when no verified stack exists.

The loader panel displays Fabric, Vanilla, Forge, NeoForge and Quilt, marking
unsupported choices clearly disabled. Available options come from complete
per-version/per-loader recipe records, not a blanket Fabric assumption or a
claim that every loader works. Creation now requires an explicit loader choice
unless the user chose an entire automatic VERIFIED profile. Use Recommended
and Choose Another Loader are visible; Continue is disabled until a choice.

A manual version change preserves a compatible current loader. If that loader
has no recipe for the requested version, a Loader Change Required page shows
the current and recommended loader and asks for Use / Choose Loader. It does
not rewrite NeoForge into Fabric silently. Different version/loader pairs use
new UUIDs and empty mod sets, retaining the original worlds/configuration/mods.
Unchanged combinations retain their UUID. Explicit choices persist in native
instance metadata and survive reopening. Mod/modpack filters and final review
identity checks continue following the selected UUID/version/loader.

The shared compatibility manifest now accepts distinct full recipes for multiple
loaders of one Minecraft version and PENDING profiles, while still requiring
complete acceptance records for VERIFIED. An unavailable/broken recommendation
cannot hide another available recipe. Latest selects the newest VERIFIED using
official ordering, retains newer validated recipes if a feed is incomplete,
and never chooses EXPERIMENTAL/PENDING/BROKEN/UNSUPPORTED automatically.

A global private recipe cache and each instance's knownGoodStack preserve the
full validated stack: version, loader/version, Java, renderer, OpenXR, Quest
Vivecraft, dependencies, natives, checksums and validation. The cache is optional
when the same full recipe is already saved in instance metadata. A corrupt cache
does not hide those recipes or block switching. Synthetic acceptance records
exercise this behavior; they are not production support claims.

Android has Home Change Version and Change Loader controls and native dialogs.
Regular Android instances offer all five as **PROFILE ONLY**, with gameplay
runtime unverified. Changing a pair asks to create/select a separate instance;
manual NeoForge persists and is not replaced with Fabric. Quest filtering is
applied only when that instance has VR mode enabled. This does not assert that
all five loaders can currently launch Minecraft on Android.

Pre-Play and preparation checks use the selected loader name dynamically,
reject version/loader/recipe mismatches, and refuse unsupported preparation
backends before downloading. The existing actual preparation backend remains
Fabric only; the model's ability to represent future loader recipes does not
certify a missing loader runtime.

## Current real compatibility and game limits

| Minecraft | Quest loader | Status | Automatic / game launch |
| --- | --- | --- | --- |
| 1.21.10 | Fabric 0.19.5 | EXPERIMENTAL; recommended candidate loader | No / no |
| 1.21.8 | Fabric 0.19.5 | EXPERIMENTAL; recommended candidate loader | No / no |
| Both candidates | Vanilla, Forge, NeoForge, Quilt | UNSUPPORTED Quest recipe; disabled | No / no |
| Official 26.3 and other releases without a recipe | No validated Quest loader | SUPPORT PENDING | No / no |

Official upstream observation: 2026-10-10 18:46:45 UTC, release **26.3**,
snapshot **26.4-snapshot-3**. The current QuestCraftPlusPlus/VivecraftMod release
metadata confirms the exact retained OpenXR artifact digests. No newer recipe
is inferred to be working from an upstream release name alone.

The assembled candidate recipe remains Mojang files/assets + Android OpenJDK
**21.0.3 ARM64** + Fabric **0.19.5** + Quest OpenXR Vivecraft **1.21.10-1.3.4**
or **1.21.8-1.3.4** + Fabric API and optional Sodium. All existing pinned
component hashes are retained. Normal desktop Vivecraft installers, SteamVR,
and desktop-only LWJGL natives are not used in automated Quest preparation.

Launcher renderer: **GLES3**. Launcher OpenXR: Khronos Android loader **1.1.53**.
Minecraft mobile renderer, JVM/ART/Android-native LWJGL interop, game handoff
and return remain **not integrated**. Actual Minecraft startup and in-game
Quest controls are **NOT WORKING / NOT RUN**. There are **no VERIFIED production
Minecraft versions and no real validated fallback** to select. This focused fix
cannot truthfully enable Play by relabeling an incomplete profile.

## Preservation and validation

All **844 prior source paths** are retained. Only the intended picker/shared
policy files and current docs/evidence change. Completed Windows code, native
C++ world/input code, original music/QuestAudio, Microsoft authentication/vault,
production configuration and Android hosting code remain byte-identical.
Quest hosting remains disabled; Android hosting remains enabled. Public client
bc47c2df-bfa1-4ae4-8968-51e5a424ac21, consumers/personal accounts, production
https://api.spudzware.net and central service port 25566 are unchanged. No client
secret, borrowed launcher ID, ownership bypass, or new auth flow.

**122 native checks pass**: 78 shared, 30 Android, 14 Quest. Tests cover real
Canvas/native dialogs/controller dispatch, visibility and disabled hitboxes,
explicit loader creation/confirmation, version+loader persistence/isolation,
manual selection across reopening, recipe matching, pending/broken releases,
missing official feeds, a corrupt global cache and retained full fallbacks.
**19 C++ controller scenarios pass.** The deterministic block world checks pass
with the original **7,398 triangles**. The meaningful extra edge cases required
focused follow-up tests; no desktop suite or Windows build was rerun.

Current screenshots are actual production Canvas/native View renders with
controlled instance/metadata data. Synthetic 99.9 and synthetic VERIFIED records
are explicitly test-only. Captures are not headset/phone/Minecraft screenshots.
No physical device, real owning-account startup, Minecraft rendering, FPS,
in-game controller, or audio listening acceptance was performed.

Both APKs built in **one final Gradle invocation**, bounded to 240 seconds,
completed in **23 seconds**. Unchanged native libraries were reused from the
checksum-verified 4008 APKs with a temporary build-only import, avoiding an NDK
rebuild. The source retains its normal NDK/CMake build configuration. Package,
version, signature, production DEX configuration, central recipe asset, CRC,
ARM64 ABI, hosting flags and music were inspected. **Every native library in
both APKs is byte-identical to 4008.**

**Signing limitation:** the original debug private key was absent from this
session. These APKs use a newly generated debug certificate, which differs from
4008. They are signed and valid, but an in-place update over 4008 requires the
original signing key. Preserve existing installations/data; this report does
not recommend uninstalling them. No private signing key is packaged.

## The 18 requested final facts

1. Pending appeared because the selected official version had no complete Quest recipe and no production VERIFIED fallback exists. Selected-instance-only retention/feed-failure handling also prevented general fallback recovery; those policy issues are fixed.
2. Latest VR Compatible currently selects **none** in production. When a full VERIFIED recipe exists, it selects/retains the newest verified version+loader stack; synthetic scenarios pass.
3. Manual picker shows 1.21.10 and 1.21.8 EXPERIMENTAL candidates plus all current official releases, including latest 26.3 marked pending.
4. UUID selection and versionMode=MANUAL are persisted atomically; different combinations preserve the old instance in separate directories.
5. Fabric appeared automatically because 4008's parser and selection code only accepted/wrote Fabric and creation had no loader choice.
6. Fabric was incorrectly forced by that flow. It is now an explicit recommended experimental candidate, with other loader options and reasons visible.
7. No VERIFIED version/loader matrix exists yet. For the two EXPERIMENTAL versions, Fabric is the only selectable candidate; the other four are unsupported for Quest.
8. Fabric is recommended for the current Quest candidates, with EXPERIMENTAL status clearly shown.
9. Manual loader selection persists; no restart/feed refresh silently restores Fabric. Android manual NeoForge persistence and Quest explicit choice/legacy preservation are tested.
10. Version changes recalculate the loader matrix, preserve a valid choice, or show Loader Change Required. Old worlds/mods are preserved.
11. Candidate VR runtime is standalone Quest OpenXR plus Quest Vivecraft; the actual game bridge is incomplete.
12. Launcher uses GLES3; actual Minecraft mobile renderer is not integrated.
13. Candidate game Java is pinned Android OpenJDK 21.0.3 ARM64, not a desktop JVM. It has not executed Minecraft here.
14. QuestCraftPlusPlus/VivecraftMod OpenXR 1.21.10-1.3.4 / 1.21.8-1.3.4 components, not a desktop installer.
15. Actual Play/game startup is **no**. No complete VERIFIED production pair exists; policy/UI tests cannot certify gameplay.
16. Quest APK: deliverables/native-4009/SPUDZWARE-Quest-debug.apk.
17. Android APK: deliverables/native-4009/SPUDZWARE-Android-debug.apk.
18. Complete source: deliverables/native-4009/SPUDZWARE-Launcher-CURRENT-COMPLETE-SOURCE.zip.

## Build fingerprints

- SPUDZWARE-Android-debug.apk: 3340930 bytes; SHA-256 `b6a9962feed84bf71bba062dbd3aa4a8a26af90b7f29cdaed668e3bf41ff3074`; debug certificate `ea8d12461cbbd6a7844ee150fab93b40ad0031f1a7147788627db50c1b54e611`.
- SPUDZWARE-Quest-debug.apk: 14253324 bytes; SHA-256 `d27525ded24b82a4be6672197ef5ff12a7a1a073949292384aa7c0ae4733a097`; debug certificate `ea8d12461cbbd6a7844ee150fab93b40ad0031f1a7147788627db50c1b54e611`.

Review ZIP includes the report, current labeled renders, current test/verification summaries and upstream metadata evidence. SHA256SUMS covers every final deliverable. Complete source means all current project source, including preserved Windows; gameplay integration remains incomplete. Evidence: tests/quest-picker-4009/.
