# Android Local Hosting — implementation and acceptance

The native Android service is real source, compiled into the development APK;
**production hosting is not certified until a server is reached on a device**.
17 focused tests passed on real host-side files, JVM child and TCP socket fixtures.
Those fixtures do not represent a live Android Minecraft/ServerPC test.

## Implemented path

SPUDZWARE website link → separate Keystore-encrypted service session → existing
POST /api/launcher/local-host/servers → reserved public hostname/UUID → Android
foreground service → verified Android OpenJDK and official server JAR → actual
child process on 127.0.0.1 with an owned ephemeral port → existing agent-token
endpoint → authenticated outbound WebSocket → existing ServerPC v1 Minecraft
TCP relay. No router/UPnP/port forwarding. Central Minecraft port **25566 was
not changed**. The notification ID happens to be 25566; it does not bind a port.

Microsoft Device Code/auth remains separate and direct to Microsoft. No
Microsoft tokens are sent to ServerPC. Dedicated server EULA acceptance is
explicit; online-mode remains true. No cracked client auth or paid client assets.

Service owns preparation, child stdin/stdout/stderr, startup/stop/restart,
loopback status probe, console log rotation, RAM/CPU/player/uptime telemetry,
notification and wake lock. It checks RAM/storage/battery/thermal state, stops
on critical heat/low battery, and never bypasses thermal protection. Activity
navigation does not own/stop the child. Background/process-kill recovery must
still be tested on real Android/OEM devices.

Tunnel uses the existing unsigned big-endian two-byte UTF-8 connection-ID length,
ID and opaque bytes; tcp_open/close, welcome/settings/commands, command_result,
heartbeat and server_state controls. Multiple players have separate sockets,
TCP_NODELAY, bounded queues, 10-second write/backpressure deadlines and cleanup.
Welcome has a 20-second deadline. Reconnect delays are 1/2/4/8/15/30 seconds plus
small jitter. Tokens are short-lived/private; encrypted SPUDZWARE session only.
No new ServerPC protocol or deployed backend change.

## Runtime and storage

APK-installed native PIE runner avoids executing a downloaded binary from
writable app data on modern Android. It loads checksum-pinned upstream Android
OpenJDK libraries using the public JLI_Launch API and JAVA_HOME. Upstream's Android
JLI patch explicitly supports JAVA_HOME; actual device JLI execution is pending.
Java 17/21/25 ARM64/x86_64 catalog is in assets/hosting-runtimes.json; downloads
retain legal files. Native notices identify exact sources/licenses. No JVM,
server JAR or Minecraft assets are bundled in the source/APK.

App-private files/local-servers/<UUID>/ contains metadata, official server.jar,
properties/EULA, world folders, logs, backups, mods/plugins and tmp. Runtime
files live under files/hosting-runtimes; download staging under cache. Secrets
live only in no-backup encrypted storage/Keystore, never server JSON/arguments.

Live manual/30-minute backups issue save-off and save-all flush, wait for a real
saved-game acknowledgement, then ZIP and always issue save-on. Graceful stop
backs up the saved world; Console stop uses that same supervised routine. World operations take a service lock plus a lock held
by the actual JVM child, so a surviving orphan also blocks restore/edit/delete.
ZIP import stages first with traversal/absolute/duplicate/count/size/ratio and
10-minute cancellation/deadline limits. No extracted symlinks are created.
Restore requires confirmation, preserves properties/permissions and retains
original worlds in backups/restore-original-<timestamp>. Export via document
picker; imports must contain world/level.dat and world[_nether|_the_end] folders.
Own backups' reference metadata is accepted but does not overwrite settings.

## Physical acceptance — NOT RUN

1. Install Android APK with -r. Run the optional compiled startup/Java probe.
2. Account → Sign in to SPUDZWARE using the existing email/password account.
   Verify the encrypted service session and real API route access. No /link page
   exists; do not use device linking. Use a newly built dev4 APK for this flow.
3. Host → Create server: valid name/address, Vanilla 1.20.4, safe Low Power RAM/
   distances. Read/accept Minecraft EULA explicitly. Confirm returned real route.
4. Start. Verify Java download checksum, real server logs, generated world,
   Online only after status probe, notification/Stop and connected tunnel.
5. Join hostname from an external legitimate Minecraft client; test two clients,
   chat/commands/disconnect and real player totals. Confirm no router changes.
6. Navigate/back/background/screen off. Verify real foreground survival and
   Android/OEM restrictions. Test graceful stop/restart and service-kill recovery.
7. Manual/live/automatic backup; stop/restore/export/import with confirmation.
   Verify old-world recovery folder and rejection while live/orphaned.
8. Test low RAM/storage/battery/thermal limits without overriding protections;
   failed JAR/runtime/network/welcome/relay and cancelled preparation.

Known limits: no device/account/public-relay test here; software emulator timed
out. Paper downloads are implemented but experimental/unverified on Android.
Fabric/Forge/NeoForge/Quilt are not advertised. Player whitelist/OP actions use
real online console commands; read acknowledgements in Console. Native client
mod management/directory/game runtime remain outside this update. Do not call
hosting complete based on a successful compile or fixture socket test.
