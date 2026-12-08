# Phone SDL context correction 4026

See `Reports/mobile-sdl4026/FINDINGS.md` for the two physical 4025 crashes and limits of attribution. Run `run_context_tests.py` with the existing Windows JDK/ASM cache. It executes the actual packaged original/patched helper bytecode against an instrumented GLFW owner, compares all other GL methods/fields/class attributes and verifies the unchanged default Quest overlay against delivered 4089. These are host checks, not real graphics.

Android's `sdl-context.gradle` calls the established source-based patch tool with explicit `phone` scope. The phone-only output returns from the legacy context workaround only for `ANDROID_LWJGL34`; SDL remains responsible for its current context. The shared original JAR, native libraries and LWJGL BSD notices/source remain unchanged. Quest's default tool invocation preserves its earlier VR-profile guard and exact generated JAR bytes.

`PhoneSdlJavaReceiptTest` verifies managed-bridge refresh with retained old cache/receipt, corruption/path/ownership checks, idempotence and phone/Quest/legacy isolation. The existing Normal Play reconciliation performs full candidate validation before activation. A failed refresh must retain the current generation rather than require deleting user data.

Do not install automatically. After exact-APK approval, verify the actual phone classpath selects the generated Java bridge, that the prior zero-PC native crash is passed, and the user's menu/gameplay observation. Other 26.3 issues may still occur; no gameplay claim follows from host tests.
