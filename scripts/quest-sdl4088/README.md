# Quest SDL context ownership correction4088

See Reports/sdl-context4088/PLAN_AND_EVIDENCE.md. This corrects a demonstrated legacy GLFW context call on the SDL-owned path; the incomplete device crash stack does not prove exact call-site attribution. Physical26.3 remains unverified.

Quest's Gradle build applies native/quest/sdl-context.gradle, compiles QuestSdlContextPatch.java with existing ASM9.9, and generates a Quest-only asset overlay. It changes one method in one runtime class and updates that Java asset's checksum/size. Original shared assets, native libraries and other platforms are untouched. Existing LWJGL BSD notices and source ZIP are preserved; the adaptation source is included here. No dependency versions are upgraded.

Run native/tests/quest-sdl-4088/run_context_tests.py for12 original/patched method-bytecode checks using an instrumented GLFW owner. These are host tests, not a game or GPU. Build with the same4087 flags/signing environment and native-staging.gradle to freeze all18 native libraries. Retain the91 existing selected Java checks plus QuestSdlContext4088Test's3 new preservation checks. Run verify.py on the actual signed APK.

Important: existing installed26.3 receipts reference a cached copy of the old Java runtime. Normal Play now includes the new pinned bridge in the existing Quest mapping refresh. QuestSdlJavaReceipt requires existing managed BUNDLED_ASSET ownership proof, preserves the exact classpath position, stages a verified candidate receipt, and leaves old cached bytes/previous generation intact. Full receipt checks run before the existing pointer commit. No manual Repair is required. Verify the actual launch classpath points to the new checksum before interpreting the hardware test. Legacy1.21.11 and phone receipts cannot use this helper.

Retain91 existing host checks plus3 context/package preservation checks and5 receipt refresh checks (99 total), and the12 extracted-method checks. The initial SDL-CONTEXT APK was never installed and lacks receipt refresh; only final SDL-CONTEXT-PLAY is the proposed hardware candidate.

Do not install or repair/test without user approval. No reset/uninstall, settings change, new XR session or rendering experiment. Preserve original4065 and checkpoint/quest4087-sdl-crash. Do not claim playable support until physical both-eye gameplay, controls, tracking, exit and relaunch are verified.
