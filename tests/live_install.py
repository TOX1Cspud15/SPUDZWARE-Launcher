"""Exercise real services in an isolated directory; downloads about 1 GB.

Run after `cargo build -p launcher-core`: python3 tests/live_install.py --allow-downloads
This test never signs in, launches Minecraft, or changes normal launcher data.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
from datetime import datetime, timezone
import zipfile

parser = argparse.ArgumentParser()
parser.add_argument("--allow-downloads", action="store_true", required=True)
parser.add_argument("--binary", type=Path)
arguments = parser.parse_args()
root = Path(__file__).resolve().parents[1]
binary = arguments.binary or root / "target/debug" / ("launcher-core.exe" if os.name == "nt" else "launcher-core")
data = root / "tests/live-data"
data.mkdir(parents=True, exist_ok=True)
environment = dict(os.environ, SPUDZWARE_DATA_DIR=str(data))
report_path = root / "tests/live-integration-results.json"
report = {"started_at": datetime.now(timezone.utc).isoformat(), "status": "running", "checks": []}

def persist():
    report_path.write_text(json.dumps(report, indent=2) + "\n")

def request(action, payload=None):
    result = subprocess.run([str(binary), "request", json.dumps({"action": action, "payload": payload or {}})], env=environment, capture_output=True, text=True, timeout=1800)
    if result.returncode:
        raise RuntimeError(f"{action}: {result.stderr.strip()}")
    return json.loads(result.stdout)

def passed(check, detail):
    report["checks"].append({"check": check, "status": "passed", "detail": detail})
    persist()
    print(f"PASS {check}: {detail}", flush=True)

persist()
try:
    manifest = request("versions")
    minecraft = manifest["latest"]["release"]
    assert any(v["id"] == minecraft for v in manifest["versions"])
    passed("Official Minecraft manifest", {"release": minecraft, "versions": len(manifest["versions"])})
    loaders = request("loaders", {"minecraft": minecraft})
    fabric = next(loader for loader in loaders if loader["loader"] == "fabric")
    assert fabric["supported"] and fabric["versions"]
    passed("Live Fabric metadata", {"available_versions": len(fabric["versions"])})
    instance = next((i for i in request("bootstrap")["instances"] if i["name"] == "Live integration test" and i["minecraft"] == minecraft and i["status"] == "ready"), None)
    if instance is None:
        instance = request("create_instance", {"name": "Live integration test", "minecraft": minecraft, "loader": "fabric", "loader_version": None, "ram_mb": 2048, "vr": False})
    assert instance["status"] == "ready"
    identity = {"id": instance["id"]}
    game = data / "instances" / instance["id"] / ".minecraft"
    assert (game / "launch.json").is_file()
    libraries = list((data / "downloads/libraries").rglob("*.jar"))
    assets = list((data / "downloads/assets/objects").rglob("*"))
    assets = [p for p in assets if p.is_file()]
    assert libraries and assets
    passed("Real Minecraft and Fabric installation", {"minecraft": minecraft, "java_major": instance["java_major"], "library_jars": len(libraries), "asset_objects": len(assets)})
    plan = request("mod_plan", {**identity, "project_id": "fabric-api"})
    installed = request("install_mod_plan", plan)
    mod = next(m for m in installed["mods"] if m["project_id"] == plan["root_project"])
    jar = game / "mods" / mod["filename"]
    for algorithm, expected in mod["hashes"].items():
        assert hashlib.new(algorithm, jar.read_bytes()).hexdigest() == expected
    checks = request("mod_check", identity)
    assert all(check["level"] != "error" for check in checks), checks
    passed("Reviewed Modrinth install and nested-JAR scan", {"reviewed_releases": len(plan["items"]), "compatibility_errors": 0})
    region = game / "saves/Filesystem fixture/region"
    region.mkdir(parents=True, exist_ok=True)
    world_file = region / "test.bin"
    original = b"SPUDZWARE filesystem test, not a playable Minecraft world\x00\xff"
    world_file.write_bytes(original)
    backup = request("backup", identity)
    world_file.write_bytes(b"changed")
    request("restore", {**identity, "name": backup})
    assert world_file.read_bytes() == original
    passed("World backup and restore", {"exact_bytes_restored": len(original), "gameplay_test": False})
    snapshot = request("snapshot", {**identity, "label": "Integration test"})
    request("mod_action", {**identity, "project_id": mod["project_id"], "action": "disable"})
    assert not jar.exists() and jar.with_name(jar.name + ".disabled").is_file()
    restored = request("restore", {**identity, "name": snapshot})
    assert jar.is_file() and any(m["enabled"] for m in restored["mods"] if m["project_id"] == mod["project_id"])
    passed("Mod toggle and configuration snapshot", {"file_and_metadata_restored": True})
    archive = data / "integration-export.mrpack"
    if archive.exists():
        archive.unlink()
    request("pack_export", {**identity, "path": str(archive)})
    preview = request("pack_preview", {"path": str(archive)})
    with zipfile.ZipFile(archive) as package:
        assert not any("saves/" in name or name.endswith(".jar") for name in package.namelist())
    imported = request("pack_import", {"path": str(archive), "name": "Imported integration test"})
    assert imported["id"] != instance["id"] and imported["status"] == "ready" and imported["mods"]
    passed("Reference-only modpack round trip", {"referenced_files": preview["files"], "new_instance": True, "worlds_bundled": False})
    runtime = request("install_java", {"major": instance["java_major"]})
    assert runtime["managed"] and runtime["major"] == instance["java_major"]
    passed("Official managed Java runtime", {"major": runtime["major"], "executed_version_inspection": True})
    choices = request("vr_options")
    assert choices and all(choice["loader"] == "fabric" for choice in choices)
    passed("Published Vivecraft availability", {"choices": len(choices), "headset_test": False})
    report["status"] = "passed"
except Exception as error:
    report["status"] = "failed"
    report["error"] = str(error)
    raise
finally:
    report["finished_at"] = datetime.now(timezone.utc).isoformat()
    persist()
