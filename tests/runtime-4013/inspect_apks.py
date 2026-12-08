"""Bounded inspection of the two final APKs; no emulator or game execution."""
from pathlib import Path
import hashlib
import json
import os
import re
import struct
import subprocess
import zipfile

source = Path(__file__).resolve().parents[2]
workspace = source.parent
tools = workspace / "tools4013"
evidence = source / "tests/runtime-4013"
output = workspace / "deliverables/4013"
env = os.environ.copy()
env["JAVA_HOME"] = str(tools / "jdk")
env["PATH"] = str(tools / "jdk/bin") + os.pathsep + env.get("PATH", "")
catalog = json.loads((source / "native/shared/src/main/assets/spudzware-runtime.json").read_text())
previous = json.loads((source / "tests/runtime-4011/apk-inspection.json").read_text())
signing_sha = previous["results"][0]["signingCertificateSha256"]
hosting = json.loads((source / "docs/evidence/4011/preserved-hosting-runner.json").read_text())["reuse"]
sha = lambda data: hashlib.sha256(data).hexdigest()

def command(arguments, filename):
    result = subprocess.run(arguments, env=env, capture_output=True, text=True, timeout=15)
    text = result.stdout + result.stderr
    (evidence / filename).write_text(text)
    assert result.returncode == 0, filename + " failed"
    return text

