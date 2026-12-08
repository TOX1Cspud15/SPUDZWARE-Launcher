# Runtime source and relinking

The shared CMake project builds pojavexec, exithook, vloader and OpenAL with
NDK 27.2.12479018 and CMake 3.22.1. OpenAL Soft 1.23.1 complete source and
Pojav JNI source b12ad048157b3aa255d078c235dd4571e1900309 are included there.
ByteHook 1.0.10 is the official Maven prefab dependency. Dated SPUDZWARE changes
retain original notices. No upstream launcher UI/assets were copied.

MobileGlues libraries come from the original 2.0.0 plugin APK, not a new build
here. Expand mobileglues-source.tar.gz and each active submodule archive to the
paths in .gitmodules: SPIRV-Cross, glslang, xxhash, flat_hash_map. Build target
mobileglues with C++20, Android toolchain and PROFILING=OFF (no Perfetto).
Core fbc4e412e353302607ba36489b2dd573b5becb25 from
https://github.com/MobileGL-Dev/MobileGlues. Exact archive hashes: SHA256.json.
Sources and licenses for all active dependencies remain in the archives.

LWJGL BSD fork source reference: https://github.com/PojavLauncherTeam/lwjgl3
at 39272d4d0ca119379024e3ca7207699fd3fce237 (wip/rebase_3.3.3).
Its official Ant/build/native-generator workflow can rebuild modified bindings.
The binary bridge here is the Gladiolus release distribution; source provenance
is not a reproducible-build or gameplay claim. The complete integrity-checked LWJGL fork archive is lwjgl-source.zip. It was
added after the initial runtime checkpoint, replacing a truncated first transfer.

Replace relinked binaries under shared/src/main/jniLibs/<ABI>, update the native
pins in shared/src/main/assets/spudzware-runtime.json, and rebuild with Gradle.
No signature check restricts user-modified builds. Per-runtime legal files stay
with downloaded Java installations. License texts are also bundled in the APK
and accessible under Advanced. Windows/hosting/auth are unrelated and preserved.
