from pathlib import Path
import hashlib,json,shutil
R=Path(__file__).resolve().parents[2];D=R/'Reports/time4102';a=json.loads((D/'APK_VERIFICATION.json').read_text())
geo=json.loads((D/'GEOMETRY_METRICS.json').read_text());gpu=json.loads((D/'GLES_PREVIEW.json').read_text());time=json.loads((D/'TIME_PRESET_CHECKS.json').read_text())
plan=D/'PLAN.md';plan.write_text(plan.read_text().replace('No vr_environment/vertexshader/player/handoff edits.','No vr_environment/player/handoff edits. The home vertex shader adds an interpolated night-light value, while its position, motion and decoding operations stay exact.'),encoding='utf-8')
text='''# Quest4102 — final environment polish and time presets

Continues exact4101 on quest/environment-time4102 in D:\\SPUDZWARE\\New. User brief5a5b815e-8920-4e7f-83d2-8fa2e7e42d1e. Current deck viewpoint, voxel valley composition, structures, trees and existing UI remain the foundation. Protected4065source/APK, Old and delivered4100/4101 builds remain intact.

## New controls and appearance

Open Settings → Appearance. Day, Sunset and Night are real controller-selectable buttons on the existing appearance screen. Sunset remains the default for existing users; no setting is written during migration/read. The selection uses one cosmetic SharedPreferences key, launcherEnvironmentTime. Side/pose controls and instance-image/back actions stay on that page; all other menu layouts are unchanged. The selection is applied immediately as a home-only uniform and persists through the existing preference storage. Invalid/out-of-range values safely fall back to Sunset. No runtime recipe, instance setting, RAM value, account, world or mod changes.

Day has a blue sky, light clouds and clear atmosphere. Sunset retains the current warm presentation. Night has a square moon with original pixel craters, static world-aligned stars, moonlit terrain/water/clouds, opaque emissive lantern/window faces, purple portal accents and warm deck/village light pools. It is not a single darkening filter. The existing panel contrast and avatar remain unchanged for readability.

The16 original voxel materials and4101 terrain/shore/foliage/building shapes are retained. Small final geometry details add squared lantern handles/chain links and a stepped base in existing batches. Baked warmth now aligns with the actual rear lantern positions. No official Minecraft textures, panorama, video, new engine or external asset dependency was added.

## Minecraft launch boundary

The Activity changes are restricted to the existing Appearance page, three new cosmetic action cases, a native declaration and sending the selected preset alongside the existing home appearance update. A dedicated QuestEnvironmentTime helper owns only the new preference.

The native change is restricted to an atomic home preset, one cosmetic shader uniform and one added JNI setter. The setter refuses changes during launch-panel ownership; the uniform explicitly uses Sunset while that panel is active. Existing nativeLayout/nativeAppearance signatures, layout/input logic and all session, EGL, OpenXR frame/composition, lifecycle, fade/readiness and game handoff operations are unchanged. Vertex positions, motion and existing material decode operations are unchanged; the vertex shader only supplies additional interpolated night warmth.

The verifier reconstructs the exact allowed Activity/native edits against4101 and rejects all other changes.317 existing compiled Activity methods have equivalent instructions; the only changed existing bodies are appearancePage, drawMenuPanel and its onVrAction dispatch lambda. The three anonymous Activity classes reproduce the baseline hashes when compiled from the original source; current disassembly is identical (their changed class hashes come from source-line metadata). All294 shared classes and the other30 Quest classes match exactly. One new helper and the version-only BuildConfig are expected.

All17 game native libraries and all94 assets/profile pins match4101 byte-for-byte. Existing JNI exports and native dependencies are preserved; only the cosmetic nativeEnvironmentTime export is added. Manifest settings are unchanged except versionCode/name. No shared, Android-phone or Windows production source changed. No new permissions or build dependency.

Production files changed:

- native/quest/build.gradle — version metadata only
- QuestActivity.java — Appearance controls/actions/uniform update only
- QuestEnvironmentTime.java — isolated cosmetic preference helper
- vr_home.cpp — isolated home preset/one uniform/setter only
- vr_enchanted_valley.h — lantern details and existing baked light positions only
- shaders/valley.vert and valley.frag — home-only lighting/sky presets
- vr_valley_shaders.h — regenerated from those sources with original legacy shader strings intact

## Verification

83 selected Java tests passed. Four new preference checks cover upgrade default/no writes, all presets across preference reopen, unchanged surrounding settings, bad stored types/ranges and safe selection. The real production Canvas fixture exercises all three action buttons, selected labels, saved values and non-overlapping48px-or-larger targets, preserving side/pose/image/back actions. Existing menu, ownership/admission, installation-boundary and launcher handoff checks still pass. No launch authorization was cached or bypassed.

All12 geometry quality/distance variants remain finite, partitioned, conservatively bounded and within the unchanged160k/280k/390k vertex caps. All16 material kinds remain present; grass terraces and stepped lake edges keep integer coordinates. All12 legacy scene variants match the reference byte-for-byte.

Actual GLES3 mesh/shader captures pass compile/link and zero-error checks. All three time presets render differently and have distinct left/right stereo views. Night checks retain bright lantern pixels, readable warm floor colors and visible stars. Changing the home preset requires no mesh rebuild or extra render pass. The exact original loading fragment remains the first branch and renders pixel-identically to the original program for ALL THREE preset values on identical legacy inputs.

The production Home Canvas image is byte-identical to4101. Avatar shaders, mesh and placement are unchanged. Six existing side/pose previews plus Day/Night main previews use the actual UI/skin code with synthetic account data.

Actual captures, not concept art:

- [Day](ENVIRONMENT_DAY.png) · [Sunset](ENVIRONMENT_SUNSET.png) · [Night](ENVIRONMENT_NIGHT.png)
- [Night with existing UI](LAUNCHER_RIGHT_STANDING_NIGHT.png) · [Day with existing UI](LAUNCHER_RIGHT_STANDING_DAY.png)
- [Time controls](APPEARANCE_NIGHT.png)
- [Deck detail](ENVIRONMENT_DECK_DETAIL.png) · [Sixteen voxel materials](MATERIAL_SWATCHES.png)
- LOW/HIGH preset captures and all three stereo pairs are also saved in this report directory.

These are offscreen Windows Intel/ANGLE GLES renders of the actual implementation, not Quest screenshots. UI previews simulate the existing final quad at its unchanged physical size. They do not establish headset visibility, comfort or frame rate.

## Performance boundary

No new texture, bloom pass, shadow map, reflected scene, particle buffer or XR session. Existing batching/culling/LOD and bounded particle counts remain. Night's warm lamp calculations run per vertex and interpolate across the geometry; the fragment shader uses that value. This avoids repeating several lamp-distance divisions for every covered pixel. Stars use a cheap static sky pattern, not additional particles or a texture download.

An intermediate per-fragment-light candidate was preserved internally; the final optimized candidate is the file linked below. The host comparison is recorded in BEFORE_VERTEX_LIGHTING_GLES_PREVIEW.json and GLES_PREVIEW.json. Short desktop measurements vary and are not a controlled Quest benchmark; the implementation removes that per-fragment lamp work, but no headset FPS improvement is claimed.

|Quality|320m vertices|Vertex storage|Forward draws/eye|Host Day/Sunset/Night means*|
|---|---:|---:|---:|---|
'''
for q,name in enumerate(['LOW','BALANCED','HIGH']):
 e=next(x for x in geo if x['quality']==q and x['distance']==1);g=gpu['results'][q];m=g['perPresetTimingNotQuestFPS']
 text+=f'|{name}|{e["vertices"]:,}|{e["vertexBytes"]/1048576:.2f}MiB|{g["drawCallsPerEye"]}|'+ '/'.join(f'{m[n]["meanSynchronousHostMs"]:.2f}' for n in ['DAY','SUNSET','NIGHT'])+'ms|\n'
