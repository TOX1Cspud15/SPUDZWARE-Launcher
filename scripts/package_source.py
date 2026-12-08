"""Create a source-only release archive without game downloads or credentials."""
from pathlib import Path
import sys
import json
import zipfile

root = Path(__file__).resolve().parents[1]
output = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else root.parent / "SPUDZWARE-Launcher-Source.zip"
temporary = output.with_name(output.name + ".partial")
excluded = {"node_modules", "target", "dist", "build", ".gradle", ".cxx", ".git", ".idea", "release", "live-data", "native-data", "probe-data", "artifacts", "__pycache__"}
with zipfile.ZipFile(temporary, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
    for path in sorted(root.rglob("*")):
        relative = path.relative_to(root)
        if not path.is_file() or any(part in excluded for part in relative.parts):
            continue
        if any(part.startswith(".serverpc-harness-") for part in relative.parts):
            continue
        if path.name == "local.properties" or (path.name == ".env" or path.name.startswith(".env.")) and path.name not in {".env.example", ".env.sample"} or path.suffix.lower() in {".key", ".pem", ".p12", ".pfx", ".keystore", ".jks", ".p8", ".mobileprovision"}:
            continue
        if path.suffix in {".log", ".tsbuildinfo", ".sqlite", ".db"}:
            continue
        archive.write(path, Path(root.name) / relative)
with zipfile.ZipFile(temporary) as archive:
    if archive.testzip() is not None:
        raise ValueError("Source archive CRC verification failed")
    paths = {str(Path(name).relative_to(root.name)).replace("\\", "/") for name in archive.namelist()}
    for relative in ["tests/source-auth-updater-baseline-sha256.json", "tests/quality-2026-10-10/source-baseline.json", "tests/native-services-2026-10-10/source-baseline.json"]:
        baseline = root / relative
        if baseline.exists():
            missing = set(json.loads(baseline.read_text())) - paths
            if missing:
                raise ValueError("Original source paths missing: " + ", ".join(sorted(missing)))
temporary.replace(output)
print(f"{output.name}: {output.stat().st_size:,} bytes; ZIP CRC and original source paths verified")
