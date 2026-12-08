#!/usr/bin/env python3
"""Read-only analysis of one Quest launch export. No gameplay acceptance inferred.

Uses only Python's standard library. See QUEST-DIAGNOSTICS-4049.md.
"""
import argparse
import json
from pathlib import Path
import re
import zipfile

SESSION = re.compile(r"[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}\Z")
CATEGORIES = (
    "VALIDATION_FAILURE", "JVM_NOT_ENTERED", "GAME_INIT_FAILURE", "NATIVE_CRASH",
    "GAME_RENDER_NOT_STARTED", "FBO_TRANSFER_FAILED", "XR_SUBMISSION_FAILED",
    "XR_NOT_VISIBLE_OR_OCCLUDED", "PROCESS_KILLED", "CAPTURE_ONLY_BLACK",
)
STAGES = (
    "Selected instance and receipt validation", "Files/assets/classpath preflight",
    "Actual native JLI entry", "Fabric and Vivecraft initialization output",
    "Renderer/LWJGL native initialization", "Current EGL/GLES context and thread",
    "Meaningful Minecraft source-eye framebuffer content", "Game XR running and visible",
    "Stereo acquire/wait/release lifecycle", "Submission of actual Minecraft source images",
    "Physical headset content", "Exit, XR teardown and restored launcher",
)


def sanitize(text):
    """Defense in depth for previously redacted exports and local capture output."""
    text = re.sub(r"(?i)(Bearer\s+|Basic\s+)[^\s\"',;}]+", r"\1[REDACTED]", text)
    keys = r"access[_ -]?token|refresh[_ -]?token|xbox[_ -]?token|xsts[_ -]?token|device[_ -]?code|user[_ -]?code|client[_ -]?secret|password|authorization|auth_session|session id|token"
    # Handle JSON, JVM CLI (--accessToken value), and key=value forms.
    return re.sub(r'(?i)((?:--)?(?:' + keys + r')[\"\x27\s:=]+)[^\s\"\x27,;&}]+',
                  r"\1[REDACTED]", text)


class Bundle:
    """Read named root files without extracting ZIPs or following directory symlinks."""
    def __init__(self, path):
        self.path = Path(path)
        self.archive = zipfile.ZipFile(path) if self.path.is_file() else None
        self.present = []
        self.warnings = []
        self.budget = 24 * 1024 * 1024

    def text(self, name):
        limit = min(self.budget, 4 * 1024 * 1024)
        if limit <= 0:
            raise ValueError("Diagnostic input budget exceeded")
        if self.archive:
            matches = [i for i in self.archive.infolist() if i.filename == name]
            if not matches:
                return ""
            if len(matches) != 1:
                raise ValueError("Ambiguous duplicate archive member: " + name)
            with self.archive.open(matches[0]) as stream:
                data = stream.read(limit + 1)
        else:
            file = self.path / name
            if not file.exists():
                return ""
            if file.is_symlink() or file.resolve().parent != self.path.resolve():
                raise ValueError("Diagnostic file escapes the selected directory")
            with file.open("rb") as stream:
                data = stream.read(limit + 1)
        self.present.append(name)
        self.budget -= min(len(data), limit)
        if len(data) > limit:
            self.warnings.append(name + ": truncated at analysis input limit")
        return data[:limit].decode("utf-8", errors="replace")

    def object(self, name):
        value = self.text(name)
        if not value:
            return {}
        try:
            result = json.loads(value)
        except (ValueError, TypeError):
            self.warnings.append(name + ": invalid/incomplete JSON; not evidence")
            return {}
        if not isinstance(result, dict):
            self.warnings.append(name + ": expected JSON object; not evidence")
            return {}
        return result

    def close(self):
        if self.archive:
            self.archive.close()


def integer(value, default=0):
    return value if isinstance(value, int) and not isinstance(value, bool) else default


