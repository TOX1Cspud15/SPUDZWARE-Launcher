"""Package the current source while retaining every saved-checkpoint path.

Usage: python scripts/package_current_source.py OUTPUT.zip [BASELINE.json]
The baseline contains relative paths and SHA-256 values, not private data.
"""
from pathlib import Path
import hashlib
import json
import os
import sys
import zipfile

root = Path(__file__).resolve().parents[1]
output = Path(sys.argv[1]).resolve()
baseline_path = Path(sys.argv[2]).resolve() if len(sys.argv) > 2 else root / "docs/evidence/4012/resumed-source-sha256.json"
baseline = json.loads(baseline_path.read_text())
excluded_dirs = {"node_modules", "target", "dist", "build", ".gradle", ".cxx", ".git", ".idea", "release", "live-data", "native-data", "probe-data", "artifacts", "__pycache__"}
private_suffixes = {".key", ".pem", ".p12", ".pfx", ".keystore", ".jks", ".p8", ".mobileprovision"}

def private(path):
    return path.suffix.lower() in private_suffixes or path.name == "local.properties" or (path.name == ".env" or path.name.startswith(".env.")) and path.name not in {".env.example", ".env.sample"}

selected = {}
for relative in baseline:
    path = root / relative
    if not path.is_file():
        raise RuntimeError("Saved checkpoint path is missing: " + relative)
    if private(path):
        raise RuntimeError("Private file unexpectedly appears in the source baseline")
    selected[relative] = path
for directory, dirs, files in os.walk(root):
    dirs[:] = [name for name in dirs if name not in excluded_dirs and not name.startswith(".serverpc-harness-")]
    for name in files:
        path = Path(directory) / name
        relative = path.relative_to(root).as_posix()
        if not private(path) and path.suffix.lower() not in {".sqlite", ".db", ".tsbuildinfo"} and path != output:
            selected[relative] = path
output.parent.mkdir(parents=True, exist_ok=True)
temporary = output.with_name(output.name + ".partial")
with zipfile.ZipFile(temporary, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as archive:
    for relative, path in sorted(selected.items()):
        archive.write(path, root.name + "/" + relative)
with zipfile.ZipFile(temporary) as archive:
    if archive.testzip() is not None:
        raise RuntimeError("Source archive CRC validation failed")
    names = {name.removeprefix(root.name + "/") for name in archive.namelist()}
    if not set(baseline).issubset(names):
        raise RuntimeError("Source archive omitted a saved checkpoint path")
temporary.replace(output)
print(json.dumps({"path": str(output), "bytes": output.stat().st_size, "sha256": hashlib.file_digest(output.open("rb"), "sha256").hexdigest(), "paths": len(selected), "retained_checkpoint_paths": len(baseline)}, indent=2))
