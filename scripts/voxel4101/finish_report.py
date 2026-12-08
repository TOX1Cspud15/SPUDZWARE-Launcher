"""Record the completed scenery candidate and its actual verification boundary."""
from pathlib import Path
import json
R=Path(__file__).resolve().parents[2];D=R/'Reports/voxel4101'
a=json.loads((D/'APK_VERIFICATION.json').read_text());geo=json.loads((D/'GEOMETRY_METRICS.json').read_text());before=json.loads((R/'Reports/valley4100/GEOMETRY_METRICS.json').read_text())
text='''# Quest4101 — Minecraft-inspired voxel scenery

Continues the exact4100 source on branch quest/voxel-authenticity4101 in D:\\SPUDZWARE\\New. User briefd187f690-2395-4cf8-9e90-ad202a4a3642. Existing4100APK/source, Old and the original4065 protected copies remain preserved.

## What changed

The current deck overlook, camera/viewpoint, UI placement and major scenery landmarks stay in place. Improvements are limited to the environment geometry/materials:

- Sixteen distinct, original pixel-style material motifs: planks, cherry leaves, green leaves, cobblestone, snow, dirt, petals, grass top, grass-over-dirt sides, log bark/end rings, pale wall infill, sand, compacted paths, stepped roof wood, obsidian and natural stone. Coarse faces reuse world-aligned block patterns; details fade with distance to reduce aliasing. These are procedural shader motifs, not copied Minecraft texture files or generated bitmap backdrops.
- Whole-metre terrain elevations and stepped lake edges, with distinct grass fringe, dirt and stone layers. Terrain still uses the existing spatial LOD architecture. This is the launcher environment, not a full Minecraft world engine.
- Deck flooring now reads as block-built plank tiles; paired fence bars retain the existing rail location and character fence pose. Supports and the overlook footprint remain in place.
- Squared cherry branches, thicker block leaf clusters, varied broadleaf/conifer forms, log ends and block-shaped flowers.
- Houses have log framing, stepped roofs, porch steps, readable doors, window boxes and a wood pile. Window crossbars sit ahead of their lit panes. Small paths and a crop plot connect the settlement visually.
- Slab-stepped bridge, integrated portal apron, pixel-style water/flow and squared waterfall outlet. The main waterfall receives a small targeted terrain-detail region and open outlet so coarse LOW terrain does not bury it.

## Minecraft launch and launcher UI are frozen

ALL production Java sources, all34 compiled Quest classes other than version-only BuildConfig and all294 compiled shared classes match4100 byte-for-byte. There are no changes to launcher controls, authentication, Microsoft ownership, accounts, installation, instance selection, version/loader recipes or settings.

Native vr_home.cpp, vr_environment.h, the vertex shader, player mesh/placement/skin rendering, controller input, Android Activity/surface lifecycle, EGL/OpenXR ownership, frame/composition submission, Play, validation, loading-panel code/fade/timing and launcher-to-game handoff are unchanged. Scenery art may be visible behind the existing retained panel; its behavior and transitions were not edited. No test flags, runtime settings or RAM values changed.

The only production source changes are Quest version metadata, vr_enchanted_valley.h, shaders/valley.frag and its regenerated vr_valley_shaders.h. The six-float vertex format and existing material-ID decoding are unchanged. Only the launcher scenery library was rebuilt; all17 game native libraries and all94 runtime assets/profile pins match4100 byte-for-byte. APK package identity and certificate are unchanged. No new engine, library or asset dependency was added.

## Checks and real previews

79 selected Java checks passed, including original menu/button targets, avatar options, runtime ownership/admission/preservation and launcher handoff tests. All12 quality/distance variants pass finite geometry, vertex budgets, batch coverage/bounds, color/material encoding and triangle consistency. All16 material kinds are present in every quality; grass terraces and lake edges have integer coordinates. All12 legacy scene variants match the reference byte-for-byte.

GLES3 home/legacy shaders compile and link with zero GL errors. The original loading fragment body remains verbatim and its retained branch renders pixel-identically to the old program on identical legacy inputs. Animation changes the actual frame; stereo offsets render distinct left/right views. Six existing avatar placement/pose previews use actual production Canvas, skin shaders, mesh and placement with synthetic account data.

Actual production geometry/shader captures:

- [Before4100](../valley4100/ENVIRONMENT_BALANCED.png) and [after4101](ENVIRONMENT_BALANCED.png)
- [Existing UI and standing character](LAUNCHER_RIGHT_STANDING.png)
- [Existing left seated character](LAUNCHER_LEFT_SITTING.png)
- [Deck/plank detail](ENVIRONMENT_DECK_DETAIL.png)
- [LOW](ENVIRONMENT_LOW.png), [BALANCED](ENVIRONMENT_BALANCED.png), [HIGH](ENVIRONMENT_HIGH.png)
- [Village](ENVIRONMENT_VILLAGE.png), [floating island](ENVIRONMENT_ISLAND.png)
- [Sixteen material swatches](MATERIAL_SWATCHES.png), with [left-to-right order](MATERIAL_SWATCHES.json)

These are offscreen Windows Intel/ANGLE GLES renders, not Quest screenshots, concept art or a flat scene replacement. UI previews simulate the existing final quad at its unchanged physical dimensions. Swatches are a test fixture rendering actual shader kinds and decoded production mesh colors. Hardware visibility, comfort, controller behavior and72FPS remain UNVERIFIED for4101.

## Budget and performance limits

The existing LOW/BALANCED/HIGH caps remain160k/280k/390k vertices across all four distances. Opaque submerged terrain is omitted only where fully covered by the lake; integer terraces and coarser cuboid crowns reduce unnecessary geometry. The same culling/batching and bounded particle counts are retained. Original pixel motifs use the existing opaque material path; only the existing foliage batch permits cutout on higher qualities. No new texture, render pass, reflection scene, postprocessing or dynamic shadow allocation.

|Quality|320m vertices|320m vertex storage|Change from4100|768m vertices|Forward draws/eye*|
|---|---:|---:|---:|---:|---:|
'''
gpu=json.loads((D/'GLES_PREVIEW.json').read_text())
for q,name in enumerate(['LOW','BALANCED','HIGH']):
 e=next(x for x in geo if x['quality']==q and x['distance']==1);old=next(x for x in before if x['quality']==q and x['distance']==1);far=next(x for x in geo if x['quality']==q and x['distance']==3)
 text+=f'|{name}|{e["vertices"]:,}|{e["vertexBytes"]/1048576:.2f}MiB|{100*(e["vertices"]/old["vertices"]-1):.1f}%|{far["vertices"]:,}|{gpu["results"][q]["drawCallsPerEye"]}|\n'
