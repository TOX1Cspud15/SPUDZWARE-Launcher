"""Inspect the exact supplied Quest APK without building, signing, installing or modifying it.

All Android/NDK tools and output paths are explicit arguments. Static inspection
does not establish ownership, ARM64 execution, an OpenXR session or VR gameplay.
"""
import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import tempfile
import tomllib
import zipfile
import zlib


class InspectionFailure(Exception):
    pass


def require(condition, message):
    if not condition:
        raise InspectionFailure(message)


def sha(data):
    return hashlib.sha256(data).hexdigest()


def file_sha(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def pin(data, row, label):
    expected = row.get("checksum", row.get("sha256", row.get("sha1", "")))
    algorithm = {40: "sha1", 64: "sha256", 128: "sha512"}.get(len(expected))
    require(algorithm and re.fullmatch(r"[a-f0-9]+", expected), label + ": missing checksum")
    require(row.get("size", 0) > 0 and len(data) == row["size"], label + ": size mismatch")
    require(hashlib.new(algorithm, data).hexdigest() == expected, label + ": checksum mismatch")
    return {"path": label, "bytes": len(data), "sha256": sha(data)}


def verify_dex(data, name):
    require(len(data) >= 112 and re.fullmatch(b"dex\n0[34][0-9]\x00", data[:8]), name + ": invalid DEX header")
    require(struct.unpack_from("<I", data, 32)[0] == len(data), name + ": file size mismatch")
    require(struct.unpack_from("<I", data, 36)[0] == 112, name + ": unsupported DEX header size")
    require(struct.unpack_from("<I", data, 40)[0] == 0x12345678, name + ": unsupported DEX endian tag")
    require(data[12:32] == hashlib.sha1(data[32:]).digest(), name + ": DEX SHA-1 mismatch")
    require(struct.unpack_from("<I", data, 8)[0] == zlib.adler32(data[12:]) & 0xffffffff, name + ": DEX Adler32 mismatch")
    return {"path": name, "bytes": len(data), "sha256": sha(data)}


def verify_elf(data, name):
    require(len(data) >= 64 and data[:6] == b"\x7fELF\x02\x01", name + ": expected little-endian ELF64")
    require(struct.unpack_from("<H", data, 18)[0] == 183, name + ": expected AArch64 machine")
    require(struct.unpack_from("<H", data, 16)[0] == 3, name + ": expected ELF shared object")


def jar_contract(data, contract, label, artifact=None):
    with zipfile.ZipFile(io.BytesIO(data)) as jar:
        require(jar.testzip() is None, label + ": jar CRC failure")
        names = jar.namelist()
        require(len(names) == len(set(names)), label + ": duplicate jar entries")
        for name, expected in contract.get("classes", {}).items():
            require(name in names and sha(jar.read(name)) == expected, label + ": Android bridge class mismatch: " + name)
        mode = contract.get("bindingMode", "NESTED_JARS")
        if mode == "ROOT_SHADED":
            expected = contract.get("bindingClasses", {})
            actual = {n for n in names if n.startswith("org/lwjgl/openxr/") and n.endswith(".class")}
            require("org/lwjgl/openxr/XR.class" in expected and "org/lwjgl/openxr/XRCapabilities.class" in expected, label + ": incomplete root OpenXR contract")
            require(actual == set(expected), label + ": unexpected or missing root OpenXR class")
            for name, value in expected.items():
                require(name.startswith("org/lwjgl/openxr/") and name.endswith(".class") and re.fullmatch(r"[a-f0-9]{64}", value), label + ": malformed root binding class pin")
                require(sha(jar.read(name)) == value, label + ": root OpenXR class pin mismatch: " + name)
            locations = sorted(actual)
        else:
            require(mode == "NESTED_JARS", label + ": unrecognized OpenXR binding mode")
            actual = {n for n in names if n.endswith(".jar") and "openxr" in n and "natives-" not in n}
            bindings = contract.get("bindings")
            require(actual and (bindings is None or actual == set(bindings)), label + ": incomplete nested OpenXR bindings")
            for name in actual:
                expected = bindings[name] if bindings is not None else contract.get("openxrBindingSha256")
                require(sha(jar.read(name)) == expected, label + ": nested OpenXR binding pin mismatch: " + name)
            if "fabric.mod.json" in names:
                declared = {row["file"] for row in json.loads(jar.read("fabric.mod.json")).get("jars", [])}
            elif "META-INF/jarjar/metadata.json" in names:
                declared = {row["path"] for row in json.loads(jar.read("META-INF/jarjar/metadata.json")).get("jars", [])}
            else:
                declared = set()
            require(actual.issubset(declared), label + ": nested OpenXR jars are unused evidence rather than declared loader bindings")
            locations = sorted(actual)
        require(not any("natives-" in n and n.endswith(".jar") for n in names), label + ": desktop native classifier jar bundled")
        payloads = [n for n in names if n.lower().endswith((".dll", ".dylib", ".so", ".exe", ".jnilib"))]
        declared_adaptation = (artifact or {}).get("adaptation")
        require(declared_adaptation in {None, "STRIP_DESKTOP_NATIVE_PAYLOADS_V1"}, label + ": unknown source-jar adaptation policy")
        # VrArchivePort.install always strips these source payloads; the preserved
        # compiled component includes seven DLL resources and must remain intact.
        return {"bindingMode": mode, "activeBindingPinCount": len(locations), "activeBindingLocations": locations if mode == "NESTED_JARS" else ["org/lwjgl/openxr/*.class at jar root"], "androidBridgeClasses": len(contract.get("classes", {})), "jarEntries": len(names), "sourceDesktopPayloads": payloads, "installAdaptation": "STRIP_DESKTOP_NATIVE_PAYLOADS_V1", "adaptationDeclaredInArtifact": declared_adaptation is not None, "adaptationExecutionVerified": False}


def minecraft_range(version, declared):
    match = re.fullmatch(r"([\[(])\s*([^,]*)\s*,\s*([^\])]*?)\s*([\])])", declared)
    require(match is not None, "Unsupported native FML Minecraft range: " + declared)
    def parts(value):
        require(re.fullmatch(r"[0-9]+(?:\.[0-9]+)*", value.strip()), "Non-numeric advertised native FML Minecraft version")
        numbers = tuple(map(int, value.strip().split(".")))
        return numbers + (0,) * (4 - len(numbers))
    selected = parts(version)
    low, high = match.group(2).strip(), match.group(3).strip()
    return (not low or selected > parts(low) or selected == parts(low) and match.group(1) == "[") and (not high or selected < parts(high) or selected == parts(high) and match.group(4) == "]")


def native_fml_metadata(data, component, label):
    loader = component.get("nativeLoader")
    require(loader in {"forge", "neoforge"}, label + ": native FML loader identity is missing")
    metadata_name = "META-INF/mods.toml" if loader == "forge" else "META-INF/neoforge.mods.toml"
    with zipfile.ZipFile(io.BytesIO(data)) as jar:
        names = jar.namelist()
        require(metadata_name in names and "fabric.mod.json" not in names, label + ": native FML artifact has no genuine selected-loader metadata")
        text = jar.read(metadata_name).decode("utf-8")
        metadata = tomllib.loads(text)
        require(metadata.get("modLoader") == "javafml", label + ": native FML language provider is missing")
        require(any(row.get("modId") == "vivecraft" for row in metadata.get("mods", [])), label + ": Vivecraft native FML mod declaration is missing")
        dependencies = metadata.get("dependencies", {}).get("vivecraft", [])
        declared = {row.get("modId"): row.get("versionRange") for row in dependencies}
        require(loader in declared and "minecraft" in declared, label + ": exact native FML platform requirements are absent")
        versions = component.get("minecraftVersions", [])
        require(versions and all(minecraft_range(version, declared["minecraft"]) for version in versions), label + ": advertised Minecraft generation differs from native FML metadata")
        services = {}
        for interface in ["org.vivecraft.Xevents", "org.vivecraft.Xloader", "org.vivecraft.Xplat"]:
            path = "META-INF/services/" + interface
            require(path in names, label + ": native FML service declaration missing: " + interface)
            providers = [line.split("#", 1)[0].strip() for line in jar.read(path).decode("utf-8").splitlines()]
            providers = [value for value in providers if value]
            require(providers and all(value.startswith("org.vivecraft." + loader + ".") for value in providers), label + ": FML service uses another loader's implementation")
            for provider in providers:
                entry = provider.replace(".", "/") + ".class"
                require(entry in names and jar.read(entry).startswith(b"\xca\xfe\xba\xbe"), label + ": FML service implementation class missing")
            services[interface] = providers
        entry = "org/vivecraft/" + loader + "/Vivecraft.class"
        annotation = ("net/minecraftforge/fml/common/Mod" if loader == "forge" else "net/neoforged/fml/common/Mod").encode()
        require(entry in names and annotation in jar.read(entry), label + ": genuine loader @Mod entrypoint class missing")
        nested = {name for name in names if name.endswith(".jar")}
        if nested:
            require("META-INF/jarjar/metadata.json" in names, label + ": FML nested dependencies have no jar-in-jar activation metadata")
            activated = {row["path"] for row in json.loads(jar.read("META-INF/jarjar/metadata.json")).get("jars", [])}
            require(nested == activated, label + ": FML contains undeclared or missing nested dependency jars")
            for name in nested:
                with zipfile.ZipFile(io.BytesIO(jar.read(name))) as dependency:
                    require(dependency.testzip() is None, label + ": FML dependency jar CRC mismatch")
                    require(not any(value.lower().endswith((".dll", ".dylib", ".so", ".exe", ".jnilib")) or "natives-" in value for value in dependency.namelist()), label + ": desktop native payload inside FML dependency jar")
        require(not any(name.lower().endswith((".dll", ".dylib", ".so", ".exe", ".jnilib")) for name in names), label + ": native FML jar contains desktop native payloads")
        return {"nativeLoader": loader, "fmlMetadata": metadata_name, "declaredPlatformRequirements": declared, "minecraftVersionsMatchDeclaredRange": True, "nativeModEntrypoint": entry, "services": services, "activatedDependencyJars": sorted(nested), "hardwareAcceptanceVerified": False}


def approved_contract(contract, quest):
    approved = [quest.get("adapterContract", {})] + quest.get("adapterContracts", [])
    keys = ["classes", "bindings", "bindingClasses", "openxrBindingSha256"]
    return any(contract.get("bindingMode", "NESTED_JARS") == row.get("bindingMode", "NESTED_JARS") and all(contract.get(key) == row.get(key) for key in keys) for row in approved)


SYSTEM_LIBRARIES = {
    "libc.so", "libm.so", "libdl.so", "liblog.so", "libandroid.so", "libz.so",
    "libEGL.so", "libGLESv1_CM.so", "libGLESv2.so", "libGLESv3.so", "libOpenSLES.so",
    "libvulkan.so", "libmediandk.so", "libjnigraphics.so", "libnativewindow.so",
    "libaaudio.so", "libbinder_ndk.so", "libcamera2ndk.so", "libstdc++.so",
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, required=True)
    parser.add_argument("--source", type=Path, required=True, help="Authoritative current SpudzwareLauncher source directory")
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--java-home", type=Path, required=True)
    parser.add_argument("--evidence", type=Path, required=True)
    parser.add_argument("--build-tools-version", default="35.0.0")
    parser.add_argument("--ndk-version", default="27.2.12479018")
    parser.add_argument("--readelf", type=Path)
    parser.add_argument("--version-code", type=int, default=4016)
    parser.add_argument("--version-name", default="0.7.0-quest-arm64-runtime-dev16")
    parser.add_argument("--expected-certificate-sha256")
    parser.add_argument("--retained-signature", type=Path, help="Defaults to saved runtime-4015 signature evidence")
    parser.add_argument("--allow-signing-identity-change", action="store_true", help="Explicitly record a changed signing identity; no update continuity is claimed")
    args = parser.parse_args()
    apk, source, evidence = args.apk.resolve(), args.source.resolve(), args.evidence.resolve()
    evidence.mkdir(parents=True, exist_ok=True)
    report = {
        "status": "FAILED", "apk": str(apk), "source": str(source),
        "scope": "Exact-APK static inspection only; no build, signing, installation or game execution",
        "physicalInstallation": False, "actualAccountOwnershipVerified": False,
        "arm64ExecutionVerified": False, "openxrSessionVerified": False,
        "controllerTrackingVerified": False, "physicalVrGameplayVerified": False,
    }
    tools = args.sdk.resolve() / "build-tools" / args.build_tools_version
    java = args.java_home.resolve() / "bin" / ("java.exe" if os.name == "nt" else "java")
    readelf = args.readelf or args.sdk.resolve() / "ndk" / args.ndk_version / "toolchains/llvm/prebuilt" / ("windows-x86_64" if os.name == "nt" else "linux-x86_64") / "bin" / ("llvm-readelf.exe" if os.name == "nt" else "llvm-readelf")
    suffix = ".exe" if os.name == "nt" else ""
    env = os.environ.copy()
    env["JAVA_HOME"] = str(args.java_home.resolve())
    env["PATH"] = str(java.parent) + os.pathsep + env.get("PATH", "")

    def command(label, values, seconds=30):
        try:
            result = subprocess.run([str(v) for v in values], env=env, capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=seconds)
        except subprocess.TimeoutExpired as error:
            (evidence / (label + ".txt")).write_text(str(error), encoding="utf-8")
            raise InspectionFailure(label + ": bounded tool invocation timed out") from error
        output = result.stdout + result.stderr
        (evidence / (label + ".txt")).write_text(output, encoding="utf-8")
        require(result.returncode == 0, label + ": tool failed; inspect saved evidence")
        return output

    try:
        require(apk.is_file(), "The exact APK does not exist")
        require(source.is_dir(), "Authoritative source directory is missing")
        for tool in [java, tools / ("aapt" + suffix), tools / ("zipalign" + suffix), tools / "lib/apksigner.jar", readelf]:
            require(tool.is_file(), "Inspection tool is missing: " + str(tool))
        before = file_sha(apk)
        report.update(bytes=apk.stat().st_size, sha256=before)
        badging = command("apk-badging", [tools / ("aapt" + suffix), "dump", "badging", apk])
        require("package: name='net.spudzware.launcher.quest' versionCode='" + str(args.version_code) + "'" in badging, "Wrong Quest package/version code")
        require("versionName='" + args.version_name + "'" in badging, "Wrong Quest version name")
        require("sdkVersion:'29'" in badging and "targetSdkVersion:'32'" in badging, "Wrong Quest min/target SDK")
        require("compileSdkVersion='35'" in badging, "Wrong compile SDK")
        require("launchable-activity: name='net.spudzware.launcher.quest.QuestActivity'" in badging, "Quest launcher activity is absent")
        manifest = command("apk-manifest", [tools / ("aapt" + suffix), "dump", "xmltree", apk, "AndroidManifest.xml"])
        # Even explicit false is rejected: a deliverable must omit the IDE testOnly marker.
        require("A: android:testOnly" not in manifest, "testOnly marker is present")
        require(not re.search(r"\bE: uses-split\b|\bA: split=", manifest), "APK requires a split")
        require("com.android.vending.splits.required" not in manifest, "APK requires Play splits")
        for line in manifest.splitlines():
            if "isSplitRequired" in line:
                require("0xffffffff" not in line and '"true"' not in line, "Manifest requires a split")
            require("requiredSplitTypes" not in line and "splitTypes" not in line, "Manifest declares split types")
        for expected in ["android.hardware.vr.headtracking", "com.oculus.intent.category.VR", "com.oculus.supportedDevices", "quest2|questpro|quest3|quest3s", "org.khronos.openxr.runtime_broker;org.khronos.openxr.system_runtime_broker", "RuntimeGameActivity", ":minecraft", "LoaderProcessorService", ":loader_processors"]:
            require(expected in manifest, "Quest/runtime manifest entry missing: " + expected)
        require(re.search(r"android:glEsVersion[^\n]*0x30000", manifest), "GLES 3 requirement is missing")
        require(re.search(r"usesCleartextTraffic[^\n]*0x0", manifest), "Cleartext traffic is not disabled")
        resources = command("apk-resources", [tools / ("aapt" + suffix), "dump", "resources", apk])
        ids = set(re.findall(r"\bresource (0x7f[0-9a-fA-F]+)", resources))
        refs = set(re.findall(r"=\(type 0x1\)(0x7f[0-9a-fA-F]+)", manifest))
        require(refs.issubset(ids), "Manifest references unresolved resources")
        report.update(package="net.spudzware.launcher.quest", versionCode=args.version_code, versionName=args.version_name, minSdk=29, targetSdk=32, compileSdk=35, testOnly=False, standalone=True, requiresSplits=False, manifestParsed=True, resourcesParsed=True, manifestReferencesValidated=True)
        signature = command("apk-signature", [java, "-jar", tools / "lib/apksigner.jar", "verify", "--verbose", "--print-certs", apk])
        require("Verifies" in signature and "Number of signers: 1" in signature, "APK signature does not verify with one signer")
        match = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]+)", signature)
        require(match is not None, "APK signing certificate digest is absent")
        certificate = match.group(1).lower()
        retained = args.retained_signature or source / "tests/runtime-4015/final-signature.txt"
        previous = None
        if retained.is_file():
            old = re.search(r"certificate SHA-256 digest: ([0-9a-fA-F]+)", retained.read_text(encoding="utf-8"))
            require(old is not None, "Retained signature evidence contains no certificate digest")
            previous = old.group(1).lower()
        if args.expected_certificate_sha256:
            expected = args.expected_certificate_sha256.lower().replace(":", "")
            require(re.fullmatch(r"[a-f0-9]{64}", expected), "Expected certificate digest is invalid")
            require(certificate == expected, "Signing certificate differs from explicitly expected certificate")
        changed = previous is not None and certificate != previous
        report.update(certificateSha256=certificate, retainedCertificateSha256=previous, certificateContinuity=previous is not None and not changed, signingIdentityChanged=changed, signingIdentityChangeExplicitlyAllowed=bool(changed and args.allow_signing_identity_change), signatureVerified=True)
        require(not changed or args.allow_signing_identity_change, "Signing identity changed; rerun only with explicit --allow-signing-identity-change and report update incompatibility")
        command("apk-zipalign", [tools / ("zipalign" + suffix), "-c", "-P", "16", "4", apk])
        report["zipalignVerified"] = True
        with zipfile.ZipFile(apk) as archive, tempfile.TemporaryDirectory(prefix="apk-native-", dir=evidence) as scratch:
            require(archive.testzip() is None, "APK ZIP CRC verification failed")
            names = archive.namelist()
            require(len(names) == len(set(names)), "APK contains duplicate entries")
            require(all(n in names for n in ["AndroidManifest.xml", "resources.arsc", "classes.dex"]), "APK base content is missing")
            require("BundleConfig.pb" not in names and "base/manifest/AndroidManifest.xml" not in names, "Artifact is a bundle instead of a standalone APK")
            require(not any(n.startswith("/") or ".." in n.split("/") or "\\" in n for n in names), "Unsafe APK ZIP entry")
            native_names = [n for n in names if n.startswith("lib/") and n.endswith(".so")]
            abis = {n.split("/")[1] for n in native_names}
            require(abis == {"arm64-v8a"}, "Quest APK must contain only ARM64 natives")
            packaged = {Path(n).name for n in native_names}
            required = {"libspudzware_quest.so", "libpojavexec.so", "libvloader.so", "libspudzware_openxr.so", "libopenxr_loader.so", "libmobileglues.so", "liblwjgl.so", "liblwjgl_opengl.so", "libopenal.so", "libspudzware_lwjgl34.so"}
            require(required.issubset(packaged), "Required APK native bridge is missing: " + str(sorted(required - packaged)))
            dex_names = sorted(n for n in names if re.fullmatch(r"classes\d*\.dex", n))
            dex_rows, dex_parts = [], []
            for name in dex_names:
                data = archive.read(name)
                dex_rows.append(verify_dex(data, name)); dex_parts.append(data)
            dex = b"".join(dex_parts)
            classes = ["runtime/RuntimeGameActivity", "runtime/RuntimeLaunchPlan", "runtime/MinecraftSession", "runtime/RuntimeCatalogUpdates", "runtime/QuestRuntimeContract", "runtime/NativeRuntimeSelection", "runtime/QuestSdlRuntime", "VersionBrowsePolicy", "MinecraftVersions", "QuestVersionManifest"]
            classes += ["runtime/vr/" + n for n in ["SpudzwareVrRuntime", "QuestVrRuntimeProfile", "VivecraftResolver", "QuestVrValidator", "VrArchivePort", "VrRepairPlanner", "VrRuntimeFailure", "VrLoaderAdapters"]]
            classes += ["runtime/vr/VrLoaderAdapters$" + n + "VrAdapter" for n in ["Vanilla", "Fabric", "Quilt", "Forge", "NeoForge"]]
            classes += ["runtime/loader/" + n + "Resolver" for n in ["Vanilla", "Fabric", "Quilt", "Forge", "NeoForge"]]
            for name in classes:
                require(("Lnet/spudzware/nativecore/" + name + ";").encode() in dex, "Expected runtime class is absent from DEX: " + name)
            assets = {}
            for name in ["spudzware-runtime.json", "quest-vr-profiles.json", "quest-vivecraft-components.json", "runtime/mojang-version-manifest.json"]:
                data = archive.read("assets/" + name)
                require(data == (source / "native/shared/src/main/assets" / name).read_bytes(), "APK runtime catalogue differs from authoritative source: " + name)
                assets[name] = json.loads(data)
            runtime = assets["spudzware-runtime.json"]
            require(runtime["revision"] == args.version_code and runtime["verifiedProfiles"] == [], "Unexpected runtime revision or acceptance claim")
            profiles = assets["quest-vr-profiles.json"]["profiles"]
            require(profiles and not any(p["status"] == "VERIFIED" or p.get("validation", {}).get("headsetPassed", False) for p in profiles), "Unaccepted Quest profiles are marked physically verified")
            pinned_assets, pinned_natives = [], []
            for row in runtime["nativeLibraries"]["arm64-v8a"]:
                if row.get("checksum"):
                    pinned_natives.append(pin(archive.read("lib/arm64-v8a/" + row["filename"]), row, "lib/arm64-v8a/" + row["filename"]))
            for row in runtime["javaAssets"]:
                pinned_assets.append(pin(archive.read("assets/" + row["asset"]), row, "assets/" + row["asset"]))
            generations = runtime.get("nativeGenerations", {})
            require("ANDROID_LWJGL34" in generations, "Pinned modern ARM64 native generation is absent")
            generation = generations["ANDROID_LWJGL34"]
            require(generation["abi"] == "arm64-v8a" and {"3.4.1", "3.4.3"}.issubset(generation["clientLwjglVersions"]), "Modern native generation is incomplete")
            modern_native_rows = generation["nativeAssets"]
            modern_names = {row["filename"] for row in modern_native_rows}
            require(not {"libpojavexec.so", "libspudzware_lwjgl34.so"} & modern_names, "APK-owned JLI/ART bridge has been duplicated into a managed generation")
            for row in generation["javaAssets"] + modern_native_rows:
                data = archive.read("assets/" + row["asset"])
                pinned_assets.append(pin(data, row, "assets/" + row["asset"]))
                require(data == (source / "native/shared/src/main/assets" / row["asset"]).read_bytes(), "Pinned modern asset differs from current source: " + row["asset"])
            bootstrap = archive.read("assets/runtime/loader-processor-bootstrap.jar")
            require(sha(bootstrap) == archive.read("assets/runtime/loader-processor-bootstrap.jar.sha256").decode().strip(), "Loader processor JAR pin differs")
            with zipfile.ZipFile(io.BytesIO(bootstrap)) as jar:
                require(jar.testzip() is None and "net/spudzware/processor/LoaderProcessorMain.class" in jar.namelist(), "Loader processor JAR content is invalid")
            vivecraft_rows = []
            preserved = "runtime/vivecraft/26.3/vivecraft-26.3-1.3.17-spudzware-android1-fabric.jar"
            preserved_pin = "e9b94dfa0e044fb46b967aa11ea124094d7fac624ff15dc2e683266fe7121737"
            require(sha(archive.read("assets/" + preserved)) == preserved_pin, "Preserved compiled Vivecraft 26.3 Fabric component changed")
            for component in assets["quest-vivecraft-components.json"]["components"]:
                row = component["artifact"]
                if "asset" not in row:
                    continue
                require("url" not in row, "Bundled Vivecraft artifact also declares a remote source")
                name = row["asset"]
                require(re.fullmatch(r"runtime/vivecraft/[0-9A-Za-z._-]+/[0-9A-Za-z._-]+\.jar", name) and ".." not in name, "Untrusted bundled Vivecraft path")
                data = archive.read("assets/" + name)
                result = pin(data, row, "assets/" + name)
                require(data == (source / "native/shared/src/main/assets" / name).read_bytes(), "Bundled Vivecraft differs from current source")
                require(approved_contract(component["adapterContract"], runtime["quest"]), "Bundled Vivecraft binding mode/class pins are not approved by the exact APK runtime manifest")
                result.update(jar_contract(data, component["adapterContract"], name, row))
                if component.get("bootstrap") == "NATIVE_FML":
                    result.update(native_fml_metadata(data, component, name))
                vivecraft_rows.append(result)

            def inspect_native(name, data, available, label):
                verify_elf(data, name)
                extracted = Path(scratch) / re.sub(r"[^0-9A-Za-z._-]", "_", name)
                extracted.write_bytes(data)
                dynamic = command(label, [readelf, "-d", "-n", extracted], seconds=15)
                needed = re.findall(r"\(NEEDED\).*?\[([^]]+)\]", dynamic)
                require(set(needed).issubset(SYSTEM_LIBRARIES | available), name + ": unavailable native dependencies " + str(sorted(set(needed) - SYSTEM_LIBRARIES - available)))
                require(not any(n.endswith(".so.6") or n in {"libGL.so.1", "libpthread.so.0", "libX11.so.6"} for n in needed), name + ": desktop native dependency")
                return {"path": name, "bytes": len(data), "sha256": sha(data), "architecture": "Android ARM64 ELF64", "needed": needed, "androidNotePresent": "Android" in dynamic}

            native_rows = [inspect_native(n, archive.read(n), packaged, "elf-apk-" + Path(n).name) for n in sorted(native_names)]
            managed_rows = [inspect_native("assets/" + row["asset"], archive.read("assets/" + row["asset"]), packaged | modern_names, "elf-managed-" + row["filename"]) for row in modern_native_rows]
            report.update(abi=sorted(abis), archiveVerified=True, dexFiles=dex_rows, requiredDexClasses=classes, nativeLibraries=native_rows, managedNativeGeneration=managed_rows, verifiedNativePins=pinned_natives, verifiedAssetPins=pinned_assets, bundledVivecraft=vivecraft_rows, processorBootstrapPinVerified=True, processorBootstrapSha256=sha(bootstrap), preservedCompiled263FabricSha256=preserved_pin, preservedPinnedProfiles=len(profiles), discoverableVersions=len(assets["runtime/mojang-version-manifest.json"]["versions"]))
        require(before == file_sha(apk), "APK bytes changed during inspection")
        report.update(status="APK STATICALLY VERIFIED", apkUnchanged=True)
    except (InspectionFailure, OSError, ValueError, KeyError, zipfile.BadZipFile) as error:
        report["failure"] = str(error)
    (evidence / "exact-apk-inspection.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps({key: report[key] for key in ["status", "apk", "sha256", "certificateSha256", "signingIdentityChanged", "failure"] if key in report}, indent=2))
    return 0 if report["status"] == "APK STATICALLY VERIFIED" else 1


if __name__ == "__main__":
    raise SystemExit(main())
