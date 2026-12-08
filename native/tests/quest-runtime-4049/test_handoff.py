"""Behavioral evidence/attribution regressions. Synthetic inputs, never device results."""
import importlib.util
import json
from pathlib import Path
import sys
import subprocess
import tempfile
import unittest
import zipfile

TOOLS = Path(__file__).resolve().parents[2] / "tools"
sys.path.insert(0, str(TOOLS))
import quest_handoff_4049 as tool
import capture_quest_4049 as capture

SID = "20261018-010000-00000000-0000-0000-0000-000000000001"
OTHER = "20261018-010000-00000000-0000-0000-0000-000000000002"


class HandoffTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.path = Path(self.tmp.name)
        self.meta = {"schema": 1, "sessionId": SID, "instanceId": "owned-instance",
                     "runtimePid": 200, "pid": 200, "launcherPid": 100,
                     "startedAt": 10000, "startedAtMonotonicMs": 100, "monotonicClock": "CLOCK_BOOTTIME"}
        self.rows = []
        self.save()

    def tearDown(self):
        self.tmp.cleanup()

    def save(self):
        (self.path / "instance.json").write_text(json.dumps(self.meta))
        (self.path / "events.ndjson").write_text("".join(json.dumps(e) + "\n" for e in self.rows))

    def event(self, kind, **kwargs):
        row = dict(type=kind, pid=200, source="NATIVE", origin="native_callback", sessionId=SID,
                   time=10001, monotonicMs=101, clock="CLOCK_BOOTTIME", code=0)
        row.update(kwargs)
        self.rows.append(row)
        self.save()

    def visual(self, **kwargs):
        row = dict(schema=1, pid=200, sessionId=SID)
        row.update(kwargs)
        (self.path / "xr-visual-state.json").write_text(json.dumps(row))

    def report(self, observation=None):
        return tool.analyze(self.path, observation)

    @staticmethod
    def stage(report, number):
        return report["stages"][number - 1]["status"]

    @staticmethod
    def category(report, name):
        return next(e["status"] for e in report["categories"] if e["category"] == name)

    def test_ready_and_loaded_jli_are_not_jvm_entry(self):
        self.event("JLI_LIBRARY_LOADED")
        self.event("RUNTIME_PREPARE", source="SPUDZWARE", detail="READY")
        self.assertEqual(self.stage(self.report(), 3), "NOT_OBSERVED")

    def test_accepted_stereo_never_proves_game_source_or_headset(self):
        self.event("XR_FIRST_PRESENTED_FRAME", origin="spudzware_game_visual")
        self.visual(acceptedStereoFrames=30, contextMatches=True, sessionRunning=True, visibleSession=True)
        report = self.report()
        self.assertEqual(self.stage(report, 9), "OBSERVED")
        self.assertEqual(self.stage(report, 7), "UNVERIFIED")
        self.assertEqual(self.stage(report, 10), "PARTIAL")
        self.assertEqual(self.stage(report, 11), "UNVERIFIED")
        self.assertFalse(report["renderingFixed"])
        self.assertEqual(report["rootCause"], "UNRESOLVED")

    def test_launcher_or_other_process_frames_do_not_count(self):
        self.event("XR_FIRST_PRESENTED_FRAME", origin="spudzware_panel")
        self.event("XR_FIRST_PRESENTED_FRAME", pid=201, origin="spudzware_game_visual")
        self.assertEqual(self.stage(self.report(), 9), "NOT_OBSERVED")
        self.assertEqual(self.report()["discardedEvents"], 2)

    def test_other_session_and_older_events_rejected(self):
        self.event("JLI_LAUNCH_ENTER", sessionId=OTHER)
        self.event("JLI_LAUNCH_ENTER", monotonicMs=99)
        self.assertEqual(self.stage(self.report(), 3), "NOT_OBSERVED")

    def test_clock_jump_uses_boot_clock_not_wall_time(self):
        self.event("JLI_LAUNCH_ENTER", time=1, monotonicMs=151)
        report = self.report()
        self.assertEqual(self.stage(report, 3), "OBSERVED")
        self.assertEqual(report["timeline"][0]["elapsedSinceLaunchMs"], 51)

    def test_fork_child_and_child_signal_do_not_kill_parent(self):
        self.event("CHILD_PROCESS_EXIT", pid=210, runtimePid=200, ignoredForRuntimeState=True, code=127)
        self.event("NATIVE_SIGNAL", pid=210, code=6)
        self.assertEqual(self.category(self.report(), "NATIVE_CRASH"), "NOT_ESTABLISHED")

    def test_parent_native_abort_is_separate_from_java_exit(self):
        self.event("NATIVE_SIGNAL", code=6)
        self.assertEqual(self.category(self.report(), "NATIVE_CRASH"), "SUPPORTED")
        self.assertNotIn("javaExitCode", self.report()["exitJournal"])

    def test_sigkill_is_not_a_native_allocator_crash(self):
        self.event("PROCESS_STATUS", code=9, detail="Android exit history reason=2 (not a Java exit code)")
        report = self.report()
        self.assertEqual(self.category(report, "NATIVE_CRASH"), "NOT_ESTABLISHED")
        self.assertEqual(self.category(report, "PROCESS_KILLED"), "SUPPORTED")

    def test_low_memory_is_a_process_kill_not_an_invented_java_code(self):
        self.event("ANDROID_LOW_MEMORY", source="SPUDZWARE")
        self.assertEqual(self.category(self.report(), "PROCESS_KILLED"), "SUPPORTED")
        self.assertEqual(self.report()["exitJournal"], {})

    def test_positive_timeout_is_not_success_or_negative_failure(self):
        self.event("XR_API_STATUS", origin="spudzware_game_visual", code=1, detail="xrEndFrame durationMs=1")
        self.event("XR_API_SUCCESS", origin="spudzware_game_visual", code=1, detail="xrEndFrame durationMs=1")
        report = self.report()
        self.assertEqual(self.stage(report, 10), "NOT_OBSERVED")
        self.assertEqual(self.category(report, "XR_SUBMISSION_FAILED"), "NOT_ESTABLISHED")

    def test_negative_present_call_retains_failure_category(self):
        self.event("XR_API_FAILURE", origin="spudzware_game_visual", code=-2, detail="xrEndFrame durationMs=1")
        self.assertEqual(self.category(self.report(), "XR_SUBMISSION_FAILED"), "SUPPORTED")

    def test_individual_swap_calls_do_not_prove_stereo_pair(self):
        for name in ("xrAcquireSwapchainImage", "xrWaitSwapchainImage", "xrReleaseSwapchainImage"):
            self.event("XR_API_SUCCESS", origin="spudzware_game_visual", detail=name + " durationMs=1")
        self.assertEqual(self.stage(self.report(), 9), "PARTIAL")

    def test_black_recording_requires_same_session_both_eye_observation(self):
        report = self.report({"sessionId": SID, "recording": "black", "leftEye": "black", "rightEye": "unknown"})
        self.assertEqual(self.category(report, "CAPTURE_ONLY_BLACK"), "NOT_ESTABLISHED")
        report = self.report({"sessionId": SID, "recording": "black", "leftEye": "minecraft_menu", "rightEye": "minecraft_world"})
        self.assertEqual(self.category(report, "CAPTURE_ONLY_BLACK"), "USER_REPORTED")
        self.assertEqual(report["physicalAcceptance"], "USER_REPORTED")

    def test_cross_session_observation_rejected(self):
        with self.assertRaises(ValueError):
            self.report({"sessionId": OTHER, "leftEye": "minecraft_menu", "rightEye": "minecraft_menu"})

    def test_invalid_observation_does_not_certify_visibility(self):
        for value in ([], "yes", {"sessionId": SID, "leftEye": "ready"}):
            with self.assertRaises(ValueError):
                self.report(value)

    def test_stale_xr_snapshot_rejected(self):
        self.visual(sessionId=OTHER, acceptedStereoFrames=100)
        self.assertEqual(self.stage(self.report(), 9), "NOT_OBSERVED")

    def test_legacy_events_use_pid_and_time_with_warning(self):
        self.event("JLI_LAUNCH_ENTER")
        for key in ("sessionId", "monotonicMs", "clock"):
            self.rows[0].pop(key)
        self.save()
        report = self.report()
        self.assertEqual(self.stage(report, 3), "OBSERVED")
        self.assertTrue(any("legacy events" in x for x in report["warnings"]))
        self.assertIsNone(report["timeline"][0]["elapsedSinceLaunchMs"])

    def test_truncated_and_nonobject_events_are_not_evidence(self):
        (self.path / "events.ndjson").write_text('[]\n{"type":"JLI_LAUNCH_ENTER"\n')
        self.assertEqual(self.stage(self.report(), 3), "NOT_OBSERVED")
        self.assertTrue(self.report()["warnings"])

    def test_nonstring_event_type_is_not_a_crash_or_evidence(self):
        self.event(["JLI_LAUNCH_ENTER"], source="SPUDZWARE", pid=100)
        self.assertEqual(self.stage(self.report(), 3), "NOT_OBSERVED")

    def test_cli_saves_valid_redacted_json_and_refuses_overwrite(self):
        self.event("JLI_LAUNCH_ENTER", detail='--accessToken private-value {"refresh_token":"other-private"}')
        output = self.path / "analysis"
        command = [sys.executable, str(TOOLS / "quest_handoff_4049.py"), str(self.path), "--output", str(output)]
        result = subprocess.run(command, capture_output=True, text=True)
        self.assertEqual(result.returncode, 0, result.stderr)
        saved = (output / "handoff-report.json").read_text()
        self.assertEqual(json.loads(saved)["sessionId"], SID)
        self.assertNotIn("private-value", saved)
        self.assertNotIn("other-private", saved)
        result = subprocess.run(command, capture_output=True, text=True)
        self.assertEqual(result.returncode, 2)
        self.assertEqual((output / "handoff-report.json").read_text(), saved)

    def test_no_historical_minecraft_log_is_promoted(self):
        (self.path / "HISTORICAL").mkdir()
        (self.path / "HISTORICAL" / "latest.log").write_text("Loading Minecraft with Fabric Loader; Starting Vivecraft")
        self.assertEqual(self.stage(self.report(), 4), "NOT_OBSERVED")

    def test_directory_symlink_is_rejected(self):
        outside = self.path / "other.json"
        outside.write_text('{"pid":200}')
        (self.path / "xr-visual-state.json").symlink_to(outside)
        with self.assertRaises(ValueError):
            self.report()

    def test_zip_is_read_without_extracting_traversal_members(self):
        archive = self.path / "export.zip"
        with zipfile.ZipFile(archive, "w") as z:
            z.writestr("instance.json", json.dumps(self.meta))
            z.writestr("../unexpected.txt", "not read")
        self.assertEqual(tool.analyze(archive)["sessionId"], SID)
        self.assertFalse((self.path.parent / "unexpected.txt").exists())

    def test_redaction_in_json_cli_and_authorization(self):
        raw = '--accessToken alpha Authorization: Bearer beta {"refresh_token":"gamma"} device_code=delta user_code=echo'
        safe = tool.sanitize(raw)
        for value in ("alpha", "beta", "gamma", "delta", "echo"):
            self.assertNotIn(value, safe)
        self.event("JLI_LAUNCH_ENTER", detail=raw)
        for value in ("alpha", "beta", "gamma", "delta", "echo"):
            self.assertNotIn(value, json.dumps(self.report()))

    def test_journal_clock_jump_does_not_lose_real_java_exit(self):
        (self.path / "native-exit.json").write_text(json.dumps({"pid": 200, "sessionId": SID,
            "finishedAt": 1, "monotonicMs": 200, "clock": "CLOCK_BOOTTIME", "javaExitCode": 0}))
        self.assertEqual(self.report()["exitJournal"]["javaExitCode"], 0)

    def test_recording_alignment_uses_only_explicit_same_session_anchor(self):
        self.event("JLI_LAUNCH_ENTER")
        report = self.report({"sessionId": SID, "recordingStartedAtDeviceEpochMs": 9000, "recordingBlackOffsetSeconds": 1})
        self.assertEqual(report["timeline"][0]["recordingOffsetSeconds"], 1.001)
        self.assertEqual(report["timeline"][0]["distanceFromBlackTransitionMs"], 1)
        self.assertEqual(self.report()["recordingAlignment"]["basis"], "NOT_PROVIDED")

    def test_recording_alignment_rejects_invalid_clock_values(self):
        for fields in ({"recordingStartedAtDeviceEpochMs": True}, {"recordingBlackOffsetSeconds": "170"}, {"recordingBlackOffsetSeconds": -1}):
            with self.assertRaises(ValueError):
                self.report(dict(sessionId=SID, **fields))


