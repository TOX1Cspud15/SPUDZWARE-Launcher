SPUDZWARE QUEST 4028 — BUILD_TEST_REPORT
2026-10-15T04:16:10.500961+00:00
SIGNED CANDIDATE. HEADSET ACCEPTANCE REQUIRED; NOT A DEVICE-FIX PASS.

ROOT CAUSE FOUND AND REPRODUCED
NativeRuntimeSelection.verify used this legacy-family predicate:
 generation(manifest,family,abi)==null &&
 !receipt.lwjglNativeDirectory.canonical.equals(currentApplication.nativeLibraryDir.canonical)
It threw exactly: Wrong legacy native directory.
Here "legacy" means the packaged GLFW/LWJGL3.2/3.3 adapter, not an old instance UUID.

The installer persisted ApplicationInfo.nativeLibraryDir as an absolute
lwjglNativeDirectory in installed.json. APK updates can relocate the APK/native
installation under a new /data/app/<install-token>/<package-token>/lib/arm64.
A healthy instance's old receipt still pointed to the previous APK location.
ManagedRuntimePaths previously migrated files[]/repairSources[] rows, not this field.
The validator compared the old APK location against the current one and rejected it.

The reported runtime4010/generations/<UUID>/version.json was NOT being classified
as a legacy native directory. RuntimeFiles.object had most recently set the diagnostic
step to "Read JSON metadata" at that file. The subsequent native-directory comparison
threw without updating that label. This reproduced the SAME error AND misleading path.
The new diagnostics set "Resolve native binding" before resolution and include actual
family, LWJGL version, ABI, recorded directory and expected current directory on failure.

Pre-fix reproduction: the production Quest retryValidation flow with61 completed
files, valid components and a stale same-package /data/app/.../lib/arm64 receipt
failed with the exact message and version.json label. The before-fix JUnit XML is
attached in the evidence ZIP. The same regression now reaches11/11,100%,READY and
reopens READY without creating a downloader or replacing the client.

Device scope: the affected device's installed.json was not supplied/read here, and
no headset is connected. The source predicate and matching reproduction are proven;
the exact recorded/expected path pair on YOUR device still needs confirmation by the
requested affected-instance test. Do not interpret the build as on-headset proof.

OLD VS CURRENT DIRECTORY MODEL
1. Instance metadata/client/loader generation:
 app-files/native-content/<instance-UUID>/runtime4010/generations/<generation-UUID>/
 version.json is Mojang client metadata (id,libraries,javaVersion,downloads/mainClass
 as supplied). It is not the native receipt and was not rewritten by this fix.
 installed.json schemaVersion3 owns the installation generation, selections, file
 sizes/SHA256 proofs, Java selection, VR profile and native binding.
 current.json selects an instance generation. Promotion changes the pointer; it does
 not relocate the native cache or package libraries.

2. Packaged native generation (LWJGL3.2/3.3, ANDROID_GLFW_LWJGL33):
 OLD: installed.json.lwjglNativeDirectory = absolute APK installation path.
 CURRENT: nativeBinding={schemaVersion:1,kind:APK_NATIVE,abi:arm64-v8a,
 generation:ANDROID_GLFW_LWJGL33}. No absolute APK directory is persisted.
 Resolution always uses the CURRENT Android ApplicationInfo.nativeLibraryDir.
 The legacy-family equality/integrity check remains; it now checks the resolved current
 APK directory after an authorized migration, rather than trusting the stale pointer.

3. Managed modern generation (LWJGL3.4.1/3.4.3, ANDROID_LWJGL34):
 Canonical directory:
 app-files/minecraft-runtime-cache/native-generations/lwjgl34-arm64-v8a-<bundleSHA256[0:16]>
 nativeBinding schema1 has kind MANAGED_CACHE, ABI, generation, full bundleSHA256 and
 cachePath relative to the managed runtime cache. Canonical lwjglNativeDirectory stays
 as a compatibility field for existing integrations, checked against that SAME resolver.
 The native bundle hash, not the instance UUID, determines this cache location.

ONE RESOLVER
NativeRuntimeSelection.directory is now the only constructor for the selected native
location. install, native repair (through install), Quest validation and actual Quest
RuntimeLaunchPlan use it. ManagedRuntimePaths provides canonical instance runtime base,
UUID generation ownership, native-cache root checks and metadata ownership checks.
The existing cache cleaner only removes unreferenced content-addressed artifacts;
it does not reconstruct or delete native-generation directories. No cleanup redesign.

SAFE MIGRATION / SECURITY
- Canonicalize both sides through the filesystem, not string prefix replacement.
  /data/data/<package>/files and /data/user/0/<package>/files pass when they resolve
  to the same app-owned files. A different package or genuine outside path does not.
- A current canonical modern cache path/alias is accepted only for the selected ABI
  and exact pinned bundle generation. Wrong generation/hash/schema/ABI fails.
