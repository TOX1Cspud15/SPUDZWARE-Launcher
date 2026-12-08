#!/usr/bin/env python3
"""Collect scoped Quest diagnostics through already-authorized ADB, without mutations.

Never installs, launches, force-stops, clears logcat/data, roots, or changes device
settings. Raw logcat/dumpsys output is filtered and redacted in memory before disk.
"""
import argparse
from collections import deque
from datetime import datetime, timezone
import json
from pathlib import Path
import re
import shutil
import subprocess
import threading
import time

from quest_handoff_4049 import sanitize

PACKAGE = "net.spudzware.launcher.quest"
TAG = re.compile(r"\bSPUDZWARE-(?:LAUNCH(?:-STATE)?|LIFECYCLE|STARTUP|RUNTIME|JLI|JVM|JAVA-(?:OUT|ERR|CAPTURE|EXIT)|OPENXR|NATIVE(?:-[A-Z-]+)?|CHILD-PROCESS|MEMORY|SHUTDOWN)\s*:")
SESSION_TAG = re.compile(r"sessionId=([0-9]{8}-[0-9]{6}-[0-9a-f-]{36})(?![0-9a-f-])")
EPOCH_LINE = re.compile(r"^\s*\d+\.\d+\s+(\d+)\s+(\d+)\s+[VDIWEF]\s+(\S+)\s*:\s?(.*)")


class LogScope:
    """Keep app diagnostics and debuggerd stack facts only for an identified app crash."""
    def __init__(self):
        self.pids = set()
        self.pending = {}
        self.crashes = set()

    def feed(self, line):
        match = EPOCH_LINE.match(line)
        if match:
            pid, tid, tag, message = match.groups()
            key = (pid, tid)
            if tag == "DEBUG":
                # Exclude registers/memory hexdumps. Only original crash identity,
                # signal, abort reason and symbolic backtrace enter the export.
                if "*** ***" in message:
                    self.pending[key] = deque(maxlen=16)
                    self.crashes.discard(key)
                    if len(self.pending) > 16:
                        self.pending.clear()
                        self.pending[key] = deque(maxlen=16)
                useful = re.match(r"\s*(?:\*\*\*|Build fingerprint:|Revision:|ABI:|Timestamp:|Cmdline:|pid:|uid:|signal |Abort message:|backtrace:|#\d+\s+pc\s)", message)
                if PACKAGE in message and (">>>" in message or message.lstrip().startswith("Cmdline:")):
                    if len(self.crashes) >= 16:
                        self.crashes.clear()
                    self.crashes.add(key)
                    buffered = list(self.pending.pop(key, []))
                    return [sanitize(v[:16000]) for v in buffered + [line]]
                if key in self.crashes:
                    return [sanitize(line[:16000])] if useful else []
                if useful:
                    if key not in self.pending and len(self.pending) >= 16:
                        self.pending.pop(next(iter(self.pending)))
                    self.pending.setdefault(key, deque(maxlen=16)).append(line)
                return []
            if TAG.search(line):
                self.pids.add(pid)
            if tag == "libc" and pid in self.pids and "Fatal signal" in message:
                return [sanitize(line[:16000])]
        return [sanitize(line[:16000])] if TAG.search(line) or PACKAGE in line else []


def scope_lines(text):
    selected = []
    for line in text.splitlines():
        if PACKAGE in line or TAG.search(line):
            selected.append(sanitize(line[:16000]))
        elif any(key in line for key in ("mCurrentFocus=", "mFocusedApp=", "topResumedActivity=", "mResumedActivity=")):
            selected.append("[Another/unknown app is foreground; unrelated activity details omitted]")
        elif any(key in line.lower() for key in ("permission denial", "permission denied", "can't find service", "unknown command")):
            selected.append(sanitize(line[:2000]))
    return "\n".join(selected) + "\n"


