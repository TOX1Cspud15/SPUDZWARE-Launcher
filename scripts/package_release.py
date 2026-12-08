"""Package a newly built NSIS release and verify its embedded application."""
from pathlib import Path
from datetime import datetime, timezone
import argparse
import base64
import hashlib
import json
import shutil
import struct
import subprocess
import tempfile
import zipfile


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def inspect_pe(data, version):
    if len(data) < 256 or data[:2] != b"MZ":
        raise ValueError("Not a Windows PE executable")
    pe = struct.unpack_from("<I", data, 0x3C)[0]
    if pe + 160 > len(data) or data[pe:pe + 4] != b"PE\0\0":
        raise ValueError("Invalid PE header")
    machine = struct.unpack_from("<H", data, pe + 4)[0]
    optional = pe + 24
    magic = struct.unpack_from("<H", data, optional)[0]
    subsystem = struct.unpack_from("<H", data, optional + 68)[0]
    directory = optional + (112 if magic == 0x20B else 96)
    certificate_offset, certificate_size = struct.unpack_from("<II", data, directory + 32)
    found = False
    for alignment in (0, 1):
        decoded = data[alignment:].decode("utf-16-le", errors="ignore")
        at = decoded.find("FileVersion\0")
        if at >= 0 and version in decoded[at:at + 80]:
            found = True
            break
    if not found:
        raise ValueError(f"FileVersion resource does not match {version}")
    return {
        "machine": hex(machine), "subsystem": subsystem,
        "version": version, "bytes": len(data), "sha256": sha256(data),
        "authenticode_certificate_present": bool(certificate_offset and certificate_size),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--executable", type=Path, required=True)
    parser.add_argument("--installer", type=Path, required=True)
    parser.add_argument("--output-dir", type=Path, required=True)
    parser.add_argument("--inspect-only", action="store_true", help="Verify the build/payload and write its report before preparing documentation")
    parser.add_argument("--seven-zip", default=shutil.which("7z") or shutil.which("7zz"))
    args = parser.parse_args()
    if not args.seven_zip:
        parser.error("7-Zip is required to inspect the installer payload")
    root = Path(__file__).resolve().parents[1]
    config = json.loads((root / "src-tauri/tauri.conf.json").read_text())
    version = config["version"]
    updater = config["plugins"]["updater"]
    key_text = base64.b64decode(updater["pubkey"], validate=True).decode("utf-8")
    public_packet = base64.b64decode(key_text.strip().splitlines()[1], validate=True)
    if len(public_packet) != 42 or public_packet[:2] != b"Ed" or updater.get("requireSignedVersion") is not True:
        raise ValueError("A valid public key and signed-version requirement must remain configured")
    compiled = args.executable.read_bytes()
    if updater["pubkey"].encode("ascii") not in compiled:
        raise ValueError("The current executable does not contain the configured publisher public key")
    installer = args.installer.read_bytes()
    raw_app = inspect_pe(compiled, version)
    setup = inspect_pe(installer, version)
    if raw_app["machine"] != "0x8664" or raw_app["subsystem"] != 2:
        raise ValueError("Expected an AMD64 Windows GUI application")
    if setup["subsystem"] != 2 or b"NullsoftInst" not in installer:
        raise ValueError("Expected an NSIS GUI installer")
    with tempfile.TemporaryDirectory(prefix="spudzware-installer-inspection-") as folder:
        subprocess.run(
            [args.seven_zip, "x", "-y", f"-o{folder}", str(args.installer.resolve())],
            check=True, timeout=120, stdout=subprocess.DEVNULL, stderr=subprocess.PIPE,
        )
        candidates = list(Path(folder).rglob("spudzware-launcher.exe"))
        if len(candidates) != 1:
            raise ValueError("Installer must contain exactly one launcher application")
        application = candidates[0].read_bytes()
    unknown = b"__TAURI_BUNDLE_TYPE_VAR_UNK"
    nsis = b"__TAURI_BUNDLE_TYPE_VAR_NSS"
    if application.count(nsis) != 1:
        raise ValueError("Installer application is missing its normal Tauri NSIS identity")
    # Tauri may retain an unbundled raw target binary after packaging. Validate
    # that the installed payload differs only by Tauri's documented bundle type,
    # then COPY the actual payload; never patch the compiled application here.
    if compiled != application:
        if compiled.count(unknown) != 1 or compiled.replace(unknown, nsis, 1) != application:
            raise ValueError("Installer application differs from the current build beyond its Tauri bundle marker")
    app = inspect_pe(application, version)
    report = {
        "tested_at": datetime.now(timezone.utc).isoformat(),
        "status": "passed", "application_version": version,
        "target": "x86_64-pc-windows-msvc", "installer_type": "new NSIS installer",
        "compiled_application": raw_app, "application": app, "installer": setup,
        "compiled_matches_installed_except_normal_bundle_marker": True,
        "installer_payload_matches_standalone": True,
        "standalone_source": "Exact executable extracted from this newly built Tauri installer",
        "application_bytes_patched_by_packager": False,
        "windows_execution_tested": False, "windows_installation_tested": False,
        "signed_updater_installation_tested": False,
        "updater_public_key_configured": True, "signed_version_required": True,
        "manual_bootstrap_only": True, "private_signing_key_used": False,
        "configured_public_key_embedded_in_application": True,
        "public_key_sha256": sha256(updater["pubkey"].encode("ascii")),
        "scope": "Static PE/version inspection, NSIS extraction and exact embedded payload comparison; not Windows execution. Final ZIP CRC is checked separately.",
    }
    (root / "tests/auth-updater-windows-package-results.json").write_text(json.dumps(report, indent=2) + "\n")
    if args.inspect_only:
        print(json.dumps(report, indent=2))
        return
    out = args.output_dir.resolve()
    out.mkdir(parents=True, exist_ok=True)
    setup_name = f"SPUDZWARE-Launcher-{version}-Windows-x64-Setup.exe"
    (out / setup_name).write_bytes(installer)
    (out / "spudzware-launcher.exe").write_bytes(application)
    names = (
        "CHANGELOG.md", "MICROSOFT_LOGIN.md", "MICROSOFT_ENTRA_SETUP.md",
        "LOCAL_HOSTING.md", "KNOWN_LIMITATIONS.md", "AUTH_UPDATER_VERIFICATION.md", "FILES_CHANGED.md",
        "BUILDING.md", "MICROSOFT_READY_SETUP.md", "MICROSOFT_FIX_REPORT.md",
        "SPUDZWARE_ACCOUNT_LINKING.md", "PASSWORD_RECOVERY.md", "LOADERS_AND_MODPACKS.md", "AUTO_UPDATE.md",
    )
    for name in names:
        shutil.copyfile(root / name, out / name)
    checks = out / "verification"
    checks.mkdir(exist_ok=True)
    for file in sorted((root / "tests").glob("auth-updater-*")):
        if file.is_file() and file.suffix in {".json", ".txt"} and "error" not in file.name:
            shutil.copyfile(file, checks / file.name)
    (out / "README.md").write_text(f"""# SPUDZWARE Launcher {version} — Windows x64

This package contains a NEW {version} NSIS installer and the exact same current
installed application as a standalone executable. No older installer is substituted.

1. Extract the complete ZIP.
2. Close Minecraft and SPUDZWARE. For hosted servers, use Stop Hosting & Exit.
3. Run `{setup_name}` to install or update the current-user application.

The installer uses the existing SPUDZWARE product identity and application-data
location and checks for WebView2. Standalone use requires WebView2 already
installed. Back up important worlds before release acceptance or upgrades.

These are unsigned development artifacts. The app was cross-compiled for
Windows x64 on Linux; PE resources, version, installer payload and package CRC
were inspected. Windows installation, upgrade and desktop execution still need
acceptance testing. An NSIS 32-bit installer stub installs the x64 application.

Configure SPUDZWARE's own Microsoft Application ID and registered loopback
redirect before account sign-in; see MICROSOFT_ENTRA_SETUP.md. Local Hosting
requires a separate website-approved or verified SPUDZWARE account. Production
link approval, password recovery email, public relay traffic and a real hosted
world were not tested with these fixtures. Read the loader/pack and account guides.
The existing central ServerPC Minecraft port 25566 was not changed.

The supplied updater PUBLIC key is compiled in, and artifact/version signatures
are mandatory. This newly built unsigned package is a MANUAL BOOTSTRAP; it has
no updater .sig and cannot be published as an OTA release. Future signed releases
must be built on the publisher PC using the matching private key. See AUTO_UPDATE.md.
The private key/password were not used or included.

See AUTH_UPDATER_VERIFICATION.md for measured checks, KNOWN_LIMITATIONS.md for acceptance
limits, and SHA256SUMS.txt to verify each file. The companion full source ZIP
includes original features, source, locks, artwork, build scripts and tests.
""", encoding="utf-8")
    sums = []
    for file in sorted(out.rglob("*")):
        if file.is_file() and file.name != "SHA256SUMS.txt":
            sums.append(f"{sha256(file.read_bytes())}  {file.relative_to(out).as_posix()}")
    (out / "SHA256SUMS.txt").write_text("\n".join(sums) + "\n", encoding="utf-8")
    archive_path = out.parent / f"SPUDZWARE-Launcher-{version}-Auth-Updater-Windows-x64.zip"
    with zipfile.ZipFile(archive_path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for file in sorted(out.rglob("*")):
            if file.is_file():
                archive.write(file, file.relative_to(out))
    with zipfile.ZipFile(archive_path) as archive:
        if archive.testzip() is not None or sha256(archive.read(setup_name)) != setup["sha256"]:
            raise ValueError("Windows ZIP integrity verification failed")
    print(json.dumps({"package": str(archive_path), "bytes": archive_path.stat().st_size,
                      "sha256": sha256(archive_path.read_bytes()), "report": report}, indent=2))


if __name__ == "__main__":
    main()
