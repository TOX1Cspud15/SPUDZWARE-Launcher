package net.spudzware.nativecore.update;
import android.app.*;
import android.os.Looper;
import net.spudzware.nativecore.NativeSettings;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29)
public class LauncherUpdate4043Test {
    private ActivityController<Activity> controller;private Activity activity;private NativeSettings settings;private LauncherUpdateClient client;private final AtomicInteger calls=new AtomicInteger();private Fake reply;
    private static final class Fake extends HttpURLConnection {
        final int status;final byte[] body;boolean released;
        Fake(URL url,int status,String body){super(url);this.status=status;this.body=body.getBytes(StandardCharsets.UTF_8);}
        public void disconnect(){released=true;}public boolean usingProxy(){return false;}public void connect(){}public int getResponseCode(){return status;}public InputStream getInputStream(){return new ByteArrayInputStream(body);}public long getContentLengthLong(){return body.length;}
    }
    @Before public void setup(){controller=Robolectric.buildActivity(Activity.class).create().start().resume();activity=controller.get();settings=new NativeSettings(activity,false);settings.updateChannel("stable");}
    @After public void close(){if(client!=null)client.close();controller.pause().stop().destroy();}
    private void create(int status,String body,boolean busy){client=new LauncherUpdateClient(activity,settings,()->busy,url->{if(url.getPath().equals("/api/launcher/releases"))return new Fake(url,404,"");calls.incrementAndGet();return reply=new Fake(url,status,body);});}
    private void await(BooleanSupplier condition)throws Exception{long end=System.nanoTime()+3_000_000_000L;while(System.nanoTime()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();if(condition.getAsBoolean())return;Thread.sleep(10);}fail("Update request did not complete");}
    private void done()throws Exception{await(()->client.view().stage!=LauncherUpdateClient.Stage.CHECKING);}
    private JSONObject release()throws Exception{return new JSONObject().put("updateAvailable",true).put("platform","android").put("channel","stable").put("version","9.0.0").put("versionCode",99999).put("packageId","net.spudzware.launcher.mobile").put("signerSha256","a".repeat(64)).put("sha256","b".repeat(64)).put("size",10).put("required",true).put("pubDate","2026-11-06T00:00:00Z").put("notes","Mod manager and live launcher updates").put("url",LauncherUpdateClient.API+"/api/launcher/update/files/update.apk");}
    @Test public void launchCheckUsesHonestNativeUserAgentAndDoesNotBlockWhenCurrent()throws Exception{create(200,"{\"updateAvailable\":false,\"reason\":\"up_to_date\"}",false);client.checkOnLaunch();done();assertEquals(1,calls.get());assertTrue(reply.getRequestProperty("User-Agent").startsWith("SPUDZWARE-Launcher/"));assertEquals("application/json",reply.getRequestProperty("Accept"));assertFalse(reply.getInstanceFollowRedirects());assertTrue(reply.released);assertEquals(LauncherUpdateClient.Stage.CURRENT,client.view().stage);assertTrue(client.allowPlay());}
    @Test public void vrPresentationUsesTheExistingPanelAndRequiredReleaseBlocksNewPlay()throws Exception{create(200,release().toString(),false);AtomicInteger panels=new AtomicInteger(),changes=new AtomicInteger();AlertDialog before=ShadowAlertDialog.getLatestAlertDialog();client.embedded(v->changes.incrementAndGet(),panels::incrementAndGet);client.checkOnLaunch();done();assertSame(before,ShadowAlertDialog.getLatestAlertDialog());assertTrue(changes.get()>0);assertTrue(panels.get()>0);assertFalse(client.allowPlay());assertEquals("Mod manager and live launcher updates",client.view().release.notes);}
    @Test public void wrongPlatformAndHttpFailureDoNotCreateARequiredUpdate()throws Exception{create(200,release().put("platform","quest-arm64").toString(),false);client.checkOnLaunch();done();assertEquals(LauncherUpdateClient.Stage.ERROR,client.view().stage);assertTrue(client.allowPlay());client.close();create(503,"unavailable",false);client.checkOnLaunch();done();assertTrue(client.view().message.contains("503"));assertTrue(client.allowPlay());}
    @Test public void launchChecksNeverInterruptAnActiveGameAndResumeNeverRepeatsDialogs()throws Exception{create(200,release().toString(),true);AtomicInteger panels=new AtomicInteger();client.embedded(v->{},panels::incrementAndGet);client.checkOnLaunch();done();assertEquals(0,panels.get());client.resume();client.resume();assertEquals(0,panels.get());assertTrue(client.blocksPlay());}
    @Test public void onlyStableAndOptInBetaAreSelectableAndClosedClientsDoNoWork()throws Exception{create(200,"{}",false);assertThrows(IllegalArgumentException.class,()->client.selectChannel("dev"));client.selectChannel("beta");assertEquals("beta",settings.updateChannel());assertNull(client.view().release);client.close();client.checkOnLaunch();assertEquals(0,calls.get());}
    @Test public void freshLaunchReadsNewReleaseEvenWhenPreviousLaunchWasCurrent()throws Exception {
        create(200,"{\"updateAvailable\":false,\"reason\":\"up_to_date\"}",false);
        client.checkOnLaunch();done();assertEquals(LauncherUpdateClient.Stage.CURRENT,client.view().stage);
        Fake first=reply;client.close();
        create(200,release().put("minimumVersion",JSONObject.NULL).toString(),false);
        client.checkOnLaunch();done();
        assertEquals(2,calls.get());assertNotSame(first,reply);
        assertFalse(first.getUseCaches());assertFalse(reply.getUseCaches());
        assertEquals("no-cache",reply.getRequestProperty("Cache-Control"));
        assertTrue(reply.getURL().getQuery().contains("platform=android&channel=stable&currentVersion="));
        assertEquals(LauncherUpdateClient.Stage.AVAILABLE,client.view().stage);
        assertTrue(client.blocksPlay());
    }
    @Test public void failedManualCheckCanRetryWithAFreshRequest()throws Exception {
        AlertDialog before=ShadowAlertDialog.getLatestAlertDialog();
        client=new LauncherUpdateClient(activity,settings,()->false,url->{
            boolean first=calls.incrementAndGet()==1;
            return new Fake(url,first?503:url.getPath().equals("/api/launcher/releases")?404:200,first?"unavailable":"{\"updateAvailable\":false,\"reason\":\"up_to_date\"}");
        });
        client.check(true);await(()->ShadowAlertDialog.getLatestAlertDialog()!=before);
        assertEquals(LauncherUpdateClient.Stage.ERROR,client.view().stage);
        assertTrue(client.allowPlay());
        AlertDialog failed=ShadowAlertDialog.getLatestAlertDialog();
        assertEquals("Retry check",failed.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        failed.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        await(()->calls.get()==3&&client.view().stage==LauncherUpdateClient.Stage.CURRENT);
    }
    @Test public void approvedCatalogIsPreferredAndPreReleaseLabelsAreIgnored()throws Exception {
        JSONObject row=new JSONObject().put("platform","android").put("buildId","fixture-1")
            .put("version","9.0.0").put("channel","stable").put("filename","mobile.apk")
            .put("sizeBytes",123).put("sha256","a".repeat(64)).put("releaseNotes","New features")
            .put("publishedAt","2026-11-08T10:17:49Z").put("downloadUrl","/api/launcher/releases/android/fixture-1/download");
        JSONObject old=new JSONObject(row.toString()).put("version","Pre-release").put("channel","prerelease");
        String catalog=new JSONObject().put("ok",true).put("schema_version",1)
            .put("releases",new JSONArray().put(old).put(row)).toString();
        client=new LauncherUpdateClient(activity,settings,()->false,url->{
            assertEquals("/api/launcher/releases",url.getPath());calls.incrementAndGet();return new Fake(url,200,catalog);
        });
        client.checkOnLaunch();done();
        assertEquals(1,calls.get());assertTrue(client.blocksPlay());assertEquals("New features",client.view().release.notes);
    }
}
