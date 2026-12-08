package net.spudzware.launcher.quest;
import android.graphics.*;
import android.os.Looper;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.update.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29) @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestUpdates4113Test {
    private Object get(Object target,String name)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    private void set(Object target,String name,Object value)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
    private void render(QuestActivity a,String filename)throws Exception{set(a,"page","Launcher Updates");Method m=a.getClass().getDeclaredMethod("draw");m.setAccessible(true);m.invoke(a);File file=new File(System.getProperty("spudzware.evidence.dir"),filename);file.getParentFile().mkdirs();try(OutputStream out=new FileOutputStream(file)){assertTrue(((Bitmap)get(a,"panelBitmap")).compress(Bitmap.CompressFormat.PNG,100,out));}}
    @Test public void updateNoticeAndProgressUseControllerPanelWithoutChangingGameOrSettings()throws Exception{
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().toString();
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=c.get();((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);((QuestRuntimeOwnership)get(a,"gameOwner")).rejected();LauncherUpdateClient update=(LauncherUpdateClient)get(a,"updater");
            String current=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;
            JSONObject json=new JSONObject().put("platform","quest-arm64").put("channel","stable").put("version","9.0.0").put("versionCode",99999).put("packageId",a.getPackageName()).put("signerSha256","a".repeat(64)).put("sha256","b".repeat(64)).put("size",310000000).put("required",true).put("pubDate","2026-11-06T00:00:00Z").put("notes","Install ordinary Java mods for your selected Minecraft version and loader.\nRequired dependencies are included in the review.\nLive launcher update checks appear here in VR.\nYour accounts, worlds and working graphics stay in place.").put("url",LauncherUpdateClient.API+"/api/launcher/update/files/meta.apk");
            set(update,"available",new UpdatePolicy.Release(json,"quest-arm64","stable",current));set(update,"stage",LauncherUpdateClient.Stage.AVAILABLE);set(update,"message","A new Meta launcher update is available.");render(a,"quest-update-available.png");List<?> buttons=(List<?>)get(a,"buttons");assertTrue(buttons.contains(6300));assertTrue(buttons.contains(6301));assertTrue(buttons.contains(0));assertTrue(update.blocksPlay());assertFalse((Boolean)get(a,"gameLaunching"));
            set(update,"stage",LauncherUpdateClient.Stage.DOWNLOADING);set(update,"percent",47);set(update,"message","Downloading update… 139 / 295 MB");render(a,"quest-update-progress.png");buttons=(List<?>)get(a,"buttons");assertTrue(buttons.contains(6302));assertFalse(buttons.contains(6300));assertFalse(buttons.contains(6301));assertFalse((Boolean)get(a,"gameLaunching"));
        }
    }
}
