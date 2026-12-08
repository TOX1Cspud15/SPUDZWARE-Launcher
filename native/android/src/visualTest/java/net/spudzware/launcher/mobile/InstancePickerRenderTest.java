package net.spudzware.launcher.mobile;

import android.app.AlertDialog;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowAlertDialog;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Actual native phone dialogs and model persistence. No device/game acceptance claim. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34,qualifiers="w360dp-h720dp-xhdpi")
public final class InstancePickerRenderTest {
    @org.junit.BeforeClass public static void offlineChecks(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public java.util.List<java.net.Proxy> select(java.net.URI uri){String h=uri.getHost();if(h!=null&&(h.equals("localhost")||h.equals("127.0.0.1")||h.equals("::1")))return java.util.Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline fixture prohibits external network requests.");}public void connectFailed(java.net.URI uri,java.net.SocketAddress address,java.io.IOException problem){}});}

    @org.junit.Before public void runtimeFixtureDirectory(){org.robolectric.RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir",org.robolectric.RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath());}

    private Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    private Button button(View root,String label){if(root instanceof Button&&((Button)root).getText().toString().equals(label))return (Button)root;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){Button b=button(((ViewGroup)root).getChildAt(i),label);if(b!=null)return b;}return null;}
    private NativeInstances model(LauncherActivity a)throws Exception{return (NativeInstances)get(a,"instances");}
    private void render(LauncherActivity a)throws Exception{Method m=a.getClass().getDeclaredMethod("render");m.setAccessible(true);m.invoke(a);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private JSONObject initialize(LauncherActivity a,String loader,boolean vr)throws Exception{
        ((NativeStartup)get(a,"startup")).close();set(a,"startupDismissed",true);JSONObject p=NativeInstances.create("Phone world","1.21.8",768).put("loader",loader).put("loaderMode","MANUAL").put("versionMode","MANUAL");p.getJSONObject("vr").put("enabled",vr);p.getJSONArray("mods").put(new JSONObject().put("projectId","old-only"));model(a).add(p);model(a).select(p.getString("id"));
        JSONArray rows=new JSONArray();PublicMetadataCache cache=new PublicMetadataCache(new File(a.getFilesDir(),"public-metadata-cache"));for(String version:new String[]{"1.21.10","1.21.8"}){String url="https://piston-meta.mojang.com/TEST-ONLY-"+version+".json";rows.put(new JSONObject().put("id",version).put("type","release").put("url",url).put("releaseTime",version.equals("1.21.10")?"2026-10-09":"2026-10-08"));cache.write(url,new JSONObject().put("id",version).put("javaVersion",new JSONObject().put("majorVersion",21)).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),System.currentTimeMillis());}
        cache.write(ProductionConfig.MINECRAFT_MANIFEST,new JSONObject().put("latest",new JSONObject().put("release","1.21.10").put("snapshot","1.21.10")).put("versions",rows).toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),System.currentTimeMillis());render(a);return p;
    }
    private void awaitSelection(LauncherActivity a,String version,String loader)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(System.nanoTime()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();JSONObject p=model(a).selected("");if(version.equals(p.optString("minecraftVersion"))&&loader.equals(p.optString("loader")))return;Thread.sleep(10);}fail("bounded selection did not complete");}
    private void capture(View root,String name)throws Exception{root.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1440,View.MeasureSpec.EXACTLY));root.layout(0,0,720,1440);Bitmap b=Bitmap.createBitmap(720,1480,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);root.draw(c);Paint p=new Paint(3);p.setColor(PhoneUi.MUTED);p.setTextSize(14);c.drawText("NATIVE ANDROID UI · CONTROLLED DATA · NO PHONE",12,1462,p);File out=new File(System.getProperty("spudzware.current.evidence.dir"),name);out.getParentFile().mkdirs();try(FileOutputStream s=new FileOutputStream(out)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,s));}b.recycle();}
    @Test public void manualLoaderPickerOffersProfileChoicesAndNeverRestoresFabric()throws Exception{
        try(ActivityController<LauncherActivity> c=Robolectric.buildActivity(LauncherActivity.class).create().start().visible()){LauncherActivity a=c.get();JSONObject old=initialize(a,"fabric",false);button(a.getWindow().getDecorView(),"Loader").performClick();AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(button(picker.getWindow().getDecorView(),"NEOFORGE · CLIENT ADAPTER PENDING"));capture(picker.getWindow().getDecorView(),"android-loader-picker-4009.png");button(picker.getWindow().getDecorView(),"NEOFORGE · CLIENT ADAPTER PENDING").performClick();AlertDialog confirm=ShadowAlertDialog.getLatestAlertDialog();confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick();awaitSelection(a,"1.21.8","neoforge");JSONObject selected=new NativeInstances(a).selected("");assertEquals("MANUAL",selected.getString("loaderMode"));assertNotEquals(old.getString("id"),selected.getString("id"));assertEquals(1,model(a).get(old.getString("id")).getJSONArray("mods").length());assertEquals(0,selected.getJSONArray("mods").length());}
    }
    @Test public void manualVersionChangePreservesSelectedLoaderAndOriginalInstance()throws Exception{
        try(ActivityController<LauncherActivity> c=Robolectric.buildActivity(LauncherActivity.class).create().start().visible()){LauncherActivity a=c.get();JSONObject old=initialize(a,"neoforge",false);button(a.getWindow().getDecorView(),"Version").performClick();long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();while(button(picker.getWindow().getDecorView(),"Minecraft 1.21.10")==null&&System.nanoTime()<end){Thread.sleep(10);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertNotNull(button(picker.getWindow().getDecorView(),"Minecraft 1.21.8"));capture(picker.getWindow().getDecorView(),"android-version-picker-4009.png");button(picker.getWindow().getDecorView(),"Minecraft 1.21.10").performClick();ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();awaitSelection(a,"1.21.10","neoforge");assertEquals("MANUAL",new NativeInstances(a).selected("").getString("versionMode"));assertEquals("1.21.8",model(a).get(old.getString("id")).getString("minecraftVersion"));capture(a.getWindow().getDecorView(),"android-manual-neoforge-home-4009.png");}
    }
    @Test public void vrModeUsesQuestCompatibilityRatherThanEnablingEveryLoader()throws Exception{
        try(ActivityController<LauncherActivity> c=Robolectric.buildActivity(LauncherActivity.class).create().start().visible()){LauncherActivity a=c.get();initialize(a,"fabric",true);button(a.getWindow().getDecorView(),"Loader").performClick();AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();assertFalse(button(picker.getWindow().getDecorView(),"NEOFORGE · UNSUPPORTED").isEnabled());assertTrue(button(picker.getWindow().getDecorView(),"FABRIC · EXPERIMENTAL · SELECTED").isEnabled());}
    }
}