text+='''
*The host camera only. Reduced geometry/storage is not proof of faster Quest frame rate: pixel materials add fragment work and require physical GPU profiling. GLES_PREVIEW.json timings are synchronous desktop one-eye1280x720 checks, not Quest measurements.

## Files and rollback

'''
text+=f'APK: `{a["apk"]}`\n\nSHA-256: `{a["sha256"]}`\n\nPackage: `net.spudzware.launcher.quest`; versionCode4101. Certificate: `{a["certificateSha256"]}`.\n'
text+='''
No APK installation, headset settings, game launches, live account changes or production server changes were performed for4101. Source rollback reference is checkpoint/quest4100-valley-detail-candidate; the original4100APK remains in Output. Keep all user data and never uninstall/clear data for rollback. An exact APK replacement requires separate approval.

The candidate is locally built and verified, not physically accepted. Next hardware check, only if approved: inspect LOW/BALANCED/HIGH and avatar options, measure launcher frame time, then verify existing normal Play/visibility/exit. Do not alter the working launch path while checking scenery.
'''
(D/'RESULT.md').write_text(text,encoding='utf-8')
(D/'CONTINUATION.txt').write_text('''4101 COMPLETE — FILES ONLY, NOT INSTALLED.
Read D:\\SPUDZWARE\\AGENTS.md, Reports/voxel4101/RESULT.md, APK_VERIFICATION.json and SOURCE_BOUNDARY.json. User briefd187f690-2395-4cf8-9e90-ad202a4a3642 improves Minecraft-like materials/voxel terrain. Critical prior rule remains:DO NOT TOUCH GAME LAUNCH/LOADING/HANDOFF.
ActiveNew branch quest/voxel-authenticity4101, starting224ab10/4100 candidate. Old and protected4065/builds untouched. No new source clones/ZIPs. Overnight automation stays paused.
Output/SPUDZWARE-QUEST-4101-VOXEL-WORLD-SIGNED.apk is signed/verified.79Java tests;12new geometry/12exact legacy variants;16material kinds and integer grass/water boundaries;GLES shader/material/animation/stereo/legacy-pixel-equivalence/6avatar UI captures passed.17game libraries+94assets exact4100;allproductionJava and34Quest/294shared compiledclasses exceptBuildConfigversion unchanged. Manifest onlyversion. vr_home.cpp/vr_environment.h/vertexshader/input/player/EGL/XR/lifecycle/handoff source frozen. Only version, valley header/fragment/generatedheader changed.
Original shader motif patterns implemented; no Mojang images/assets downloaded. Whole-metre terrain, squared lake, grass fringe/dirt/stone, bark/log ends, blocks/planks/roofs, cubic plants, slab bridge, paths/plot and portal apron. LOW mainfall terrain outlet fixed so not buried. Existing material encoding maxID16 fits existing float layout/decoder. No new renderer or texture-upload path.
Only early shader compile issue was reserved GLSL word patch, renamedfleck; actual GLES rechecked. Integer terrace assertion first found oldnear-deck-1.5height; changed decorative ground to-2 while deck/viewpointunchanged. Whole final geometry/build rerunafterthat. No outstandingfailedchecks. No runningbuild required.
NO physicalQuestappearance/performance/regression evidence4101. No installation approval4101. Show actual PNG previews/report; installonlyifuserasks/approvesexactAPK. No additional game/source work without concrete newrequest. Source and APK recovery checkpoint recorded separately.
''',encoding='utf-8')
print('4101 result and continuation saved.')
