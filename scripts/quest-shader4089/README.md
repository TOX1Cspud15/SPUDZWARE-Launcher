# Quest4089 shader recovery

Baseline: commit9cd2320145f6a09c496fdfcdd362788959de5f97, tag
`checkpoint/quest4088-shader-failure`, installed4088. No headset changes are made
by any scripts in this directory.

The4088 device run passed the earlier null-call crash, then failed required26.3
terrain shaders before game XR initialization. MobileGlues
`process_uniform_declarations` treats `uniform` inside `_uniform_instance_00_01`
as a declaration keyword and corrupts the actual terrain-style equality expression.
The real bundled processor reproduces the observed `_uniform` undeclared error
on a reduced fixture derived from actual game descriptor names and terrain source.
This fixture is not a complete shader captured from the GPU.

`patch_uniform.py` restricts recognition to whole tokens. The same translation
function uses a new cache key: old translated ESSL was persisted before driver
compilation, so stale broken output must not bypass the corrected parser. Old
cache data is retained. No shader error is suppressed and no feature is disabled.

Only Quest `ANDROID_LWJGL34` selects the corrected ARM64 provider asset through
`QuestSdlRenderer`, after size/hash/ELF checks and atomic private-cache staging.
LWJGL GL, SDL GL/EGL and the existing native hook receive the same absolute
library path and basename. Legacy GLFW/1.21.11 and phone retain the original
packaged MobileGlues. All18 original APK native libraries, the Java4088 bridge,
other launcher/runtime classes, and manifest except version remain unchanged.

Preparation order:

1. Preserve tracked baseline/protected hashes in Reports/shader-token4089.
2. Extract bundled vendor source plus the four exact gitlink archives recorded
   in DEPENDENCIES.json into Build/shader-token4089/vendor.
3. Run build_native.py for an original-source baseline with the recorded NDK.
4. Run native/tests/quest-shader-4089/run_uniform_tests.py and finish_native.py.
5. Build the Quest release using native-staging.gradle and the existing signing
   configuration. Never write credentials into this directory or deliver them.
6. Run verify.py, then package_source.py once. Delivered files are never
   overwritten with different bytes. The initial SHA3dc926... artifact predates
   cache isolation and was NEVER installed; use SHADER-TOKEN-PLAY-SIGNED.apk.

Verification:108 host Java tests;12 compiled processor fixtures;3 original-fail /
fixed-pass SDK shader checks; one actual cache-key expression check. Native
comparison changes one shader-conversion object out of89 with identical exports
against the rebuilt baseline and no missing original exports. A rebuilt unmodified
baseline is not claimed byte-identical to the older packaged provider.

Reports/shader-token4089 contains signature/alignment/payload verification,
build/test records, the complete source patch and LGPL corresponding source
delivery record. The source ZIP is required vendor source with pinned dependencies,
not a redundant copy of the entire SPUDZWARE project.

Rollback: keep4088 signed APK/source tag and both protected4065 files untouched.
Android may prohibit in-place version downgrades: ask before any alternative;
never uninstall or clear data. Library selection is scoped by native generation,
not by replacing legacy providers. No runtime diagnostic flags/RAM were changed.

Next action requires separate exact-APK approval: install4089 in place, then
capture one normal-Play26.3 launch and exit. Confirm selected provider hash,
required shader compilation, game XR frame entry, and physical both-eye visibility.
No build or local shader test proves that all26.3 blockers are resolved. Record
menu/world/controller/tracking/exit and repeatability before declaring gameplay
verified. No permission to install or launch follows from running these scripts.
