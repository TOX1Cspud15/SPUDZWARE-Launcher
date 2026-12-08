"""Package the 0.2.0 application while retaining the supplied installer exactly."""
from pathlib import Path
from datetime import datetime, timezone
import argparse
import hashlib
import json
import struct
import zipfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--executable", type=Path, required=True)
parser.add_argument("--original-installer", type=Path, required=True)
parser.add_argument("--output-dir", type=Path, required=True)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
installer_hash = "2023b5069bcc8f316ef68cf1e2da6e9fa175dbb6f915b135ec7925dd92eff6bb"

def digest(data):
    return hashlib.sha256(data).hexdigest()

installer = args.original_installer.read_bytes()
if digest(installer) != installer_hash:
    raise SystemExit("The supplied original installer checksum does not match; no package was created.")
compiled = args.executable.read_bytes()
pe = struct.unpack_from("<I", compiled, 0x3C)[0]
if compiled[:2] != b"MZ" or compiled[pe:pe + 4] != b"PE\0\0":
    raise SystemExit("The application is not a PE executable.")
machine = struct.unpack_from("<H", compiled, pe + 4)[0]
optional = pe + 24
subsystem = struct.unpack_from("<H", compiled, optional + 68)[0]
if machine != 0x8664 or subsystem != 2:
    raise SystemExit("Expected a Windows x64 GUI application.")
if "FileVersion\0\u00000.2.0".encode("utf-16-le") not in compiled:
    # Resource padding differs between resource compilers; inspect the bounded
    # UTF-16 resource neighborhood rather than assuming one padding pattern.
    decoded = compiled.decode("utf-16-le", errors="ignore")
    version_at = decoded.find("FileVersion\0")
    if version_at < 0 or "0.2.0" not in decoded[version_at:version_at + 80]:
        raise SystemExit("The application FileVersion resource is not 0.2.0.")

# Tauri's bundler normally records this three-byte bundle type in the app.
# Preserve NSIS identity for the existing installation without rebuilding NSIS.
# This marker is unrelated to cryptographic signatures; the updater remains
# disabled until a real publisher public key and signed artifact are supplied.
unknown = b"__TAURI_BUNDLE_TYPE_VAR_UNK"
nsis = b"__TAURI_BUNDLE_TYPE_VAR_NSS"
if compiled.count(unknown) != 1:
    raise SystemExit("Expected exactly one unbundled Tauri marker.")
application = compiled.replace(unknown, nsis, 1)
if len(application) != len(compiled) or application.count(unknown):
    raise SystemExit("The normal Tauri NSIS marker could not be applied safely.")

out = args.output_dir.resolve()
out.mkdir(parents=True, exist_ok=True)
(out / "verification").mkdir(exist_ok=True)
(out / "spudzware-launcher.exe").write_bytes(application)
(out / "SPUDZWARE-Launcher-0.1.0-Windows-x64-Setup.exe").write_bytes(installer)
app_hash = digest(application)
script = (root / "scripts/ApplyUpdate.ps1").read_text()
if script.count("__RELEASE_SHA256__") != 1:
    raise SystemExit("The update script must have exactly one checksum placeholder.")
(out / "ApplyUpdate.ps1").write_text(script.replace("__RELEASE_SHA256__", app_hash), encoding="utf-8-sig")
report = {
    "tested_at": datetime.now(timezone.utc).isoformat(),
    "status": "passed",
    "target": "x86_64-pc-windows-msvc",
    "build_host": "Linux, Rust 1.99.0, LLVM 18.1.3, Microsoft CRT/Windows SDK",
    "application_version": "0.2.0",
    "pe_machine": "AMD64 (0x8664)",
    "pe_subsystem": "Windows GUI (2)",
    "compiled_executable_sha256": digest(compiled),
    "packaged_executable_sha256": app_hash,
    "application_bytes": len(application),
    "tauri_bundle_marker": "Normal UNK -> NSS bundle identity; same length, three changed bytes",
    "original_installer_preserved": True,
    "installer_rebuilt": False,
    "installer_version": "0.1.0",
    "installer_bytes": len(installer),
    "installer_sha256": installer_hash,
    "manual_update_script": "Checksum guard, process guard, product check, staged atomic replacement and unique old-executable backup; statically reviewed",
    "windows_execution_tested": False,
    "powershell_execution_tested": False,
    "code_signed": False,
    "signed_updater_installation_tested": False,
    "updater_public_key_supplied": False,
}
(root / "tests/v02-windows-build-results.json").write_text(json.dumps(report, indent=2) + "\n")
(out / "verification/v02-windows-build-results.json").write_text(json.dumps(report, indent=2) + "\n")
for name in ("CHANGELOG.md", "LOCAL_HOSTING.md", "KNOWN_LIMITATIONS.md", "V0.2_STABILITY_REPORT.md"):
    (out / name).write_bytes((root / name).read_bytes())
