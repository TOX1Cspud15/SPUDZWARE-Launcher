# Current cross-platform architecture

Windows remains the working Tauri 2 / React/Vite / Rust `launcher-core` app with
identity `net.spudzware.launcher`, version 0.4.0. It is unchanged. A separate
`native/` Gradle project now contains real Android and Quest build targets; no
Windows module was extracted/replaced to create them.

| Target/module | Implemented boundary | Remaining |
| --- | --- | --- |
| Windows Desktop | Existing auth, game/hosting/mods/loaders/PCVR/updater/UI | Previously documented live acceptance |
| native/shared | Public config, direct Device Code/auth chain, encrypted storage, instance model, capabilities, diagnostics | Browser adapter, native SPUDZWARE/services, game/mod/download cores |
| native/android | Native phone UI/account/instances/device/touch editor; service lifecycle target | JVM/graphics/game/controls, real hosting/tunnel, browser PKCE and remaining product features |
| native/quest | ARM64 C++ OpenXR stereo Home/world panel/controller input plus shared auth | Headset acceptance and actual Minecraft VR integration |

The native config reuses publisher Client ID/authority environment names and the
existing Microsoft endpoints/scope. Development overrides are explicit and gated
by app DEBUG. Android/Quest use Android Keystore, never desktop credential APIs or
localhost callbacks. Native Device Code connects directly to Microsoft; ServerPC
remains relevant to SPUDZWARE linking/hosting, not Microsoft authentication.

Native instance metadata includes Minecraft/loader/version, mods, Java runtime,
RAM, performance, VR and per-platform compatibility reasons. It is stored
atomically in app-private storage; it is not yet an import/export adapter for
desktop worlds/instances. The native runtime resolver refuses uncertified game
launches. Android capability allows future hosting; Quest hard-denies it without
override at the shared platform and native action boundaries.

Shared native logic is intentionally a bounded Java adapter rather than a giant
rewrite of desktop Rust. Future metadata/download/mod/service reuse must preserve
the current protocol/security behavior and add ABI/platform/VR checks. Windows
updater/signature enforcement and all existing desktop modules remain intact.
