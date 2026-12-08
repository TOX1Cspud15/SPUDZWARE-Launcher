# SPUDZWARE Local Hosting and launcher updates — 0.4.0

Local Hosting uses the existing Servers page alongside Saved Servers. The original feature pages and separate Microsoft/Minecraft accounts are retained. The launcher is the local Java host and an outbound tunnel agent; the existing ServerPC API owns public routes, relay ports, and account permissions. This update does not change the central Minecraft service on ServerPC or port **25566**.

## Connect and create

Open Servers → Local Hosting → Connect SPUDZWARE Account. Use the recommended website-approved link code or a verified SPUDZWARE email account. See SPUDZWARE_ACCOUNT_LINKING.md. This is separate from Microsoft sign-in for Minecraft. The session is stored only in the operating system credential store; there is no plaintext fallback. Disconnecting SPUDZWARE closes its tunnels while locally running Java remains under the launcher’s Stop controls.

Create a hosted server with a name, available subdomain, Minecraft/server software version, RAM, view and simulation distances, and player limit. ServerPC returns the authoritative saved settings and public address. Paper retains its existing implementation. Native preparation also supports Vanilla, Fabric, Quilt, Forge and NeoForge, using official releases and controlled Java entry points. Custom remotely supplied JVM arguments remain rejected. The ServerPC deployment must accept the requested software value; backend rejection is displayed rather than hidden.

The first Start requires an explicit Minecraft EULA confirmation in the desktop interface. A remote command cannot agree to the EULA. The launcher downloads an official stable Paper build, verifies its SHA-256, and selects a compatible managed Java runtime. A version without an appropriate supported runtime produces an actionable error.

## Local ownership and settings

Files are isolated below the existing launcher data directory:

```text
local-servers/<canonical-server-UUID>/
  paper.jar
  server.properties
  eula.txt
  plugins/
  mods/
  world/
  logs/
  backups/
  spudzware-local.json
  spudzware-process.json  (while a process is owned)
```

Traversal, symbolic-link, and Windows reparse-point paths are rejected. Metadata writes use temporary files and atomic replacement; damaged cached metadata is backed up before authenticated settings replace it. Deleting a public route retains the world and other local files. Paper uses `paper.jar`. Other controlled entry points are `server.jar`, `fabric-server-launch.jar`, `quilt-server-launch.jar` and a launcher-owned `spudzware-server-args.txt` built from a verified official Forge/NeoForge installer recipe. These files and loader libraries have a native SHA-256 inventory. User-uploaded run scripts and argument files are never selected as the process entry point. The native loader selection is stored separately from the existing ServerPC settings payload.

Hosted servers bind to 127.0.0.1. The preferred port is 25565, with a free loopback port selected if it is occupied. Public listening, port forwarding, UPnP, router, DNS, and Cloudflare changes are not performed by the launcher. Hosted servers use online-mode=true, with query and RCON disabled. Only an owned, ready server process’s actual loopback port is available to the tunnel.

RAM maps directly to `-Xmx<ramMb>M`; initial heap is one quarter of that value, bounded from 256 to 2048 MB. Physical-memory checks reserve at least 2 GB or a quarter of system RAM for the operating system, account for other running or preparing hosted servers, and check currently available memory. These are PC capacity checks, not cloud plan limits. Running servers keep their current heap limit until an explicit restart. Changed settings are saved immediately and marked Restart required; the launcher does not restart a populated server automatically.

Rust owns Java, telemetry, and tunnels independently of React navigation. Stop sends `save-all flush` and `stop`, waits for graceful exit, and force-stops only its owned child after the deadline. Console output is redacted and bounded. Closing while hosting offers Cancel, Minimize to Tray, and Stop Hosting & Exit. The tray's Exit action uses the same close guard. Restore through Open SPUDZWARE or the tray icon; opening a second launcher instance also restores the main window. If the OS tray is unavailable, the UI reports that the normal Minimize button can keep hosting active. An interrupted launcher session checks recorded PID, start time, executable, and server command before reporting a recovered process. Force-stop recovery requires explicit confirmation; a reused or uncertain PID is never killed.

If preparation is interrupted before Java starts, its RAM reservation and Installing state are released. Start can be retried and reuses verified cached files. Cancelling preparation does not stop a Java process already handed off to the owned-process supervisor.

## ServerPC API and tunnel