- Recognize old extracted APK paths only in OS-managed /data/app, for this exact
  package and correct lib/<ABI> layout (both older flat and newer ~~token layouts).
  Never load or copy anything from that old location. Rebind to the trusted current
  ApplicationInfo directory and verify its packaged native components.
- /sdcard, /data/local/tmp, other packages, .. traversal, unknown layouts and unsafe
  symlinks are rejected. Unknown native families cannot silently fall back to legacy.
- Native-cache root, native-generations root and pinned bundle folder cannot redirect
  through a symlink. A files-root Android system alias is still canonicalized safely.
- Matching a managed-root prefix alone does not prove the correct native generation.
  An arbitrary instance metadata folder is not relabeled as a native-library folder.
- Full pre-existing receipt size/hash, classpath, Java, metadata, main class, VR,
  renderer, OpenXR, asset and controller checks still run. No file proof is restamped.
- Only after full validation passes is migration saved to installed.json and the
  retained recovery receipt/pin. The saved migration marker is NATIVE_BINDING_V1.
- New Quest installs write this binding in their staged receipt; they still require
  the full validator before activation/READY. Existing generation/files stay in place.
- Active receipt generation must match its containing generation directory. Staged
  retry already checks the journal's actual generation. Same-instance immutable
  metadata retained by content-only generations remains valid when stamped/proven;
  metadata from another instance and unstamped metadata are rejected.
- Existing schema3 receipts without nativeBinding migrate. Unknown receipt/binding
  schemas are rejected explicitly; no proof-free schema downgrade or rehashing.

NO MASS REDOWNLOAD
No repair/migration operation here deletes, moves or overwrites a healthy Minecraft,
Java, asset, native bundle or managed-mod binary. Retry validation uses local files
and existing trusted recovery sources, then activates the SAME generation.
The61-file regression uses a downloader override that throws if one is constructed.
Client SHA256 and modification time, completed-file count and single generation are
checked before/after migration and reopen. All were preserved.
Actual headset files could not be inspected; their preservation on4028 is not yet a
physical test result. Install as an update with the SAME signer and preserve app data.

EXACT CHANGED IMPLEMENTATION / TEST FILES (relative to full source root)
- CURRENT-CHECKPOINT.txt
- Source/SpudzwareLauncher/native/quest/build.gradle
- Source/SpudzwareLauncher/native/quest/src/visualTest/java/net/spudzware/nativecore/runtime/QuestValidationFlowTest.java
- Source/SpudzwareLauncher/native/shared/src/main/java/net/spudzware/nativecore/runtime/ManagedRuntimePaths.java
- Source/SpudzwareLauncher/native/shared/src/main/java/net/spudzware/nativecore/runtime/NativeRuntimeSelection.java
- Source/SpudzwareLauncher/native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeGameActivity.java
- Source/SpudzwareLauncher/native/shared/src/main/java/net/spudzware/nativecore/runtime/RuntimeLaunchPlan.java
- Source/SpudzwareLauncher/native/shared/src/main/java/net/spudzware/nativecore/runtime/SpudzwareMinecraftRuntime.java
- Source/SpudzwareLauncher/native/shared/src/test/java/net/spudzware/nativecore/runtime/NativeRuntimePathMigrationTest.java
Also added: Source/SpudzwareLauncher/native/QUEST-NATIVE-PATHS-4028.md and the selected
current CheckpointEvidence/SPUDZWARE-QUEST-4028-NATIVE-PATHS reports/patch.
No Windows or Android application source/config/signing changes. Shared Java changes
are needed by Quest; Android and Windows artifacts were not rebuilt or modified.
No native C/C++ source, runtime asset, JNI binary source or runtime catalogue changed.

TESTS —117 PASS,0 failures/errors
NativeRuntimePathMigrationTest16:
 fresh pinned native install/reuse; current receipt idempotency; old APK receipt and
 flat/new install layouts; both data/data and data/user/0 canonical aliases; metadata
 aliases; real traversal; wrong pinned generation; outside/other-package/wrong-ABI
 paths; outside symlink; cache-root/native-root/pinned-child symlinks; generation/ABI/
 schema mismatch; unknown metadata; corrupt native; wrong-instance metadata.
NativeRuntimeSelectionTest1:
 actual bundled ARM64 ELF assets install, hash/ELF checks, repair only damaged native,
 preserve healthy native mtime; no two-VM bridge copied into native cache.
ManagedRuntimePathsTest40 and MinecraftLaunchArgumentsTest12:
 previous canonical path/receipt containment and literal placeholder/regex fixes;
 supported version/loader fixtures including26.x,1.21.x,1.20.1,1.19.2 retained.
AsyncLifecycleTest11; QuestRuntimeEvidenceTest8:
 cleanup bounds/callback guards, typed actual exits, real error excerpt selection,
 redaction, same-run native exit journal and stale-evidence rejection retained.
