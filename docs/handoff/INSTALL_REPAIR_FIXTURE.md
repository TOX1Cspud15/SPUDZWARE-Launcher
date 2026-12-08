# Reproducible host installation and repair fixture

The current `QuestRealInstallTest` uses the production Quest installer, validator,
managed Java installer and repair pipeline under an Android API29 ARM64 device
model. It does not execute ARM64 Java/loader processors, Minecraft, OpenXR or VR.
Any host processor check is recorded separately.
An ownership value of false must be rejected; true is a test input and does not
prove actual Microsoft account entitlement.

Prepare inputs from the current source directory:

```powershell
python docs/handoff/session-tools/prepare_quest_install_fixture.py --project . --output <isolated-fixture-directory> --versions 26.3 --loaders vanilla,fabric,quilt
```

The helper reuses the retained official version manifest, checks the exact official
metadata SHA1 and the bundled catalogue's ARM64 Java pin, and preserves unchanged
publisher metadata for provenance. The test-only metadata copy replaces only the
asset-index reference with an explicitly named local index of 256 SYNTHETIC
objects. It never requests Minecraft's asset CDN. All test-only inputs are outside
the packaged launcher assets and runtime catalogues.

Existing bundled native libraries are copied into an isolated fixture directory.
Missing APK-built OpenXR and LWJGL dispatch libraries use 64-byte ELF header
fixtures; their names are recorded in `apkNativeHeaderFixtures`. These are file
validator inputs, not executable native libraries or evidence that the final APK
works. Final APK inspection is separate.

After the current shared/Quest ARM64 native libraries have compiled and merged,
replace every header fixture with actual compiled and publisher ELF files before
the final host validation run:

```powershell
python docs/handoff/session-tools/refresh_quest_fixture_natives.py --project . --fixture <isolated-fixture-directory> --gradle-cache <current-gradle-cache>
```

This reads the current merged native libraries and the pinned OpenXR Android
1.1.53 AAR, verifies ARM64 ELF identity and catalogue pins, and records every
native filename, SHA256, size and source in `apkNativeFileInputs`. It requires no
APK assembly and leaves `apkNativeHeaderFixtures` empty. Native code remains
unexecuted; synthetic assets remain clearly labelled.

Run from the project's `native` directory with the pinned Android build tools:

```powershell
gradle :shared:testDebugUnitTest --tests '*QuestInstallRepairTest' --tests '*QuestRuntimeMatrixAssertionsTest' --tests '*MultiLoaderResolverTest'
gradle :quest:testDebugUnitTest -PspudzwareVisualTests=true -Dspudzware.quest.install.inputs=<isolated-fixture-directory> --tests '*QuestRealInstallTest'
```

The first integration run captures checksum-validated publisher client, library,
loader and metadata inputs. The included mobile Vivecraft component is read from
bundled assets. Captured URLs, SHA256 hashes and sizes are recorded in
`capturedPublisherInputs`. Set `capturePublisherInputs` to false in the isolated
fixture's `inputs.json` for a strict offline replay after capture succeeds.
Disposable downloaded fixtures and caches should not be packaged in final source.

Every integration case checks corrupt and missing managed Java executable, client,
Minecraft library, selected loader binary, loader metadata, Vivecraft, controller
configuration, runtime configuration, asset and selected LWJGL Java bridge. Modern
generations additionally check managed SDL3 and OpenGL native files. Component
targets come from the exact installed metadata/pins and must have distinct paths.
Required Vivecraft configuration keys are repaired while preserving seated,
worldScale and unrelated preferences. World, screenshot, resourcepack, arbitrary
configuration, options and user-mod fixtures must remain byte-identical.

APK-owned renderer/OpenXR damage must block verification and repair, leave the
damaged packaged file untouched, and instruct the user to update or reinstall the
launcher APK. Managed instance repair cannot overwrite the APK's libraries.

The result file `tests/runtime-4016/real-quest-install-results.json` distinguishes
file installation/repair from asset-CDN, actual entitlement and physical/game/VR
acceptance. For synthetic fixtures `assetCdnValidated` is false, and all ARM64,
game, menu, OpenXR and physical-device execution booleans remain false. A host pass does not
replace a real headset PLAY/runtime run.

For native Forge/NeoForge file-pipeline cases, set
`spudzware.quest.install.host.processor.java` to an actual host JDK25 executable.
The fixture runs the same included checksum-checked pure-Java processor bootstrap
with the real selected installer jobs, verifies result nonce and success, and lets
the production installer verify output pins. It records `hostLoaderProcessorRuns`
while keeping `arm64LoaderProcessorsExecuted`, Java/game/OpenXR and hardware
execution false. The installed managed Java remains the pinned Android ARM64 JRE;
the host executable is used only for this explicitly labelled test processor run.

The production installer JVM arguments now inspect the installed Java release and
omit `-Djava.security.manager=allow` on Java24+. Modern Java rejects that option
before startup. Older selected runtimes retain the existing exit-guard option.
`LoaderProcessorJvmArgumentsTest` verifies this selection and can execute an actual
host Java25 startup with `spudzware.host.java25.exe` set to the host executable.
The source bootstrap still rejects missing/invalid processor results when an exit
guard is unavailable; this does not assert Android ARM64 processor execution.
