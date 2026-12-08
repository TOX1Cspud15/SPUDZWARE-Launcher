# Native build inputs

The public source retains the existing Gradle/CMake build definitions. It excludes
compiled native runtime inputs so that publishing launcher code does not silently
redistribute separately licensed SDKs or Minecraft-related binaries.

`EXTERNAL-BUILD-INPUTS.json` records the expected relative paths, byte counts and
SHA-256 hashes of 61 excluded inputs from the local development tree. These are
integrity identifiers, not private keys. The standard Gradle wrapper JAR is kept.

* **Discord Social SDK:** obtain SDK 1.10.19337 through the official Discord
  Developer Portal under its terms. The original expected AAR location is
  `native/quest/libs/discord_partner_sdk.aar`. The dependency is used by both
  Android and Quest. See `native/quest/libs/README.md`. Do not redistribute the
  SDK on the assumption that the launcher licence covers it.
* **Pojav, LWJGL, MobileGlues, OpenAL, Freetype and JNA:** see
  `native/third-party/runtime/README.md`, included source archives and
  `native/shared/src/main/assets/runtime/licenses/`. Retain upstream notices and
  provide any corresponding source/relinking inputs required by their licences.
* **Vivecraft Android ports:** the corresponding 26.3 source archive is under
  `native/third-party/runtime/`. Version-specific integration and patch tooling
  is retained in `scripts/`; exact runtime pins are in the native asset JSON
  manifests. Other versions may require obtaining the upstream source/artifacts
  identified by those manifests. Rebuild and check licence requirements before
  distributing a combined binary.
* **OpenXR, ByteHook and other Maven dependencies:** Gradle resolves these from
  the configured public repositories. Their individual licences still apply.

Private publisher credentials, SDK installations, game installations and managed
Java downloads are not source dependencies to commit. Do not replace missing
inputs with arbitrary files or disable integrity/signature checks to make a build
pass. The clean-machine native dependency bootstrap still needs work; no native
APK build from this public snapshot has been claimed as verified.
