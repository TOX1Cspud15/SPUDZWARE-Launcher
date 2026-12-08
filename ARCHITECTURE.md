# Architecture

The frontend sends typed action requests to a single Tauri command. Rust owns authentication, local files, downloads, compatibility checks, and processes. Frontend navigation never stops background operations.

## Service boundaries

| Module      | Responsibility                                                                                       |
| ----------- | ---------------------------------------------------------------------------------------------------- |
| `model`     | Stable serialized instance, settings, account, task, and server types                                |
| `storage`   | SQLite schema migration guard, metadata, settings, session records, local logging                    |
| `security`  | Path/host validation, checksum verification, archive extraction, atomic file writes, token redaction |
| `download`  | Async HTTP, bounded concurrency, URL deduplication, verified cache, task events, cancellation        |
| `minecraft` | Official manifests, loader profiles, libraries, natives, assets, launch argument construction        |
| `java`      | Runtime inspection, required-major selection, private Temurin installation                           |
| `auth`      | Device OAuth, Xbox/XSTS, Minecraft entitlement/profile, refresh and OS credentials                   |
| `provider`  | An asynchronous provider interface and legal Modrinth implementation                                 |
| `mods`      | Frozen dependency plans, compatible installs, snapshots, local file import, metadata scans           |
| `packs`     | Safe `.mrpack` preview, allowed downloads/overrides, import and reference-only export                |
| `worlds`    | Backups, snapshots, transactional restoration, world and screenshot operations, log diagnostics      |
| `vr`        | Published Vivecraft compatibility, SteamVR process checks, PCVR setup and supported config           |
| `diagnostics` | Redacted bounded logs/crash reports, early panic records and previous-session lifecycle |
| `tasks` | Actual stages/progress, cancellation ownership and interrupted-operation journal |
| `spudzware_account` | Separate OS-keyring service session, exact-origin typed HTTPS client and deadlines |
| `local_host` | ServerPC settings/identity validation, isolated local records, capacity admission and hosting dispatch |
| `local_server` | Official Paper/Java preparation, explicit EULA, loopback child process, console and graceful save/stop |
| `local_host_agent` | Scoped protocol-1 WebSocket credentials, commands, heartbeats and bounded independent raw TCP streams |
| `launcher_update` | Stable Windows release metadata and exact-origin artifact validation |
| `src-tauri/updater` | Existing official Tauri signature verification/download/install, cancellation and maintenance guard |
| `lib`       | Request routing, instance locks, process lifecycle, persistent process markers and events            |
| `src-tauri` | Restricted desktop capabilities, window lifecycle, single instance, event bridge                     |

SQLite stores metadata as JSON plus schema version 1; binary files stay on disk. An instance is identified by a UUID and never by its display name. Mutating instance operations acquire a per-instance asynchronous lock. Minecraft must be stopped before modifications and world backups.

## Data layout

The operating system supplies the app-local data root (`net.spudzware.launcher` in the desktop build). It contains `launcher.sqlite`, `instances`, `downloads`, `cache`, `java`, `logs`, `backups`, and `settings`. Each instance has `instance.json` and `.minecraft` with its own mods, configs, saves, screenshots, packs, natives, launch metadata, and logs. Shared verified assets/libraries/clients live under `downloads`. Authentication secrets live only in the OS credential store.

Runtime process markers record PID and OS start time, preventing an instance from being modified after a launcher crash while its game process remains alive. Normal window closing is blocked while games or service requests are active; minimize remains available.

The 0.2.0 addition uses `local-servers/<canonical UUID>` for Paper files and a separate persistent device UUID. Rust owns hosted Java and agents across frontend navigation. Recorded local-server processes additionally require executable and command identity before recovery controls can affect them. ServerPC owns public addresses and routes; the launcher listens only on loopback and connects outward. Close protection includes hosting/tunnels/recovered processes, with a graceful Stop Hosting & Exit path. Schema version remains 1, and damaged metadata is isolated or preserved for explicit recovery.

