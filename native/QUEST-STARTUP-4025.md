# Quest 4025 startup correction

Continue this tree. Quest is 4025/dev25; Android stays 4019 and Windows stays 0.4.6.

The exact old runtime pattern was `\$\{([^}]+)}`. Android ICU rejects its final
unescaped `}` at index 12. It lived in `MinecraftMetadata.expand`, called by
`RuntimeLaunchPlan` after full receipt/controller verification and before JNI.
The controller JSON parser was already structured and is unchanged.

The shared placeholder expander now uses literal scanning, preserves replacement
values and fails malformed/missing parameters with useful IOException messages.
It retains all current canonical path, receipt recovery and validation changes.
No game-version special case, skip-validation path or download change was added.

Regression tests:
- `MinecraftLaunchArgumentsTest` (12 new tests, including 25 version/loader
  launch-plan fixture combinations and special/malformed/optional input).
- `QuestValidationFlowTest` (17 tests, including READY -> real launch plan and
  malformed controller failure; synthetic host fixtures, no JNI/game execution).
- Existing RuntimeCore, ManagedRuntimePaths, QuestVrIntegration and
  QuestBindingContract suites.
- `python3 tools/verify_launch_placeholder_icu.py` (native host ICU diagnostic).

Use the existing Gradle project/JDK 17/SDK 35/NDK 27.2 setup. Build only
`:quest:assembleRelease -PspudzwareQuestArm64Only=true`. Supply the existing
SPUDZWARE_QUEST_KEYSTORE, KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD and CERT_SHA256
environment variables. Alias is androiddebugkey and certificate SHA-256 is
fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0.
The keystore/passwords are intentionally outside source. Never replace the key.
For this existing targetSdk 32 standalone package, the established
`quest/unsigned-validation.init.gradle` + `-PspudzwareUnsignedValidation=true`
combination disables only the existing Play Store target-SDK lint check; the
configured accepted signing environment still signs the release. Always verify
the exact output with `apksigner verify --verbose --print-certs` before delivery.
Do not apply `canvas-host-test.init.gradle` to release tasks.

Raw evidence and the final APK report are in
`CheckpointEvidence/SPUDZWARE-QUEST-4025-STARTUP`. The current source bundle's
manifest pins every included file. Physical Quest install/Minecraft startup
were not tested for 4025: no ADB device was connected. Retest PLAY on the existing
instance; no uninstall or Minecraft redownload is required by this change.
