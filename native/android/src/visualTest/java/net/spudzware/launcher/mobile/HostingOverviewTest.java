package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.launcher.mobile.hosting.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

/** Real native views with private synthetic server records; never starts a server or contacts an API. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34,qualifiers="w360dp-h720dp-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class HostingOverviewTest {
    private ActivityController<Activity> controller;private Activity activity;private ServiceAccount account;private HostScreen screen;private HostRepository repository;
    private LinearLayout body;private ScrollView scroll;private String id;private File record;private byte[] original;
    private Object field(String name)throws Exception{Field f=HostScreen.class.getDeclaredField(name);f.setAccessible(true);return f.get(screen);}
    private void selected(String name,Object value)throws Exception{Field f=HostScreen.class.getDeclaredField(name);f.setAccessible(true);f.set(screen,value);}
    private View find(View root,String text){if(root instanceof TextView&&((TextView)root).getText().toString().equals(text))return root;if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){View v=find(group.getChildAt(i),text);if(v!=null)return v;}}return null;}
    private boolean visible(String text){View v=find(body,text);return v!=null&&v.isShown();}
    @Before public void setup()throws Exception{
        controller=Robolectric.buildActivity(Activity.class).setup().visible();activity=controller.get();account=new ServiceAccount(activity);repository=new HostRepository(activity,account);
        id=UUID.randomUUID().toString();JSONObject server=new JSONObject().put("id",id).put("name","Friends' survival server").put("hostname","friends.spudzware.net").put("subdomain","friends").put("accountId","fixture-owner").put("eulaAccepted",true).put("settings",HostRepository.settings("1.21.11","vanilla",1024,8,6,4));repository.save(server);record=new File(repository.directory(id),"spudzware-server.json");original=Files.readAllBytes(record.toPath());
        body=new LinearLayout(activity);body.setOrientation(1);body.setPadding(32,24,32,24);body.setBackgroundColor(PhoneUi.BACK);scroll=new ScrollView(activity);scroll.addView(body);activity.setContentView(scroll);
        screen=new HostScreen(activity,account,()->{},message->fail(message));selected("selected",id);
    }
    private void status(String state,String relay,boolean running,String message,long age)throws Exception{
        JSONObject snapshot=new JSONObject().put("serverStatus",state).put("tunnelStatus",relay).put("message",message).put("updatedAt",System.currentTimeMillis()-age).put("telemetry",new JSONObject().put("serverRunning",running).put("players",2).put("ramUsedMb",384).put("ramLimitMb",1024));
        HostFiles.atomic(new File(repository.directory(id),"spudzware-status.json"),snapshot.toString().getBytes(StandardCharsets.UTF_8));
    }
    private void show()throws Exception{screen.show(body);Shadows.shadowOf(Looper.getMainLooper()).idle();awaitRefresh();}
    private void awaitRefresh()throws Exception{long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);while((Boolean)field("refreshing")&&System.nanoTime()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(10);}Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse((Boolean)field("refreshing"));}
    private void capture(String name)throws Exception{
        View decor=activity.getWindow().getDecorView();decor.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1440,View.MeasureSpec.EXACTLY));decor.layout(0,0,720,1440);
        Bitmap bitmap=Bitmap.createBitmap(720,1440,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(PhoneUi.BACK);decor.draw(canvas);File output=new File(System.getProperty("spudzware.evidence.dir"),name);output.getParentFile().mkdirs();try(OutputStream out=new FileOutputStream(output)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}bitmap.recycle();
        for(String text:new String[]{"JOIN ADDRESS","Copy address","Server settings","More options"}){View view=find(body,text);assertNotNull(text,view);int[] point=new int[2];view.getLocationOnScreen(point);assertTrue(text+" clips horizontally",point[0]>=0&&point[0]+view.getWidth()<=720);}
    }
    @After public void close()throws Exception{if(screen!=null)screen.close();if(account!=null)account.close();if(record!=null)assertArrayEquals("Presentation must not alter server configuration",original,Files.readAllBytes(record.toPath()));if(controller!=null)controller.close();}
    @Test public void offlineShowsOnePrimaryActionAndCopyAddressWithAdvancedControlsHidden()throws Exception{
        status("offline","disconnected",false,"",0);show();assertTrue(visible("Start server"));assertFalse(visible("Stop and save"));assertFalse(visible("Retry connection"));assertFalse(visible("Delete server…"));
        assertTrue(find(body,"Copy address").performClick());ClipboardManager clipboard=(ClipboardManager)activity.getSystemService(Context.CLIPBOARD_SERVICE);assertEquals("friends.spudzware.net",clipboard.getPrimaryClip().getItemAt(0).getText().toString());capture("hosting-offline.png");
        find(body,"More options").performClick();for(String control:new String[]{"Console","Players","Backups","Files","Mods","View technical details","Delete server…"})assertTrue(control,visible(control));
        find(body,"Hide options").performClick();assertFalse(visible("Delete server…"));
    }
    @Test public void onlineShowsStopAndSaveAndStillKeepsRestartInMoreOptions()throws Exception{
        status("online","connected",true,"",0);show();assertFalse(visible("Start server"));assertTrue(visible("Stop and save"));assertFalse(visible("Retry connection"));assertFalse(visible("Restart server"));capture("hosting-online.png");find(body,"More options").performClick();assertTrue(visible("Restart server"));
    }
    @Test public void failedRelayKeepsServerStopAndConnectionRecoveryAvailable()throws Exception{
        status("online","unauthorized",true,"SPUDZWARE SIGN-IN REQUIRED",0);show();assertTrue(visible("Stop and save"));assertTrue(visible("Retry connection"));assertTrue(visible("Sign in to SPUDZWARE"));assertTrue(((TextView)field("status")).getText().toString().contains("running locally"));
    }
    @Test public void setupAndStaleStateNeverPretendServerIsOnline()throws Exception{
        status("installing","disconnected",false,"",0);show();assertFalse(find(body,"Start server").isEnabled());assertTrue(visible("Cancel setup"));
        status("online","connected",true,"",60000);Method refresh=HostScreen.class.getDeclaredMethod("refresh");refresh.setAccessible(true);refresh.invoke(screen);awaitRefresh();assertTrue(((TextView)field("status")).getText().toString().startsWith("REPAIR REQUIRED"));assertFalse(visible("Stop and save"));
    }
}
