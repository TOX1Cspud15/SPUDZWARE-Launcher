# Android hosting and phone acceptance

17 hosting tests passed (real file/process/TCP fixtures), with zero failures,
errors or skips. Android APK/AAB and optional device-test APK compile. Device
startup, actual Android JVM/Minecraft, public tunnel and screenshots remain
unverified: no attached device; API 35 software emulator timed out without KVM.

Use ANDROID_BUILD.md for install and the compiled startup/navigation/OpenJDK17
instrumentation probe. Use ANDROID_LOCAL_HOSTING.md for full live hosting steps.
Physical UI checks: icon/install label/splash; Home/Instances/Mods/Host/Servers/
Account navigation; portrait/landscape/system bars/cutouts; input keyboard;
Back/modal handling; readable 52+ dp actions; config/account preservation with
install -r; independent Microsoft and SPUDZWARE code pages.

Hosting acceptance requires explicit EULA, real server generation/status/logs,
start/stop/restart, foreground notification and real public SPUDZWARE reachability
from two external owned clients. Test background/screen-off, reconnect, killed
service/orphan recovery, players/whitelist/OP, RAM/CPU/uptime, safety conditions,
manual/automatic/live backups and confirmed staged restore/import/export/delete.
Fixture child output is not a Minecraft test. Do not certify Paper or another
loader/version/device without those results. No Windows/shared auth retest.
