#!/usr/bin/env python3
"""Test actual native capture attribution, optionally comparing an untouched baseline."""
import argparse
import json
from pathlib import Path
import subprocess

HERE = Path(__file__).resolve().parent
NATIVE = HERE.parents[1]
SID = "20261018-010000-00000000-0000-0000-0000-000000000001"


def run(native, output, patched):
    output.mkdir(parents=True, exist_ok=False)
    cpp = native / "shared/src/main/cpp"
    binary = output / "correlation"
    subprocess.run(["g++", "-std=c++17", "-Wall", "-Wextra", "-Werror", "-pthread",
                    "-DSPUDZWARE_CAPTURE_HOST_TEST", "-I" + str(cpp),
                    str(HERE / "correlation_fixture.cpp"), str(cpp / "java_output_capture.cpp"),
                    "-ldl", "-o", str(binary)], check=True)
    summaries = []
    for name, expected_sid in ((SID, SID), ("not-a-session-with-sensitive-name", "UNATTRIBUTED")):
        directory = output / name
        directory.mkdir()
        result = subprocess.run([str(binary), str(directory)], capture_output=True, timeout=5)
        assert result.returncode == 0, result.stderr
        events = [json.loads(x) for x in (directory / "events.ndjson").read_text().splitlines()]
        journal = json.loads((directory / "native-exit.json").read_text())
        parent = [e for e in events if e["type"] == "JVM_EXIT"]
        children = [e for e in events if e["type"] == "CHILD_PROCESS_EXIT"]
        assert len(parent) == len(children) == 1
        assert parent[0]["code"] == 0 and children[0]["code"] == 127
        assert children[0]["ignoredForRuntimeState"] and children[0]["runtimePid"] == parent[0]["pid"] == journal["pid"]
        assert "Parent continues" in (directory / "stdout.log").read_text()
        text = "\n".join(p.read_text() for p in directory.iterdir() if p.is_file())
        assert "synthetic-bearer" not in text and "synthetic-exact-secret" not in text
        if patched:
            assert all(e["sessionId"] == expected_sid and e["clock"] == "CLOCK_BOOTTIME" and e["monotonicMs"] > 0 for e in events)
            assert all(e.get("tid", 1) > 0 for e in events)
            assert journal["sessionId"] == expected_sid and journal["clock"] == "CLOCK_BOOTTIME" and journal["monotonicMs"] >= parent[0]["monotonicMs"]
            assert [e["monotonicMs"] for e in events] == sorted(e["monotonicMs"] for e in events)
        else:
            assert all("sessionId" not in e and "monotonicMs" not in e for e in events)
        summaries.append({"fixture": name, "status": "PASS", "runtimePid": journal["pid"],
                          "childExitIgnored": True, "javaExitCode": journal["javaExitCode"],
                          "commonSessionAndBootClock": patched})
    return summaries


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--baseline-native", type=Path)
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    report = {"scope": "Real Linux POSIX capture/fork; not Android/ByteHook/headset or Minecraft", "status": "PASS"}
    if args.baseline_native:
        report["before"] = run(args.baseline_native.resolve(), args.output / "before", False)
    report["after"] = run(NATIVE, args.output / "after", True)
    (args.output / "result.json").write_text(json.dumps(report, indent=2))
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