text+='''
*One1280x720 eye, synchronous Windows Intel/ANGLE checks at the preview camera. These are not Quest frame times. Night adds shader work and requires physical profiling.72FPS on Quest2, appearance/comfort on QuestPro/3/3S and hardware Minecraft regression are UNVERIFIED. No performance guarantee is inferred from the build or OpenXR source.

## Final candidate

'''
text+=f'APK: `{a["apk"]}`\n\nSHA-256: `{a["sha256"]}`\n\nPackage: `net.spudzware.launcher.quest`, versionCode4102. Certificate: `{a["certificateSha256"]}`.\n'
text+='''
No APK installation, device setting, game launch or live user-data change was performed. Exact APK approval is required before installation. Do not use the intermediate pre-optimization APK for testing; it is archived under Build/time4102. The original4101 candidate remains available in Output and under checkpoint/quest4101-voxel-world-candidate. Roll back source via Git if needed; never uninstall/clear app data, and request approval for any APK replacement.

After approval, the hardware check should inspect each preset and saved selection, confirm UI/controller readability and frame time, then verify normal Play, both-eye visibility, exit and relaunch on an already confirmed instance. Do not change working launch settings or use a new rendering experiment.
'''
# The Home UI is an explicit freeze even though Appearance gained controls.
assert (D/'HOME_PANEL.png').read_bytes()==(R/'Reports/voxel4101/HOME_PANEL.png').read_bytes()
(D/'RESULT.md').write_text(text,encoding='utf-8')
(D/'CONTINUATION.txt').write_text('''4102 COMPLETE — FILES ONLY; NOT INSTALLED.
Read D:\\SPUDZWARE\\AGENTS.md, Reports/time4102/RESULT.md, APK_VERIFICATION.json and SOURCE_BOUNDARY.json. User brief5a5b815e-8920-4e7f-83d2-8fa2e7e42d1e adds final cosmetic polish plus Day/Sunset/Night. Critical instruction:DO NOT CHANGE MINECRAFT LAUNCH/LOADING/HANDOFF.
ActiveNew branch quest/environment-time4102; baseline0d2c75a/4101 tag preserved. Old/protected4065/deliveredAPKs untouched. Overnight automation stays paused.
Final APK is Output/SPUDZWARE-QUEST-4102-DAY-NIGHT-OPTIMIZED-SIGNED.apk; use its APK_VERIFICATION/CHECKPOINT hash only. Intermediate per-fragment-light candidate preserved internally under Build/time4102, not for headset install. Final uses vertex-interpolated warm pools and static world-aligned sky stars/moon; no extra texture/pass/session/buffer.83Java checks and12new/12legacy variants plus allpresetStereo/GLES/legacyloading-equivalence pass. Exact Home UI PNG equals4101; Appearance onlynewcontrols. DefaultSunset,persistedkeylauncherEnvironmentTime. All17game libraries+94assets exact4101,manifestonlyversion. AddedonlycosmeticJNIsetter; allgame/XR/EGL/lifecycle/fade/input/launchoperationspreserved by whole-source reconstruction.317existingActivity methods bytecode-equivalent;3allowedUIbodies changed;3anonymousclasses onlyline metadata (baseline recompiled exacthashes then instructions compared). All294shared and30otherQuestclasses exact.
Tests/pref/UI actualCanvas captures saved; Nightbrightlantern/deck/stars checked, all3modes/distinctstereo and zeroGLerrors. Nightcostmeasured onlyWindowsGLES; noQuest72FPSclaim. Vertexposition/motion/decode bodyexactasideadditionalnightWarmth output; nochangeLayoutorJNIexisting signatures. Original16voxelmaterials andcompositionretained, tinychain/baseandbakedlightalignmentpolish.
No installation/headsettest approved4102. No devicecommands/settings/game/testlaunch performed. Require exactAPKapproval beforeinstall; preserveaccounts/worlds/instances/mods. Do not rebuild or edit launch code while awaitinguser. Newsourcecheckpoint/tag and reporthash saved. No build remainsneeded.
''',encoding='utf-8')
print('Final4102 report and continuation saved; Home UI image unchanged.')