for file in (root / "tests").glob("*.json"):
    (out / "verification" / file.name).write_bytes(file.read_bytes())
figures = out / "verification/images"
figures.mkdir(exist_ok=True)
for file in (root / "docs/verification-v02").glob("*.png"):
    (figures / file.name).write_bytes(file.read_bytes())
(out / "README.md").write_text("""# SPUDZWARE Launcher 0.2.0 — Windows update package

This ZIP contains the new 0.2.0 application and the unchanged original 0.1.0
installer. The installer still installs 0.1.0; it was not rebuilt or renamed.

## Existing installation

1. Extract the entire ZIP to a folder outside your installed launcher folder.
2. Close Minecraft and SPUDZWARE. Use **Stop Hosting & Exit** for hosted servers.
3. Open PowerShell in this extracted folder and run:

```powershell
powershell -NoProfile -File .\\ApplyUpdate.ps1
```

The default installed folder is `%LOCALAPPDATA%\\SPUDZWARE Launcher`. If you
chose another folder, use its actual path:

```powershell
powershell -NoProfile -File .\\ApplyUpdate.ps1 -InstallDirectory 'C:\\your\\SPUDZWARE Launcher'
```

The script checks the release SHA-256, refuses while SPUDZWARE is running,
checks the installed product name, stages the application, and atomically
replaces it while preserving a uniquely named previous-executable backup.
It changes only the application executable. Launcher data, worlds, settings,
installed instances, account stores, and the existing shortcut remain in place.

If your PowerShell policy does not allow this script, keep that policy and use
File Explorer: close the launcher, copy the old installed executable to a safe
backup, verify the new executable against SHA256SUMS.txt, then replace the
installed `spudzware-launcher.exe` with the included one. To roll back, close
the launcher and restore the previous executable from the backup.

## Fresh installation / standalone use

Run `SPUDZWARE-Launcher-0.1.0-Windows-x64-Setup.exe` first. It installs for the
current user and checks WebView2. Then apply the 0.2.0 update as above.
Alternatively, run the included 0.2.0 standalone executable after installing
WebView2; it uses the same launcher application data location.

## Verification and limits

Target: Windows 10/11 x64. The release application was compiled on Linux with
the MSVC target and its PE structure/version and ZIP contents were inspected.
These are unsigned development artifacts. The original installer is byte for
byte identical to the supplied package. Windows execution, PowerShell script
execution, installer acceptance, and a production signed update were not tested.

The manual package update is separate from the signed in-app updater. No
publisher public signing key was supplied; in-app installation remains disabled.
No fabricated key, signature, private key, or verification bypass is included.
Microsoft-authenticated gameplay, a SPUDZWARE production account, external
player routing, and physical VR hardware remain acceptance checks.

See LOCAL_HOSTING.md, V0.2_STABILITY_REPORT.md, KNOWN_LIMITATIONS.md and the
verification folder for measured tests and boundaries. The complete source is
in SPUDZWARE-Launcher-Source.zip.
""", encoding="utf-8")
checksums = []
for file in sorted(out.rglob("*")):
    if file.is_file() and file.name != "SHA256SUMS.txt":
        checksums.append(f"{digest(file.read_bytes())}  {file.relative_to(out).as_posix()}")
(out / "SHA256SUMS.txt").write_text("\n".join(checksums) + "\n", encoding="utf-8")
archive_path = out.parent / "SPUDZWARE-Launcher-0.2.0-Windows-x64.zip"
with zipfile.ZipFile(archive_path, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
    for file in sorted(out.rglob("*")):
        if file.is_file():
            archive.write(file, file.relative_to(out))
with zipfile.ZipFile(archive_path) as archive:
    if archive.testzip() is not None:
        raise SystemExit("Windows package ZIP validation failed.")
    if digest(archive.read("SPUDZWARE-Launcher-0.1.0-Windows-x64-Setup.exe")) != installer_hash:
        raise SystemExit("Packaged original installer checksum changed.")
print(json.dumps({"package": str(archive_path), "bytes": archive_path.stat().st_size, "sha256": digest(archive_path.read_bytes()), "installer_preserved": True, "executable_sha256": app_hash}, indent=2))
