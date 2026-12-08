# Recorded unfinished work — continuation detail

These are recorded pre-reset observations/instructions, not patches already applied or retained test logs. Current code is authoritative. Do not repeat completed common/Fabric port work.

## Source locations

- Shared runtime: `native/shared/src/main/java/net/spudzware/nativecore/runtime/`.
- Five concrete loader resolvers: `runtime/loader/{Vanilla,Fabric,Quilt,Forge,NeoForge}Resolver.java`; client processors: `LoaderInstaller.java`, `LoaderProcessorService.java`, `native/shared/src/processor/java/net/spudzware/processor/LoaderProcessorMain.java`.
- Composition/repair: `runtime/vr/SpudzwareVrRuntime.java`, `VivecraftResolver.java`, `VrLoaderAdapters.java`, `VrRepairPlanner.java`; `QuestRuntimeContract.java`, `QuestRuntimeValidation.java`, `SpudzwareMinecraftRuntime.java`.
- Java/native/launch: `RuntimeManifest.java`, `NativeRuntimeSelection.java`, `RuntimeLaunchPlan.java`, `RuntimeNativeBridge.java`, `RuntimeGameActivity.java`; controller/provider settings in `runtime/vr/`.
- Manifest/catalogs: `native/shared/src/main/assets/{spudzware-runtime,quest-vr-profiles,quest-vivecraft-components}.json`.
- Modern natives: `native/shared/src/main/assets/runtime/lwjgl34/arm64-v8a/`, `src/runtime34/java/org/lwjgl/{system,glfw}/`, `src/main/java/org/libsdl/app/`, `src/main/cpp/{lwjgl34,spudzware_sdl.c,sdl_hook.c,sdl_dlopen_hook.c}`. The JLI/ART native bridge must stay APK-owned; do not duplicate its shared state into managed native directories.
- UI: `native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java`, shared runtime/navigation/instance code; phone under `native/android`, Windows under `src`, `src-tauri`, `crates`. Preserve these.

## Actual compiled 26.3 port

Jar: `native/shared/src/main/assets/runtime/vivecraft/26.3/vivecraft-26.3-1.3.17-spudzware-android1-fabric.jar`.
SHA256 `e9b94dfa0e044fb46b967aa11ea124094d7fac624ff15dc2e683266fe7121737`, size 16,431,581.
Source: `native/third-party/runtime/vivecraft-26.3-port-source.zip`, SHA256 `4c8d1ac99df44b6e1195d77daf08d5b9ea7ded02daab6aea262a6df91f0d0251`.
Its 893 extracted files matched the source archive in this handoff inspection. The archive contains common/stubs/Fabric AND unenabled Forge/NeoForge source modules. Current `settings.gradle` includes only common/stubs/fabric.
Provenance: `docs/evidence/4016/vivecraft-26.3-port-provenance.json`: local source revision 5697076f3733dc292578633c6bb62637f7a9821b; upstream 26.3 c3b71af5aa3cfd1808c9ec579aa91c86f97c43f0; Android 26.2 base b1faa22a1da2bd587084d6db4ca6bee729734cf3. No live Git history is included.
Build pins: Temurin 25.0.4.1, Gradle 9.3.0, Loom 1.15.5, Fabric 0.19.5, Fabric API 0.160.4+26.3; Forge 26.3-66.0.3 and NeoForge 26.3.0.35-beta SDK properties are retained. Runtime matrix later selected Forge 66.0.10 and NeoForge 26.3.0.76; compile minimum and selected runtime are distinct.

## Missing native FML port changes

Reapply only to the expanded port source, then rebuild matching native mods:
- Conditionally include neoforge with `-PspudzwareFmlPort=true`; include forge with an additional `-PspudzwareForgePort=true`. This permits NeoForge SDK work without configuring the Forge plugin.
- Add real patched `lwjgl-openxr-3.4.1-patched` and `questcraft-android-openxr-extras` to each FML artifact. Replace undefined `use_custom_openxr` condition. Do not ship desktop `natives-*` classifiers.
- Before removing classifier lines, remove the obsolete multiline `/* jarJar ... }*/` block completely; a prior line deletion left invalid Gradle syntax.
- Forge/NeoForge imports need moved classes: ControllerType and HandedKeyBinding under `provider.control`; VRInputActionSet under `provider.control`; OpenGLHelper/VulkanHelper under `render.helpers.graphics.opengl` / `.vulkan`; InputConstants.Type.KEYSYM becomes KEYBOARD.
- Preserve actual FML mods.toml/neoforge.mods.toml and declared Minecraft/loader ranges. Do not package a Fabric jar as an FML mod.
- Resolver NATIVE_FML path is now present, but real artifact/contract is not. For root-shaded OpenXR bindings, verify actual class bytes against reviewed bindings and represent the mode explicitly; alternatively use correctly functioning FML jar-in-jar. Never certify unused nested evidence jars as working bindings. Existing `QuestPublicProfileResolver`/`QuestRuntimeContract` contracts may need a binding-mode extension.
- 26.2 requires its exact Android source revision/game SDK and separate output. There is no native 26.2 FML jar in this handoff.

