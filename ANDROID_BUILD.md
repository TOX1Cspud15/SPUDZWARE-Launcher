# Current Android build — dev5 / 4005 — PASS

2026-10-10 UTC. :android:assembleDebug compiled the current phone project and
ARM64/x86_64 hosting runner. Output native/android/build/outputs/apk/debug/android-debug.apk;
delivery SPUDZWARE-Android-debug.apk, package net.spudzware.launcher.mobile.
Debug signature, APK CRC, public Client ID/consumers/API origin and version inspected.
AAB was NOT BUILT this pass; old dev2 AAB remains historical. Physical startup,
Minecraft ownership login, service session and external hosting acceptance NOT RUN.
Actual Minecraft client JVM/renderer/loader launch and full .mrpack import remain absent.

Native Microsoft config comes from shared/build.gradle, default public ID
bc47c2df-bfa1-4ae4-8968-51e5a424ac21, authority consumers. Real Device Code is
primary until an actual Android browser redirect is registered; no invented MSAL
signature. SPUDZWARE uses existing POST https://api.spudzware.net/api/auth/login
and an independent encrypted service session. Hosting engine and tunnel unchanged.

Pinned requirements: JDK17 with compiler/jlink, Gradle8.11.1, AGP8.9.2, SDK35,
BuildTools35.0.0, NDK27.2.12479018. Do not reinstall/rebuild in this checkpoint.
On a configured machine: cd native && ./gradlew :android:assembleDebug.
Minimum API26; hosted server runtime currently ARM64/x86_64; hardware/thermal/
RAM/storage checks apply. Game-client device support is not yet certified.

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

# Android development build — 0.4.0-native-dev2

Real native phone app, package `net.spudzware.launcher.mobile`, version code 4002.
Android APK, debug-signed AAB and device-probe APK compile. Client Minecraft is
not integrated. Hosting engine/source exists; real Android server/public relay
execution remains unverified in this environment.

Requirements: JDK 17; Android SDK 35 / Build Tools 35.0.0; **NDK 27.2.12479018**;
network access to official Android/Maven sources. Gradle wrapper 8.11.1 and its
SHA-256, AGP 8.9.2 are retained. Set JAVA_HOME and ANDROID_HOME. No dependencies
need reinstalling in the saved workspace. Build from `native/`:

```sh
./gradlew :android:assembleDebug :android:bundleDebug
# Focused host tests only, when hosting code changes:
./gradlew :android:testDebugUnitTest
# Optional physical-device probe:
./gradlew :android:assembleDebugAndroidTest
```

Outputs: android/build/outputs/apk/debug/android-debug.apk;
android/build/outputs/bundle/debug/android-debug.aab;
android/build/outputs/apk/androidTest/debug/android-debug-androidTest.apk.
Delivery names: SPUDZWARE-Android-debug.apk; SPUDZWARE-Android-debug.aab;
SPUDZWARE-Android-device-tests.apk. APK/AAB development signatures are verified.
AAB cannot be sideloaded directly. No release/updater key is needed or embedded.

```sh
adb install -r SPUDZWARE-Android-debug.apk
adb shell am start -n net.spudzware.launcher.mobile/.LauncherActivity
# Optional probe; real Java download/network is required, no EULA/world changes:
adb install -r SPUDZWARE-Android-device-tests.apk
adb shell am instrument -w net.spudzware.launcher.mobile.test/net.spudzware.launcher.mobile.HostingInstrumentation
```

Use `-r` to retain account configuration/worlds when the debug certificate
matches. Do not uninstall or clear app data to resolve a certificate conflict
without exporting worlds first. No public Client ID or signing key was invented
for this build; existing Microsoft production/dev resolution is unchanged.
Public publisher build variables remain SPUDZWARE_MICROSOFT_CLIENT_ID and
SPUDZWARE_MICROSOFT_AUTHORITY. The Account developer page preserves an explicit
public development override. Microsoft AppID approval is externally pending per
user. Existing installed override/secure account storage survives a valid -r.

Launcher UI minimum: API 26+. Hosting runner ABIs: **ARM64 and x86_64 only**;
API 26+, Android Keystore, internet, at least 3 GB total RAM and safe available
RAM (minimum 512 MB server allocation), 2 GB free storage. 6 GB+ RAM and a
charger/Wi-Fi are recommended for practical testing. These are enforced checks,
not device/version certification. Only official stable releases with Java
17/21/25 metadata are prepared. Paper is experimental; other server loaders are
not offered. Client-game compatibility remains unverified/absent.

Hosting requests notification permission only for the persistent server status/
Stop action. Foreground specialUse, internet and wake lock serve hosting. No
contacts, SMS, calls, location, camera, microphone or broad-storage permission.

Device-probe APK verifies startup/navigation/Back and a real Android OpenJDK 17
child using -version; it does not accept the Minecraft EULA or touch accounts/
worlds. Compiled here, not executed: no attached device, and software API 35
emulator boot timed out without KVM. Real server/relay steps are in
ANDROID_LOCAL_HOSTING.md. No hardware screenshots are claimed.