def analyze(path, observation=None):
    bundle = Bundle(path)
    try:
        meta = bundle.object("instance.json")
        sid = meta.get("sessionId", "")
        if not isinstance(sid, str) or not SESSION.fullmatch(sid):
            raise ValueError("A single launch export with a valid instance.json/sessionId is required")
        pid = integer(meta.get("runtimePid"))
        launcher = integer(meta.get("launcherPid", meta.get("pid")))
        start = integer(meta.get("startedAt"))
        mono_start = integer(meta.get("startedAtMonotonicMs"), -1)
        rejected = 0
        legacy = 0
        events = []
        early = {"PREPARING", "VALIDATING", "TASK_IDENTITY", "INSTANCE_IDENTITY", "PREPARATION_FAILED", "CANCEL"}
        for line in bundle.text("events.ndjson").splitlines():
            try:
                event = json.loads(line)
            except ValueError:
                bundle.warnings.append("Malformed/incomplete event ignored")
                continue
            if not isinstance(event, dict):
                rejected += 1
                continue
            esid = event.get("sessionId")
            owner = integer(event.get("pid"))
            kind = event.get("type", "")
            if not isinstance(kind, str):
                rejected += 1
                continue
            valid_pid = (pid > 0 and owner == pid) or (
                owner > 0 and owner == launcher and event.get("source") == "SPUDZWARE" and kind in early)
            timed = integer(event.get("time")) >= start > 0
            if (mono_start >= 0 and event.get("clock") == "CLOCK_BOOTTIME"
                    and integer(event.get("monotonicMs"), -1) >= 0):
                timed = event["monotonicMs"] >= mono_start
            if (not valid_pid or not timed or (esid is not None and esid != sid)
                    or kind == "CHILD_PROCESS_EXIT" or event.get("ignoredForRuntimeState")
                    or event.get("origin") == "spudzware_panel"):
                rejected += 1
                continue
            if esid is None:
                legacy += 1
            events.append(event)

        visual = bundle.object("xr-visual-state.json")
        if visual and (pid <= 0 or integer(visual.get("pid")) != pid
                       or visual.get("sessionId", sid) != sid):
            bundle.warnings.append("XR snapshot rejected: session/PID mismatch")
            visual = {}
        journal = bundle.object("native-exit.json")
        journal_time = integer(journal.get("finishedAt")) >= start > 0
        if (mono_start >= 0 and journal.get("clock") == "CLOCK_BOOTTIME"
                and integer(journal.get("monotonicMs"), -1) >= 0):
            journal_time = journal["monotonicMs"] >= mono_start
        if journal and (pid <= 0 or integer(journal.get("pid")) != pid
                        or journal.get("sessionId", sid) != sid or not journal_time):
            bundle.warnings.append("Exit journal rejected: session/PID/time mismatch")
            journal = {}
        first_error = bundle.text("first-error.log")
        # No historical game log is promoted into this session's timeline.
        if observation is not None and not isinstance(observation, dict):
            raise ValueError("Physical observation must be a JSON object")
        obs = observation or {}
        if obs and obs.get("sessionId") != sid:
            raise ValueError("Physical observation belongs to a different or unspecified session")
        allowed_content = {"minecraft_menu", "minecraft_world", "black", "launcher", "unknown"}
        for key in ("leftEye", "rightEye"):
            if obs.get(key, "unknown") not in allowed_content:
                raise ValueError("Invalid physical observation: " + key)
        if obs.get("recording", "unknown") not in {"black", "visible", "unknown"}:
            raise ValueError("Invalid recording observation")
        video_start = obs.get("recordingStartedAtDeviceEpochMs")
        black_offset = obs.get("recordingBlackOffsetSeconds")
        if video_start is not None and integer(video_start) <= 0:
            raise ValueError("Recording start must be positive device CLOCK_REALTIME epoch milliseconds")
        if black_offset is not None and (isinstance(black_offset, bool)
                or not isinstance(black_offset, (int, float)) or not 0 <= black_offset <= 10800):
            raise ValueError("Black offset must be 0–10800 seconds")
        black_time = video_start + round(black_offset * 1000) if video_start is not None and black_offset is not None else None

        def facts(*types):
            return [e for e in events if e.get("type") in types]

        def api(name, success=True):
            return [e for e in events if e.get("type") == ("XR_API_SUCCESS" if success else "XR_API_FAILURE")
                    and str(e.get("detail", "")).startswith(name + " ")
                    and (e.get("code") == 0 if success else integer(e.get("code")) < 0)
                    and e.get("origin") == "spudzware_game_visual"]

        def visual_fact(*names):
            return [e for e in facts(*names) if e.get("origin") == "spudzware_game_visual"]

        stages = [{"stage": f"{i + 1:02}", "name": name, "status": "NOT_OBSERVED", "evidence": []}
                  for i, name in enumerate(STAGES)]

        def mark(index, status, evidence):
            stages[index - 1].update(status=status, evidence=evidence)

        receipt = facts("RECEIPT_VALIDATED")
        if meta.get("instanceId"):
            mark(1, "OBSERVED" if receipt else "PARTIAL", ["Selected instance metadata is present"] +
                 (["Explicit managed receipt verification completed"] if receipt else ["No explicit receipt-validation event"]))
        if facts("LAUNCH_PREFLIGHT"):
            mark(2, "OBSERVED", ["Final native launch argument/path/classpath preflight event"])
        entered = facts("JLI_LAUNCH_ENTER", "JLI_ENTERED")
        if entered:
            mark(3, "OBSERVED", ["Native JLI entry observed; this does not establish Java initialization success"])
        fabric = facts("FABRIC_STARTED")
        vive = facts("VIVECRAFT_STARTED")
        if fabric or vive:
            mark(4, "OBSERVED" if fabric and vive else "PARTIAL",
                 ["Loader/client initialization OUTPUT observed; exact installed JAR provenance still needs verification",
                  "Fabric=" + str(bool(fabric)) + "; Vivecraft=" + str(bool(vive))])
        if facts("GRAPHICS_BRIDGE_MODE") or facts("RUNTIME_PREPARE"):
            mark(5, "PARTIAL", ["Preparation/library-loading evidence is available; Java LWJGL initialization is not independently proven"])
        if facts("EGL_CONTEXT_CURRENT"):
            mark(6, "OBSERVED", ["Bridge reported a current context; owning native event includes tid when available"])
        elif visual.get("contextMatches") is True:
            mark(6, "OBSERVED", ["Observer sampled current EGL context equal to the game XR graphics binding"])
        mark(7, "UNVERIFIED", ["XR-image pixel samples cannot establish original Minecraft source-eye FBO content"])
        if visual.get("sessionRunning") is True and visual.get("visibleSession") is True:
            mark(8, "OBSERVED", ["Game XR snapshot reports running and VISIBLE/FOCUSED; snapshot freshness must be correlated"])
        elif visual_fact("XR_SESSION_READY", "XR_SESSION_RUNNING"):
            mark(8, "PARTIAL", ["Game session creation/running observed; visibility not established by this evidence"])
        qualified = bool(visual_fact("XR_FIRST_PRESENTED_FRAME")) or integer(visual.get("acceptedStereoFrames")) > 0
        if qualified:
            mark(9, "OBSERVED", ["Existing game observer qualified stereo released images/context/session; no source-eye provenance claim"])
        elif all(api(name) for name in ("xrAcquireSwapchainImage", "xrWaitSwapchainImage", "xrReleaseSwapchainImage")):
            mark(9, "PARTIAL", ["Individual successful acquire/wait/release calls observed; complete stereo pairing not proven"])
        if qualified or api("xrEndFrame") or visual_fact("XR_FIRST_END_FRAME"):
            mark(10, "PARTIAL", ["xrEndFrame accepted or stereo qualified; actual Minecraft source-image provenance remains UNVERIFIED"])
        physical = all(obs.get(k) in {"minecraft_menu", "minecraft_world"} for k in ("leftEye", "rightEye"))
        mark(11, "USER_REPORTED" if physical else "UNVERIFIED",
             ["Same-session human left/right observation: " + str(physical) + "; software never certifies physical visibility"])
        exits = facts("JLI_LAUNCH_RETURN", "JLI_RETURN", "JVM_EXIT", "NATIVE_SIGNAL", "ANDROID_NATIVE_CRASH", "PROCESS_ENDED")
        teardown = api("xrDestroySession") or api("xrEndSession")
        if exits or journal or teardown:
            mark(12, "PARTIAL", ["Exit=" + str(bool(exits or journal)) + "; XR teardown=" + str(bool(teardown)),
                  "Launcher restoration requires lifecycle or human confirmation; no fresh-game-frame inference from an exit flash"])

        categories = {name: {"category": name, "status": "NOT_ESTABLISHED", "evidence": []} for name in CATEGORIES}

        def category(name, status, evidence):
            categories[name].update(status=status, evidence=evidence)

        if any(e.get("code") in (4, 6, 7, 8, 11, 31) for e in facts("NATIVE_SIGNAL", "ANDROID_NATIVE_CRASH")):
            category("NATIVE_CRASH", "SUPPORTED", ["Matching runtime fatal-signal event; inspect original-thread tombstone"])
        if facts("JLI_CAPTURE_FAILURE", "JLI_LOADER_FAILURE") and not entered:
            category("JVM_NOT_ENTERED", "SUPPORTED", ["Explicit pre-JLI capture/loader failure; no matching native entry"])
        if facts("PREPARATION_FAILED") and not entered:
            category("VALIDATION_FAILURE", "POSSIBLE", ["Explicit preparation failure before JLI; inspect the exact error, which may concern another preparation component"])
        java_failure = [e for e in facts("JLI_LAUNCH_RETURN", "JLI_RETURN", "JVM_EXIT") if integer(e.get("code")) != 0]
        if entered and (java_failure or first_error.strip()):
            category("GAME_INIT_FAILURE", "POSSIBLE", ["JLI entered and a nonzero Java exit/first-error excerpt exists; inspect whether failure occurred during startup or later gameplay"])
        if entered and vive and not qualified:
            category("GAME_RENDER_NOT_STARTED", "POSSIBLE", ["No qualified stereo submission captured; absence of evidence does not prove rendering never started"])
        presentation_errors = [e for name in ("xrAcquireSwapchainImage", "xrWaitSwapchainImage", "xrReleaseSwapchainImage", "xrEndFrame") for e in api(name, False)]
        if presentation_errors:
            category("XR_SUBMISSION_FAILED", "SUPPORTED", [sanitize(str(e.get("detail", "")))[:500] for e in presentation_errors[:4]])
        if visual.get("sessionRunning") is True and visual.get("visibleSession") is False:
            category("XR_NOT_VISIBLE_OR_OCCLUDED", "POSSIBLE", ["Running session not visible at last sample; focus loss alone does not prove physical occlusion"])
        if facts("ANDROID_LOW_MEMORY", "USER_FORCE_STOP") or any(
            e.get("code") in (9, 15) and "Android exit history reason=2" in str(e.get("detail", ""))
            for e in facts("PROCESS_STATUS")):
            category("PROCESS_KILLED", "SUPPORTED", ["Matching Android low-memory/signal or explicit force-stop evidence; no Java exit inferred"])
        if physical and obs.get("recording") == "black":
            category("CAPTURE_ONLY_BLACK", "USER_REPORTED", ["Both eyes show Minecraft while the same-session recording is black; capture mechanism remains undetermined"])

        timeline = []
        for event in events:
            row = {key: event[key] for key in ("type", "time", "monotonicMs", "clock", "pid", "writerPid", "tid", "origin", "code") if key in event}
            row["detail"] = sanitize(str(event.get("detail", "")))[:1000]
            row["elapsedSinceLaunchMs"] = (event["monotonicMs"] - mono_start
                if mono_start >= 0 and event.get("clock") == "CLOCK_BOOTTIME"
                and integer(event.get("monotonicMs"), -1) >= mono_start else None)
            if video_start is not None and integer(event.get("time")) > 0:
                row["recordingOffsetSeconds"] = round((event["time"] - video_start) / 1000, 3)
                row["distanceFromBlackTransitionMs"] = event["time"] - black_time if black_time is not None else None
            timeline.append(row)
        if legacy:
            bundle.warnings.append(f"{legacy} legacy events lack sessionId; attribution uses this export's PID/start time, with weaker assurance")
        if any(e.get("clock") != "CLOCK_BOOTTIME" for e in events):
            bundle.warnings.append("Some events have no common monotonic clock; wall-time or file order is not a strict cross-thread clock")
        return {
            "schema": 1, "toolVersion": 4049, "sessionId": sid, "runtimePid": pid,
            "rootCause": "UNRESOLVED", "renderingFixed": False,
            "timelineOrder": "FILE_APPEND_ORDER; elapsedSinceLaunchMs only for matching CLOCK_BOOTTIME",
            "stages": stages, "categories": list(categories.values()), "timeline": timeline,
            "discardedEvents": rejected, "availableFiles": bundle.present,
            "warnings": sorted(set(bundle.warnings)),
            "recordingAlignment": {"startDeviceEpochMs": video_start, "blackTransitionDeviceEpochMs": black_time,
                "basis": "USER_SUPPLIED_WALL_TIME_ANCHOR; verify clock continuity and timestamp uncertainty" if video_start else "NOT_PROVIDED"},
            "sourceEyeProvenance": "UNVERIFIED", "physicalAcceptance": "USER_REPORTED" if physical else "NOT_TESTED",
            "missingEvidence": ["Original Minecraft source-eye FBO identity/content and transfer provenance",
                "Same-session physical left/right observation" if not physical else "Independent device acceptance recording/results",
                "Original recording and verification of the user-supplied clock anchor" if video_start else "Recording start wall/monotonic anchor and black transition time",
                "Matching Android logcat/task/window/SurfaceFlinger and exit/tombstone evidence if the process exited"],
            "exitJournal": {k: journal[k] for k in ("pid", "javaExitCode", "finishedAt", "monotonicMs", "clock", "method", "threadId", "outputDrained") if k in journal},
        }
    finally:
        bundle.close()


