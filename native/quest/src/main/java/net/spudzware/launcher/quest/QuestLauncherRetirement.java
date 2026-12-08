package net.spudzware.launcher.quest;

import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;
import java.io.File;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.spudzware.nativecore.runtime.LaunchSession;
import net.spudzware.nativecore.runtime.QuestLauncherRetirementTest;
import org.json.JSONObject;

/** Reads existing game evidence; the sole intervention is Owner.retire() on the old launcher. */
final class QuestLauncherRetirement implements AutoCloseable {
    interface Owner {
        String refusal(String session, int runtimePid, int originalTask);
        void retire();
    }
    interface Probe { boolean alive(int pid); }
    private final LaunchSession session;
    private final int task;
    private final Handler ui;
    private final Owner owner;
    private final Probe process;
    private final QuestLauncherRetirementTest.Baseline baseline = new QuestLauncherRetirementTest.Baseline();
    private final AtomicBoolean closed = new AtomicBoolean();
    private ScheduledExecutorService worker;
    private int pid;
    private IBinder death;
    private long started;
    private boolean baselineRecorded;
    private volatile boolean awaitingUi;

    QuestLauncherRetirement(LaunchSession session, int task, Handler ui, Owner owner, Probe process) {
        this.session = session; this.task = task; this.ui = ui; this.owner = owner; this.process = process;
    }

    synchronized void attached(int runtimePid, IBinder runtimeDeath) {
        if (closed.get() || worker != null || runtimePid <= 0 || runtimeDeath == null || !runtimeDeath.isBinderAlive()) return;
        pid = runtimePid; death = runtimeDeath; started = SystemClock.elapsedRealtime();
        worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "SPUDZWARE-launcher-handoff-test"); thread.setDaemon(true); return thread;
        });
        worker.scheduleWithFixedDelay(this::poll, 0, 2500, TimeUnit.MILLISECONDS);
    }

    static JSONObject read(File file) throws Exception {
        // All files are existing, small metadata, confined to the bound launch directory.
        if (!file.isFile()) return null;
        if (file.length() > 65536) throw new java.io.IOException("Handoff metadata exceeds64KiB");
        byte[] bytes;
        try (java.io.InputStream in = new java.io.FileInputStream(file);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096]; int count;
            while ((count = in.read(buffer)) != -1) {
                if (count == 0 || out.size() + count > 65536) throw new java.io.IOException("Handoff metadata read limit");
                out.write(buffer, 0, count);
            }
            bytes = out.toByteArray();
        }
        return new JSONObject(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));
    }

    private void note(String phase, String detail) throws Exception {
        String message = "sessionId="+session.id()+" runtimePid="+pid+" originalTask="+task+" "+detail;
        Log.i("SPUDZWARE-LAUNCHER-HANDOFF", phase+" "+message);
        session.fact(phase, message);
    }

    private void poll() {
        if (closed.get() || awaitingUi) return;
        try {
            long now = SystemClock.elapsedRealtime();
            if (now-started > 150000 || !death.isBinderAlive() || !process.alive(pid)) {
                note("LAUNCHER_HANDOFF_TEST_REFUSED", "runtime ended, liveness unavailable, or150second limit"); close(); return;
            }
            JSONObject identity = read(new File(session.directory, "instance.json"));
            if (identity == null || !session.id().equals(identity.optString("sessionId"))
                    || !session.info.optString("instanceId").equals(identity.optString("instanceId"))
                    || identity.optInt("runtimePid",-1) != pid || identity.optInt("launcherTaskId",-1) != task
                    || identity.optInt("runtimeTaskId",-1) != task) {
                note("LAUNCHER_HANDOFF_TEST_REFUSED", "persisted runtime/session/instance/task identity mismatch"); close(); return;
            }
            JSONObject profile = read(new File(session.directory, "native-diagnostic-profile.json"));
            if (profile == null) return;
            if (!profile.optBoolean("developmentOnly") || !QuestLauncherRetirementTest.selection(profile)) {
                note("LAUNCHER_HANDOFF_TEST_REFUSED", "runtime did not select this isolated development test"); close(); return;
            }
            JSONObject visual = read(new File(session.directory, "xr-visual-state.json"));
            boolean ready = baseline.sample(visual, session.id(), pid, now, true);
            if (baselineRecorded && baseline.beganAt() < 0) {
                baselineRecorded = false;
                note("LAUNCHER_HANDOFF_BASELINE_RESET", "fresh focused advancing stereo proof interrupted");
            }
            if (!baselineRecorded && baseline.beganAt() >= 0) {
                baselineRecorded = true;
                note("LAUNCHER_HANDOFF_BASELINE_BEGIN", "frame="+visual.optLong("frame")+" baselineMs="+QuestLauncherRetirementTest.BASELINE_MS);
            }
            if (!ready) return;
            awaitingUi = true;
            note("LAUNCHER_HANDOFF_BASELINE_COMPLETE", "frame="+visual.optLong("frame")+" sampledAtMonotonicMs="+visual.optLong("sampledAtMonotonicMs"));
            // Finish only after evidence is persisted; no file I/O or process probe on Android's UI thread.
            long sampled = visual.optLong("sampledAtMonotonicMs");
            ui.post(() -> {
                if (closed.get()) return;
                String reason = owner.refusal(session.id(), pid, task);
                long at = SystemClock.elapsedRealtime();
                if (!death.isBinderAlive() || at < sampled || at-sampled > QuestLauncherRetirementTest.FRESH_MS) reason = "runtime proof expired before UI intervention";
                if (!reason.isEmpty()) {
                    Log.i("SPUDZWARE-LAUNCHER-HANDOFF", "LAUNCHER_HANDOFF_TEST_REFUSED "+reason);
                    final String refusal = reason;
                    worker.execute(() -> { try { note("LAUNCHER_HANDOFF_TEST_REFUSED", refusal); } catch (Exception error) { Log.e("SPUDZWARE-LAUNCHER-HANDOFF", "Refusal evidence failed", error); } finally { close(); } });
                    return;
                }
                Log.i("SPUDZWARE-LAUNCHER-HANDOFF", "LAUNCHER_HANDOFF_RETIRE_REQUEST sessionId="+session.id()+" runtimePid="+pid+" originalTask="+task+" gameFrame="+visual.optLong("frame")+" finishOldActivityOnly=true");
                owner.retire();
                close();
            });
        } catch (Exception error) {
            Log.e("SPUDZWARE-LAUNCHER-HANDOFF", "Test stopped without another intervention", error);
            close();
        }
    }

    @Override public synchronized void close() {
        closed.set(true);
        if (worker != null) worker.shutdown();
    }
}
