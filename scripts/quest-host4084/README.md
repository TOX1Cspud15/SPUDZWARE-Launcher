#4084 — pre-JVM experimental host admission

Measured4083 failure:26.3 passed installation/ABI validation, then the baseline1.21.11-only host validator rejected it before Java.4084 preserves that original validator exactly for the baseline Minecraft version. A different version can use a separate Fabric admission path only after the existing explicit Developer Mode review/account checks authorize this session.

The new permit binds the private launch session to the instance, selection fingerprint and canonical recipe digest. Runtime admission requires matching installed/selected components, official version requirements, approved Android ARM64 Java and VR/native ABI, loader, window generation and the existing MobileGlues/GLES OpenXR contract. A changed selection or recipe requires fresh review; the installed receipt must match the reviewed components. Normal unverified Play remains blocked. This is not a renderer change and does not certify26.3 gameplay.

Existing edits: QuestActivity has one consent-recording call; QuestRuntimeHost.verifyStack branches for other Minecraft versions; Quest version metadata is4084. All other host methods, strict baseline validator, SurfaceView, loading/fade, lifecycle, session ownership, input, authentication, RAM, JNI/native code and packaged runtime assets are unchanged. New shared helper is invoked only by Quest code; phone/desktop packages are not changed.

## Rebuild and verify

Run prepare.py to verify/extract18 exact native libraries from protected4083. Use the existing native Gradle project/private signing environment, JDK17/SDK35, one worker/no parallel work and native-staging.gradle. Do not include signing keys/passwords in source archives. Preserve these flags:

```
-PspudzwareQuestReleaseUi=true
-PspudzwareQuestNativeDiagnostics=true
-PspudzwareQuestTaskIdentityTest=true
-PspudzwareQuestHeapTagging=off
-PspudzwareQuestRuntimeHost=true
-PspudzwareQuestRuntimeHostDefault=true
-PspudzwareQuestArm64Only=true
-Dorg.gradle.jvmargs=-Xmx1024m -XX:MaxMetaspaceSize=256m -Dfile.encoding=UTF-8
--no-daemon --max-workers=1 --no-parallel
```

For tests also enable spudzwareVisualTests. QuestHostAdmission4084Test exercises the actual verifyStack pre-JVM gate using the frozen live-resolved26.3 recipe/official metadata under Reports/version-support4083, and tests missing/stale consent, changed receipts/Java/native/loader/metadata, baseline admission and baseline rejection. QuestHostPreservation4084Test checks compiled4083 preservation. The package includes comparison-class inputs and public fixtures. Native compilation is disabled by the init script. Run verify.py against the actual signed APK before delivery.

The original baseline validator still rejects other versions when called directly; the controlled new dispatch is the necessary correction. Do not remove the old guard or advertise all loaders as accepted. Initial experimental same-process host expansion is Fabric. No graphically incompatible artifact is relabelled as supported.

## Hardware acceptance and rollback

Installation needs separate approval for the exact APK. Do not uninstall, reset app data, force-stop a running world, or change saved diagnostic/RAM settings. First verify the existing1.21.11 instance through normal Play. Then select the separate26.3 instance and repeat its existing explicit prerequisite review/test consent for one launch. Collect JVM/Fabric/Vivecraft/OpenXR/frame/memory evidence and the user's physical both-eye observation; passing admission alone does not prove gameplay.

Preserve4083/4082 APKs, source ZIP/checkpoints and original4065 files. Source checkpoint/user-confirmed4083 is the rollback. If Android rejects a downgrade, stop and ask before a version-only recovery; never uninstall or clear data. No runtime flags, accounts, worlds or installed instances are modified by preparing this build.
