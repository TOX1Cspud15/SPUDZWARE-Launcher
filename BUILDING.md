# Building SPUDZWARE Launcher

## Windows 10/11

Use a 64-bit Windows machine, stable Rust with the `x86_64-pc-windows-msvc` target, Node.js 22+, Microsoft C++ Build Tools, and WebView2. The NSIS build checks for WebView2 and can download its bootstrapper.

```powershell
npm ci
npm run build
cargo test -p launcher-core
cargo check -p spudzware-launcher
npm run desktop
npm run release
```

The installer is placed in `target/release/bundle/nsis/`. The standalone executable is `target/release/spudzware-launcher.exe`. Production builds embed `dist`; they do not require Vite. Windows unsigned development binaries can display reputation warnings until the publisher supplies code signing.

Version 0.4.1 uses a newly built NSIS installer containing the current application. Build with `npm run release -- --bundles nsis -- --locked`. Package the resulting executable and installer using `scripts/package_release.py`; the script checks their PE resources and does not alter the executable. The old `scripts/package_windows.py` and `ApplyUpdate.ps1` describe the historical 0.2.0 manual-update package and are retained for reference; do not use them to package current releases.

The private-stdin Minecraft token bootstrap is bundled in the Rust core and supports Java 8+. Its source is under `crates/launcher-core/resources/java/`. A JDK is not needed for a normal Rust build. After editing the Java source, use a JDK 17+ to run `python3 scripts/build_token_bootstrap.py`, then `python3 tests/token_pipe_integration.py` before rebuilding the launcher.

## Linux

Install the Tauri 2 prerequisites, including WebKitGTK 4.1 and GTK development packages. For Debian/Ubuntu:

```sh
sudo apt update
sudo apt install build-essential libwebkit2gtk-4.1-dev libxdo-dev libssl-dev librsvg2-dev libayatana-appindicator3-dev patchelf
npm ci
npm run desktop
npm run release -- --bundles deb
```

Linux authentication needs an unlocked Secret Service-compatible credential store. No plaintext token fallback is implemented. Runtime execution needs the matching system WebKitGTK/GTK libraries. Cross-platform code is present; Windows remains the primary product target.

## Configuration before public distribution

1. The existing public SPUDZWARE application ID `bc47c2df-bfa1-4ae4-8968-51e5a424ac21` and `consumers` authority are configured. Preserve them. `MICROSOFT_ENTRA_SETUP.md` documents the publisher's existing registration, redirect/device-code and Minecraft API approval requirements. Normal account UI requires no developer OAuth entry. Do not borrow another launcher's identity or embed a client secret.
2. The supplied updater public key and exact Stable ServerPC HTTPS endpoint are already configured. Keep `bundle.createUpdaterArtifacts: true` and `plugins.updater.requireSignedVersion: true`. Follow `AUTO_UPDATE.md` to build/sign future releases on the publisher PC using `scripts/build_signed_release.ps1`, verify the signed version and prepare the existing manifest with `scripts/prepare_launcher_release.mjs`. Keep the matching private key/password outside the source. The delivered unsigned Windows package is a manual bootstrap; it cannot be published as an OTA update.
3. Use your own Windows code-signing certificate and release identity. Never put signing secrets in the repository.
4. Complete real-account Minecraft launch, Windows installer, modpack, and PCVR acceptance checks listed in `docs/RELEASE_CHECKLIST.md`.

Node and Rust dependencies are pinned by their lockfiles. Use `npm ci` and `cargo build --locked` for reproducible dependency resolution.

## Verification commands

```sh
cargo fmt --all -- --check
cargo test --locked -p launcher-core
npm run build
npm run test:ui
npm run test:stability
npm run test:hosting-ui
npm run test:auth-ui
npm run test:services-ui
npm run test:packs-ui
npm run test:token-pipe
npm run test:updater-ui
node tests/publisher_release_tools.mjs
SPUDZWARE_SERVERPC_REFERENCE=/absolute/path/to/backend/local-host-service.js npm run test:serverpc-contract
SPUDZWARE_PROBE_DIR=/absolute/isolated/scratch/path cargo run --locked -p launcher-core --example hosting_probe
```

The Paper probe retrieves current official metadata and a verified artifact; it does not accept the EULA or start Java. The contract suite requires the actual ServerPC reference module, which was not included in the current source attachments. Browser suites require Playwright-compatible Chromium and can use `SPUDZWARE_BROWSER_PATH`. The new authentication suite uses an isolated React/native-bridge fixture, not a live account. The token-pipe fixture requires Java and a JDK compiler. Native Linux captures additionally require Xvfb, xdotool, ImageMagick, GTK/WebKitGTK, and its process helpers; the included capture harness reflects the historical verification environment. These checks do not assert production-account authentication, public player routing, Windows execution, signed installation, or headset operation.

The current core test environment used Rust 1.99.0, one build job, development/test debug info disabled, and one code generation unit. The Windows cross-build uses cargo-xwin, Microsoft's CRT/SDK, LLVM 18.1.3, and NSIS. Tauri's Linux-host CLI also probes tray libraries while cross-bundling; install `pkg-config` and `libayatana-appindicator3-dev` on that build host and use `TAURI_LINUX_AYATANA_APPINDICATOR=1` if required. If NSIS is installed privately, set `NSIS_PATH` to its real share/nsis directory. Tauri removes `NSISDIR` from the makensis child process; a private makensis wrapper must restore that actual data path before invoking the official binary. This does not add a Linux runtime dependency to the Windows app. See AUTH_UPDATER_VERIFICATION.md for current outcomes and host profile overrides; V0.4_VERIFICATION.md is the initial release report.

The development GitHub workflow builds only a manual unsigned installer using a
bundle-only `createUpdaterArtifacts: false` override. Production signatures are
created on the publisher PC with the existing private key. That override never
disables the runtime public-key or signed-version checks. See AUTO_UPDATE.md for
the complete version/build/sign/verify/ServerPC publishing sequence.

## Current quality checkpoint

Version 0.4.1 / native 4006 builds and remaining acceptance are recorded in
`docs/QUALITY_UPDATE_0_4_1.md`. New local checks: `node tests/ui_quality.mjs`; native
rendering uses `-PspudzwareVisualTests=true -Pandroid.useAndroidX=true` and the
`PhoneQualityRenderTest` suite. Run automated build/test commands with time limits.