## Previous build-environment failures

- Loom 1.15.5 CurrentPlatform.isUnixDomainSocketsSupported: `java.net.SocketException: Operation not permitted`. An optional IPC capability probe can return false on IOException. The earlier cache-only build-tool patch was lost; do not alter gameplay to work around this.
- NeoForm Runtime 2.0.31 `ProcessHandle.current().info().command().orElseThrow()` failed because command metadata was unavailable. Earlier proposed fallback was `Path.of(System.getProperty("java.home"), "bin", "java").toString()` in `engine/NeoFormEngine.java` and `actions/ExternalJavaToolAction.java`. Compile SDK patch with --release 21 and include both the all jar and annotations 24.0.1. No final FML compile success is retained.
- ForgeGradle 7 / mcmaven 0.5.21 child JVM ignored Gradle proxy properties. Pass trust-store/proxy JVM options through JAVA_TOOL_OPTIONS as well, preserving localhost nonProxyHosts. Record and stop only bounded failed commands. Reuse checksum-validated official client/metadata for SDK caches when possible; do not repeatedly retry a blocked host.
- Existing bounded runners/toolchain pins: `docs/evidence/4013/session-tools/`, current restored SDK script in `docs/handoff/session-tools/restore_toolchain_current_session.py`. Update root paths for the next workspace. Do not package disposable SDK caches. Current build toolchain restoration finished, but it is not a launcher build.
- JDK25 SHA256 dbb698396d478e7fa2b1e50f4103324b2a99b90569ee27c33f2261f9215cf41e; Gradle9.3 SHA256 0d585f69da091fc5b2beced877feab55a3064d43b8a1d46aeb07996b0915e0e0. Android source uses JDK17/Gradle8.11.1/SDK35/NDK27.2.12479018/CMake3.22.1 pins in docs/evidence/4011/build-toolchain.json.

## Tests/fixes still needed

- `RuntimeCatalogUpdates.java` artifacts() unconditionally reads fabricProfile. Handle loaderProfile/resolved metadata and `RuntimeFiles.artifactSource()` for bundled assets; nativeGenerations must be immutable under signed updates. This is a current code issue.
- `RuntimeCoreTest.java` still has old Java25 renderer and blanket FML pending assertions; modern adapter code now changes their premise. Revise to prove missing generation fails and present pinned generation succeeds, with gameplay still unverified.
- `QuestRuntimeMatrixTest.java` now has an asset reader and version-suffixed output filenames (replayed). Its final assertion still accepts one success. Assert applicable expected combinations and preserve unavailable-version reasons; metadata generation is not installation.
- Preserved `QuestRealInstallTest.java` is the older narrow fixture reader; the newer test-only asset index, bundled-asset reader, publisher fetch/capture and expanded repair corruptions must be reconstructed. Report the older 1.21.11 observation separately from the later 26.3 publisher-binary + 256 SYNTHETIC object fixture (~137 MiB/317 managed files; reported 177.29-second pass, logs lost). Never describe the latter as real asset-CDN validation.
- Later fixture corrupted Vivecraft and Java bin/java; deleted controller configuration, one synthetic asset and managed SDL3; preserved world/options/seated/worldScale. Extend to libraries/loaders/renderer/OpenXR and user mods/screenshots/resourcepacks/configs. APK-owned libs cannot be repaired by overwriting a managed file: detect damaged APK and give correct installation guidance.
- Production fixture test uses API29 ARM64 device model and the real pipeline, not ARM64 execution. Ownership false must fail; true is a test fixture only, not actual account entitlement proof. Keep all physical/game/OpenXR booleans false.

## Recovery truth

All 1,762 newest checkpoint entries survived current recovery. Eleven pre-handoff file differences are recorded: five report prefaces and six code/test files. The saved 26.3 jar/port and native static evidence survived. Expanded FML build edits/SDK cache patches, host fixture scripts/test expansions and newer logs did not. No final APK exists. Do not recover an old source baseline to fill these gaps.
