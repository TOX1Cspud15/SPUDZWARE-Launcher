# Signed launcher updates — 0.4.0 follow-up

Settings → About uses the existing official Tauri updater. The supplied **public**
key is compiled in; signature verification and signed-version enforcement are
mandatory. The publisher's private key and password stay on the publisher PC.
Neither secret is in this source or the delivered Windows package.

## Endpoint and manifest

The existing endpoint, Stable channel and Windows platform are unchanged:

```text
https://api.spudzware.net/api/launcher/update/latest?channel=stable&platform=windows-x86_64&currentVersion=0.4.0
```

The running application's compiled version replaces `0.4.0` in requests. A 404
shows **No launcher release is published on this channel**; 204 or a version at
or below the running version shows **Up to date**. Offline checks show a retryable
message and do not block startup, installed instances or local navigation.

The public response retains Tauri's existing wire format:

```json
{
  "version": "0.4.1",
  "notes": "Publisher release notes",
  "pub_date": "2026-10-09T12:00:00Z",
  "platforms": {
    "windows-x86_64": {
      "signature": "CONTENTS-OF-THE-MATCHING-TAURI-.sig-FILE",
      "url": "https://api.spudzware.net/api/launcher/update/files/SPUDZWARE-Launcher-0.4.1-Windows-x64-Setup.exe"
    }
  }
}
```

The example signature is a placeholder, never usable metadata. Use the generated
manifest below. Artifact URLs must use exactly `https://api.spudzware.net`, the
existing `/api/launcher/update/files/` path and a safe filename without query
parameters. No alternate origin, HTTP, unsigned artifact or verification bypass
is accepted. The RFC 3339 date, Stable version and Windows artifact are validated.
Release notes are displayed as text.

## Download and installation behavior

Download shows bytes/progress, allows cancellation, then displays **Verifying
signature**. Tauri verifies the artifact and the version in the authenticated
signature comment before the bytes become ready. The native layer also verifies
the signature before caching the prepared update. Cancellation drops the partial
stream; failed or cancelled downloads are never marked ready. Prepared bytes stay
only in memory and expire after one hour. This release limits downloads to 256 MiB,
with connection/read/overall deadlines of 10/30/600 seconds.

Installation is a separate explicit action. Running Minecraft, pending launches
and tracked background tasks block installation. Active/recovered hosting opens
**Stop Hosting & Install / Install Later / Cancel**. Only the first action asks
Rust to save and stop every owned server; failure or a running process blocks the
install. Rust rechecks process/task state under the maintenance guard. Navigating
away cannot install an update. The official Windows updater launches the installer
and exits the launcher only after the user authorizes installation.

## Bootstrap and future releases

The delivered 0.4.0 installer is a newly rebuilt **manual bootstrap** containing the
trusted public key. It has no updater `.sig` and is not an OTA release. Install it
manually once; older builds with an empty public key also require that bootstrap.
Do not publish this unsigned package as a signed update. Authenticode Windows
code signing is separate from Tauri updater signatures and is not supplied here.

Keep `bundle.createUpdaterArtifacts: true`, the current public key and
`plugins.updater.requireSignedVersion: true` in the source configuration. The
manual cross-build only disabled signature-artifact creation through a build-time
bundle override; it did not disable runtime verification.

## Exact publisher-PC preparation

Use the current source on Windows 10/11 x64 with Node.js 22+, stable Rust,
Microsoft C++ Build Tools, WebView2 and your genuine public Microsoft Application
ID. Keep the existing private signing file outside the project. Do not generate a
replacement key: current bootstrap clients trust the supplied public key.

1. Choose the next greater Stable version. From the source root:

   ```powershell
   node .\scripts\set_release_version.mjs 0.4.1
   ```

   This updates both local Cargo packages, their Cargo.lock entries, npm package
   metadata/lock and Tauri configuration together. Dependency versions stay pinned.

2. Set the signing file path in the publisher's current PowerShell session:

   ```powershell
   $env:TAURI_SIGNING_PRIVATE_KEY_PATH = 'C:\PublisherSecrets\spudzware-launcher.key'
   ```

   The path is an example; use the real existing file. Set
   `TAURI_SIGNING_PRIVATE_KEY_PASSWORD` locally through your usual secret manager
   if the key is encrypted. Do not paste the key or password into source, `.env`,
   command history, chat, build logs or a release ZIP. Tauri build reads
   `TAURI_SIGNING_PRIVATE_KEY` (file path or content); the helper below translates
   `TAURI_SIGNING_PRIVATE_KEY_PATH` into that supported build variable. A `.env`
   file is not Tauri signing configuration.