def select_device(text, requested):
    devices = []
    for line in text.splitlines()[1:]:
        parts = line.split()
        if len(parts) >= 2:
            devices.append((parts[0], parts[1]))
    if requested:
        if (requested, "device") not in devices:
            raise ValueError("Requested device is missing/offline/unauthorized; authorize it yourself before capture")
        return requested
    ready = [serial for serial, state in devices if state == "device"]
    if len(ready) != 1:
        raise ValueError("Exactly one authorized ADB device is required, or pass --serial explicitly")
    return ready[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial")
    parser.add_argument("--seconds", type=int, default=360)
    parser.add_argument("--interval", type=int, default=20)
    parser.add_argument("--output", type=Path, required=True, help="New local output directory")
    args = parser.parse_args()
    if not 10 <= args.seconds <= 1800 or not 10 <= args.interval <= 120:
        parser.error("Use 10–1800 seconds and a 10–120 second snapshot interval")
    executable = shutil.which(args.adb)
    if not executable:
        parser.exit(2, "ADB is unavailable. Install Android platform-tools on your computer; no device action was taken.\n")
    try:
        inventory = subprocess.run([executable, "devices", "-l"], capture_output=True, text=True, timeout=10, check=True)
        serial = select_device(inventory.stdout, args.serial)
        args.output.mkdir(parents=True, exist_ok=False)
    except (OSError, ValueError, subprocess.SubprocessError) as error:
        parser.exit(2, "Capture could not start: " + sanitize(str(error)) + "\n")
    base = [executable, "-s", serial]
    started = time.monotonic()
    sessions = set()
    errors = []
    truncated = False
    kept = 0
    budget = 16 * 1024 * 1024

    def command(arguments, scoped=True):
        try:
            result = subprocess.run(base + arguments, capture_output=True, text=True,
                                    errors="replace", timeout=8)
            value = result.stdout + result.stderr
            return scope_lines(value)[:128 * 1024] if scoped else sanitize(value)[:16000]
        except (OSError, subprocess.SubprocessError) as error:
            return "[Unavailable: " + sanitize(type(error).__name__) + "]\n"

    snapshots = [
        ("processes", ["shell", "ps", "-A"]),
        ("activities", ["shell", "dumpsys", "activity", "activities"]),
        ("windows", ["shell", "dumpsys", "window", "windows"]),
        ("surfaces", ["shell", "dumpsys", "SurfaceFlinger", "--list"]),
        ("exit-info", ["shell", "dumpsys", "activity", "exit-info", PACKAGE]),
    ]
    # Date is CLOCK_REALTIME; /proc/uptime approximates elapsed boot time.
    # Sampling is sequential: brackets record host time and do not claim zero error.
    def snapshot(index):
        nonlocal budget, truncated
        lines = [json.dumps({"snapshot": index, "hostWallTime": datetime.now(timezone.utc).isoformat(),
                             "hostMonotonicElapsedMs": int((time.monotonic() - started) * 1000)}),
                 "device-date-epoch: " + command(["shell", "date", "+%s"], False),
                 "device-proc-uptime: " + command(["shell", "cat", "/proc/uptime"], False)]
        for label, arguments in snapshots:
            lines += ["\n[" + label + "]", command(arguments, scoped=label != "exit-info")]
        value = sanitize("\n".join(lines)).encode("utf-8")
        if len(value) <= budget:
            (args.output / f"snapshot-{index:03}.txt").write_bytes(value)
            budget -= len(value)
        else:
            truncated = True

    metadata = {"schema": 1, "collector": 4049, "package": PACKAGE,
                "startedAtHostUtc": datetime.now(timezone.utc).isoformat(),
                "mode": "READ_ONLY", "logcatClock": "epoch/CLOCK_REALTIME",
                "sessionEventClock": "CLOCK_BOOTTIME; match sessionId and PID",
                "physicalVisibility": "NOT_TESTED", "recordingStart": "NOT_PROVIDED",
                "noAutomaticInstallOrLaunch": True}
    (args.output / "device.txt").write_text(
        "Model: " + command(["shell", "getprop", "ro.product.model"], False)
        + "Android: " + command(["shell", "getprop", "ro.build.version.release"], False), encoding="utf-8")
    try:
        process = subprocess.Popen(base + ["logcat", "-b", "main", "-b", "system", "-b", "crash", "-v", "epoch", "-T", "1"],
                                   stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, errors="replace")
    except OSError as error:
        parser.exit(2, "Logcat unavailable: " + sanitize(str(error)) + "\n")

    def consume():
        nonlocal kept, truncated
        scope = LogScope()
        with (args.output / "logcat-scoped-redacted.txt").open("w", encoding="utf-8") as out:
            for line in process.stdout:
                for safe in scope.feed(line):
                    size = len(safe.encode("utf-8"))
                    if kept + size > 8 * 1024 * 1024:
                        truncated = True
                        continue
                    sessions.update(SESSION_TAG.findall(safe))
                    out.write(safe)
                    out.flush()
                    kept += size

    reader = threading.Thread(target=consume, daemon=True)
    reader.start()
    print("Capture started. Now reproduce the issue in the existing instance. Observe both eyes yourself.", flush=True)
    index = 0
    try:
        while time.monotonic() - started < args.seconds:
            snapshot(index)
            index += 1
            print("Saved read-only activity/window/exit snapshot " + str(index), flush=True)
            remaining = args.seconds - (time.monotonic() - started)
            if remaining <= 0 or process.poll() is not None:
                break
            # Short waits keep Ctrl+C responsive; these run on the user's computer.
            until = time.monotonic() + min(args.interval, remaining)
            while time.monotonic() < until and process.poll() is None:
                time.sleep(min(0.25, max(0, until - time.monotonic())))
    except KeyboardInterrupt:
        errors.append("User ended capture with Ctrl+C")
    finally:
        if process.poll() is None:
            process.terminate()  # Host ADB logcat client only, never the Android app.
        try:
            process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=3)
        reader.join(timeout=3)
        metadata.update(sessionsObserved=sorted(sessions), truncated=truncated,
                        finishedAtHostUtc=datetime.now(timezone.utc).isoformat(),
                        durationSeconds=round(time.monotonic() - started, 3), errors=errors)
        (args.output / "capture.json").write_text(json.dumps(metadata, indent=2), encoding="utf-8")
    print("Capture complete. Include the launcher session export and physical left/right observations separately.")


if __name__ == "__main__":
    main()
