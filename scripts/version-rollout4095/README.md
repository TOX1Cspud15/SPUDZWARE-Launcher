# Quest 4095

Active tree: D:\SPUDZWARE\New. Base: checkpoint/quest4094-loader-menu-candidate.
Keep Old, protected 4065 source/APK, prior APKs and all device data untouched.

`create_catalog.py` reproduces the Quest-only catalogue from the real production
resolver results in Reports/version-rollout4095. It changes one untested NeoForge
dependency pairing and adds one untested legacy NeoForge recipe. It does not rewrite
saved instances or manufacture hardware acceptance. Four exact Fabric acceptance
pins and all prior game/render assets remain unchanged.

New selection is limited to Minecraft 1.19 and later; existing instance storage and
official discovery metadata remain intact. Missing Android VR ports/dependencies
are explained without granting Play. The support matrix records all 116 combinations.

Menu work is reduced without changing input, rendering or lifecycle:
- version-page latest-recipe hint reused for five seconds, invalidated on catalogue
  or official metadata replacement; each caller gets an independent copy;
- repeated recipe checks share only the current synchronous draw;
- action labels use the existing per-draw install-state snapshot;
- actual actions and launch authorization continue reading current state.

Run selected 4095 menu/range/catalogue tests plus 4094 menu/acceptance/cache tests,
then host admission/loading/ABI and shared loader/argument regression tests. The
existing private signing wrapper and loader-readiness/native-staging.gradle retain
all accepted release/host/task-identity/native-diagnostic flags and frozen ARM64
libraries. Never print private signing environment values.

Build :quest:assembleRelease and run verify.py before delivering a candidate.
Verification rejects unrelated assets, native libraries, manifest lifecycle changes,
game-launch/handoff method changes, acceptance broadening and checkpoint changes.
Physical menu responsiveness and new loader gameplay require subsequent approval
and device testing; a build or recipe audit cannot certify them.

The separate bounded probe_native_fml.py builds the actual pinned upstream older
Forge/NeoForge dependency modules. --package invokes upstream remapJar tasks.
Its output is evidence only, never automatically added to an APK. See
Reports/version-rollout4095/NATIVE_FML_PLAN.md for source, licensing, admission and
rollback requirements.