results = []
for platform, label, package, abis in [
    ("android", "Android", "net.spudzware.launcher.mobile", {"arm64-v8a", "x86_64"}),
    ("quest", "Quest", "net.spudzware.launcher.quest", {"arm64-v8a"}),
]:
    apk = output / ("SPUDZWARE-" + label + "-debug.apk")
    badging = command([str(tools / "sdk/build-tools/35.0.0/aapt"), "dump", "badging", str(apk)], platform + "-badging.txt")
    assert "package: name='" + package + "' versionCode='4013' versionName='0.6.0-multiloader-dev13'" in badging
    manifest = command([str(tools / "sdk/build-tools/35.0.0/aapt"), "dump", "xmltree", str(apk), "AndroidManifest.xml"], platform + "-manifest.txt")
    assert "android.permission.ACCESS_NETWORK_STATE" in manifest
    assert ":minecraft" in manifest and "RuntimeGameActivity" in manifest
    assert ":loader_processors" in manifest and "LoaderProcessorService" in manifest
    assert re.search(r"usesCleartextTraffic[^\n]*0x0", manifest)
    signature = command([str(tools / "sdk/build-tools/35.0.0/apksigner"), "verify", "--verbose", "--print-certs", str(apk)], platform + "-signature.txt")
    cert = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]+)", signature).group(1)
    assert cert == signing_sha, "Signing key changed from saved 4011"
    with zipfile.ZipFile(apk) as z:
        assert z.testzip() is None
        names = set(z.namelist())
        actual_abis = {name.split("/")[1] for name in names if name.startswith("lib/") and name.endswith(".so")}
        assert actual_abis == abis
        native = []
        for abi in sorted(abis):
            for item in catalog["nativeLibraries"][abi]:
                data = z.read("lib/" + abi + "/" + item["filename"])
                assert data[:4] == b"\x7fELF"
                assert struct.unpack("<H", data[18:20])[0] == (183 if abi == "arm64-v8a" else 62)
                if "checksum" in item:
                    assert sha(data) == item["checksum"] and len(data) == item["size"]
                native.append({"abi": abi, "name": item["filename"], "sha256": sha(data), "size": len(data)})
            shim = z.read("lib/" + abi + "/libspudzware_openxr.so")
            assert b"xrGetInstanceProcAddr" in shim and b"spudzware_openxr_event" in shim
            assert z.read("lib/" + abi + "/libopenxr_loader.so")[:4] == b"\x7fELF"
        for item in catalog["javaAssets"]:
            data = z.read("assets/" + item["asset"])
            assert sha(data) == item["checksum"] and len(data) == item["size"]
        for asset in ["spudzware-runtime.json", "quest-vr-profiles.json"]:
            assert z.read("assets/" + asset) == (source / "native/shared/src/main/assets" / asset).read_bytes()
        recipes = json.loads(z.read("assets/quest-vr-profiles.json"))
        assert {p["minecraftVersion"] for p in recipes["profiles"]} == {"1.21.8", "1.21.9", "1.21.10", "1.21.11"}
        assert all(p["status"] == "EXPERIMENTAL" and p["complete"] and not p["validation"]["headsetPassed"] for p in recipes["profiles"])
        assert catalog["verifiedProfiles"] == []
        assert len(recipes["profiles"])==7
        manifest_data=json.loads(z.read("assets/runtime/mojang-version-manifest.json"));assert len(manifest_data["versions"])==918
        bootstrap=z.read("assets/runtime/loader-processor-bootstrap.jar");assert sha(bootstrap)==z.read("assets/runtime/loader-processor-bootstrap.jar.sha256").decode().strip()
        dex = b"".join(z.read(name) for name in sorted(names) if re.fullmatch(r"classes\d*\.dex", name))
        classes = ["SpudzwareMinecraftRuntime", "SpudzwareJavaRuntimeManager", "NativeRuntimeResolver", "RuntimeLaunchPlan", "RuntimeGameActivity", "QuestRuntimeContract", "QuestRuntimeValidation", "RuntimePerformanceSettings", "AndroidRuntimeEnvironment", "InstanceContentInstaller", "ModpackReleasePolicy", "LoaderRegistry", "VanillaResolver", "FabricResolver", "QuiltResolver", "ForgeResolver", "NeoForgeResolver", "LoaderInstaller", "LoaderLaunchArguments", "LoaderProcessorService", "QuestPublicProfileResolver", "VersionBrowsePolicy"]
        for name in classes:
            assert name.encode() in dex, "Missing Dex class " + name
        for value in ["https://api.spudzware.net", "bc47c2df-bfa1-4ae4-8968-51e5a424ac21", "consumers", "libspudzware_openxr.so", "modpackInstallPlan"]:
            assert value.encode() in dex, "Missing public runtime config " + value
        preserved = []
        previous_apk = workspace / "preserved-builds" / apk.name
        with zipfile.ZipFile(previous_apk) as old:
            if platform == "android":
                assert ":hosting" in manifest and "LocalHostingService" in manifest
                for item in hosting:
                    name = "lib/" + item["abi"] + "/libspudzware_java.so"
                    data = z.read(name)
                    assert data == old.read(name) and sha(data) == item["sha256"]
                    preserved.append(name)
            else:
                assert "LocalHostingService" not in manifest
                assert not any(name.endswith("/libspudzware_java.so") for name in names)
                for name in old.namelist():
                    if name.startswith("assets/audio/") or name == "lib/arm64-v8a/libopenxr_loader.so":
                        assert z.read(name) == old.read(name), "Preserved asset changed: " + name
                        preserved.append(name)
        license_assets = sorted(name for name in names if name.startswith("assets/runtime/licenses/"))
        assert any("openxr" in name.lower() for name in license_assets)
        assert len(license_assets) >= 5
        results.append({"platform": platform, "apk": apk.name, "sizeBytes": apk.stat().st_size, "sha256": sha(apk.read_bytes()), "package": package, "versionCode": 4013, "versionName": "0.6.0-multiloader-dev13", "abis": sorted(abis), "signatureValid": True, "signingCertificateSha256": cert, "sameSigningKeyAs4011": True, "nativePinsAndJavaBridgeAssetsMatched": True, "completeExperimentalQuestRecipes": [[p["minecraftVersion"],p["loaderType"]] for p in recipes["profiles"]], "verifiedQuestRecipes": [], "runtimeDexClasses": classes, "gameProcess": ":minecraft", "networkStatePermission": True, "cleartextDisabled": True, "publicApiAndMicrosoftConfigPreserved": True, "preservedByteIdenticalEntries": preserved, "licenseAssets": license_assets, "nativeLibraries": native, "actualMinecraftOrVrGameplayVerified": False})
report = {"revision": 4013, "status": "PASS", "buildInvocations": 1, "androidAssemblyCount": 1, "questAssemblyCount": 1, "buildSeconds": json.loads((evidence/"assemble-final-apks.json").read_text())["seconds"], "boundedBuildDeadlineSeconds": 380, "windowsRebuilt": False, "results": results}
(evidence / "apk-inspection.json").write_text(json.dumps(report, indent=2) + "\n")
print(json.dumps({"status": report["status"], "apks": [{k: r[k] for k in ["apk", "sizeBytes", "sha256", "sameSigningKeyAs4011", "abis"]} for r in results]}, indent=2))
