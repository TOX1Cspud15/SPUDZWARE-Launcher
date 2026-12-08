# Current Quest build — dev5 / 4005 — PASS

2026-10-10 UTC. :quest:assembleDebug compiled current Java and ARM64 C++ OpenXR
project, linked real libspudzware_quest.so/OpenXR loader and produced
native/quest/build/outputs/apk/debug/quest-debug.apk. Delivery SPUDZWARE-Quest-debug.apk;
package net.spudzware.launcher.quest, version 4005, min API29/target32.
Debug signature/APK CRC/version/public Microsoft ID/consumers/API inspected.
This is a real Quest VR target, not a renamed phone APK. Physical startup/controller/
comfort/authentication acceptance remains NOT RUN. No Minecraft game VR support
is claimed: actual game JVM/renderer and certified bridge are still absent.

The Home uses large actions and a usable-VR Change selector; Account separates
LINK YOUR SPUDZWARE ACCOUNT (existing email/session API) and CONNECT MICROSOFT
(real direct Device Code). Shared/build.gradle supplies the public ID automatically.
Both-hand input host checks: 19 PASS; Back/config/usable-version checks: 15 PASS.
Quest Local Hosting remains blocked by Platform.QUEST(false), no override/service.

Pinned build requirements: JDK17/compiler/jlink, Gradle8.11.1/AGP8.9.2,
SDK35/BuildTools35.0.0, NDK27.2.12479018, CMake3.22.1 and OpenXR loader1.1.53.
On a configured machine: cd native && ./gradlew :quest:assembleDebug.
Sideload only for legitimate developer-mode acceptance; no release keys needed.
Quest2/Pro/3/3S are target models, not certified gameplay/comfort results.

---

## Historical checkpoint / prior evidence

# Current source — dev4 / versionCode 4004

This target has NOT been rebuilt here. Toolchain blocker and exact current
implementation/acceptance status are in PROGRESS.md and BUILD_TEST_REPORT.md.
The supplied older dev2 packages lack the new public-ID, account, catalog and
metadata changes. Commands below apply on a machine with existing toolchains.
Official public Microsoft ID defaults to bc47c2df-bfa1-4ae4-8968-51e5a424ac21,
authority consumers; production users do not enter an ID. Native SPUDZWARE sign-in
uses existing POST https://api.spudzware.net/api/auth/login, not a website link.

---

## Historical dev2 build evidence / reusable requirements

# Quest development build — 0.4.0-native-dev2

Separate real ARM64 OpenXR app: net.spudzware.launcher.quest, version code 4002,
minimum API 29, target 32. Quest development-mode sideload target, not a renamed
phone APK or store-ready release. Real headset execution remains unverified.

Use the existing JDK 17, SDK 35/Build Tools 35.0.0, NDK 27.2.12479018, CMake
3.22.1, Gradle wrapper 8.11.1/checksum and AGP 8.9.2:

```sh
cd native
./gradlew :quest:assembleDebug
adb install -r SPUDZWARE-Quest-debug.apk
adb shell am start -n net.spudzware.launcher.quest/.QuestActivity
```

Project output: quest/build/outputs/apk/debug/quest-debug.apk. Delivery:
SPUDZWARE-Quest-debug.apk. Debug signature, ARM64 app/OpenXR loader/C++ libraries,
VR manifest and Khronos license asset are verified. No release key was used.
Use -r with a matching development certificate to retain configuration/accounts.
Do not uninstall/clear data to resolve a certificate conflict without backups.

Development targets: Quest 2, Pro, 3, 3S; **none is headset-certified here**.
Requires ARM64 Android, OpenXR Android runtime, head tracking and GLES 3. No
actual Quest runtime exists in the software phone emulator. Target 32 remains
a sideload choice, not current store-submission compliance.

Home now has original procedural block-valley geometry, depth/fog, limited
particles, transparent spatial cards, existing SPUDZWARE logo, profile, selected
instance/version and strongest Play action. Both controller aim/trigger rays,
hover/pressed visual feedback and optional haptics are coded. Trigger captures
only a valid hit and selects once on matching release. No stale-focus fallback.
A/X confirms, B/Y/Menu goes back, horizontal stick navigates buttons, vertical
stick scrolls lists/settings. Focus/tracking/page loss cancels press captures.
Java canvas/native pointer use the same 1280×720 hitbox layout. UI scale/distance,
pointer hand, haptics and Home graphics apply to the launcher. Movement/turn/
game performance preferences are stored for future game integration.

Microsoft Device Code/config/auth is unchanged. Account displays Microsoft's
returned URI/code/countdown in large VR text. Public publisher variables and
debug-only public ID intent setup remain documented in native/README.md.
Minecraft AppID approval is externally pending per user; this is not an auth
rewrite. Quest hosting is hard false and no hosting code/runner/service is in
its APK. Play truthfully reports the absent Minecraft VR game runtime. It does
not download unverified Vivecraft or claim successful Minecraft VR gameplay.

15 native input scenarios passed; package compiles. Use QUEST_TEST_PLAN.md for
physical rays/hitboxes/releases/back/scroll/comfort/frame-pacing acceptance.
No headset screenshots or frame-rate measurements are fabricated.
