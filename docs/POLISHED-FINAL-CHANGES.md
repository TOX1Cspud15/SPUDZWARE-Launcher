# Current finished source changes

Continued the SHA-256-verified REGRESSION-04 archive in place. No re-clone, rollback or old source restoration. Prior stack-overflow mitigation, hidden publisher Microsoft setup, hosting policy, runtime pins and the repaired complete Vivecraft 26.2 JAR are retained.

## Installation state and controls

The desktop worker now emits monotonic task revisions and real component transfer states. Event and bootstrap/poll merges reject stale snapshots. The first received network chunk is reported immediately. Running, pausing, cancelling, paused, cancelled and interrupted are distinct. A terminal task ignores late callbacks and cannot remove a newer worker’s registration. Downloads groups resumed runtime attempts by the same persistent instance. Modpack plans and the same instance survive restart; a new worker attempt does not create a duplicate instance. Completed verified downloads are reused.

Native progress reads the registered owner’s synchronized in-memory journal, with disk recovery only when no worker owns that installation. This fixes the reported PAUSED / 0-of-9 / all-QUEUED display while a worker downloads. A stop request stays PAUSING/CANCELLING until acknowledgement; transfer callbacks capture their own journal and cannot change a later job. Phone dialog dismissal and Quest page navigation keep active installation work available in Downloads. Android Pause/Cancel stay in the fixed footer. Removal remains an explicit action with preservation of existing worlds/cache or a dated recovery backup.

## Minecraft identity

The real public Mojang profile for TOXICspud15 returned an HTTP textures.minecraft.net skin URL. Both clients had rejected it. Only that exact approved host/path is now upgraded to HTTPS; credentials, queries, foreign hosts and unexpected ports remain rejected. The actual face/hat pixels are cropped, cached, and used by account views/selectors. Unchanged texture URLs reuse the cached head; artwork failures do not change ownership or authentication. The clean pixel head fallback replaces normal initials. Public skin fixtures and renders are explicitly not live-authentication proof.

## Artwork and UI

Fifteen original built-in covers are included: four retained landscapes plus Vanilla, Fabric, Forge, NeoForge, Quilt, Survival, Creative, Modded, Shaders, VR and Technical. Their SVG/PNG sources and generator are included. Customize Instance provides name, built-in, custom upload, provider art and reset controls. Phone uses its document picker; Quest keeps a paged offline selector and Android-compatible picker. User originals are never overwritten. Available provider art has priority over packaged art; package/cache fallbacks remain available offline.

Shared desktop styling retains the dark purple identity with clearer operation rows, gallery selection, focus, empty-state and modal spacing. Phone dialogs use the same dark palette, wrapping touch controls and fixed stop controls. Quest uses its production spatial Canvas, larger unclipped labels, unobscured gallery navigation, explicit download state, a hollow targeting reticle and existing release-to-click/epoch protections. Device-code login includes large code, Copy and Open Sign-in. Standalone ARM64/OpenXR/Vivecraft/mobile renderer remain unchanged. Quest local hosting stays disabled; Android hosting stays enabled.

## Validation and limits

Focused Rust tests cover a real stalled HTTP transfer/pause, retained identity/cache, state persistence, stale callbacks and the real public skin crop/cache. React production components exercise live progress and stale snapshots, hidden publisher setup, normal auth API flow and all 15 image selectors. Native tests exercise actual Android views and Quest Canvas with a live journal plus intentionally stale disk file. Host renders found and fixed the scrolling stop buttons and toast overlap. Nineteen controller geometry/capture/epoch scenarios pass.

No Windows runtime, Android device or Quest headset is connected. Chrome crashes before opening the frontend and alternate browser download was blocked. Native graphics use the cached API 28 host runtime; the Quest-only test init script changes test packaging minimum SDK and rejects release/assemble/bundle tasks. It is never passed to release builds. Production APK structural checks, signing checks and physical launch tests are separate.

The deployed Android update-check URL returned real HTTP 404 on 2026-10-14. The provided production router has the correct APK MIME/range/hash handling, but the deployed backend entry point/credentials are absent. See serverpc/updater/SETUP.md. Local delivery passed for the exact final Android and Quest APK bytes after build; the public route still returns HTTP 404.

Original Android/Quest private signing keys remain unavailable. Historical certificate logs show a shared latest identity, but do not prove every installed device has it. No replacement identity was generated. Unsigned validation outputs must not be advertised as installable releases. See the final signing report for the known alias/path/fingerprint and required original key material.

## Versions and build order

Windows 0.4.6; Android 4018 / 0.6.0-launcher-flow-dev18; Quest 4021 / 0.7.0-quest-launcher-flow-dev21. A complete byte-verified source checkpoint was saved before the successful serial Windows EXE/setup, Android APK/AAB and standalone Quest APK builds. Use the existing original-key signing guard; missing keys permit explicitly labeled unsigned validation artifacts only.
