# Platform security checkpoint

Windows credential storage, token redaction, private Java stdin bootstrap,
ownership/download gates, archive/world protections and mandatory signed updater
logic remain byte-identical. Existing Windows packages are unsigned manual
development installs; no private updater key was opened or used.

Native Android/Quest are public clients. They reuse the public publisher ID and
never contain a Microsoft client secret or password form. Direct HTTPS endpoint
allowlists, no redirects, bounded response bodies and connect/read/total deadlines
protect auth requests. Cancel disconnects the active request, stops scheduled
polling and clears temporary grant state. Safe UI exposes code/account metadata,
not tokens or raw provider errors; ServerPC is absent from this auth chain.

`SecureVault` uses AndroidKeyStore-generated AES/GCM and random IVs, with atomic
ciphertext files in app-private no-backup storage. There is no plaintext fallback.
Refresh rotation is stored securely; Xbox/XSTS intermediates stay in memory.
Hardware Keystore, lifecycle and live refresh/revocation acceptance remain pending.
No authentication value is passed as a process argument or written in normal logs.

Both native manifests disable app backup and cleartext networking. Android
declares Internet, foreground-service/special-use and notification permissions for
the hosting lifecycle target. Quest declares Internet only plus required VR/GLES
features and OpenXR runtime discovery. No contacts/SMS/calls/location/camera/mic.
Quest hosting capability is fixed false and the Quest APK contains no server service.

APK signatures and the locally debug-signed AAB verified. Only the standard local
Android development key was used; no publisher release key or updater private key
was requested, accessed or embedded. Source excludes keystores/private signing
files, toolchains, build caches and game assets. OpenXR third-party license is
retained. ServerPC and central service port 25566 are unchanged.

Native game downloads, archives, mods, worlds and tunnels are not enabled yet.
They must inherit ownership, checksum, secure credential and archive/world
protections before activation. Compiled code and fixture tests do not substitute
for real device/headset/network acceptance.

## Android hosting / Quest input checkpoint

Android hosting now uses a separate APK-installed native child adapter and
checksum-pinned Android OpenJDK libraries, not an executable launched from
writable app storage. App-private server networking is loopback-only and
online-mode=true; explicit EULA acceptance precedes official server downloads.
SPUDZWARE service sessions use a separate AES/GCM Keystore alias/file and are
never stored in server config/logs/arguments. Microsoft vault/auth remains
unchanged and independent. Service plus actual JVM-child locks protect live
and orphaned worlds. Imports stage and validate with count/size/ratio/path and
time limits; confirmed restore retains the old world. No broad storage or
unrelated permissions. Foreground status/Stop uses notification permission.
Quest retains hard false hosting capability and contains no server adapter.
Development package signing only; no publisher keys/client secrets included.
Physical Keystore/runtime/thermal/lifecycle acceptance is still pending.
