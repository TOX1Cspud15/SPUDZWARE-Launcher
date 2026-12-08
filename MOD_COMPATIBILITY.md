# Mod and loader compatibility checkpoint

Existing Windows provider/download/dependency/review/import/modpack/loader code
is unchanged. Native Android/Quest mod installation, dependency resolution and
loader preparation are **not implemented**; their UI does not claim otherwise.

| Platform | Current game/loader/mod status |
| --- | --- |
| Windows | Existing Vanilla/Fabric/Quilt/Forge/NeoForge/PCVR paths preserved; use existing exact-version validation |
| Android | No Minecraft version, loader or native mod combination certified; JVM/graphics bridge pending |
| Quest | No Minecraft VR version/loader/mod combination certified; native VR game bridge pending |

The common native instance model records version, loader/version, mods, runtime,
RAM, VR and compatibility reasons. It does not infer compatibility from filenames.
Before native installation add authoritative game/loader/side/dependency/conflict
metadata and Android ABI/native-library/renderer/Quest VR checks. Respect provider
API access/terms; confirm dependencies, do not silently add unrelated software.
Warn and offer disabling conflicting mods without deleting them. Existing archive
review/security is preserved; native archive imports remain disabled until safe
temporary extraction and path/symlink/size/count/ratio limits are implemented.

No Sodium/Lithium/FerriteCore/ImmediatelyFast/EntityCulling/ModernFix/Vivecraft
package is automatically installed by the native apps. Recommendations require
exact verified platform/game/loader/runtime compatibility and dependencies.