def markdown(report):
    lines = ["# Quest launch evidence — " + report["sessionId"], "",
             "Root cause: **UNRESOLVED**. No rendering fix or hardware acceptance is inferred.", "",
             "| Stage | Status | Evidence |", "| --- | --- | --- |"]
    for stage in report["stages"]:
        detail = "; ".join(stage["evidence"]).replace("|", "/").replace("\n", " ")
        lines.append(f'| {stage["stage"]} {stage["name"]} | {stage["status"]} | {detail} |')
    lines += ["", "| Failure category | Status | Evidence |", "| --- | --- | --- |"]
    for row in report["categories"]:
        detail = "; ".join(row["evidence"]).replace("|", "/").replace("\n", " ")
        lines.append(f'| {row["category"]} | {row["status"]} | {detail} |')
    lines += ["", "Warnings and attribution limits:", ""] + ["- " + v for v in report["warnings"]]
    lines += ["", "Missing evidence:", ""] + ["- " + v for v in report["missingEvidence"]]
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("export", type=Path, help="One log-export ZIP or one launch-session directory")
    parser.add_argument("--observation", type=Path, help="Optional same-session human observations JSON")
    parser.add_argument("--output", type=Path, required=True, help="New report directory; never overwrites existing files")
    args = parser.parse_args()
    try:
        observation = json.loads(args.observation.read_text(encoding="utf-8")) if args.observation else None
        report = analyze(args.export, observation)
        args.output.mkdir(parents=True, exist_ok=False)
        (args.output / "handoff-report.json").write_text(sanitize(json.dumps(report, indent=2)), encoding="utf-8")
        (args.output / "handoff-report.md").write_text(sanitize(markdown(report)), encoding="utf-8")
    except (OSError, ValueError, zipfile.BadZipFile) as error:
        parser.exit(2, "Cannot analyze evidence: " + sanitize(str(error)) + "\n")
    print("Analysis saved. Root cause remains unresolved; inspect observed and unverified stages.")


if __name__ == "__main__":
    main()