QuestValidationFlowTest24 (Android host/Robolectric API28, synthetic ELF/JAR fixtures):
 all prior validation/recovery cases plus stale APK relocation; native metadata saved
 only after PASS;61 files preserved/reopen; Java25/SDL3 generation ->11/11 READY and
 production launch argv resolver; missing version.json; corrupted JSON/hash; malformed
 pinned JSON; wrong receipt UUID; outside native pointer ->REPAIR REQUIRED/no activation.
QuestLifecycleShutdownTest5:
 prior launcher network close and nonblocking RuntimeGameActivity destroy regressions.

The required12 cases map to tests as follows:
1 Fresh layout: native install/reuse and structural Quest generation fixtures PASS.
2 Current receipts: idempotency/current READY/reopen PASS.
3 Old receipt format: same-package old APK native pointer ->typed binding PASS.
4 /data/data representation: canonical alias PASS.
5 /data/user/0 representation: canonical alias PASS.
6 ../../../etc: rejected PASS.
7 Wrong generation: pinned native bundle and receipt UUID rejected PASS.
8 Native outside managed/approved APK roots: rejected PASS.
9 Missing version.json: exact missing-file error, data kept PASS.
10 Corrupt version.json: original hash failure or controlled malformed-JSON error PASS.
11 Correct native generation/all required natives: pinned ELF/hash checks PASS.
12 Safe metadata repair:61 files ->migration ->11/11 READY ->reopen READY PASS.
These are host structural/control-flow tests, not execution of ARM64 Java or Minecraft.

EXACT APK
File: SPUDZWARE-QUEST-4028-ARM64-SIGNED.apk
Bytes: 164417294
Package ID: net.spudzware.launcher.quest
VersionCode:4028
VersionName:0.7.0-quest-launcher-flow-dev28
minSdk29; targetSdk32; ARM64-v8a only; standalone APK; no testOnly/split requirement.
APK SHA256: e2c67191d5a83871187d2a8faef13b7b99de361cf1e80e9d24f43c4b0837ee77
Certificate SHA256: fbb39f83706149a84e2272dc963dc5a97cf43b0883d5a8b5d98798cf3b96a5f0
Alias:androiddebugkey; existing supplied quest-debug.keystore. No replacement identity.
Build: PASS (:quest:assembleRelease,40.71s). Windows/Android not built.
apksigner verify --verbose --print-certs: PASS, one signer, v3; same cert as4027.
ZIP CRC/duplicate entries/DEX checksums/16KiB alignment: PASS.
All113 existing assets/JNI/resource payloads are byte-identical to4027.
23 bundled asset pins,13 JNI catalogue entries,11 asset ELF checks: PASS.
Native DT_NEEDED closure:18 JNI libraries PASS. Vivecraft/loader contracts PASS.
APK disassembly confirms the delivered resolver, binding removal for APK natives,
post-validation binding save and actual Quest launch resolver call are packaged.

PREVIOUS RUNTIME / CRASH FIXES PRESERVED
Canonical RuntimeFiles.relative containment and literal parameter expansion source
unchanged. ServiceConnection/HttpTransport/NativeStartup asynchronous cleanup unchanged.
RuntimeGameActivity changed only the launch-plan constructor call to pass the resolver
inputs; its destroy/shutdown behavior remains. RuntimeLog/RuntimeDiagnostics/GameRunState
and native stream capture/exit observer unchanged. JNI payloads are byte-identical.
Java25 ARM64, libjli/libjvm selection, MobileGlues, OpenXR, Vivecraft, Fabric and other
supported loaders/controllers remain. This does not upgrade their prior physical
acceptance status: menu/game/OpenXR operation and destroyTimeout absence still need
headset verification. No mod was disabled or runtime component replaced.

DEVICE TEST STATUS
ADB connected Quest/device: NO.
Install/update4028: NOT TESTED.
Affected existing instance ->validation READY: NOT TESTED ON HEADSET.
PLAY ->JLI/Minecraft/menu: NOT TESTED ON HEADSET.
STRUCTURALLY VALIDATED — PHYSICAL QUEST INSTALL TEST REQUIRED.

Required retest:
1 Install/update this EXACT APK, keeping app data (adb install -r if using ADB).
2 Open the EXISTING affected instance. Do not recreate it or clear storage.
3 Retry validation; confirm migration and11/11,100%,READY.
4 PLAY and capture the actual runtime/JVM result using4027's continuous tagged logging.
If it fails, the new native-binding error includes recorded/expected/family/ABI, rather
than only the unrelated version.json label. Native/Java logs still determine the first
actual Minecraft error; compilation and these host tests do not prove headset success.

DELIVERY
Complete latest source retained in SPUDZWARE-LAUNCHER-LATEST-SOURCE-BUNDLE.zip;
all original9679 source files remain, with this targeted continuation and reports.
Only rebuildable build/target/.gradle/node_modules/cache junk is excluded.
Private quest-debug.keystore stays external. Keep it for subsequent compatible updates.
All final file SHA256s are in SPUDZWARE-QUEST-4028-SHA256.txt.
