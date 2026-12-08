# Quest4036 session handoff candidate

Base: the SHA-256-verified4035 source from the reassembled17-part handoff.

PLAY first uses the existing managed verifier and receipt repair planner on the original launcher launch page. Healthy receipts are checked locally. Only missing or damaged owned components are repaired; a managed Vivecraft component upgrade changes the provider STOPPING branch and updates its receipt and recovery proof within the existing transaction system. The publisher jar remains checksum-verified. Legacy receipt repair can recreate the original adaptation before the one-component upgrade.

The real loader boundary triggers the existing ENTERING bitmap acknowledgement and500ms XR fade. Checked bootstrap release still gates the game loader. The fade controller resets after cleanup; no launcher renderer is restarted during GAME_ACTIVE. Android fallback overlays and SurfaceView opacity are removed on confirmed ownership release, while the Surface object remains alive for EGL. The game release path flushes MobileGlues/system GLES and retains layer/space/alpha/swapchain/pose/FOV snapshots around teardown. No game projection is reordered or deleted. A same-session known-color diagnostic is OFF by default, opt-in only in the diagnostic private JSON configuration via knownColorProjection=true.

The provider patch jumps from checked xrEndSession to the existing return label for STOPPING. It bypasses closeWithRuntime, VR_ENABLED toggles and the erroneous fallthrough to isActive=true. Same-session resume waits on a condition variable on the original game XR thread until the real Resume action. There is no fake XR_SUCCESS, second JVM, installation or full validation on Resume. Explicit quit wakes that wait and uses the existing GLFW/SDL quit path, bounded to8seconds before an isolated runtime-process fallback and750ms log drains.

The launcher supervisor uses private transition broadcasts. Its runtime polling stops when it is backgrounded. Native stdout/stderr persistence stays active in the runtime; the UI skips running-state repaints and stops the redundant Quest controller-look UI tick after takeover.

Limits: the runtime Activity still presents the Java-loading console. The suspended UI is its flat console with no competing launcher XR session. LOSS_PENDING/EXITING object recreation is incomplete, and Resume is disabled there. No physical headset test or exact black-screen root cause is claimed. See KNOWN-REMAINING-ISSUES-4036.txt and the final report.

Build inspection only when the original signing key is absent:

```
gradle :quest:assembleRelease -PspudzwareQuestArm64Only=true -PspudzwareQuestNativeDiagnostics=true -PspudzwareQuestHeapTagging=off -PspudzwareUnsignedValidation=true
```

Normal signed builds retain release-signing.gradle and require the existing SPUDZWARE_QUEST_* credentials. Never generate a replacement key.
