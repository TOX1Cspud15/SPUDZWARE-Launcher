# Quest 4091 — confirmed Play and batch compatibility preparation

Source baseline: `eac6fd7e97894fbdd9616e487c1ff34671f96c76` (working 4090).
Development branch: `quest/compatibility-release4091`.
Evidence: `D:/SPUDZWARE/New/Reports/compatibility-release4091`.

The user confirmed playable 26.3 on Quest 3S and previously confirmed 1.21.11.
This candidate promotes only the exact Fabric 0.19.5 combinations whose Java,
Vivecraft and graphics pins match that evidence. Other versions require physical
acceptance. It does not certify every release, loader or modpack.

## Production changes

- `native/quest/build.gradle`: version 4091; all capability/host/window flags from
  4090 remain unchanged.
- `QuestReleasePolicy.java` and new Quest-only `quest-confirmed-play.json`: match
  the confirmed combinations and runtime hashes, annotate catalog copies, and
  create the same per-attempt admission proof used in the successful launch.
- `QuestActivity.java`: normal Play and readiness labels for confirmed recipes;
  retain the launch admission proof without mandatory experimental review.
  All lifecycle, surface, ownership and handoff operations remain unchanged.
- `QuestHostVersionAdmission.java`: its existing exact-instance/session/recipe
  checks now also accept already-validated VERIFIED profiles. Revoked profiles,
  wrong attempts, different loaders and mismatched installed receipts still fail.
- Quest-only `quest-vr-profiles.json` overlay: retain all 19 original recipes
  verbatim and add 14 real resolved Fabric recipes. All 33 raw entries remain
  EXPERIMENTAL. Only the separate two-profile acceptance catalog promotes a copy.
  The shared phone catalog remains unchanged.

No C/C++ source, native library, graphics runtime, Vivecraft, runtime Java JAR,
Android manifest/theme/window, authentication, instance, world or saved setting
is changed. Do not disable the existing host/native-diagnostic capabilities:
the working normal runtime depends on them. Exiting mandatory testing is a
launch-admission change, not removal of the working architecture.

## Reproduce local checks

Use Python 3.11+ and the existing Windows JDK/SDK/Gradle caches. All downloads
are legitimate public publisher files and retained with checksums.

1. `audit_versions.py`: current publisher feeds; all stable Mojang metadata.
2. `audit_components.py`: actual reviewed JAR integrity, metadata and adapter
   contract checks. Does not substitute an official desktop Vivecraft artifact
   for a Quest-compatible component.
3. `audit_java_abi.py`: nested/root OpenXR bindings versus each selected Java
   bridge. This is core member linkage checking, not execution of Android native
   dispatch, classloader isolation, shaders or the game JVM.
4. `prepare_recipe_inputs.py`: record verified real Fabric profiles, Maven files,
   Modrinth discovery and component files for deterministic production-resolver
   tests. The offline fixture deliberately omits Quest publisher discovery;
   reviewed immutable pins are selected with that limitation recorded.
5. Run the nine selected Quest test suites documented in the Gradle logs with
   the existing private signing environment and `native-staging.gradle`.
   `QuestVersionMatrix4091Test` invokes the real loader/Vivecraft/runtime recipe
   classes for all 21 reviewed Fabric versions. `QuestRelease4091Test` checks
   normal admission, explicit rollback, revocation, preservation and the host
   permit for both existing and catalog-annotated recipes.
6. `emit_catalog.py` is a preparation step to add only missing resolved recipes.
   Do not use it to promote physical statuses.
7. Assemble Quest release with the same 4090 properties:
   `spudzwareQuestReleaseUi=true`, `spudzwareVisualTests=true`,
   `spudzwareQuestNativeDiagnostics=true`, `spudzwareQuestTaskIdentityTest=true`,
   `spudzwareQuestHeapTagging=off`, `spudzwareQuestRuntimeHost=true`,
   `spudzwareQuestRuntimeHostDefault=true`, `spudzwareQuestArm64Only=true`.
   One worker, no parallel builds, 1024 MiB Gradle heap, 256 MiB metaspace.
   Native build tasks are disabled and the exact accepted 18 libraries reused.
8. `verify.py`: protected checkpoint hashes; all APK payloads/manifest/signature;
   all 322 compiled production classes; normalized launcher method bytecode;
   test reports and recipe matrix. No device writes.

Never put private signing inputs into reports or this directory.

## Saved working settings and rollback

The 4090 read-only saved configuration is `profile=baseline` with
`surfaceLifetimeTest=true`. Keep it unchanged. In the successful 26.3 session the
surface experiment refused on SDL (`NOT_QUEST_GLFW_RUNTIME`) and performed no
hide/restore. The older GLFW runtime may use this setting; do not silently clear
it while removing UI review steps.

Keep signed 4090 and original protected 4065 files unchanged. Source rollback is
the baseline Git commit/tag; do not reset the user's tree destructively. Android
may refuse a downgrade; do not uninstall or clear data to bypass that refusal.
An APK version adjustment or replacement requires separate exact-APK approval.

## Hardware acceptance still required

Candidate 4091 has not been installed or physically verified. Request permission
for its exact hash before updating in place. Start with one normal Play of the
existing 26.3 instance, then normal exit and a 1.21.11 regression check. Preserve
all saved diagnostics and RAM settings. Never interrupt an active world save.

Test the remaining 19 versions in separate instances, in batches sharing Java
and native generation. Record left/right menu, world load, movement/controller
interaction, tracking, normal exit and repeat launch independently. Logs or
resolved recipes alone cannot promote a version to hardware verified. Missing
compatible components for other releases require targeted source/runtime work,
not copying the 26.3 SDL configuration into their different GLFW/JVM generations.
