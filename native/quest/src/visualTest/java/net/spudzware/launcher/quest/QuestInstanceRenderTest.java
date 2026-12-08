package net.spudzware.launcher.quest;

import android.app.Activity;
import android.graphics.*;
import android.os.Looper;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

/** Actual Quest Activity Canvas and controller dispatch. Host render disables JNI; no headset/game claim. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34)
public final class QuestInstanceRenderTest {
    private static java.net.ProxySelector originalProxy;
    @org.junit.AfterClass public static void restoreNetworkProxy(){java.net.ProxySelector.setDefault(originalProxy);}

    @org.junit.BeforeClass public static void offlineChecks(){originalProxy=java.net.ProxySelector.getDefault();java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public java.util.List<java.net.Proxy> select(java.net.URI uri){String h=uri.getHost();if(h!=null&&(h.equals("localhost")||h.equals("127.0.0.1")||h.equals("::1")))return java.util.Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline fixture prohibits external network requests.");}public void connectFailed(java.net.URI uri,java.net.SocketAddress address,java.io.IOException problem){}});}

    @org.junit.Before public void runtimeFixtureDirectory(){org.robolectric.RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir",org.robolectric.RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath());}

    private Object get(Object target,String field)throws Exception{Field f=target.getClass().getDeclaredField(field);f.setAccessible(true);return f.get(target);}
    private void set(Object target,String field,Object value)throws Exception{Field f=target.getClass().getDeclaredField(field);f.setAccessible(true);f.set(target,value);}
    private void invoke(Object target,String method)throws Exception{Method m=target.getClass().getDeclaredMethod(method);m.setAccessible(true);m.invoke(target);}
    private void action(QuestActivity a,int action){a.onVrAction(action);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private void stopStartup(QuestActivity a)throws Exception{((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);set(a,"notice","");}
    private JSONObject create(NativeInstances instances,QuestVersionManifest manifest,String name,String version)throws Exception{JSONObject p=QuestVRCompatibilityResolver.select(NativeInstances.create(name,version,1536),manifest.profile(version),"MANUAL");instances.add(p);return p;}
    private void capture(QuestActivity a,String name)throws Exception{invoke(a,"draw");Bitmap panel=(Bitmap)get(a,"panelBitmap"),image=Bitmap.createBitmap(1280,760,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(image);c.drawColor(DesignTokens.BACK);c.drawBitmap(panel,0,0,null);Paint p=new Paint(3);p.setColor(DesignTokens.MUTED);p.setTextSize(16);c.drawText("ACTUAL QUEST CANVAS · CONTROLLED INSTANCE DATA · NO HEADSET / GAME",50,746,p);File file=new File(System.getProperty("spudzware.evidence.dir"),name);file.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(file)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}image.recycle();if(name.equals("quest-home-current-canvas.png")){try(FileOutputStream out=new FileOutputStream(new File(file.getParentFile(),"quest-home-current-panel.png"))){assertTrue(panel.compress(Bitmap.CompressFormat.PNG,100,out));}}}
    @Test public void homeShowsSelectedInstanceAndLargePlayThenActualInstancesRoute()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();assertFalse((Boolean)get(a,"startupVisible"));stopStartup(a);NativeInstances instances=(NativeInstances)get(a,"instances");QuestVersionManifest manifest=QuestVersionManifest.load(a);JSONObject one=create(instances,manifest,"SPUDZ VR","1.21.10");JSONArray mods=one.getJSONArray("mods");for(int i=0;i<12;i++)mods.put(new JSONObject().put("projectId","fixture"+i).put("name","Fixture mod "+i));instances.replace(one.getString("id"),one);instances.select(one.getString("id"));create(instances,manifest,"Vanilla VR","1.21.8");assertEquals(12,QuestReadiness.modCount(instances.selected("")));capture(a,"quest-home-current-canvas.png");
            @SuppressWarnings("unchecked")ArrayList<Integer> buttons=(ArrayList<Integer>)get(a,"buttons");int play=buttons.indexOf(1);assertTrue(play>=0);assertTrue(buttons.get(play+3)>=1000);assertTrue(buttons.get(play+4)>=80);assertTrue(buttons.contains(4));assertTrue(buttons.contains(75));
            action(a,4);assertEquals("Instances",get(a,"page"));capture(a,"quest-instances-current-canvas.png");action(a,101);assertEquals("Home",get(a,"page"));assertEquals("1.21.8",new NativeInstances(a).selected("").getString("minecraftVersion"));capture(a,"quest-home-second-instance-canvas.png");
        }
    }
    @Test public void differentVersionsAndModsWorldsComfortRemainIsolatedAndSelectionPersists()throws Exception{
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).create()){
            Activity a=controller.get();NativeInstances instances=new NativeInstances(a);QuestVersionManifest manifest=QuestVersionManifest.load(a);JSONObject one=create(instances,manifest,"One","1.21.10"),two=create(instances,manifest,"Two","1.21.8");one.getJSONArray("mods").put(new JSONObject().put("projectId","one-only"));one.getJSONObject("vr").put("turn","Smooth");instances.replace(one.getString("id"),one);instances.select(two.getString("id"));File game=instances.gameDirectory(one.getString("id"));game.mkdirs();Files.write(new File(game,"world.keep").toPath(),"KEEP".getBytes(java.nio.charset.StandardCharsets.UTF_8));NativeInstances reopened=new NativeInstances(a);assertEquals(two.getString("id"),reopened.selected(one.getString("id")).getString("id"));assertNotEquals(reopened.gameDirectory(one.getString("id")),reopened.gameDirectory(two.getString("id")));assertEquals(0,reopened.get(two.getString("id")).getJSONArray("mods").length());assertEquals("Smooth",reopened.get(one.getString("id")).getJSONObject("vr").getString("turn"));assertEquals("KEEP",new String(Files.readAllBytes(new File(game,"world.keep").toPath()),java.nio.charset.StandardCharsets.UTF_8));assertEquals(2,reopened.read().length());
        }
    }
    @Test public void manualVersionRouteAndUnsupportedVersionCannotReplaceCurrentInstance()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();stopStartup(a);NativeInstances instances=(NativeInstances)get(a,"instances");QuestVersionManifest manifest=QuestVersionManifest.load(a);JSONObject one=create(instances,manifest,"Manual VR","1.21.10");instances.select(one.getString("id"));JSONArray official=new JSONArray().put(new JSONObject().put("id","99.9")).put(new JSONObject().put("id","1.21.10")).put(new JSONObject().put("id","1.21.8"));set(a,"versions",official);set(a,"vrChoices",manifest.choices(official));set(a,"page","VR Versions");set(a,"versionSource","SYNTHETIC NEW RELEASE · TEST ONLY");capture(a,"quest-versions-current-canvas.png");action(a,3002);assertEquals(one.getString("id"),instances.selected("").getString("id"));assertTrue(((String)get(a,"notice")).contains("pending"));action(a,3001);assertEquals("1.21.8",instances.selected("").getString("minecraftVersion"));assertEquals("MANUAL",new NativeInstances(a).selected("").getString("versionMode"));assertEquals("1.21.10",instances.get(one.getString("id")).getString("minecraftVersion"));
        }
    }
    @Test public void creationPagesAndPerInstanceVrSettingsUseCurrentControllerDispatch()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();stopStartup(a);action(a,20);assertEquals("New Instance",get(a,"page"));assertEquals(0,get(a,"createStep"));capture(a,"quest-create-name-canvas.png");action(a,79);assertEquals("Instance Name",get(a,"page"));action(a,80);action(a,1700);action(a,82);assertEquals("New Instance",get(a,"page"));set(a,"draftName","Controller created");set(a,"draftVersion","1.21.10");set(a,"createStep",2);capture(a,"quest-create-loader-canvas.png");action(a,85);action(a,78);assertEquals(3,get(a,"createStep"));action(a,78);assertEquals(4,get(a,"createStep"));action(a,83);assertFalse((Boolean)get(a,"draftRecommended"));action(a,78);NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject chosen=instances.selected("");assertEquals("Controller created",chosen.getString("name"));assertFalse(chosen.getBoolean("recommendedMods"));assertEquals("fabric",chosen.getString("loader"));action(a,304);assertEquals("Smooth",instances.selected("").getJSONObject("vr").getString("turn"));capture(a,"quest-create-complete-home-canvas.png");
        }
    }
    @Test public void productionManifestHasNoFictitiousVerifiedRuntimeAndPlayRequiresAccount()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();stopStartup(a);QuestVersionManifest manifest=QuestVersionManifest.load(a);assertNull(QuestVRCompatibilityResolver.latest(new JSONArray().put(new JSONObject().put("id","1.21.10")),manifest,null));NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject one=create(instances,manifest,"Needs validation","1.21.10");instances.select(one.getString("id"));action(a,75);assertEquals("Ready Details",get(a,"page"));capture(a,"quest-readiness-current-canvas.png");assertNotNull(get(a,"gameCheck"));assertEquals(8,((QuestMinecraftRuntime.Check)get(a,"gameCheck")).stages.size());for(int i=0;i<5;i++){a.onVrScroll(1);Shadows.shadowOf(Looper.getMainLooper()).idle();}capture(a,"quest-readiness-components-current-canvas.png");action(a,1);assertEquals("Microsoft",get(a,"page"));assertFalse(((MicrosoftAuth)get(a,"auth")).snapshot().ready());
        }
    }
    @Test public void preparationWithoutOwnershipNeverDownloadsOrCreatesRuntime()throws Exception{
        try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).create()){
            Activity a=controller.get();NativeInstances instances=new NativeInstances(a);JSONObject p=create(instances,QuestVersionManifest.load(a),"Ownership required","1.21.10");try(QuestMinecraftRuntime runtime=new QuestMinecraftRuntime(instances)){assertThrows(Exception.class,()->runtime.prepare(p,new JSONObject().put("id","1.21.10"),false,v->{}));assertFalse(new File(instances.directory(p.getString("id")),"runtime").exists());QuestMinecraftRuntime.Check check=runtime.inspect(p,false,false,true,a.getFilesDir());assertFalse(check.ready());assertFalse(check.passed.contains("Quest VR"));}
        }
    }
    @Test public void questModAndPackCardsRenderActualCachedProviderArtwork()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();stopStartup(a);NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject selected=create(instances,QuestVersionManifest.load(a),"Artwork instance","1.21.10");instances.select(selected.getString("id"));ContentArtwork artwork=(ContentArtwork)get(a,"artwork");
            for(String kind:new String[]{"mod","pack"}){boolean pack=kind.equals("pack");File fixture=new File(System.getProperty("spudzware.fixture.dir"),kind+"-search.json");JSONObject hit=new JSONObject(new String(Files.readAllBytes(fixture.toPath()),java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("hits").getJSONObject(0);String url=ContentArtwork.image(hit,pack);assertFalse(url.isEmpty());StringBuilder hash=new StringBuilder();for(byte b:java.security.MessageDigest.getInstance("SHA-256").digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8)))hash.append(String.format(Locale.ROOT,"%02x",b&255));File cache=new File(a.getFilesDir(),"content-artwork-v2");cache.mkdirs();Files.copy(new File(System.getProperty("spudzware.fixture.dir"),kind+"-artwork.image").toPath(),new File(cache,hash+".image").toPath(),StandardCopyOption.REPLACE_EXISTING);java.util.concurrent.atomic.AtomicReference<Bitmap> image=new java.util.concurrent.atomic.AtomicReference<>();artwork.request(hit,pack,image::set);long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);while(image.get()==null&&System.nanoTime()<deadline){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertNotNull(image.get());set(a,"page",pack?"Modpacks":"Mod Manager");set(a,"results",new JSONArray().put(hit));capture(a,"quest-"+kind+"-artwork-current-canvas.png");}
        }
    }
}
