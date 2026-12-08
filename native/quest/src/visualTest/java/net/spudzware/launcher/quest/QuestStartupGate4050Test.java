package net.spudzware.launcher.quest;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.TextView;
import net.spudzware.nativecore.MicrosoftAuth;
import net.spudzware.nativecore.runtime.LaunchConsoleView;
import net.spudzware.nativecore.runtime.LaunchSession;
import net.spudzware.nativecore.runtime.QuestStartupGate;
import net.spudzware.nativecore.runtime.RuntimeGameActivity;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.shadows.ShadowSurfaceView;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.*;

/** Real Activity prerequisite callbacks; records work without running a JVM, native bridge or account request. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 29)
public class QuestStartupGate4050Test {
    private static final String USER = "FixtureUser";
    private static final String UUID_VALUE = "112233445566778899aabbccddeeff00";
    private static final String PRIVATE_MESSAGE = "PRIVATE-ACCOUNT-MESSAGE-MUST-NOT-BE-RECORDED";

    private static Object get(Object instance, String field) throws Exception {
        Field member = instance.getClass().getDeclaredField(field);
        member.setAccessible(true);
        return member.get(instance);
    }
    private static void set(Object instance, String field, Object value) throws Exception {
        Field member = instance.getClass().getDeclaredField(field);
        member.setAccessible(true);
        member.set(instance, value);
    }
    private static Object invoke(Object instance, String method, Class<?>[] types, Object... arguments) throws Exception {
        Method member = instance.getClass().getDeclaredMethod(method, types);
        member.setAccessible(true);
        return member.invoke(instance, arguments);
    }
    private static void maybeStart(RuntimeGameActivity activity) throws Exception {
        invoke(activity, "maybeStart", new Class<?>[0]);
    }
    private static MicrosoftAuth.Snapshot account(String status, boolean owned, boolean verified, boolean unexpired) throws Exception {
        return account(status,owned,verified,unexpired,"complete","fixture");
    }
    private static MicrosoftAuth.Snapshot account(String status, boolean owned, boolean verified, boolean unexpired, String stage, String problem) throws Exception {
        Constructor<?> constructor = MicrosoftAuth.Snapshot.class.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return (MicrosoftAuth.Snapshot) constructor.newInstance(status, PRIVATE_MESSAGE, null, 0L,
            USER, UUID_VALUE, stage, problem, true, owned, verified,
            unexpired ? Long.MAX_VALUE : 0L);
    }
    private static final class RecordingExecutor extends AbstractExecutorService {
        final List<Runnable> tasks = new ArrayList<>();
        private boolean stopped;
        @Override public void execute(Runnable command) { tasks.add(command); }
        @Override public void shutdown() { stopped = true; }
        @Override public List<Runnable> shutdownNow() { stopped = true; return Collections.emptyList(); }
        @Override public boolean isShutdown() { return stopped; }
        @Override public boolean isTerminated() { return stopped; }
        @Override public boolean awaitTermination(long timeout, TimeUnit unit) { return stopped; }
    }
    /** Robolectric's stock holder returns null; provide an actual Surface with its normal valid/released shadow. */
    private static final class FixtureHolder extends ShadowSurfaceView.FakeSurfaceHolder {
        final SurfaceTexture texture = new SurfaceTexture(0);
        Surface supplied = new Surface(texture);
        @Override public Surface getSurface() { return supplied; }
    }
    private static final class FixtureSurface extends SurfaceView {
        final FixtureHolder suppliedHolder;
        FixtureSurface(Context context) { super(context); suppliedHolder = new FixtureHolder(); }
        @Override public SurfaceHolder getHolder() { return suppliedHolder == null ? super.getHolder() : suppliedHolder; }
    }
    private static final class Fixture implements AutoCloseable {
        final RuntimeGameActivity activity = Robolectric.buildActivity(RuntimeGameActivity.class).get();
        final RecordingExecutor worker = new RecordingExecutor();
        final FixtureSurface surface = new FixtureSurface(activity);
        final MicrosoftAuth auth = new MicrosoftAuth(null, state -> {});
        final LaunchSession session;
        Fixture() throws Exception {
            File instance = new File(Files.createTempDirectory("quest4050-startup-").toFile(), UUID.randomUUID().toString());
            assertTrue(instance.mkdir());
            session = LaunchSession.create(instance, new JSONObject().put("id", instance.getName()).put("name", "Startup fixture")
                .put("minecraftVersion", "1.21.11").put("loader", "fabric").put("loaderVersion", "0.19.5"), Collections.emptyList());
            set(activity, "quest", true);
            ((ExecutorService)get(activity, "worker")).shutdown();
            set(activity, "worker", worker);
            set(activity, "surface", surface);
            set(activity, "status", new TextView(activity));
            set(activity, "launchConsole", new LaunchConsoleView(activity, action -> {}));
            set(activity, "launchSession", session);
            set(activity, "auth", auth);
            updateAccount(account("restoring", false, false, false));
            assertTrue("Fixture must exercise a real valid Surface, not a mocked holder prerequisite", surface.getHolder().getSurface().isValid());
        }
        void updateAccount(MicrosoftAuth.Snapshot snapshot) throws Exception { set(auth, "state", snapshot); }
        void accountCallback(MicrosoftAuth.Snapshot snapshot) throws Exception {
            updateAccount(snapshot);
            invoke(activity, "accountRestored", new Class<?>[]{MicrosoftAuth.Snapshot.class}, snapshot);
        }
        void resize(int width, int height) { activity.surfaceChanged(surface.getHolder(), PixelFormat.RGBA_8888, width, height); }
        void dimensions(int width, int height) throws Exception { set(activity, "width", width); set(activity, "height", height); }
        JSONObject currentGate() throws Exception { return (JSONObject)invoke(activity, "questStartupSnapshot", new Class<?>[]{String.class}, "HOST_ASSERTION"); }
        boolean failed() throws Exception { return ((AtomicBoolean)get(activity, "failed")).get(); }
        void flushEvidence() throws Exception { ((ExecutorService)get(activity, "evidenceWorker")).submit(() -> {}).get(3, TimeUnit.SECONDS); }
        List<JSONObject> events() throws Exception {
            flushEvidence();
            List<JSONObject> result = new ArrayList<>();
            String content = new String(Files.readAllBytes(new File(session.directory, "events.ndjson").toPath()), StandardCharsets.UTF_8);
            int end = content.lastIndexOf('\n');
            if (end < 0) return result;
            for (String line : content.substring(0, end).split("\n"))
                if (!line.trim().isEmpty()) result.add(new JSONObject(line));
            return result;
        }
        JSONObject lastEvent(String type) throws Exception {
            JSONObject result = null;
            for (JSONObject event : events()) if (type.equals(event.optString("type"))) result = event;
            return result;
        }
        JSONObject waitForEvent(String type) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
            JSONObject result;
            while ((result = lastEvent(type)) == null && System.nanoTime() < deadline) Thread.sleep(5);
            assertNotNull("Expected production event " + type, result);
            return result;
        }
        @Override public void close() throws Exception {
            set(activity, "closed", true);
            ((Handler)get(activity, "ui")).removeCallbacksAndMessages(null);
            auth.close();
            worker.shutdown();
            ScheduledExecutorService evidence = (ScheduledExecutorService)get(activity, "evidenceWorker");
            evidence.shutdown();
            assertTrue(evidence.awaitTermination(3, TimeUnit.SECONDS));
            if (surface.suppliedHolder.supplied != null) surface.suppliedHolder.supplied.release();
            surface.suppliedHolder.texture.release();
        }
    }

    @Test public void surfaceBeforeAccountReadyQueuesExactlyOneRealLaunchBody() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.resize(1280, 720);
            assertEquals(0, fixture.worker.tasks.size());
            assertEquals("AUTH_RESTORING", fixture.currentGate().getString("blockingReason"));
            fixture.accountCallback(account("connected", true, true, true));
            assertEquals(1, fixture.worker.tasks.size());
            assertEquals("WORKER_QUEUED", fixture.currentGate().getString("blockingReason"));
            assertEquals("NOT_STARTED", get(fixture.activity, "jliState"));
            assertFalse((Boolean)get(fixture.activity, "nativeReady"));
            assertNull("Queuing work must not claim Java actually started", fixture.lastEvent("JLI_ENTERED"));
        }
    }
    @Test public void accountBeforeSurfaceDimensionsWaitsThenDispatchesOnActualSurfaceCallback() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.accountCallback(account("connected", true, true, true));
            assertEquals(0, fixture.worker.tasks.size());
            assertEquals("SURFACE_SIZE_MISSING", fixture.currentGate().getString("blockingReason"));
            fixture.resize(1280, 720);
            assertEquals(1, fixture.worker.tasks.size());
        }
    }
    @Test public void repeatedRealAuthSurfaceAndFocusCallbacksDoNotQueueAnotherJvm() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.resize(1280, 720);
            for (int count = 0; count < 4; count++) {
                fixture.accountCallback(account("connected", true, true, true));
                fixture.activity.surfaceCreated(fixture.surface.getHolder());
                fixture.resize(1280, 720);
                fixture.activity.onWindowFocusChanged(false);
                fixture.activity.onWindowFocusChanged(true);
                maybeStart(fixture.activity);
            }
            fixture.accountCallback(account("reauthentication", true, true, false));
            assertEquals(1, fixture.worker.tasks.size());
            assertFalse("An auth notification after dispatch must not fail an existing game", fixture.failed());
        }
    }
    @Test public void noSurfaceAndNullHolderSurfaceAreExplicitBlockersWithoutNativeDispatch() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.dimensions(1280, 720);
            fixture.updateAccount(account("connected", true, true, true));
            set(fixture.activity, "surface", null);
            maybeStart(fixture.activity);
            assertEquals("SURFACE_MISSING", fixture.lastEvent("STARTUP_GATE").getString("blockingReason"));
            set(fixture.activity, "surface", fixture.surface);
            Surface valid = fixture.surface.suppliedHolder.supplied;
            fixture.surface.suppliedHolder.supplied = null;
            maybeStart(fixture.activity);
            assertEquals("SURFACE_INVALID", fixture.lastEvent("STARTUP_GATE").getString("blockingReason"));
            fixture.surface.suppliedHolder.supplied = valid;
            assertEquals(0, fixture.worker.tasks.size());
            assertFalse(fixture.failed());
        }
    }
    @Test public void restoredReauthenticationIsAVisiblePreJavaFailureInsteadOfSilentWaiting() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.resize(1280, 720);
            MicrosoftAuth.Snapshot blocked=account("reauthentication",true,true,false,"xsts","expired");
            blocked.stageResults=Collections.singletonMap("XSTS","FAIL");
            fixture.accountCallback(blocked);
            assertTrue(fixture.failed());
            assertEquals(0, fixture.worker.tasks.size());
            assertTrue(fixture.waitForEvent("PREPARATION_FAILED").getString("detail").contains("reauthentication"));
            assertEquals("AUTH_REAUTHENTICATION", fixture.lastEvent("STARTUP_GATE").getString("blockingReason"));
            assertEquals("xsts",fixture.lastEvent("STARTUP_GATE").getString("authStage"));
            assertEquals("expired",fixture.lastEvent("STARTUP_GATE").getString("authProblem"));
            assertEquals("FAIL",fixture.lastEvent("STARTUP_GATE").getString("authStageResult"));
        }
    }
    @Test public void connectedAccountWithoutOwnershipNeverBypassesEntitlementProtection() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.resize(1280, 720);
            fixture.accountCallback(account("connected", false, false, true));
            assertTrue(fixture.failed());
            assertEquals(0, fixture.worker.tasks.size());
            assertTrue(fixture.waitForEvent("PREPARATION_FAILED").getString("detail").contains("ownership"));
        }
    }
    @Test public void callbackEvidenceRetainsPassedAuthStageWhenCurrentSnapshotHasAdvanced() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.resize(1280,720);
            fixture.updateAccount(account("authorizing",true,false,false,"profile",""));
            MicrosoftAuth.Snapshot observed=account("reauthentication",false,false,false,"xsts","expired");
            observed.stageResults=Collections.singletonMap("XSTS","FAIL");
            invoke(fixture.activity,"accountRestored",new Class<?>[]{MicrosoftAuth.Snapshot.class},observed);
            JSONObject gate=fixture.lastEvent("STARTUP_GATE");
            assertEquals("profile",fixture.auth.snapshot().stage);
            assertEquals("reauthentication",gate.getString("authStatus"));
            assertEquals("xsts",gate.getString("authStage"));
            assertEquals("expired",gate.getString("authProblem"));
            assertEquals("FAIL",gate.getString("authStageResult"));
            assertEquals(0,fixture.worker.tasks.size());
        }
    }
    @Test public void genuinePreWorkerDeadlineReportsBlockedPrerequisiteWithoutClaimingJvmExit() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.dimensions(1280, 720);
            set(fixture.activity, "surface", null);
            invoke(fixture.activity, "armQuestStartupWatchdog", new Class<?>[0]);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(179));
            assertFalse(fixture.failed());
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
            assertTrue(fixture.failed());
            JSONObject failure = fixture.waitForEvent("PREPARATION_FAILED");
            assertTrue(failure.getString("detail").contains("SURFACE_MISSING"));
            JSONObject gate = fixture.lastEvent("STARTUP_GATE");
            assertEquals("PRE_WORKER_TIMEOUT", gate.getString("trigger"));
            assertEquals(0, fixture.worker.tasks.size());
            assertEquals("NOT_STARTED", get(fixture.activity, "jliState"));
            assertNull(fixture.lastEvent("JVM_EXIT"));
        }
    }
    @Test public void cancelledClosedOrQueuedStartupCannotBecomeALateTimeoutOrSecondLaunch() throws Exception {
        for (String state : new String[]{"cancelled", "closed", "queued"}) {
            try (Fixture fixture = new Fixture()) {
                fixture.dimensions(1280, 720);
                fixture.updateAccount(account("connected", true, true, true));
                if (state.equals("cancelled")) ((AtomicBoolean)get(fixture.activity, "cancelPreparing")).set(true);
                else if (state.equals("closed")) set(fixture.activity, "closed", true);
                else maybeStart(fixture.activity);
                ((Runnable)get(fixture.activity, "questStartupWatchdog")).run();
                maybeStart(fixture.activity);
                assertEquals(state.equals("queued") ? 1 : 0, fixture.worker.tasks.size());
                assertFalse(fixture.failed());
                assertNull(fixture.lastEvent("PREPARATION_FAILED"));
            }
        }
    }
    @Test public void gateFactsExcludeAccountIdentityMessagesAndUnexpectedStatusText() throws Exception {
        try (Fixture fixture = new Fixture()) {
            fixture.dimensions(1280, 720);
            MicrosoftAuth.Snapshot privateState=account(PRIVATE_MESSAGE,true,true,true,PRIVATE_MESSAGE,PRIVATE_MESSAGE);
            privateState.stageResults=Collections.singletonMap(MicrosoftAuth.stageName(PRIVATE_MESSAGE),PRIVATE_MESSAGE);
            fixture.accountCallback(privateState);
            JSONObject gate = fixture.lastEvent("STARTUP_GATE");
            assertEquals("other", gate.getString("authStatus"));
            assertEquals("AUTH_OTHER", gate.getString("blockingReason"));
            assertEquals("other",gate.getString("authStage"));
            assertEquals("other",gate.getString("authProblem"));
            assertEquals("NOT_RECORDED",gate.getString("authStageResult"));
            String facts = new String(Files.readAllBytes(new File(fixture.session.directory, "events.ndjson").toPath()), StandardCharsets.UTF_8);
            assertFalse(facts.contains(PRIVATE_MESSAGE));
            assertFalse(facts.contains(USER));
            assertFalse(facts.contains(UUID_VALUE));
            assertFalse(gate.has("username"));
            assertFalse(gate.has("uuid"));
            assertEquals(0, fixture.worker.tasks.size());
        }
    }
    @Test public void terminalAuthClassifierRetainsValidSessionAndTransientRestoreSemantics() {
        assertNull(QuestStartupGate.terminalAccountFailure("connected", true, true, true, true));
        for (String transientState : new String[]{"restoring", "requesting", "waiting", "authorizing"})
            assertNull(QuestStartupGate.terminalAccountFailure(transientState, false, false, false, false));
        assertTrue(QuestStartupGate.terminalAccountFailure("connected", false, true, false, true).contains("profile"));
        assertTrue(QuestStartupGate.terminalAccountFailure("connected", false, true, true, false).contains("expired"));
        assertTrue(QuestStartupGate.terminalAccountFailure("cancelled", false, true, true, false).contains("cancelled"));
    }
}
