# Android phone and Quest loader preparation

This work preserves separate working source baselines: Quest4092 at c78c44e and
phone4029 at6f0a27e. The desktop app is outside scope. No device writes, account,
world, instance, mod, RAM or diagnostic-setting changes are authorized here.

## Actual changes

- Fabric/Quilt retain the publisher's minimum Java requirement, even when the
  inheritance profile omits javaVersion. Minecraft's Java floor still applies.
- Library downloads accept the strongest valid publisher-supplied inline hash,
  retaining recipe pins and existing sidecar fallback. Invalid hashes fail.
- Quest's exact reviewed-recipe admission supports actual Quilt/FML entrypoints
  and bridge identities. It does not relabel a Fabric mod as Forge/NeoForge.
- A different loader on baseline Minecraft1.21.11 now uses exact-recipe consent
  instead of incorrectly entering the fixed Fabric0.19.5 baseline gate.
- Quest bundles18 additional experimental recipes:15 Quilt and3 native NeoForge.
  Two existing Quilt recipes gain missing identity fields only, with their
  original binary/profile pins preserved. All21 Fabric recipes are unchanged.
- The bounded bundled Quest catalogue reader admits4MiB instead of1MiB because
  the51-profile file is approximately1.9MB. Remote-update limits are unchanged.

No EGL/OpenXR, SurfaceView, Vivecraft, graphics/JVM runtime JAR, controller,
authentication, Activity handoff or native-library implementation is changed.

## Evidence and limits

Reports/loader-readiness/MATRIX.json inventories920 official entries,103 stable
releases;48 Fabric and44 Quilt stable profiles resolve from publisher metadata.
Forge advertises72 stable game releases. This is upstream availability, not
Android or VR gameplay acceptance. Snapshots/old alpha/beta entries are
discovery-only; older unsupported LWJGL/native generations remain pending.

QUEST_RECIPE_MATRIX.json records24 real Quilt/native-NeoForge compositions.
They pass production resolver, Java/native/adapter/dependency and host-loader
contracts; they have not run a game JVM or Android installer processor.
Original21 Fabric recipe resolution and known Play/audio guards also pass.
Forge installer downloads currently return403 on this computer despite reachable
metadata/checksums. FORGE_INSTALLER_FETCH.json records this external limitation.
Never infer that all Forge installations succeed from an implemented adapter.

Physical acceptance is limited to the previously user-confirmed Fabric recipes
listed in Reports/QUEST_PHYSICAL_ACCEPTANCE.json. No new loader is certified.
Third-party mods can introduce independent native, dependency and graphics
failures; this update cannot promise crash-free execution of every modpack.

## Reproduce

Use existing Windows JDK/SDK/Gradle caches, one worker/build at a time.
audit.py records publisher profiles with URL/hash receipts. prepare_recipes.py
records immutable Quilt libraries and NeoForge installers, reusing4091 inputs.
MultiLoaderReadinessTest exercises92 production profiles,103 Forge version lists,
checksum/Java guards and Quilt/FML admission failure cases. Quest tests exercise
actual reviewed recipes and require retained consent, receipt identity and
runtime pins. emit_catalog.py materializes only unverified experimental recipes.
verify.py compares APK signature/identity, native libraries, graphics/runtime
assets, merged manifest and compiled production classes against working baselines.
Signing inputs remain external and must never be printed or committed.

Do not install either candidate without permission for its exact APK hash.
Start with the existing working Fabric instance as a regression check. Then use
a separate instance for each new loader; Quest should first test1.21.11/Quilt,
then a native NeoForge recipe. Record both-eye menu, world, tracking/controllers,
normal exit and repeat launch individually. Never convert a valued world for a
compatibility test. Phone should also check landscape/controller/account return.

## Rollback

The signed working4092/4029 APKs and protected original4065 ZIP/APK are unchanged.
Source changes live on isolated Git branches; do not reset or overwrite backups.
Android can block downgrades: never uninstall or clear data to bypass that block.
Any version-adjusted recovery APK requires separate installation permission.
