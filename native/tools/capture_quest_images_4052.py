#!/usr/bin/env python3
"""Read only opt-in4052 image evidence from one exact Quest launch session.

Never installs, launches, changes settings, deletes files, or reads account files.
Captured pixels may contain in-game account names or world content. Keep private
and review before sharing. This collector does not establish physical visibility.
"""
import argparse
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess

PACKAGE = "net.spudzware.launcher.quest"
ID = re.compile(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
SESSION = re.compile(r"[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}")
NAME = re.compile(r"eye-capture-b([01])-f([0-9]{1,20})-c([0-9]{1,20})-i([0-9]{1,10})-(xr|scene|gui|fsaa1|fsaa2)\.(json|ppm)")
MAX_PIXELS = 4 * 1024 * 1024
MAX_IMAGE = MAX_PIXELS * 3 + 128
MAX_TOTAL = 96 * 1024 * 1024


def selected_names(listing):
    candidates = [line for line in listing.splitlines() if line.startswith("eye-capture-")]
    if len(candidates) > 24 or any(not NAME.fullmatch(n) for n in candidates):
        raise ValueError("Unexpected image-evidence filename or count")
    if len(set(candidates)) != len(candidates):
        raise ValueError("Duplicate image-evidence filename")
    return sorted(candidates)


def metadata(name, data, expected_pid=None, session_start_ms=None):
    match = NAME.fullmatch(name)
    if not match or match[6] != "json" or len(data) > 16384:
        raise ValueError("Invalid image-metadata file")
    value = json.loads(data)
    for key, expected in (("batch", int(match[1])), ("frame", int(match[2])),
                          ("chain", int(match[3])), ("imageIndex", int(match[4])), ("role", match[5])):
        if value.get(key) != expected:
            raise ValueError("Image metadata identity differs from filename")
    if value.get("schema") != 1 or value.get("phase") != "END_OF_EYE_BEFORE_RELEASE":
        raise ValueError("Unknown image metadata schema/phase")
    image = value.get("imageFile")
    if image not in ("", name[:-5] + ".ppm"):
        raise ValueError("Image metadata references an unexpected file")
    if value.get("menuOrGameVisibilityVerified") is not False or value.get("glErrorConsumed") is not False:
        raise ValueError("Unexpected visibility/error-consumption claim")
    if expected_pid is not None and value.get("pid") != expected_pid:
        raise ValueError("Image belongs to a different runtime process")
    if value.get("clock") != "CLOCK_BOOTTIME" or value.get("clockValid") is not True:
        raise ValueError("Image lacks a valid correlation clock")
    if not isinstance(value.get("renderTid"), int) or value["renderTid"] <= 0:
        raise ValueError("Image lacks a render-thread identity")
    if session_start_ms is not None and value.get("monotonicMs", -1) < session_start_ms:
        raise ValueError("Image predates this launch session")
    return value


def ppm(data, row):
    header = re.match(rb"P6\n([0-9]{1,5}) ([0-9]{1,5})\n255\n", data)
    if not header:
        raise ValueError("Unsupported image encoding")
    width, height = map(int, header.groups())
    if not 0 < width * height <= MAX_PIXELS or len(data) != header.end() + width * height * 3:
        raise ValueError("Image dimensions or byte count exceed bounds")
    if width != row.get("driverWidth") or height != row.get("driverHeight"):
        raise ValueError("Image dimensions differ from captured metadata")
    if row.get("readRequested") is not True or row.get("readBufferChanged") is not True:
        raise ValueError("Image lacks a read request with an observed buffer write")
    return {"width": width, "height": height, "sha256": hashlib.sha256(data).hexdigest(),
            "bytes": len(data), "readbackSuccessByGlError": "NOT_CHECKED"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial")
    parser.add_argument("--instance", required=True)
    parser.add_argument("--session", required=True)
    parser.add_argument("--output", type=Path, required=True, help="New private local evidence directory")
    args = parser.parse_args()
    if not ID.fullmatch(args.instance) or not SESSION.fullmatch(args.session):
        parser.error("Use the exact existing instance UUID and launch-session identifier")
    adb = shutil.which(args.adb)
    if not adb:
        parser.error("ADB is unavailable; no device action was taken")
    from capture_quest_4049 import select_device
    inventory = subprocess.run([adb, "devices"], capture_output=True, text=True, timeout=10, check=True)
    serial = select_device(inventory.stdout, args.serial)
    base = [adb, "-s", serial, "exec-out", "run-as", PACKAGE]
    remote = "files/native-content/" + args.instance + "/launches/" + args.session + "/"

    def command(parts):
        result = subprocess.run(base + parts, capture_output=True, timeout=30)
        if result.returncode:
            raise ValueError("Requested scoped image evidence is unavailable")
        return result.stdout

    def read(name, limit):
        # All names are constants or strictly allowlisted; the read itself is bounded.
        stat = command(["stat", "-c", "%F:%s", remote + name]).decode("ascii").strip()
        fields = stat.rsplit(":", 1)
        if len(fields) != 2 or fields[0] != "regular file" or not fields[1].isdigit():
            raise ValueError("Evidence is not a regular file")
        size = int(fields[1])
        if size > limit:
            raise ValueError("Evidence exceeds file budget")
        value = command(["head", "-c", str(limit + 1), remote + name])
        if len(value) != size or len(value) > limit:
            raise ValueError("Evidence changed during collection or exceeds budget; retry after capture ends")
        return value

    profile = json.loads(read("native-diagnostic-profile.json", 8192))
    if profile.get("captureEyeImages") is not True or profile.get("knownColorProjection") is not False:
        raise ValueError("Selected session did not enable the normal-image capture profile")
    session = json.loads(read("instance.json", 8192))
    if session.get("sessionId") != args.session or session.get("instanceId") != args.instance:
        raise ValueError("Launch-session ownership differs from requested instance")
    pid = session.get("runtimePid")
    started = session.get("startedAtMonotonicMs")
    if not isinstance(pid, int) or pid <= 0 or not isinstance(started, int) or started <= 0:
        raise ValueError("Launch lacks runtime/clock correlation")
    listing = command(["ls", "-1", remote])
    if len(listing) > 65536:
        raise ValueError("Launch directory listing exceeds bounds")
    names = selected_names(listing.decode("ascii"))
    if not names:
        raise ValueError("No image captures yet: menu-world completion and bounded frame thresholds may not have been reached")
    args.output.mkdir(parents=True, exist_ok=False)
    report = {"schema": 1, "sessionId": args.session, "runtimePid": pid, "readOnlyDevice": True,
              "collectedAtUtc": datetime.now(timezone.utc).isoformat(), "files": [],
              "physicalVisibilityVerified": False, "minecraftGameplayVerified": False,
              "pixelPrivacy": "Review captured pixels before sharing; text redaction does not redact pixels",
              "sourceLimitation": "Shared latest source sampled at end-frame; not original left/right draw provenance",
              "readbackLimitation": "Driver error state is not consumed; black readback alone does not prove black rendering"}
    used = 0
    expected_images = set()
    for name in names:
        if not name.endswith(".json"):
            continue
        data = read(name, 16384)
        row = metadata(name, data, pid, started)
        used += len(data)
        if used > MAX_TOTAL:
            raise ValueError("Evidence exceeds total budget")
        (args.output / name).write_bytes(data)
        entry = {"metadata": name, "sha256Metadata": hashlib.sha256(data).hexdigest(),
                 "frame": row["frame"], "chain": row["chain"], "role": row["role"], "status": row.get("status")}
        image = row["imageFile"]
        if image:
            expected_images.add(image)
            if image not in names:
                raise ValueError("Metadata image is missing; retry after capture ends")
            image_data = read(image, MAX_IMAGE)
            used += len(image_data)
            if used > MAX_TOTAL:
                raise ValueError("Evidence exceeds total budget")
            entry["image"] = dict(name=image, **ppm(image_data, row))
            (args.output / image).write_bytes(image_data)
        report["files"].append(entry)
    if {n for n in names if n.endswith(".ppm")} != expected_images:
        raise ValueError("Unmatched image file; retry after capture ends")
    report["totalBytes"] = used
    (args.output / "IMAGE_COLLECTION.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print("Saved bounded private image evidence. No menu/gameplay or physical-visibility acceptance inferred.")


if __name__ == "__main__":
    main()