class CaptureTest(unittest.TestCase):
    def test_startup_blocker_is_captured_before_a_launch_session_exists(self):
        scope = capture.LogScope()
        line = '1792294087.027 10322 10322 I SPUDZWARE-STARTUP: {"authReady":false,"blockingReason":"AUTH_REAUTHENTICATION"}\n'
        self.assertEqual(scope.feed(line), [line])
        self.assertIn('AUTH_REAUTHENTICATION', capture.scope_lines(line))

    def test_device_selection_requires_unambiguous_authorized_target(self):
        text = "List of devices attached\na device\nb device\nc unauthorized\n"
        with self.assertRaises(ValueError):
            capture.select_device(text, None)
        self.assertEqual(capture.select_device(text, "b"), "b")
        with self.assertRaises(ValueError):
            capture.select_device(text, "c")

    def test_unrelated_apps_and_auth_tags_are_omitted(self):
        scope = capture.LogScope()
        self.assertEqual(scope.feed("1234.001 100 101 I OtherApp: private message\n"), [])
        self.assertEqual(scope.feed("1234.001 100 101 I SPUDZWARE-AUTH: device code abc\n"), [])
        self.assertTrue(scope.feed("1234.001 100 101 I SPUDZWARE-JLI: sessionId=" + SID + " entered\n"))

    def test_matching_native_crash_keeps_original_backtrace_without_memory_dump(self):
        scope = capture.LogScope()
        self.assertEqual(scope.feed("1234.001 900 901 F DEBUG: *** *** ***\n"), [])
        self.assertEqual(scope.feed("1234.002 900 901 F DEBUG: ABI: arm64\n"), [])
        rows = scope.feed("1234.003 900 901 F DEBUG: pid: 200, tid: 201 >>> net.spudzware.launcher.quest:minecraft <<<\n")
        self.assertEqual(len(rows), 3)
        self.assertTrue(scope.feed("1234.004 900 901 F DEBUG: signal 6 (SIGABRT)\n"))
        self.assertTrue(scope.feed("1234.005 900 901 F DEBUG: #00 pc 0000 /apex/libc.so (abort)\n"))
        self.assertEqual(scope.feed("1234.006 900 901 F DEBUG: memory near x0: sensitivehexdump\n"), [])
        self.assertEqual(scope.feed("1234.007 999 999 F DEBUG: #00 pc unrelated-crash\n"), [])

    def test_new_debuggerd_dump_resets_app_attribution(self):
        scope = capture.LogScope()
        scope.feed("1234.001 900 901 F DEBUG: pid: 200 >>> net.spudzware.launcher.quest <<<\n")
        scope.feed("1234.002 900 901 F DEBUG: *** *** ***\n")
        self.assertEqual(scope.feed("1234.003 900 901 F DEBUG: #00 pc 0000 unrelated-new-crash\n"), [])

    def test_unrelated_debuggerd_buffers_are_bounded(self):
        scope = capture.LogScope()
        for pid in range(100):
            scope.feed(f"1234.001 {pid} {pid} F DEBUG: ABI: arm64\n")
        self.assertLessEqual(len(scope.pending), 16)


if __name__ == "__main__":
    unittest.main(verbosity=2)