3. Build with the genuine registered public ID and matching account audience:

   ```powershell
   .\scripts\build_signed_release.ps1 -ClientId 'YOUR-REGISTERED-APPLICATION-UUID' -Authority consumers
   ```

   Use `common` only for a registration allowing both organizational and personal
   Microsoft accounts. The helper runs locked native checks and the existing Tauri
   NSIS release build. It requires the current installer and matching `.sig`.
   Tauri CLI 2.12.1 embeds the application version in the signed trusted comment.
   For a deliberate manual re-sign, the supported command is:

   ```powershell
   npm run tauri -- signer sign --private-key-path $env:TAURI_SIGNING_PRIVATE_KEY_PATH --app-version 0.4.1 'target\release\bundle\nsis\SPUDZWARE Launcher_0.4.1_x64-setup.exe'
   ```

   Supply an encrypted key's password through the local environment, not a literal
   argument. Re-signing cannot turn an older binary into a new release: the
   executable/package version must already match the announced version.

4. Write truthful notes to a separate UTF-8 `release-notes.txt`, then verify and
   create the existing public manifest:

   ```powershell
   node .\scripts\prepare_launcher_release.mjs --artifact 'target\release\bundle\nsis\SPUDZWARE Launcher_0.4.1_x64-setup.exe' --notes '.\release-notes.txt' --output '.\release-staging\latest.json'
   ```

   This public-only helper verifies the artifact, publisher key, authenticated
   comment and exact version, prints its SHA-256 and creates the manifest without
   overwriting an existing output. It reads no private key. Preserve the original
   installer bytes; renaming to the printed safe publish filename is allowed.

## Exact ServerPC publishing sequence

Use the existing ServerPC release publisher and registry. No new backend format,
Minecraft service, relay, firewall or port is needed.

1. Copy the **verified signed installer** to the existing directory serving
   `/api/launcher/update/files/`, with the helper's `publishFilename`. Keep its
   matching `.sig` with publisher records. The wire `signature` is the complete
   base64 contents of `.sig`, not its path, a SHA-256 value or another base64 layer.
2. Confirm that exact HTTPS file URL returns the same installer bytes/SHA-256.
   Publish the file before switching the Stable registry so clients cannot see
   metadata pointing to a missing artifact.
3. Through the existing authenticated release publisher, register channel
   `stable`, the matching version/date/notes, and platform `windows-x86_64` with
   that safe filename and signature. Keep the existing `launcher-releases.json`
   registry and its `channels` structure; preserve unrelated channels/releases.
   Serve the generated `latest.json` shape through the existing latest endpoint.
4. Request the exact latest URL above with `currentVersion=0.4.0`. Verify the
   returned version, date, URL and signature match the prepared manifest. A
   request using the published current version should return the backend's
   existing up-to-date response (204 or current metadata). An unpublished channel
   may keep returning 404; no release is a normal launcher state.
5. On a disposable Windows install of this 0.4.0 bootstrap, use About to download,
   observe signature verification, then explicitly install. Confirm preserved
   instances/accounts/settings and the new version. Also verify Install Later,
   Cancel and graceful hosted-server saving before accepting the release.

The current ServerPC source, authenticated publisher payload and machine-specific
artifact directory were not supplied. Those three deployment details must come
from the existing ServerPC publisher; this guide does not invent a replacement
admin API or overwrite a running registry. No publication or deployment occurred
in this session. The central Minecraft port **25566 remains unchanged**.

## Evidence and remaining acceptance

See `AUTH_UPDATER_VERIFICATION.md` for measured fixture/build/package checks.
Real publisher signatures, ServerPC publication, a Windows OTA installation and
real Microsoft-account authentication remain publisher acceptance work.

Primary references: [Tauri updater](https://v2.tauri.app/plugin/updater/) and the
locked `tauri-plugin-updater` 2.13.2 implementation. Public manifest verification
matches its prehashed minisign/Ed25519 signature format; runtime installation
continues through that official plugin.
