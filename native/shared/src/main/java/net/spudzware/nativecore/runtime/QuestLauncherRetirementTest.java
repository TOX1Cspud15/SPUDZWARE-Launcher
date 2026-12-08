package net.spudzware.nativecore.runtime;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import java.io.File;
import java.io.IOException;
import org.json.JSONObject;

/** Development-only Activity handoff experiment. Does not call EGL/OpenXR or change game state. */
public final class QuestLauncherRetirementTest {
    public static final String FLAG = "retireLauncherActivityTest";
    public static final long BASELINE_MS = 20_000, FRESH_MS = 5_000;
    private QuestLauncherRetirementTest() {}

    public static boolean selection(JSONObject config) throws IOException {
        Object value = config.opt(FLAG);
        if (value != null && value != JSONObject.NULL && !(value instanceof Boolean))
            throw new IOException(FLAG + " must be boolean");
        if (!Boolean.TRUE.equals(value)) return false;
        if (!"baseline".equals(config.optString("profile", "baseline")))
            throw new IOException("Launcher retirement test requires baseline diagnostics");
        for (String mode : new String[]{"eglProviderTest", "presentationObserverTest"})
            if (!"off".equals(config.optString(mode, "off")))
                throw new IOException("Launcher retirement test cannot combine with " + mode);
        for (String flag : new String[]{"transparentParentTest", "knownColorProjection", "captureEyeImages",
                "capturePresentation", "copyPresentationAB", "copyCompletionAB", "copyCompositionAB"})
            if (config.optBoolean(flag, false))
                throw new IOException("Launcher retirement test cannot combine with " + flag);
        return true;
    }

    public static boolean requested(Context context) throws Exception {
        if (!context.getPackageName().equals("net.spudzware.launcher.quest")) return false;
        ApplicationInfo app = context.getPackageManager().getApplicationInfo(context.getPackageName(), PackageManager.GET_META_DATA);
        if ((app.flags & ApplicationInfo.FLAG_DEBUGGABLE) == 0 || app.metaData == null
                || !app.metaData.getBoolean("spudzware.quest.nativeDiagnostics", false)) return false;
        File root = context.getFilesDir().getCanonicalFile();
        File file = new File(root, "quest-native-diagnostics.json");
        if (!file.getCanonicalFile().equals(file.getAbsoluteFile()))
            throw new IOException("Launcher retirement config must be the app-private regular file");
        return file.isFile() && selection(QuestNativeDiagnostics.readConfig(file));
    }

    /** Runtime-produced snapshots, not cached RUNNING alone, qualify the baseline. */
    public static boolean eligible(JSONObject visual, String session, int pid, long now) {
        if (visual == null || pid <= 0 || !session.equals(visual.optString("sessionId")) || visual.optInt("pid") != pid) return false;
        long sampled = visual.optLong("sampledAtMonotonicMs", -1);
        if (sampled < 0 || sampled > now || now - sampled > FRESH_MS) return false;
        if (!"CLOCK_BOOTTIME".equals(visual.optString("receivedClock"))) return false;
        if (!visual.optBoolean("sessionRunning") || !visual.optBoolean("visibleSession")
                || visual.optInt("sessionState") != 5 || !visual.optBoolean("contextMatches")) return false;
        if (visual.optLong("frame") <= 0 || visual.optInt("acceptedStereoFrames") <= 0
                || visual.optInt("viewCount") != 2 || visual.optInt("layerCount") != 1
                || visual.optInt("latestXrResult", -1) != 0 || !visual.optString("firstApiFailure").isEmpty()) return false;
        JSONObject composition = visual.optJSONObject("activeComposition");
        return composition != null && "MINECRAFT_VIVECRAFT".equals(composition.optString("owner"));
    }

    /** A continuous advancing baseline; a stale/repeated frame, loss or PID change resets it. */
    public static final class Baseline {
        private long began = -1, lastFrame = -1, lastSample = -1;
        private boolean ready;
        public long beganAt() { return began; }
        public boolean sample(JSONObject visual, String session, int pid, long now, boolean liveProcess) {
            if (ready) return false;
            // The game and observer polls can coincide. Re-reading the same fresh snapshot is
            // not a new frame or a reset; an advancing timestamp with a stalled frame is a reset.
            if (liveProcess && eligible(visual, session, pid, now)
                    && visual.optLong("frame") == lastFrame && visual.optLong("sampledAtMonotonicMs") == lastSample) return false;
            if (!liveProcess || !eligible(visual, session, pid, now)
                    || visual.optLong("frame") <= lastFrame || visual.optLong("sampledAtMonotonicMs") <= lastSample) {
                began = lastFrame = lastSample = -1;
                return false;
            }
            lastFrame = visual.optLong("frame"); lastSample = visual.optLong("sampledAtMonotonicMs");
            if (began < 0) began = now;
            if (now - began < BASELINE_MS) return false;
            ready = true;
            return true;
        }
    }
}
