# Native third-party components

Quest links the unmodified **Khronos OpenXR Android Loader 1.1.53** from Maven
Central: `org.khronos.openxr:openxr_loader_for_android:1.1.53`.
Its published POM identifies the Apache License 2.0. The exact upstream license
is retained in `quest/src/main/assets/OpenXR-LICENSE.txt` and the Quest APK.
Loader source and release notices:
https://github.com/KhronosGroup/OpenXR-SDK-Source/releases/tag/release-1.1.53
License: https://www.apache.org/licenses/LICENSE-2.0.txt

The existing original SPUDZWARE OpenXR launcher world/controllers are unchanged.
Revision 4010 adds the licensed Pojav JLI/GLFW/EGL bridge, Android LWJGL,
MobileGlues, OpenAL, JNA/Freetype and original Quest VLoader glue. See
shared/src/main/assets/runtime/licenses/NOTICES.txt and third-party/runtime/README.md.
Java and Minecraft are downloaded on demand, never bundled in these APKs.

Build-only dependencies are Android Gradle Plugin 8.9.2, Gradle 8.11.1, JUnit
4.13.2 and JSON-java 20250517. Their notices remain in their distributions.
Tests' fixture tokens are synthetic test data and do not enter the app UI.

## Android hosting components

The original SPUDZWARE native child runner calls the public OpenJDK JLI_Launch
interface; no Pojav/FCL/QuestCraft launcher source was copied. Managed runtime:
AngelAuraMC Android OpenJDK builds, Java 17/21/25, ARM64/x86_64, from
https://github.com/AngelAuraMC/angelauramc-openjdk-build . Exact release URLs,
SHA-256 and archive sizes are pinned in android/src/main/assets/hosting-runtimes.json.
Java 17 release: download_jre17, buildjre17-21 source branch; other release tags:
download_jre21 and download_jre25. Upstream build/patch/source references and
license files provide source and notices. OpenJDK is GPL v2 with Classpath
Exception; third-party notices also remain in each downloaded legal/ directory.
Runtime extraction retains those files and refuses incomplete legal content.
No runtime/server binary is bundled in the source ZIP or APK. Publishers who
redistribute runtime binaries separately must retain notices and satisfy their
corresponding-source obligations. This app only downloads the pinned upstream
release directly to app-private storage.

Android hosting uses unmodified OkHttp 4.12.0 (Apache-2.0), Apache Commons
Compress 1.27.1 (Apache-2.0), and XZ for Java 1.10 (public domain and 0BSD; retain
its upstream notices). License/source references:
https://github.com/square/okhttp/tree/parent-4.12.0
https://commons.apache.org/proper/commons-compress/
https://tukaani.org/xz/java.html

Official Vanilla server artifacts come from Mojang metadata with SHA-1 checks.
Experimental Paper artifacts come from Paper's official Fill service with
SHA-256 checks. They are downloaded only after explicit EULA acceptance; no
paid Minecraft client assets are bundled. Paper licensing/notices remain in
its downloaded server distribution. Original procedural Quest terrain uses no
Mojang textures or QuestCraft art/branding.


## Quest runtime candidates and reference study (4008)

The APK contains SPUDZWARE's own manifest/resolver/component assembler, not
Pojlib, Unity wrapper, LightThinWrapper or a third-party Minecraft client JVM.
Upstream references and selected research sources/licenses are preserved under
tests/quest-runtime-4008 (poj-license.data and vive-gpl.data accompany those
reference files). Those files are not app compilation inputs.

- Pojlib: https://github.com/QuestCraftPlusPlus/Pojlib — LGPL-3.0;
  inspected revision c6566d540a3ef530017f99b59f24d38121e3a5df.
- QCXR-XR-Wrapper: https://github.com/QuestCraftPlusPlus/QCXR-XR-Wrapper — LGPL-3.0;
  architecture only, no Unity engine, branding or artwork copied.
- Quest Vivecraft: https://github.com/QuestCraftPlusPlus/VivecraftMod — LGPL-3.0
  plus component notices in its LICENSE.md and jar. Inspected OpenXR 1.21.10
  source revision 0747838801a9083daae41227b9208915d6c3c3c0 and published artifact
  SHA-256 60958a8ab2cfb49f7f74dfd9075c5111468aa34af5b5e59b230e9836bf36b495.
  Candidates download directly from that project's releases; none bundled.
- Android OpenJDK: https://github.com/QuestCraftPlusPlus/android-openjdk-build-multiarch
  — OpenJDK GPL-2.0 with Classpath Exception. Archive legal/ notices preserved;
  builds/patches/source references stay upstream. No Java binary redistributed.
- Fabric loader: https://github.com/FabricMC/fabric-loader — Apache-2.0;
  Fabric API: https://github.com/FabricMC/fabric — Apache-2.0; upstream jars and
  embedded notices remain intact. Optional Sodium: https://github.com/CaffeineMC/sodium
  — consult exact version license/embedded notices; direct Modrinth downloads.

Pojlib's README identifies its default renderer as LightThinWrapper under
PolyForm Shield. Its linked project/license URLs were unavailable (404), so it
was excluded. A replacement renderer is not represented as already integrated.
If a publisher later redistributes upstream binaries, include their notices,
corresponding source and any required relinking materials for the exact versions;
direct-download references are not a substitute for distribution obligations.

## Revision 4012 runtime work

The unchanged Khronos OpenXR Android loader 1.1.53 is also available to the shared Minecraft runtime module. Its Apache-2.0 license is copied verbatim into shared runtime assets so both APKs retain the notice. `spudzware_openxr.cpp` is original SPUDZWARE forwarding/observation code; it leaves loader results and arguments unchanged.

Upstream Pojlib revision 899c70a and Quest-compatible Vivecraft revision 0747838801a9083daae41227b9208915d6c3c3c0 were inspected for Android environment, automatic OpenXR initialization and controller contracts. Their LGPL-3.0/embedded component licenses were checked. No Pojlib source, Unity engine, LightThinWrapper, third-party branding, art or music was copied into this update. Existing licensed MobileGlues/Android LWJGL components and relinking/source archives are retained unchanged. Vivecraft, Minecraft and OpenJDK remain direct, pinned on-demand downloads.
# QuestCraft-inspired optional runtime host (development candidate4079)

The optional single-application-process ownership integration was informed by
QuestCraftPlusPlus/Pojlib (reference c6566d540a3ef530017f99b59f24d38121e3a5df)
and QCXR-XR-Wrapper (reference 5aeb178085f36e3f4db70a548330d05f34bdf897),
both LGPL-3.0 projects. Sources: https://github.com/QuestCraftPlusPlus/Pojlib
and https://github.com/QuestCraftPlusPlus/QCXR-XR-Wrapper . No Unity engine,
QCXR binary or LightThinWrapper binary is included by this integration.
Pojlib's README identifies LTW separately as PolyForm Shield; Pojlib's LGPL
does not grant redistribution rights to that component. The existing
MobileGlues/Pojav/LWJGL/Vivecraft notices and corresponding-source materials
continue to apply. This development profile is not physically verified.
