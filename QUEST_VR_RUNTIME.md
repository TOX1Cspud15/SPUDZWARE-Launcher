# Current dynamic VR selector — dev5 source / compiled APK

2026-10-10 UTC. NativeCatalog.questVersions reads official Mojang release metadata
and the current official Vivecraft Modrinth project wGoQDPN5. Exact stable releases
and loader matches are ordered by Mojang release order; runtime/platform resolver
results must be QUEST_OPENXR_COMPATIBLE to enter the usable selector. Home Change
and USE LATEST VR COMPATIBLE use these choices, never the old 1.21.11 array.
Public cache: fresh under10minutes, explicitly labeled offline up to7days. Existing
profiles are preserved, not silently upgraded. Unsupported choices cannot launch.

Live host observation: Minecraft26.3, newest matching stable Fabric/Quilt desktop
Vivecraft26.3-1.3.17-fabric (newest overall stable26.3-1.3.17-neoforge).
These values are test observations, not defaults. Standalone Quest selection:
NONE, because actual Minecraft JVM/renderer and certified game VR bridge are absent.
Current Quest passes false for those actual capabilities; do not toggle them true
without a real compatible runtime and tests. Desktop Vivecraft metadata cannot
certify a standalone Quest JVM/OpenXR integration.

| Environment | Launcher / game compatibility |
| --- | --- |
| Quest2/Pro/3/3S ARM64 OpenXR/GLES3 | True dev5 VR APK built; physical launcher acceptance pending; game VR runtime absent |
| Standalone Quest + PC Vivecraft release alone | UNSUPPORTED for gameplay; not auto-installed |
| Android phone/tablet | Native APK built; client game runtime absent; no mobile VR certification |
| Windows existing desktop VR support | Source preserved; not rebuilt/retested in this pass |

Latest resolver result is an unmet gameplay acceptance gate, not a fabricated
compatible version. Hardware Java/renderer/loader/mod combinations must be certified
before the dynamic picker can legitimately recommend a version.

---

## Historical checkpoint / prior evidence

# Current resolver / official metadata — dev4 source

The new VRCompatibilityResolver uses VIVECRAFT_PC_COMPATIBLE,
QUEST_OPENXR_COMPATIBLE, QUEST_RUNTIME_REQUIRED and VR_UNSUPPORTED. Inputs include
platform, exact version/loader, Quest model, ABI, Java/RAM and actual JVM/OpenXR/
certified bridge capabilities. Exact metadata alone never certifies standalone VR.
NativeCatalog reads stable releases for the existing official Modrinth project
wGoQDPN5. Fresh metadata caches for 10 minutes; offline fallback is labeled and
expires after 7 days. The Quest VR Settings → VR Compatibility panel shows the
selected profile's matching PC release, source and blocked runtime status.
Official publisher lookup and its limitations: tests/native-integration-2026-10-10/official-vr-lookup.md.

| Platform | Current game status |
| --- | --- |
| Windows | Existing PC Vivecraft/SteamVR implementation retained; no new live test |
| Quest 2 / Pro / 3 / 3S ARM64 | Launcher target exists; actual game bridge absent, runtime required; headset acceptance pending |
| Unknown model / wrong ABI / invalid Java or RAM / unsupported loader | Unsupported |
| Plain Android phone | No certified VR runtime |

A certified game JVM/OpenXR bridge is never asserted by this checkpoint. The old
RuntimeCompatibility launch guard remains and refuses all native game launches.
No new Quest APK was built; older dev2 APK proves only compilation of older code.
No Vivecraft game/runtime package is bundled or automatically installed on Quest.

---

## Previous runtime notes

# Quest VR runtime matrix

The launcher has a real native OpenXR stereo renderer and controller actions.
This does **not** establish that Minecraft Java can run in VR on the device.

| Environment | Launcher target | Minecraft VR / loader status |
| --- | --- | --- |
| Windows existing PCVR | Preserved byte for byte; no new runtime test | Existing desktop compatibility path retained |
| Quest 2 / Pro / 3 / 3S, ARM64 OpenXR/GLES3 | APK compiled; headset acceptance pending | All combinations unverified; game runtime unavailable |
| Desktop Vivecraft on standalone Android/Quest | No automatic installation | Unsupported without exact proven native runtime compatibility |

`native/shared/.../RuntimeCompatibility.java` exposes
`VIVECRAFT_COMPATIBLE`, `QUEST_COMPATIBLE_VR_RUNTIME`, `VR_UNSUPPORTED` results.
This checkpoint returns `VR_UNSUPPORTED` for every standalone Minecraft request;
no compatible bridge is integrated or certified. A file's presence never proves
a working JVM, graphics runtime or VR game. The resolver and launch refusal have
focused tests.

Next: validate the native Home on a real headset; select/license-review a genuine
Android JVM/graphics and Quest-compatible Minecraft VR bridge; test exact game,
loader, model and runtime combinations. Only then add verified runtime download,
loader/VR installation, ownership-gated game preparation and compatible performance
mods. Prioritize stable VR frame pacing. No paid assets, QuestCraft/Pojav/Pojlib
code or unverified Vivecraft/runtime package is bundled in this checkpoint.
