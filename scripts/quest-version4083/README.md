# Quest4083 version discovery candidate

Continue from the existing working source; do not overwrite protected4065/4082 artifacts. This update completes catalogue browsing, not universal Quest gameplay certification.

Mojang is authoritative for the version universe, release types, release dates and Java requirements. The Quest picker uses parsed release timestamps, puts the latest stable first, retains every official entry, and separates snapshots/prereleases/Beta/Alpha. Search supports digits, dots, hyphens and letters. Existing public metadata caching/live refresh remains in NativeCatalog. No compiled version list was added.

Current installation/composition code was already version-aware. Its per-instance recipes, content hashes, Java/native generation selection, loader resolvers and Vivecraft ABI/dependency checks are preserved.26.3 is the initial host-only resolution target. A matching official Vivecraft release does not certify a Quest runtime. Existing1.21.11/Fabric0.19.5/Vivecraft1.21.11-1.3.7 admission is unchanged.

For a different Minecraft release, use NEW INSTANCE. Quest now refuses applying another Minecraft version to an existing instance and explains world-save incompatibility. It never copies or upgrades worlds automatically. Same-version loader changes retain their existing review/validation flow.

Optional testing is available only for a different complete experimental recipe in Developer Mode, through Runtime Details → REVIEW TEST PREREQUISITES → explicit consent → TEST UNVERIFIED VR. This reuses existing file/ABI/authentication checks and session-scoped review. The accepted working recipe keeps normal Play and no test controls. This UI gate does not certify another version or bypass validation.

## Build

Use the existing native Gradle project, JDK17, SDK35 and established private signing environment. Never put signing passwords or keys in source/distribution ZIPs. Run prepare.py first: it verifies4082 SHA256 and extracts its exact18 native libraries. The development source archive contains the original4082 APK under Output as a necessary frozen build input; it must remain immutable.

From native/, use the included native-staging.gradle init script and :quest:assembleRelease, one worker/no parallel tasks, with:

```
-PspudzwareQuestReleaseUi=true
-PspudzwareQuestNativeDiagnostics=true
-PspudzwareQuestTaskIdentityTest=true
-PspudzwareQuestHeapTagging=off
-PspudzwareQuestRuntimeHost=true
-PspudzwareQuestRuntimeHostDefault=true
-PspudzwareQuestArm64Only=true
--no-daemon --max-workers=1 --no-parallel
-Dorg.gradle.jvmargs=-Xmx1024m -XX:MaxMetaspaceSize=256m -Dfile.encoding=UTF-8
```

For host tests also use -PspudzwareVisualTests=true. The comparison tests require the archived4082 compiled baseline under Build/release4082 and the public metadata fixtures in Reports/version-support4083. Pure browser tests and existing runtime guard tests are retained in source. The live26.3 composition audit records resolution failures explicitly instead of converting them into installation or VR success.

Run verify.py after building; it checks signature, application ID, all18 native libraries, every asset/resource, manifest except version, protected source hashes and host test results. No native compilation is permitted in this discovery update. A generic build with default capability flags is not equivalent to the working baseline.

discover.py and history.py regenerate public compatibility evidence; no app data, headset or private accounts are accessed. Metadata fetch failure is recorded as unknown, never proof of incompatibility or compatibility. No CurseForge credentials were available, so no CurseForge API claim is made.

## Acceptance and rollback

No APK installation is authorized by preparing these files. Obtain approval for the exact signed4083 APK; check installed version/certificate first. Regression acceptance must first reproduce the original instance's normal Play, both-eye display, usable menu/world/gameplay/controllers/tracking, normal exit and relaunch. Only then test26.3 in a separate instance. New combinations remain unverified until their own acceptance.

Keep4082 APK/source checkpoint and original4065 protected. Restore source by checking out the recorded checkpoint in the existing repository, after preserving any newer source edits. If Android refuses a lower versionCode, stop and request permission for a version-only recovery; never uninstall or clear app data. Headset private flags/RAM/account settings were neither read back nor changed during this work.