## Trust boundaries

Only allowlisted HTTPS artifact hosts are fetched. Redirects must stay on that allowlist. Archives reject traversal, Windows reserved names, symbolic links, and excessive expansion. Provider hashes are verified before use. Minecraft JVM and game arguments are passed as argument arrays, never shell commands. Logs redact known Minecraft tokens and common token fields. Frontend project descriptions are plain text, with no third-party HTML or JavaScript execution.

Downloads emit task updates at a bounded cadence. UI state reloads on metadata changes; console output is polled only while Logs is open. UI view mode has no mock backend.


## 0.4.0 extensions

`loaders.rs` is the shared official release/profile/installer adapter layer for client instances. `server_loaders.rs` adds controlled native server entry points, hashed install inventories and separate loader selection metadata without changing the ServerPC settings wire contract. Client and server registries can report different availability; old Forge server recipes are disabled before route creation.

`safe_archive.rs` bounds uploaded content; `pack_workflow.rs` extends the existing pack models/provider downloader with private staging, reviews bound to SHA-256, imported ownership inventories, update transactions and filtered exports. Existing `packs.rs` entry points delegate to this shared workflow. Worlds, screenshots, provider mod management and original account/VR paths remain in their existing modules.

`service_flow.rs`, `spudzware_link.rs` and `password_recovery.rs` own attempt identity, cancellation and expiring in-memory secrets. `spudzware_account.rs` retains OS-only service credentials. The frontend receives public step/account information, with no link secret, reset grant or service token. Separate Microsoft and SPUDZWARE accounts are retained. The authentication/updater follow-up is described below.

## Authentication and updater follow-up

`microsoft_config.rs` selects an explicitly enabled saved public-client override or build default and validates consumers/common audience. `microsoft_credentials.rs` serializes bounded blocking OS-keyring access, holds the IO gate through late-write rollback and separates user-accepted credential commits from cancellable network work. `auth.rs` records the grant's originating registration and rotates refresh tokens; `microsoft_pkce.rs` retains ownership of the strict ephemeral loopback callback. Only public account/stage information reaches the frontend.

`launcher_update.rs` validates the existing Stable wire manifest and exact trusted HTTPS artifact path. `src-tauri/updater.rs` continues through the official Tauri SDK with mandatory artifact and signed-version verification, cancellable download and an expiring in-memory prepared update. Installation is a separate command guarded by the existing maintenance/process/task lifecycle; hosting is stopped only after explicit user authorization. No background metadata check installs a release. See AUTO_UPDATE.md for publisher preparation.

## Current Microsoft Phase 1 checkpoint

The existing Windows frontend and native dispatch remain in place. The public
`MicrosoftConfig` model owns client resolution, consumers/common audience, root
localhost redirect, optional native Android redirect metadata and service
endpoints. Settings carry a separate explicit override-enabled flag. Legacy
explicit saved registrations migrate without losing their accounts; publisher
defaults are no longer copied into development settings.

`microsoft_setup.rs` provides public-only diagnostics, an isolated configuration
save and a bounded cancellable real device-request/secure-storage probe. The
Advanced settings component embeds the publisher guide. Accounts retains
SPUDZWARE controls and adds Microsoft UUID, status and recorded login method.

The Windows PKCE listener owns its sockets and state. Pending device grants
have native expiration cleanup independent of frontend polling. Device polling
never lowers the provider interval, and slow_down adds five seconds. The auth
chain accepts named Java entitlements and validates the returned Java profile.
Client installation uses the existing verified/refreshable account path before
Minecraft files are downloaded. Credential storage and refresh retain the
original registration even if the current development override changes.

Android/Quest applications and their native authentication/Keystore adapters
are not implemented in this checkpoint. Android targets cannot use desktop
localhost or desktop credential adapters. No Android package or signing hash
is invented, and no mobile readiness or Minecraft/VR support is claimed.
Phase 2 remains gated on completing Phase 1; see PROGRESS.md.
