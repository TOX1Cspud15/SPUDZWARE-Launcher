package net.spudzware.nativecore;

import java.io.*;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public final class NativeOperationsRecoveryTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private JSONObject plan() throws Exception {
        return new JSONObject().put("operationKind", "modpack").put("minecraftVersion", "1.21.1")
            .put("loader", "fabric").put("files", new JSONArray().put(new JSONObject().put("name", "Pack")));
    }
    private JSONObject server() throws Exception {
        return new JSONObject().put("id", "fixture").put("name", "Spudz").put("settings",
            new JSONObject().put("minecraftVersion", "1.21.1").put("software", "fabric"));
    }
    @Test public void nestedInstallHasOneJobAndCacheDoesNotBecomeNetworkBytes() throws Exception {
        NativeOperations.run(temp.getRoot(), plan(), null, () -> {}, progress -> {
            progress.transfer("cached.jar", 0, 900, true, true);
            NativeOperations.run(temp.getRoot(), plan(), progress, () -> {}, inner -> {
                inner.wire(50);inner.transfer("download.jar", 50, 50, false, true);return null;
            });return new JSONObject().put("id", "instance");
        });
        JSONArray jobs = NativeOperations.list(temp.getRoot());assertEquals(1, jobs.length());
        JSONObject job = jobs.getJSONObject(0), downloads = job.getJSONObject("downloads");
        assertEquals("READY", job.getString("status"));assertEquals(50, downloads.getLong("received"));
        assertEquals(900, downloads.getLong("reusedBytes"));assertEquals(1, downloads.getInt("reusedFiles"));
        assertEquals(2, downloads.getInt("filesComplete"));assertEquals("instance", job.getString("instanceId"));
    }
    @Test public void cancellingSetupStopsItsJobAndStoppingReadyServerKeepsCompletedHistory() throws Exception {
        NativeOperations.ServerJob job = new NativeOperations.ServerJob(temp.getRoot(), server(), () -> {});
        job.leave();job.stopped();assertEquals("CANCELLED", NativeOperations.list(temp.getRoot()).getJSONObject(0).getString("status"));
        job.retry();assertEquals("INSTALLING", NativeOperations.list(temp.getRoot()).getJSONObject(0).getString("status"));
        job.relay("connected", "");job.stopped();assertEquals("READY", NativeOperations.list(temp.getRoot()).getJSONObject(0).getString("status"));
    }
    @Test public void failedRelayCanRetryWithinTheSameServerJob() throws Exception {
        NativeOperations.ServerJob job = new NativeOperations.ServerJob(temp.getRoot(), server(), () -> {});
        job.leave();job.relay("error", "Relay unavailable");
        assertEquals("FAILED", NativeOperations.list(temp.getRoot()).getJSONObject(0).getString("status"));
        job.retry();job.relay("connected", "");JSONArray jobs = NativeOperations.list(temp.getRoot());
        assertEquals(1, jobs.length());assertEquals("READY", jobs.getJSONObject(0).getString("status"));
    }
    @Test public void authenticationFailureEndsSetupWithoutClaimingTheMinecraftServerFailed() throws Exception {
        NativeOperations.ServerJob job = new NativeOperations.ServerJob(temp.getRoot(), server(), () -> {});
        job.leave();job.relay("unauthorized", "Sign in required");
        JSONObject record=NativeOperations.list(temp.getRoot()).getJSONObject(0);
        assertEquals("FAILED",record.getString("status"));assertEquals("SPUDZWARE address needs attention",record.getString("stage"));
        assertEquals("CONNECTION ERROR",HostingPresentation.state("online","unauthorized",true));
        assertEquals("STARTING",HostingPresentation.state("starting","connected",true));
        assertEquals("OFFLINE",HostingPresentation.state("online","connected",false));
        job.retry();job.relay("connected", "");assertEquals("READY",NativeOperations.list(temp.getRoot()).getJSONObject(0).getString("status"));
    }
}