All service requests use HTTPS to `https://api.spudzware.net`, bounded deadlines and responses, and no redirects. Mutating requests are sent once, without automatic HTTP retries.

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/auth/login` | Separate SPUDZWARE email/password session |
| GET | `/api/launcher/local-host/capabilities` | Protocol and available settings |
| GET / POST | `/api/launcher/local-host/servers` | List / create |
| PATCH / DELETE | `/api/launcher/local-host/servers/:id` | Authoritative settings / remove route |
| GET | `/api/launcher/local-host/servers/:id/status` | Real backend status |
| POST | `/api/launcher/local-host/servers/:id/agent-token` | Short-lived server-scoped tunnel credential |
| POST | `/api/launcher/local-host/servers/:id/action` | ServerPC command dispatch |

The agent token request contains a persistent device UUID and deviceName `Gaming PC`. The session token is never used as a WebSocket token. The agent accepts protocol 1 and the authoritative returned WSS URL after validation: the exact trusted API origin, HTTPS-equivalent port 443, a route below `/api/launcher/local-host/`, and token-only query parameters. The usual path is `/api/launcher/local-host/tunnel`, but the launcher does not replace a valid returned route. It does not select or alter ServerPC's relay port. A new short-lived credential is requested for each reconnect, with jitter and backoff bounded to 30 seconds. Heartbeats run every 15 seconds, supplemented by state changes and WebSocket keepalives. Unknown player counts or memory readings stay unknown.

WebSocket connection establishment is bounded, and the authenticated welcome must arrive within an absolute 20 seconds after connection. Ping or other traffic cannot extend that deadline. An unresponsive session times out and follows the existing reconnect/cleanup logic.

Commands `start`, `stop`, `restart`, `apply_settings`, and `status` execute real Rust operations and return bounded, sanitized `command_result` messages. Duplicate command IDs are suppressed. Settings pushed by ServerPC are persisted and applied through the same validation.

An expired/removed/forbidden agent credential stops reconnect attempts with a visible account error. ServerPC replacement/deletion close codes also cancel the old agent. Java remains under the local Stop controls; the launcher does not repeatedly reconnect to supersede another device. Other connection failures use bounded reconnect backoff.

`tcp_open` and `tcp_close` address independent player IDs. Binary frames contain exactly a two-byte big-endian UTF-8 ID byte length, the ID bytes, and opaque TCP payload. They use no Base64 and perform no Minecraft packet parsing. Player sockets use TCP_NODELAY, bounded queues, and backpressure. One failed player closes only that ID; tunnel disconnect drops every associated local socket. Limits include 1,024 concurrent player IDs, 256 UTF-8 bytes per ID, and 8 MiB per WebSocket message; these bound agent resource use rather than applying a cloud plan limit.

Local cleanup tracks each socket generation internally. A delayed completion from a closed socket cannot remove a newer socket opened with the same wire ID. These generation tags do not change protocol 1.

## Signed launcher updates

Settings → About shows the current version, Stable channel, Check for Updates, release notes, progress, and Download / Install. Startup checks run after the local interface is ready and do not block offline startup.

Metadata is read from `/api/launcher/update/latest?channel=stable&platform=windows-x86_64&currentVersion=0.4.0`. Artifacts must be HTTPS files below `/api/launcher/update/files/` on the exact API origin. The existing official Tauri updater performs cryptographic verification before installation. Checks cannot substitute for signature verification.

**No publisher signing key was supplied.** The updater public-key configuration is intentionally empty and installation is disabled. No private key, fabricated public key, fabricated signature, unsigned fallback, or verification bypass is included. The publisher must generate and securely retain the private key outside this source and compile the corresponding valid public key into `src-tauri/tauri.conf.json`. Sign official Tauri updater artifacts and publish their detached signatures through ServerPC’s release registry. Stop Minecraft and hosting before installation.

Official references: [Tauri updater](https://v2.tauri.app/plugin/updater/), [Paper downloads service](https://docs.papermc.io/misc/downloads-service/), and [Paper Java requirements](https://docs.papermc.io/paper/getting-started/).

## Uploaded server modpacks

Use Upload server modpack to inspect a `.zip` or `.mrpack`, choose any unknown compatible versions, review warnings and enter a subdomain and RAM. The server content plan excludes known client-only mods and client-only resources/options. It stages matching official loader files, scans required server dependencies and prepares native control metadata before a one-shot ServerPC creation request. The original upload is preserved. Only a confirmed newly owned server UUID receives the files; collisions with an existing UUID are rejected without changing that server.

Creation does not accept an EULA, start Java or overwrite another world. The resulting message names the pack, Minecraft and loader version to match on clients. If registration or local commit fails, the launcher attempts to remove only its confirmed new route. An uncertain creation/delete response is reported clearly and is not retried automatically; refresh Local Hosting before creating another route. Retained recovery files are not deleted on uncertain cleanup.

## Verification status

See V0.4_VERIFICATION.md for current measured native, interface, token-pipe, provider and Windows-package checks. Native fixtures cover the existing Paper supervisor, RAM and settings, EULA refusal, trusted service/tunnel origins, process identity, independent multiplexed sockets, bounded reconnect, cancellation and graceful saving. Official loader probes prepare Vanilla, Fabric, Quilt, Forge and NeoForge server files without accepting an EULA or starting Java. These installation probes do not establish multiplayer or public-route success.

No real SPUDZWARE account was supplied. Production device approval, password recovery mail, Windows keyring access, authenticated server creation, backend acceptance of every software family, public player connectivity and relay routing remain acceptance checks. The actual ServerPC backend reference module was not included, so the external contract suite cannot be rerun against it. Historical 0.2/0.3 reports remain in the full source and are not presented as current results.

Quilt's official installer consults Mojang metadata in Java. It requires working Java network access, including system proxy configuration where needed. The isolated Quilt probe used the build environment's proxy; it did not disable TLS verification.

The UI shows current/recent operation steps, preparation progress, server/tunnel state, returned public address, players, measured memory, configured RAM and view/simulation/player limits. Unknown telemetry remains unknown. Navigation and tray hiding retain native ownership. Automatic server-world backup scheduling is not added; imported-pack transactions create backups for client instances. The central ServerPC Minecraft port **25566 remains unchanged**. No ServerPC deployment, router, firewall or DNS mutation was made.
