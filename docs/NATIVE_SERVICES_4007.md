# SPUDZWARE native services, artwork and block-world update — 4007

2026-10-10 UTC. Android and Quest: **0.4.2-native-dev7 / 4007**. Windows remains
**0.4.1**, with no desktop build or code changes. Continued the exact completed
source; all 663 existing files remain, and all 151 protected Windows files retain
their SHA-256 values. The original source ZIP checksum was
`4f1b9d9d424021d746c7d75e7847ca174a7b015b4bf503f71b50b61d5a28d3dd`.
Historical source, QA evidence, Windows work, account/authentication, hosting and
Quest music are preserved. No repository restart or clone was performed.

## Required results

| # | Requested result | Implementation / observed result |
| --- | --- | --- |
| 1 | Android Microsoft Client ID | `NativeSettings.microsoft()` validates shared `ProductionConfig`, then resolves bundled public ID `bc47c2df-bfa1-4ae4-8968-51e5a424ac21`; authority `consumers`. No normal-user entry or secret. Explicit debug overrides remain separate. |
| 2 | Quest Microsoft Client ID | The same shared native resolver and exact bundled public ID / `consumers`. The directory/tenant ID is not substituted. Both native packages contain the production constants, and controlled default-resolution tests pass. |
| 3 | Exact API | `https://api.spudzware.net`; existing read-only `GET /api/launcher/local-host/servers`. Existing service login, directory and Android hosting routes remain. No invented health route, localhost or mock production fallback. |
| 4 | Android → ServerPC | Current production shared HTTP transport, executed on the build host JVM: **HTTP 401**, JSON `Please log in first.`, `SIGN_IN_REQUIRED`. Endpoint reached; no session supplied. This is not an authenticated device acceptance test. |
| 5 | Quest → ServerPC | The same real shared transport, separate probe: **HTTP 401**, `SIGN_IN_REQUIRED`, no session supplied. No fake Connected success. Device/headset authenticated acceptance remains NOT RUN. |
| 6 | Mod images | Metadata `icon_url` / retained installed `iconUrl`; only HTTPS `cdn.modrinth.com` artwork. Live Fabric API metadata/icon returned HTTP 200; actual native View rendering from replayed public bytes passed. |
| 7 | Modpack images | Metadata `featured_gallery`, featured gallery entry, gallery, then project icon; large phone hero and wider Quest thumbnail. Live Fabulously Optimized gallery artwork returned HTTP 200. Existing installed records can resolve artwork from their genuine project ID. |
| 8 | Cache/fallback | 8 MiB memory LRU; up to 32 MiB / 200 disk files; 30-day freshness; bounded 2 MiB downloads and 512px decode. Disk/memory reuse tests pass. Old valid artwork survives failed refresh; original violet cube MOD/MODPACK tile while missing/loading. Phone tile tap retries; failed loads retry after 30 seconds. No arbitrary image scraping or broken-image icon. |
| 9 | Official metadata | [Mojang version manifest](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json), plus each entry’s official Java requirements. Startup checks ten-minute cache age; manual Refresh bypasses freshness. Valid old metadata survives failed refresh, with `Version data may be outdated — offline cached metadata`. |
| 10 | Latest observed official release | **26.3**, snapshot **26.4-snapshot-3**, release Java requirement **25**. Live manifest / per-release requests returned HTTP 200. Production Java parser observed 103 releases and 754 snapshots. These observations are dated test evidence, not compiled version lists. |
| 11 | Latest Quest VR Compatible | **None**. No installed/certified Quest Minecraft game JVM, renderer and VR bridge exists in this project. A current release is discoverable as a profile, but is not falsely launchable. |
| 12 | Vivecraft/VR result | Real [Vivecraft project version feed](https://api.modrinth.com/v2/project/wGoQDPN5/version), HTTP 200. Latest matching Fabric desktop Minecraft release observed: **26.3**. A desktop release does not certify native Quest play. Current result **VR_UNSUPPORTED**, empty compatible choices; a future newest release with no matching Vivecraft release is marked **VR SUPPORT PENDING**. |
| 13 | Stale data audit | No hardcoded `1.21.11`, manual game-version list, mock artwork URL or old Vivecraft table controls production Android/Quest UI. Minecraft IDs now correctly allow official dots/spaces without weakening provider identities. Remaining localhost/127.0.0.1 references are Android’s deliberate local server bind/status/tunnel peer, not API fallbacks. `NOT_CONFIGURED` remains a defensive authentication error. |
| 14 | New Quest world | Exposed grassy terrace tops and dirt sides, cuboid trunks/leaves, stacked stone mountains, block clouds and sunset, lake, wood bridge, dark cave entrance, flowers, grass tufts and small warm/violet light accents. Original procedural pixel shading and fog. |
| 15 | Block-world appearance | Current source mesh / exact fragment shader rendered and visually inspected. 7,398 finite deterministic triangles; land faces are axis aligned; opaque lake and static mesh partitions validated under a 10,000-triangle budget. No redistributed Mojang textures, soundtrack or skybox. Hardware frame rate remains unmeasured. |
| 16 | Simple Quest menu | One large Play, Mods / Modpacks / Servers / Instances, plus Account and Settings. Startup is a dismissible transient status panel, not a permanent dashboard. Mod cards use large ray-selectable targets. |
| 17 | Controllers | All **19 host C++ input scenarios pass**: geometry, trigger release, cancellation, both hands, focus and cross-target debounce. Existing rays, hover, thumbstick, B/Back and optional haptics retained. Physical controllers / tracking remain NOT RUN. |
| 18 | Music | QuestAudio and all seven original WAV files retain baseline SHA-256 values; APK audio bytes equal preserved source. 78s / 84s ambient tracks and five UI cues. Focus/lifecycle/game-handoff, volume/mute and safe track-path regressions pass. Actual headset listening remains NOT RUN. |
| 19 | Android APK | `SPUDZWARE-Android-debug.apk`, code 4007 / `0.4.2-native-dev7`; actual debug signature and manifest inspected; ARM64 + x86_64 local-hosting runner retained. |
| 20 | Quest APK | `SPUDZWARE-Quest-debug.apk`, code 4007 / `0.4.2-native-dev7`; real ARM64 ELF C++ launcher and Khronos OpenXR loader. Oculus VR category present; no local-hosting service or Java server runner. |
| 21 | Source ZIP | `SPUDZWARE-Launcher-CURRENT-COMPLETE-SOURCE.zip`; current source, historical files, docs, tests and QA evidence. Build caches, SDKs, private keys, keystores, databases and secrets excluded. CRC and all 663 original paths verified. |

## Startup, connectivity and preserved behavior

Startup reports actual bundled configuration validation, service probe,
Microsoft configuration, official metadata and mod-service attempts. No remote
step is marked successful before an appropriate response. Continue works while
a service is unavailable. SPUDZWARE service state is separate from direct
Microsoft/Xbox/XSTS/Minecraft authentication and from Java entitlement/profile
readiness. Only a valid servers schema can become Connected. HTML errors,
redirects and arbitrary 2xx payloads do not imply success.

ServerPC requests have 5s connect / 8s read / 12s total timeouts; failures back
off at 5, 10, 20, 40, 80 and at most 120 seconds. Foreground checks recover
without restarting; successful checks repeat at 60 seconds. Backgrounding cancels
checks and prevents late replies from changing state. Public metadata/artwork
requests never attach Microsoft or SPUDZWARE credentials.

Android local hosting stays enabled; Quest local hosting stays hard disabled.
Production central service port **25566** is unchanged. Hosting implementation
is byte-identical except HostHttp’s existing production origin now references
the shared configuration constant. AuthProtocol, MicrosoftAuth, SecureStore,
QuestAudio and the input engine remain byte-identical. Existing reviewed,
checksum-verified downloads, staging, update, enable/disable and uninstall remain.
Native `.mrpack` files remain staged/reviewed archives; complete pack import and
Minecraft game/runtime integration remain pending. No game-launch acceptance is
claimed.

## Validation

| JVM suite | Tests | Result |
| --- | ---: | --- |
| NativeServicesRenderTest | 6 | PASS |
| PhoneQualityRenderTest | 3 | PASS |
| HostingTest | 17 | PASS |
| AccountQualityTest | 10 | PASS |
| ArtworkPolicyTest | 3 | PASS |
| CurrentMetadataTest | 6 | PASS |
| NativeAuthTest | 22 | PASS |
| ProductionServicesTest | 7 | PASS |

**74 JVM tests pass**, including **9 native graphics tests**; separately,
**19 C++ controller scenarios** and the block-world mesh checks pass. Final
bounded Gradle invocation built both debug APKs successfully; 87 of 102 tasks
were already up to date, and no Windows platform was rebuilt. APK ZIP CRC,
manifest code/name, production constants, signatures, ELF architecture, OpenXR
loader, hosting capability and preserved audio were inspected in actual bytes.

Android screenshots are production native Activity/View drawing in Robolectric
native graphics with controlled account states and replayed live public
metadata/artwork. Quest screenshots render the exported current mesh and exact
source fragment shader; the browser panel is an approximate source preview.
Neither is a physical device/headset capture. No owning credentials were supplied:
live full Microsoft/Minecraft auth, authenticated ServerPC account operations,
public relay, real game launches, hardware performance/controllers/audio are
**NOT RUN**.

The first validation attempts exposed import ambiguity, an AndroidX test-only
flag requirement and an Android test API mismatch; these were corrected without
rewriting finished features. The completed logs and passing JUnit reports are
included. No build/test command remained hung, and all new commands were bounded.

## Debug signing and installation

Both APKs verify with APK Signature Scheme v2 and the same current development
certificate. Its SHA-256 is
`08998c9d6c6a4fd520eb7a761ddb7d10025ad567687963a4038f48d41e5bdb8e`.
The previous 4006 certificate was
`49c41e5ead1bd8f600ae9f85d3f4efa2df1dfdbebfdb397f945407cc6e2f1f11`.
They differ. An in-place update of an existing 4006 installation requires a
build signed with its original private key; that key was not supplied and is
not recoverable from an APK or included in source. Use the source with the
original development key to preserve an installed app’s data during an upgrade.
Export/back up local server worlds and instance data before any reinstall;
this work did not uninstall or delete device data. These are development APKs,
not store/release-signed distributions.

## Deliverable hashes

- Android APK: `00e50c487afc295764585ef84c59a127af315367f870d2049d0d4e1f11feadc8`
- Quest APK: `1446486370213ed85d5adcec83d349b960e1fc161b2defc4530dc5be2471192e`
- Source / report / review: see the accompanying `SHA256SUMS.txt`.

The review ZIP includes this report, current screenshots, dated public probe
results, APK inspection and signatures, preservation/audio evidence, passing
JUnit XML, mesh data and bounded build logs. Source includes all replay fixtures
and regression code.
