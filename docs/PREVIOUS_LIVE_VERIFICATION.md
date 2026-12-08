# Live service verification

These checks completed on 2026-10-08 between 00:51:40 and 00:58:02 UTC, before the final recovery fixes. They used the actual Rust CLI and remote providers, with an isolated test data directory. No installed game files or credentials are included in the source archive.

| Check | Observed result |
| --- | --- |
| Official Minecraft manifest | 918 versions returned; current release was 26.3 at the time of the check. |
| Fabric metadata | Available loader versions and the installation profile were retrieved. |
| Minecraft and Fabric installation | Minecraft 26.3 installed with Java 25 metadata, 73 library JARs, and 5,147 verified asset objects. Instance status reached ready. |
| Modrinth installation | Fabric API installed from one reviewed release with verified hashes; nested-JAR compatibility scan reported no errors. |
| World backup and restore | A deliberately created test file was restored byte for byte. This was a filesystem test, not a playable world or gameplay session. |
| Mod toggle and snapshot | Disabling moved the installed file to `.disabled`; restoring the snapshot restored its enabled file and metadata. |
| Modpack round trip | Reference-only `.mrpack` export and real import created a separate instance with one referenced mod. Worlds were excluded. |
| Managed Java installation | Official Eclipse Temurin Java 25 JRE downloaded, passed SHA-256 verification, extracted, and reported its major version via `java -version`. |
| Vivecraft availability | Modrinth returned 17 published Fabric-compatible Minecraft choices. No headset or SteamVR session was tested. |

All nine checks passed. The latest compiler, regression, layout, and package results are recorded separately in `VERIFICATION.md`.
