# Quest 4023 — receipt/configuration recovery

Continues the exact 4022 source. Only Quest release is built. Windows and Android output is unchanged.

## Confirmed mismatch

`prepare()` saves schema-3 `generations/<UUID>/installed.json` while the managed mods and Vivecraft configuration are inside `InstanceTransaction`. Previously any exception from the final validator closed that transaction and rolled the files back. The saved receipt still described the newly staged files, and the progress journal still marked the other ten components COMPLETE. `retryValidation()` only reread that receipt; it never restored the rolled-back files/configuration. Thus a failed validation could leave persistent receipt/disk disagreement.

The displayed receipt/config step was throttled progress, not a reliable exception report. An error in a later operation could leave this label visible. The supplied headset observation has no exact exception; it does not establish what triggered the first failure. This release fixes the reproduced recovery mismatch without claiming that unseen first exception is known.

## Targeted changes

* Quest fully staged transactions are marked validation-pending before the final check and retained on failure; they are committed only after all checks pass. Default Android/content transaction rollback is unchanged.
* Quest retry restores missing managed VR mods from existing pinned cache/ported archives and generated metadata from the receipt's existing INLINE_BYTES proof. Replacement bytes must match both the source pin and original receipt SHA-256/size. No downloader is created. Existing changed mods are not overwritten.
* The user Vivecraft configuration is merged to set exactly `vrEnabled=true` and `stereoProviderPluginID=OPENXR`, retaining other settings.
* Each new/staged Quest receipt has an atomic recovery copy and SHA-256 pin beside installed.json. Missing or malformed primary JSON can be regenerated from that proof, then every installed component is revalidated. A legacy 4022 valid receipt already carries the inline/pinned component recovery sources and is supported without a backup.
* RETRY / RESUME also chooses local validation when an older active generation exists and the failed staged installation is resumable; it does not create a new installation generation.
* Missing primary AND missing trusted recovery proof fails explicitly and keeps all files. Unknown schema, missing required fields, generation/selection disagreement, unsafe paths, corrupt binaries and missing local cache do not become READY. No binary is accepted by calculating a fresh expected hash.
* Removed the redundant complete receipt JSON stringify/parse clone at validation start. The worker now reads the receipt and returns a detached VR result; activation/mutation stays with the caller after success.
* Validation retry clears the previous failed error before starting; a successful READY does not retain a stale repair warning.
* Failure messages put the actual cause before the step/path; Java Error class/message is retained. DETAILS wraps long private paths and uses persisted errors after reopen.

## Paths and persistence

All paths derive from Android `Context.getFilesDir()` and the selected instance UUID. On Quest this is `/data/user/0/net.spudzware.launcher.quest/files` (Android may expose a canonical equivalent). Receipt and recovery files are in `native-content/<id>/runtime4010/generations/<generation>/`. This is the permanent generation directory: no staging directory rename occurs. `current.json` is written only after validation passes. Managed files are relative to this same app-private root. Java/assets/cache remain under `minecraft-runtime-cache`; user config/mods remain in the instance's `game` directory. No Windows path substitution or scoped-storage exception is used. RuntimeFiles writes close the file and atomically replace the target; crash recovery does not assume an unclosed file is valid.

## Verification and limits

Production validator/retry host regression: 61 completed transfer files, 10/11 COMPLETE, actual transaction rollback removes the two fixture VR mods and reverts the Vivecraft config. Retry restores trusted cached/inline data, keeps the same generation/client mtime and 61 completed downloads, performs the full verifier, then records 11/11, 100%, READY. Reopening validates the same installed generation. The downloader override throws if any network path is attempted.

Further cases cover missing/malformed receipt, missing generated runtime config, unknown schema, missing required field, corrupt recovery proof, unavailable local repair source, missing asset, corrupt client, Windows-style paths, retained transactions, throttled progress failure, worker Error diagnostics, timeout and cancellation. Fixtures contain synthetic class/ELF data, so these tests prove validation/state/recovery behavior, not Minecraft gameplay. The actual production DETAILS Canvas is rendered and inspected on a host API-28 fixture with the error and full private path visible. This host-only minSdk override is forbidden for release builds; the release minSdk stays 29.

No physical Quest/ADB device is attached. Headset installation, this exact headset receipt, final READY and game startup require device retest. Install the update using the same signer, keep the existing instance, and use RETRY VALIDATION. Do not use Start Over for this repair.

## Reproduce focused tests from this source

From `Source/SpudzwareLauncher/native`, with the project's documented Gradle/JDK/SDK installed:

```sh
gradle :shared:testDebugUnitTest --tests net.spudzware.nativecore.runtime.RuntimeValidationTest --tests net.spudzware.nativecore.runtime.InstallProgressTest --tests net.spudzware.nativecore.runtime.QuestVrIntegrationTest --tests net.spudzware.nativecore.runtime.QuestInstallRepairTest
gradle --init-script quest/canvas-host-test.init.gradle :quest:testDebugUnitTest --tests net.spudzware.nativecore.runtime.QuestValidationFlowTest --tests net.spudzware.launcher.quest.QuestReceiptDetailsRenderTest -PspudzwareVisualTests=true -PspudzwareQuestArm64Only=true -Dspudzware.evidence.dir=/absolute/path/to/test-evidence
```

The Canvas host override is only for API-28 host tests. Do not use it in release builds. Release signing still uses `release-signing.gradle` and the already recorded signer; see `signing-identity.json` for the certificate and required external keystore. No private signing material is included in this source bundle.
