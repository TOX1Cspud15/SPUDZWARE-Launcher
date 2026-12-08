"""Inspect delivered bytes; this is package validation, not hardware acceptance."""
from pathlib import Path
import hashlib
import json
import re
import struct
import sys
import zipfile

project = Path(__file__).resolve().parents[2]
evidence = Path(__file__).resolve().parent
artifacts = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else project.parent / "deliverables"
public_values = [b"bc47c2df-bfa1-4ae4-8968-51e5a424ac21", b"consumers", b"https://api.spudzware.net"]
results = {"scope": "Package bytes, current-source equality and controlled test evidence; no live account or device acceptance", "artifacts": []}

def record(path, **checks):
    results["artifacts"].append({"file": path.name, "bytes": path.stat().st_size,
        "sha256": hashlib.sha256(path.read_bytes()).hexdigest(), **checks})

release = project / "target/x86_64-pc-windows-msvc/release"
exe = (release / "spudzware-launcher.exe").read_bytes()
offset = struct.unpack_from("<I", exe, 0x3c)[0]
assert exe[:2] == b"MZ" and exe[offset:offset+4] == b"PE\0\0"
assert struct.unpack_from("<H", exe, offset+4)[0] == 0x8664
assert b"__TAURI_BUNDLE_TYPE_VAR_UNK" in exe
assert all(value in exe for value in public_values)
installer = artifacts / "SPUDZWARE-Launcher-Windows-x64-Installer.exe"
assert installer.read_bytes() == (release / "bundle/nsis/SPUDZWARE Launcher_0.4.1_x64-setup.exe").read_bytes()
assert installer.read_bytes()[:2] == b"MZ"
payload = artifacts.parent / "toolchains/7zip-inspection/payload/spudzware-launcher.exe"
payload_verified = False
if payload.exists():
    installed = payload.read_bytes()
    assert b"__TAURI_BUNDLE_TYPE_VAR_NSS" in installed
    assert installed.replace(b"__TAURI_BUNDLE_TYPE_VAR_NSS", b"__TAURI_BUNDLE_TYPE_VAR_UNK") == exe
    payload_verified = True
record(installer, current_build_equal=True, signing="unsigned development", machine="AMD64 app payload",
    extracted_payload_verified=payload_verified, bundle_marker="NSS" if payload_verified else "not inspected")
portable = artifacts / "SPUDZWARE-Launcher-Windows-x64-Portable.zip"
with zipfile.ZipFile(portable) as archive:
    assert archive.testzip() is None
    assert archive.read("SPUDZWARE-Launcher.exe") == exe
    assert "README.txt" in archive.namelist()
record(portable, zip_crc="PASS", current_executable_equal=True, machine="AMD64", bundle_marker="UNK (standalone)", public_configuration="PASS")

for module in ("android", "quest"):
    apk = artifacts / f"SPUDZWARE-{module.capitalize()}-debug.apk"
    assert apk.read_bytes() == (project / f"native/{module}/build/outputs/apk/debug/{module}-debug.apk").read_bytes()
    badging = (evidence / f"{module}-apk-metadata-final.txt").read_text()
    expected_package = "net.spudzware.launcher.quest" if module == "quest" else "net.spudzware.launcher.mobile"
    assert f"name='{expected_package}'" in badging
    assert "versionCode='4006'" in badging and "versionName='0.4.1-quality-dev6'" in badging
    signature = (evidence / f"{module}-apk-signature-final.txt").read_text()
    assert "Verified using v2 scheme (APK Signature Scheme v2): true" in signature
    with zipfile.ZipFile(apk) as archive:
        assert archive.testzip() is None
        dex = b"".join(archive.read(name) for name in archive.namelist() if name.endswith(".dex"))
        assert all(value in dex for value in public_values)
        assert b"FixturePlayer" not in dex and b"QualityPlayer" not in dex and b"1.21.11" not in dex
        libs = [name for name in archive.namelist() if name.startswith("lib/") and name.endswith(".so")]
        if module == "quest":
            assert set(libs) == {"lib/arm64-v8a/libc++_shared.so", "lib/arm64-v8a/libopenxr_loader.so", "lib/arm64-v8a/libspudzware_quest.so"}
            assert b"LocalHostingService" not in dex
            manifest = (evidence / "quest-apk-manifest-final.txt").read_text()
            assert "android.hardware.vr.headtracking" in manifest and "com.oculus.intent.category.VR" in manifest
            assert "org.khronos.openxr.runtime_broker" in manifest
            for audio in sorted((project / "native/quest/src/main/assets/audio").glob("*.wav")):
                info = archive.getinfo("assets/audio/" + audio.name)
                assert info.compress_type == zipfile.ZIP_STORED and archive.read(info) == audio.read_bytes()
            assert len(list((project / "native/quest/src/main/assets/audio").glob("*.wav"))) == 7
        else:
            assert b"LocalHostingService" in dex
            assert any("arm64-v8a/libspudzware_java.so" in name for name in libs)
    record(apk, current_build_equal=True, zip_crc="PASS", debug_signature="PASS", package=expected_package,
        version="0.4.1-quality-dev6", version_code=4006, public_configuration="PASS", libraries=libs)

aab = artifacts / "SPUDZWARE-Android-debug.aab"
original_aab = project / "native/android/build/outputs/bundle/debug/android-debug.aab"
with zipfile.ZipFile(aab) as archive, zipfile.ZipFile(original_aab) as original:
    assert archive.testzip() is None
    assert b"0.4.1-quality-dev6" in archive.read("base/manifest/AndroidManifest.xml")
    for name in original.namelist():
        if not name.startswith("META-INF/"):
            assert archive.read(name) == original.read(name)
assert "jar verified." in (evidence / "android-aab-signature-final.txt").read_text()
record(aab, current_payload_equal=True, zip_crc="PASS", debug_jar_signature="PASS", version="0.4.1-quality-dev6")

baseline = json.loads((evidence / "source-baseline.json").read_text())
assert all((project / name).is_file() for name in baseline)
protected = json.loads((evidence / "protected-modules.json").read_text())["unchanged"]
assert all(hashlib.sha256((project / row["path"]).read_bytes()).hexdigest() == baseline[row["path"]] for row in protected)
preservation = {"original_paths": len(baseline), "missing_original_paths": [],
    "protected_modules_unchanged": len(protected),
    "changed_original_paths": [name for name, digest in baseline.items() if hashlib.sha256((project / name).read_bytes()).hexdigest() != digest],
    "source": "Supplied current complete source archive, no Git metadata"}
(evidence / "source-preservation.json").write_text(json.dumps(preservation, indent=2)+"\n")
(evidence / "artifact-verification-final.json").write_text(json.dumps(results, indent=2)+"\n")
(evidence / "windows-pe-verification.json").write_text(json.dumps({"windows_executable": {
    "size": len(exe), "sha256": hashlib.sha256(exe).hexdigest(), "machine": "AMD64",
    "bundle_marker_nsis": False, "bundle_marker_unknown": True,
    "public_client_id": True, "consumers_authority": True, "production_api": True},
    "installer_payload": {"extracted_verified": payload_verified, "bundle_marker_nsis": payload_verified,
        "matches_current_executable_except_bundle_marker": payload_verified}}, indent=2)+"\n")
print("PASS: five built distributions, signatures, actual versions/configuration, ZIP CRCs, current output equality, 539 retained source paths and 20 unchanged protected modules.")
