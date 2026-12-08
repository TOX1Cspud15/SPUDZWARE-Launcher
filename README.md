# SPUDZWARE Launcher

Minecraft Java instances, mods and modpacks across **Windows, Android and Meta Quest**.

SPUDZWARE is an independent launcher project. This repository contains the current
launcher source, platform integration code, tests, build tooling and third-party
source/notices. Minecraft ownership and Microsoft authentication are still required
to play. Minecraft and Java runtime downloads are not included here.

## Platforms and source layout

| Platform / component | Source | Version in this snapshot |
| --- | --- | --- |
| Windows desktop | `src/`, `src-tauri/`, `crates/launcher-core/` | 1.1.15 |
| Android phone | `native/android/` | See `native/android/build.gradle` |
| Standalone Meta Quest | `native/quest/` | 0.7.26 / 4138 |
| Shared Android / Quest services | `native/shared/` | Shared native project |
| Launcher update publishing tools | `serverpc/updater/` | Source only |
| Build and development tools | `scripts/` | Platform-specific |

The Windows application uses React, TypeScript, Tauri 2 and Rust. Android and Quest
use Java/C++ with Gradle; Quest includes OpenXR integration. Features include
isolated instances, version/loader selection, mod management, account integration
and platform-specific game controls. Compatibility varies by Minecraft version,
loader and device. Source publication is not a claim that every combination has
been tested on hardware.

## Build Windows

Install Node.js 22+, stable Rust and the [Tauri prerequisites](https://v2.tauri.app/start/prerequisites/).
On Windows these include Microsoft C++ Build Tools and WebView2.

```sh
npm ci
npm run desktop
```

Build the frontend with `npm run build`, or an application bundle with
`npm run release`. `npm run dev` is a browser UI preview; filesystem, authentication
and game launching require the desktop application.

Microsoft application IDs are public identifiers, not passwords. Developers
distributing their own builds should configure their own registered application
and appropriate Minecraft API access. See [Microsoft setup](MICROSOFT_ENTRA_SETUP.md).
Do not reuse SPUDZWARE's publisher signing identity or present a fork as an official update.

## Build Android / Quest

Use JDK 17, Android SDK 35, Build Tools 35.0.0, NDK 27.2.12479018 and CMake 3.22.1.
The wrapper pins Gradle 8.11.1. Configure `ANDROID_HOME` and `JAVA_HOME` locally.

**Native builds have external inputs.** The public source deliberately excludes
compiled runtime JARs, native libraries and the separately licensed Discord Social
SDK. Obtain or rebuild these dependencies before attempting an APK build. Exact
expected paths and hashes are recorded in
[EXTERNAL-BUILD-INPUTS.json](docs/EXTERNAL-BUILD-INPUTS.json); read
[native dependencies](docs/NATIVE-DEPENDENCIES.md) and the retained third-party
notices first. This snapshot is not yet a one-command, clean-machine APK build.

After satisfying those dependencies, from `native/`:

```sh
./gradlew :android:assembleDebug --max-workers=1
./gradlew :quest:assembleDebug --max-workers=1
```

Use `gradlew.bat` on Windows. Release signing is configured through environment
variables in `native/release-signing.gradle`; no keystores or passwords are
provided. Your own signing key will not update an existing official installation
in place. Back up instance data before changing installed packages.

## Tests and development

```sh
npm run build
npm run test:core
```

Additional source tests are under `tests/`, `crates/launcher-core/tests/` and the
native modules. Some older tests refer to private capture output, local SDK paths,
external runtime inputs or live service fixtures that are not included. They need
local configuration and are not represented as a passing public CI suite.
Historical documents are retained for implementation detail; their old release
numbers and verification statements should not be treated as current acceptance.

SPUDZWARE hosting is currently out of service. Hosted account, update and relay
endpoints may therefore be unavailable. This repository does not include the
private hosting service, customer database, Minecraft worlds or server registries.

## Contributing

Bug reports and focused pull requests are welcome. Include the platform, launcher
version, Minecraft version, loader and redacted logs. See
[CONTRIBUTING.md](CONTRIBUTING.md). Never publish account tokens or personal data.

## Licence

Original SPUDZWARE launcher source is licensed under **GNU GPL version 3**
(`GPL-3.0-only`), unless a file carries another applicable notice. See [LICENSE](LICENSE).
Copyright (C) 2026 **SPUDZWARE**. SPUDZWARE retains ownership of its original code;
the licence grants others permission to use it under its terms.
Third-party code retains its own licences and copyright notices; the root licence
does not relicense it. See [NOTICE.md](NOTICE.md),
[native notices](native/THIRD_PARTY_NOTICES.md) and
[runtime source information](native/third-party/runtime/README.md).

Minecraft is a trademark of Mojang Studios. This is an independent project and is
not an official Mojang, Microsoft, Meta or Discord product.
