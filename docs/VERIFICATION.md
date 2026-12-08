# Verification — 0.1.0 development release

Historical original-release evidence. For the current additive update, read [V0.2_STABILITY_REPORT.md](../V0.2_STABILITY_REPORT.md). Original results below are retained with their timestamps; current interface/core result files have since been rerun for 0.2.0.

Checks completed on 2026-10-08 UTC. The full 94-section roadmap is not represented as finished.

| Check                                       | Result             | Evidence                                                                                                                                                                                                                 |
| ------------------------------------------- | ------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| Strict TypeScript and Vite production build | Passed             | Embedded frontend built successfully.                                                                                                                                                                                    |
| Rust core tests                             | 15 passed          | `tests/core-test-results.txt`; includes metadata transaction rejection and safe-mode snapshot regression checks.                                                                                                         |
| Production browser interface                | Nine checks passed | `tests/ui-results.json`; all ten pages, shortcuts, reduced motion, original assets, and complete navigation from 960×640 through 3840×2160. No mocked desktop bridge was used.                                           |
| Real Minecraft/Fabric installation          | Passed             | 26.3, Java 25 metadata, 73 library JARs, and 5,147 asset objects.                                                                                                                                                        |
| Modrinth mod installation                   | Passed             | Reviewed Fabric API release, provider hashes, and nested-JAR scan without compatibility errors.                                                                                                                          |
| Backup, snapshot, and modpack round trip    | Passed             | Exact test-file bytes restored; disabled mod and metadata restored; one referenced mod re-imported into another instance. No worlds or third-party JARs bundled in export.                                               |
| Managed Java                                | Passed             | Official Temurin Java 25 JRE verified and inspected with `java -version`.                                                                                                                                                |
| Published Vivecraft options                 | Passed             | 17 Fabric-compatible Minecraft choices returned. Hardware status is not inferred from these results.                                                                                                                     |
| Installation recovery                       | Passed             | A client-download timeout left a failed instance available; Repair completed it. See `tests/network-recovery-results.json`.                                                                                              |
| Native Linux Tauri compilation              | Passed             | Production frontend embedded; native window rendered and created its local SQLite database. Headless inspection kept WebKit sandboxing enabled. See `tests/native-results.json`.                                         |
| Windows x64 MSVC compilation                | Passed             | 18.9 MB release executable and 5.14 MB NSIS installer built. Archive integrity passed; extracted executable matches the build after Tauri’s expected three-byte bundle marker. See `tests/windows-package-results.json`. |

The nine live service checks passed in the latest run, finished at 02:35:58 UTC. See `tests/live-integration-results.json`. Earlier independent checks are preserved in `PREVIOUS_LIVE_VERIFICATION.md`.

## Reproduce

```sh
npm ci
npm run build
cargo test --locked -p launcher-core
npx playwright install chromium
npm run test:ui
cargo build --locked -p launcher-core
python3 tests/live_install.py --allow-downloads
```

The live script downloads roughly 1 GB into `tests/live-data`, isolated from normal application data. Those downloaded files and test credentials are excluded from source packaging. `SPUDZWARE_BROWSER_PATH` can select an existing Chromium binary for interface tests.

## Acceptance still required

No personal Microsoft account, Windows desktop session, or PCVR headset was supplied. Device sign-in, entitlement, refresh, real authenticated gameplay, Windows installer execution, and headset/controller tracking still require acceptance on the target hardware. Signed launcher updates and Windows code signing are not configured. See `RELEASE_CHECKLIST.md`.
