#4082 release candidate

Baseline: checkpoint/user-confirmed4081, commit02d2e82c5e5e0effa1f4e397b79e9c625dab0be0. The signed4081 APK remains unchanged in Output. Original4065 source/APK and Old remain untouched. The user confirmed repeat visible/playable Minecraft in both eyes on the current delivered build; installed identity/config were not independently read back because USB debugging was unauthorized.

4082 restores4077 canvas artwork on main launcher pages and removes manual test entry controls from the release UI. Normal Play admits only the pinned1.21.11/Fabric0.19.5/Vivecraft1.21.11-1.3.7 combination with the selected default host and valid recipe. This is local user-accepted admission, not global VERIFIED version metadata. Existing ownership, file integrity, native generation and receipt validation remain in force. Other combinations are not promoted.

Preserve: same-process host, retained loading panel, final game handoff/fade, all runtime/shared code,18 native libraries, original rendering assets, Android manifest windows/lifecycle, RAM settings and the saved surface-lifetime choice. No config file migration/writes. Historical test implementations remain internal to prevent removal of a possibly necessary compatibility action; automated regression tests remain in source. The internal nativeDiagnostics/debuggable capability and existing development signing certificate remain deliberately unchanged. This is a release candidate for owner acceptance, not a public-store production-hardening claim.

For a local APK rebuild: run prepare.py with Python3.11+ to hash-check4081 and extract its exact18 libraries into Build/release4082/frozen-libs. Use the existing native Gradle project and existing private signing configuration; never copy keys/passwords into this folder. Add --init-script scripts/quest-release4082/native-staging.gradle (absolute path from repo root) and these properties:

- spudzwareQuestReleaseUi=true
- spudzwareQuestNativeDiagnostics=true
- spudzwareQuestTaskIdentityTest=true
- spudzwareQuestHeapTagging=off
- spudzwareQuestRuntimeHost=true
- spudzwareQuestRuntimeHostDefault=true
- spudzwareQuestArm64Only=true

Use :quest:assembleRelease, one worker/no parallel tasks, and the established Android SDK/JDK17/Gradle8.11.1. Inspect actual signed APK package/certificate and compare all18 ELF hashes/assets/resources and manifest contract against4081 before delivery. These flags are essential: a generic release build with default flags is NOT equivalent. Verification receipts for this candidate are in Reports/release4082.

No installation is authorized by preparation. Before release promotion, obtain approval for this exact APK, verify normal Play, both-eye menu/world/gameplay/controllers/tracking, normal exit and relaunch physically on Quest3S. User confirmation for4081 does not verify4082. Keep4081 as rollback; never uninstall or clear data to circumvent Android version restrictions.
