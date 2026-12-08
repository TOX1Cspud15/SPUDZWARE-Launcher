package net.spudzware.launcher.quest;

import android.graphics.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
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

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
@GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestModManager4039UiTest {
    private Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    private void call(QuestActivity a,String name,Class<?> type,Object value)throws Exception{Method m=a.getClass().getDeclaredMethod(name,type);m.setAccessible(true);m.invoke(a,value);}
    private void render(QuestActivity a,String page,String name)throws Exception{set(a,"page",page);Method draw=a.getClass().getDeclaredMethod("draw");draw.setAccessible(true);draw.invoke(a);Bitmap bitmap=(Bitmap)get(a,"panelBitmap");File file=new File(System.getProperty("spudzware.evidence.dir"),name);file.getParentFile().mkdirs();try(OutputStream out=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}}
    @Test public void installedDetailsAndDestinationUseProductionControllerButtons()throws Exception {
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().toString();
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);((QuestRuntimeOwnership)get(a,"gameOwner")).rejected();NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject p=NativeInstances.create("My VR World","1.21.11",1536).put("loader","fabric").put("loaderVersion","0.19.5"),other=NativeInstances.create("Other world","1.21.10",1536).put("loader","quilt").put("loaderVersion","0.29.2");instances.add(p);instances.add(other);instances.select(p.getString("id"));
            JSONObject user=new JSONObject().put("projectId","manual:client.jar").put("filename","client.jar").put("name","Manual Client Mod").put("version","1.2.0").put("enabled",true).put("manual",true).put("provenance","Manual import").put("minecraftVersion","1.21.11").put("loader","fabric").put("dependencies",new JSONObject().put("fabricloader",">=0.19")).put("bundledLibraries",new JSONArray().put(new JSONObject().put("id","nested_library").put("version","1.0"))).put("compatibility","UNKNOWN · Quest gameplay unverified");JSONObject runtime=new JSONObject(user.toString()).put("projectId","manual:vivecraft.jar").put("filename","vivecraft.jar").put("name","Vivecraft").put("version","1.21.11-1.3.7").put("provenance","Bundled runtime").put("protected",true);
            set(a,"modInventory",new JSONArray().put(user).put(runtime));set(a,"modInventoryId",p.getString("id"));render(a,"Installed Mods","mods4039-installed.png");assertTrue(((List<?>)get(a,"buttons")).contains(67000));
            set(a,"managedMod",user);render(a,"Manage Mod","mods4039-manage-manual.png");assertTrue(((List<?>)get(a,"buttons")).contains(64510));
            set(a,"managedMod",runtime);render(a,"Manage Mod","mods4039-protected-runtime.png");assertFalse(((List<?>)get(a,"buttons")).contains(64510));
            set(a,"page","Mod Manager");set(a,"results",new JSONArray().put(new JSONObject().put("project_id","gvQqBUqZ")));call(a,"reviewProject",int.class,0);assertEquals("Mod Destination",get(a,"page"));assertNull(get(a,"review"));render(a,"Mod Destination","mods4039-destination.png");assertTrue(((List<?>)get(a,"buttons")).contains(66000));assertTrue(((List<?>)get(a,"buttons")).contains(66001));
            set(a,"createStep",4);set(a,"draftVersion","1.21.11");set(a,"draftLoader","fabric");render(a,"New Instance","mods4039-baseline-summary.png");render(a,"Performance Baseline","mods4039-exclusions.png");
        }
    }
    @Test public void attachedRuntimeDoesNotStayHandoffPendingIfKilledBeforeLastRunWasWritten()throws Exception{QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();File root=java.nio.file.Files.createTempDirectory("binder4039").toFile();JSONObject profile=NativeInstances.create("A","1.21.11",1536);File folder=new File(root,profile.getString("id"));folder.mkdirs();LaunchSession session=LaunchSession.create(folder,profile,Collections.emptyList());set(a,"launchHistory",session);QuestRuntimeOwnership owner=(QuestRuntimeOwnership)get(a,"gameOwner");owner.requested(System.currentTimeMillis());android.os.Bundle binder=new android.os.Bundle();binder.putBinder("token",new android.os.Binder());android.content.Intent event=new android.content.Intent().putExtra("state","ATTACHED").putExtra("instanceId",profile.getString("id")).putExtra("launchSessionId",session.id()).putExtra("runtimePid",4242).putExtra("runtimeDeath",binder);((android.content.BroadcastReceiver)get(a,"sessionSupervisor")).onReceive(a,event);assertEquals(4242,get(a,"runtimeObservedPid"));assertEquals("MINECRAFT_PROCESS_ENDED",owner.reconcile(false,false));assertFalse(owner.blocksHome());Method clear=a.getClass().getDeclaredMethod("clearRuntimeDeath");clear.setAccessible(true);clear.invoke(a);}

    @Test public void incompatibleRetainedModExplainsBlockedRestoreAndHistoryCounts()throws Exception {
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().toString();
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);((QuestRuntimeOwnership)get(a,"gameOwner")).rejected();
            JSONObject row=new JSONObject().put("projectId","AANobbMI").put("filename","sodium.jar").put("name","Sodium").put("version","0.8.14+mc1.21.11").put("removed",true).put("enabled",false).put("present",true).put("blocked",true).put("compatibilityReason","Upstream Sodium intentionally rejects the Pojav runtime.").put("provenance","Modrinth · retained");
            set(a,"managedMod",row);render(a,"Manage Mod","mods4040-restore-blocked.png");assertFalse(((List<?>)get(a,"buttons")).contains(64510));assertFalse(((List<?>)get(a,"buttons")).contains(64511));
            assertEquals("0 active · 0 disabled · 1 history · 0 missing · 0 required",InstanceModInventory.summary(new JSONArray().put(row)));
            row.put("removed",false).put("quarantined",true);set(a,"modInventory",new JSONArray().put(row));render(a,"Installed Mods","mods4040-quarantined.png");render(a,"Manage Mod","mods4040-quarantine-details.png");assertFalse(((List<?>)get(a,"buttons")).contains(64510));assertTrue(((List<?>)get(a,"buttons")).contains(64511));
        }
    }

}
