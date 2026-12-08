# Shared Android / Quest canonical managed paths

Continues Quest 4023 and Android 4018 source; Windows source and output remain unchanged.

## Proven root cause

The headset screenshot shows `Runtime path escape` at managed component 1 / 5208 (`version.json`). `RuntimeFiles.safe()` returns a canonical generation file, while `Context.getFilesDir()` can use another Android alias (`/data/user/0/<package>/files` versus `/data/data/<package>/files`). The original `stamp()` and `repairSources()` used lexical `Path.relativize()` without canonicalizing both operands. Relativizing equivalent storage aliases produced `../../../../data/<package>/files/...`, which the safe resolver correctly rejected. This affects every version/loader using these writers, not a particular Minecraft version.

## Fix and migration

`RuntimeFiles.relative(root, file)` canonicalizes both operands, checks strict descendant containment and serializes one slash-separated relative path. Every production Java `relativize()` call in the shared native runtime now goes through this helper: managed stamps, repair source registration, loader processor regenerated stamps, content/mod receipt prefixes and Java extraction/receipts.

`ManagedRuntimePaths.migrateReceipt()` processes files and repairSources together, planning all changes before mutation. A legacy leading traversal or absolute row is normalized lexically, then canonicalized and compared against the actual current app root. Only the selected instance's permanent runtime generations, mods/config, or approved runtime cache subdirectories are eligible. Other packages, other instances, saves/worlds, outside storage and escaping symlinks fail. No package path or Minecraft/loader version is hardcoded. Missing files can still be mapped to their proven owned location so the 4023 cache repair can restore them; full validation then requires their original hashes and sizes. Migration never replaces proof hashes with observed bytes or marks a component complete.

Quest retry normalizes before local repair and final validation, and persists the repaired receipt/recovery copy on successful completion. Normal Android uses the same migration and full verifier, persisting the migrated receipt after success. Canonical absolute classpath/configuration fields retain their established representation; only managed relative row paths are migrated. The original RuntimeFiles.safe() traversal/containment protection is unchanged. Existing timeout/cancellation/state-machine and 4023 receipt recovery remain in place.

## Tests and limits

Real filesystem alias tests cover both package roots and all five loaders (Vanilla/Fabric/Quilt/Forge/NeoForge), with 26.3, 1.21.8, 1.20.1 and a future version label. These are path/receipt architecture tests, not gameplay runs for every combination. Production Quest retry is exercised with 5208 proof rows, 61 completed download fixtures, old malformed paths and rolled-back managed configuration/mods. It reuses cache, retains one generation, reaches 11/11 / 100% / READY and reopens without a downloader. A normal Android production runtime fixture also reaches READY using its own root. Host fixtures use synthetic archive/class/ELF data; physical install/startup/gameplay still require devices.

From `native/`, run the focused shared tests plus Quest host tests using `quest/canvas-host-test.init.gradle` (host-only API 28). Phone render and Local Hosting tests use `android/host-test.init.gradle` to remove inherited JAVA_TOOL_OPTIONS from host fixture child JVMs; no application/hosting production change is involved. Both host init scripts reject release/assemble/bundle tasks. Do not use them for releases.

## Signing

Quest keeps the accepted quest-debug.keystore / androiddebugkey certificate. The user explicitly selected this same supplied existing key for Android fresh installs during this follow-up. Android cannot update apps signed with the different archived certificate. Both future mobile releases should retain this selected certificate; see each platform's signing-identity.json and native/release-signing.gradle. Configure SPUDZWARE_QUEST_* or SPUDZWARE_ANDROID_* through the secure environment. Never include private keystores, passwords or credentials in a source bundle.


## AAB delivery layout

The Gradle-signed Android AAB is finalized with `tools/normalize_signed_aab.py --input native/android/build/outputs/bundle/release/android-release.aab --output /release/SPUDZWARE-ANDROID-FINAL-SIGNED.aab`. This AAB-only step places the JAR manifest/signature blocks first, preserving every entry payload and signature block. It resolves the JarFile/JarInputStream manifest-order inconsistency; verify the final output with jarsigner and keytool. The tool refuses APKs because their v2/v3 signatures protect ZIP layout. The signer and application do not change, and no resigning/new key is used.

Historical `ContinuationWork/session-tools/native-host-init.gradle` literal signing passwords were replaced with secure environment lookups for the shareable handoff. Active native/release-signing.gradle remains unchanged. Private keystores and passwords remain outside this archive.
