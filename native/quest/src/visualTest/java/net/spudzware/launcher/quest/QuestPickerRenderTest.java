package net.spudzware.launcher.quest;

import android.graphics.*;
import android.os.Looper;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.QuestRuntimeHost;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Real production Canvas/actions with controlled data. No physical headset or Minecraft claim. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34)
public final class QuestPickerRenderTest {
    private static java.net.ProxySelector originalProxy;
    @org.junit.AfterClass public static void restoreNetworkProxy(){java.net.ProxySelector.setDefault(originalProxy);}

    @org.junit.BeforeClass public static void offlineChecks(){originalProxy=java.net.ProxySelector.getDefault();java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public java.util.List<java.net.Proxy> select(java.net.URI uri){String h=uri.getHost();if(h!=null&&(h.equals("localhost")||h.equals("127.0.0.1")||h.equals("::1")))return java.util.Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline fixture prohibits external network requests.");}public void connectFailed(java.net.URI uri,java.net.SocketAddress address,java.io.IOException problem){}});}

    @org.junit.Before public void runtimeFixtureDirectory(){org.robolectric.RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir",org.robolectric.RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath());}

    private Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    private void action(QuestActivity a,int code)throws Exception{a.onVrAction(code);Shadows.shadowOf(Looper.getMainLooper()).idle();long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while((Boolean)get(a,"busy")&&System.nanoTime()<end){Thread.sleep(10);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertFalse("bounded UI operation",(Boolean)get(a,"busy"));}
    @SuppressWarnings("unchecked") private boolean enabled(QuestActivity a,int code)throws Exception{ArrayList<Integer> b=(ArrayList<Integer>)get(a,"buttons");for(int i=0;i<b.size();i+=5)if(b.get(i)==code)return true;return false;}
    private void initialize(QuestActivity a)throws Exception{
        ((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);
        JSONArray rows=new JSONArray();String[] names={"99.9","1.21.10","1.21.8"};for(int i=0;i<names.length;i++)rows.put(new JSONObject().put("id",names[i]).put("type","release").put("url","https://piston-meta.mojang.com/TEST-ONLY.json").put("releaseTime","2026-10-0"+(9-i)+"T00:00:00Z"));
        JSONObject fixture=new JSONObject().put("latest",new JSONObject().put("release","99.9").put("snapshot","99.9")).put("versions",rows);new PublicMetadataCache(new File(a.getFilesDir(),"public-metadata-cache")).write(ProductionConfig.MINECRAFT_MANIFEST,fixture.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8),System.currentTimeMillis());
    }
    private JSONObject selected(QuestActivity a)throws Exception{return ((NativeInstances)get(a,"instances")).selected("");}
    private JSONObject create(QuestActivity a,String mc,String loader)throws Exception{
        NativeInstances model=(NativeInstances)get(a,"instances");JSONObject p=NativeInstances.create("My VR world",mc,1536).put("loader",loader).put("loaderMode","MANUAL");JSONObject recipe=QuestVersionManifest.load(a).profile(mc,loader);if(recipe!=null)p=QuestVRCompatibilityResolver.select(p,recipe,"MANUAL");model.add(p);model.select(p.getString("id"));return p;
    }
    private void capture(QuestActivity a,String name)throws Exception{Method m=a.getClass().getDeclaredMethod("draw");m.setAccessible(true);m.invoke(a);Bitmap panel=(Bitmap)get(a,"panelBitmap"),image=Bitmap.createBitmap(1280,760,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(image);c.drawColor(DesignTokens.BACK);c.drawBitmap(panel,0,0,null);Paint p=new Paint(3);p.setColor(DesignTokens.MUTED);p.setTextSize(16);c.drawText("PRODUCTION QUEST CANVAS · CONTROLLED TEST DATA · NO HEADSET / GAME",50,746,p);File out=new File(System.getProperty("spudzware.evidence.dir"),name);out.getParentFile().mkdirs();try(FileOutputStream stream=new FileOutputStream(out)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,stream));}image.recycle();}
    @Test public void homeExposesBothPickersAndVersionPickerKeepsPendingReleaseVisible()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);create(a,"1.21.10","fabric");capture(a,"quest-home-4009.png");assertTrue(enabled(a,72));assertTrue(enabled(a,84));assertTrue(enabled(a,1));action(a,72);assertEquals("VR Versions",get(a,"page"));JSONArray choices=(JSONArray)get(a,"vrChoices");assertEquals("1.21.10",choices.getJSONObject(0).getString("minecraftVersion"));assertEquals("99.9",choices.getJSONObject(2).getString("minecraftVersion"));assertFalse(enabled(a,3002));assertFalse(enabled(a,73));capture(a,"quest-version-picker-4009.png");}
    }
    @Test public void loaderPickerClearlyDisablesUnsupportedChoicesAndPersistsExplicitChoice()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);JSONObject original=create(a,"1.21.10","fabric");action(a,84);assertEquals("Loader Picker",get(a,"page"));assertEquals(5,((JSONArray)get(a,"loaderChoices")).length());assertTrue(enabled(a,5000));for(int i=1;i<5;i++)assertFalse(enabled(a,5000+i));capture(a,"quest-loader-picker-4009.png");action(a,5002);assertEquals(original.getString("id"),selected(a).getString("id"));action(a,5000);assertEquals("MANUAL",new NativeInstances(a).selected("").getString("loaderMode"));assertEquals("fabric",selected(a).getString("loader"));}
    }
    @Test public void incompatibleCurrentLoaderRequiresExplicitConfirmationAndPreservesOldInstance()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);JSONObject original=create(a,"1.21.8","neoforge");original.getJSONArray("mods").put(new JSONObject().put("projectId","old-only"));NativeInstances model=(NativeInstances)get(a,"instances");model.replace(original.getString("id"),original);action(a,72);action(a,3000);assertEquals("Loader Change Required",get(a,"page"));assertEquals("neoforge",selected(a).getString("loader"));capture(a,"quest-loader-change-required-4009.png");action(a,84);action(a,5000);assertEquals("fabric",selected(a).getString("loader"));assertEquals("1.21.10",selected(a).getString("minecraftVersion"));assertNotEquals(original.getString("id"),selected(a).getString("id"));assertEquals(1,model.get(original.getString("id")).getJSONArray("mods").length());assertEquals(0,selected(a).getJSONArray("mods").length());assertEquals("MANUAL",selected(a).getString("versionMode"));}
    }
    @Test public void createRequiresAnExplicitLoaderDecision()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);action(a,20);set(a,"draftVersion","1.21.8");set(a,"createStep",2);action(a,78);assertEquals(2,get(a,"createStep"));assertTrue(((String)get(a,"notice")).contains("Choose a loader"));capture(a,"quest-create-loader-choice-4009.png");action(a,84);assertEquals("Loader Picker",get(a,"page"));action(a,5000);action(a,78);assertEquals(3,get(a,"createStep"));action(a,78);action(a,78);assertEquals("fabric",selected(a).getString("loader"));assertEquals("MANUAL",selected(a).getString("loaderMode"));}
    }
    @Test public void fallbackIsGlobalAndRetainsFullRecipeAcrossReopening()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);create(a,"99.9","neoforge");JSONObject fixture=QuestVersionManifest.load(a).profile("1.21.8");fixture.put("status","VERIFIED").put("complete",true).put("validation",new JSONObject().put("headsetPassed",true).put("evidence","SYNTHETIC TEST ONLY"));QuestProfileStore store=(QuestProfileStore)get(a,"profileStore");store.remember(fixture);JSONObject retained=new QuestProfileStore(a,new NativeInstances(a)).latest(new JSONArray(),QuestVersionManifest.load(a));assertEquals(fixture.getJSONObject("questVivecraft").getString("checksum"),retained.getJSONObject("questVivecraft").getString("checksum"));set(a,"pendingVersion","99.9");set(a,"page","Version Pending");capture(a,"quest-pending-fallback-policy-4009.png");assertTrue(enabled(a,87));action(a,87);assertEquals("1.21.8",selected(a).getString("minecraftVersion"));assertEquals("AUTO",selected(a).getString("versionMode"));assertEquals("AUTO",selected(a).getString("loaderMode"));assertEquals(2,new NativeInstances(a).read().length());}
    }
    @Test public void pendingCombinationCannotExposePlayOrInventVerifiedFallback()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);create(a,"99.9","neoforge");capture(a,"quest-pending-instance-home-4009.png");assertFalse(enabled(a,1));assertNull(((QuestProfileStore)get(a,"profileStore")).latest(new JSONArray(),QuestVersionManifest.load(a)));action(a,72);action(a,3002);assertEquals("Version Pending",get(a,"page"));assertFalse(enabled(a,87));capture(a,"quest-pending-no-fallback-4009.png");assertEquals("99.9",selected(a).getString("minecraftVersion"));}
    }
    @Test public void corruptGlobalCacheDoesNotHideAnInstancesCompleteVerifiedRecipe()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);JSONObject original=create(a,"1.21.8","fabric"),fixture=QuestVersionManifest.load(a).profile("1.21.8");fixture.put("status","VERIFIED").put("complete",true).put("validation",new JSONObject().put("headsetPassed",true).put("evidence","SYNTHETIC TEST ONLY"));original.put("knownGoodStack",fixture);NativeInstances model=(NativeInstances)get(a,"instances");model.replace(original.getString("id"),original);File cache=new File(a.getFilesDir(),"quest-known-good-profiles.json");java.nio.file.Files.write(cache.toPath(),"BROKEN TEST CACHE".getBytes(java.nio.charset.StandardCharsets.UTF_8));JSONObject fallback=new QuestProfileStore(a,model).latest(new JSONArray(),QuestVersionManifest.load(a));assertEquals("1.21.8",fallback.getString("minecraftVersion"));assertEquals(fixture.getJSONObject("javaRuntime").getJSONObject("artifact").getString("checksum"),fallback.getJSONObject("javaRuntime").getJSONObject("artifact").getString("checksum"));assertEquals("BROKEN TEST CACHE",new String(java.nio.file.Files.readAllBytes(cache.toPath()),java.nio.charset.StandardCharsets.UTF_8));action(a,87);assertEquals("Home",get(a,"page"));assertEquals("AUTO",model.selected("").getString("versionMode"));assertEquals("BROKEN TEST CACHE",new String(java.nio.file.Files.readAllBytes(cache.toPath()),java.nio.charset.StandardCharsets.UTF_8));}
    }
    @Test public void uninstalledHomeHasInstallAndBusyHomeHasOnlyCancel()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);JSONObject p=create(a,"1.21.8","fabric");net.spudzware.nativecore.runtime.SpudzwareMinecraftRuntime runtime=(net.spudzware.nativecore.runtime.SpudzwareMinecraftRuntime)get(a,"gameRuntime");assertEquals("INSTALL",runtime.action(p));assertNull(runtime.installed(p));capture(a,"quest-home-install-4011.png");assertTrue(enabled(a,1));set(a,"busy",true);set(a,"workLabel","Minecraft assets · 43 / 100 · 43%");capture(a,"quest-home-install-progress-4011.png");assertTrue(enabled(a,999));assertFalse(enabled(a,1));action(a,999);assertEquals("INSTALL",runtime.action(p));}
    }
    @Test public void runtimeManagerAndDestructiveChoiceStaySpatialAndBackPreservesWorlds()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);JSONObject p=create(a,"1.21.8","fabric");File world=new File(new NativeInstances(a).gameDirectory(p.getString("id")),"saves/a/level.dat");world.getParentFile().mkdirs();java.nio.file.Files.write(world.toPath(),"USER WORLD".getBytes());action(a,94);assertEquals("Runtime Manager",get(a,"page"));capture(a,"quest-runtime-manager-4011.png");for(int id:new int[]{5600,5601,5602,5604})assertTrue(enabled(a,id));action(a,5604);action(a,5606);assertEquals("Confirm Removal",get(a,"page"));capture(a,"quest-entire-instance-confirm-4011.png");action(a,0);assertEquals("Uninstall Instance",get(a,"page"));assertTrue(world.isFile());assertEquals(p.getString("id"),selected(a).getString("id"));}
    }
    @Test @Config(sdk=29) public void packInstallAutomaticallyUsesManifestRequirementsInASeparateInstance()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity activity=c.get();initialize(activity);
            ((QuestRuntimeOwnership)get(activity,"gameOwner")).rejected();
            JSONObject original=create(activity,"1.21.8","neoforge");
            NativeInstances store=(NativeInstances)get(activity,"instances");
            File world=new File(store.gameDirectory(original.getString("id")),"saves/a/level.dat");
            world.getParentFile().mkdirs();java.nio.file.Files.write(world.toPath(),new byte[]{42});
            JSONObject plan=new JSONObject().put("instanceId",original.getString("id")).put("minecraftVersion","1.21.8")
                .put("loader","neoforge").put("pack",true).put("quest",true)
                .put("existingPackInstances",new JSONArray().put(new JSONObject().put("id",original.getString("id"))))
                .put("files",new JSONArray().put(new JSONObject().put("name","Test pack").put("version","1")
                    .put("projectId","PackExample").put("versionId","Newest").put("pack",true).put("sha512","a".repeat(128))))
                .put("packRequirements",new JSONObject().put("minecraftVersion","1.21.10")
                    .put("loader","fabric").put("loaderVersion","0.19.5"));
            java.util.concurrent.atomic.AtomicReference<JSONObject> started=new java.util.concurrent.atomic.AtomicReference<>();
            ((NativeCatalog)get(activity,"catalog")).close();
            set(activity,"catalog",new NativeCatalog(activity,store){
                @Override public synchronized JSONObject installPackRuntime(JSONObject confirmed,boolean owned,
                    net.spudzware.nativecore.runtime.RuntimeFiles.Progress progress)throws Exception {
                    started.set(new JSONObject(confirmed.toString()));
                    JSONObject target=store.get(confirmed.getString("instanceId")).put("modpackInstallState","READY");
                    store.replace(target.getString("id"),target);
                    return target;
                }
            });
            set(activity,"review",plan);set(activity,"page","Review Downloads");
            capture(activity,"quest-pack-auto-review-4121.png");
            assertTrue(enabled(activity,48));assertTrue(enabled(activity,5623));
            assertFalse("launcher owns input during this review",QuestRuntimeHost.blocksHome());
            action(activity,48);
            assertEquals(String.valueOf(get(activity,"notice")),"Home",get(activity,"page"));
            assertNotNull(started.get());
            assertTrue(started.get().getBoolean("acceptExperimentalVr"));
            assertEquals("1.21.10",started.get().getString("minecraftVersion"));
            assertEquals("fabric",started.get().getString("loader"));
            assertEquals("0.19.5",started.get().getString("loaderVersion"));
            assertEquals(started.get().getString("instanceId"),selected(activity).getString("id"));
            assertNotEquals(original.getString("id"),selected(activity).getString("id"));
            assertEquals("neoforge",store.get(original.getString("id")).getString("loader"));
            assertArrayEquals(new byte[]{42},java.nio.file.Files.readAllBytes(world.toPath()));
        }
    }
    @Test public void knownIncompatibleReviewDisablesInstallationAndQualityCyclesKeepMusicPreference()throws Exception{
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){QuestActivity a=c.get();initialize(a);create(a,"1.21.8","fabric");set(a,"review",new JSONObject().put("files",new JSONArray().put(new JSONObject().put("name","Server-only test").put("version","1").put("clientSide","unsupported"))));set(a,"page","Review Downloads");capture(a,"quest-known-incompatible-4011.png");assertFalse(enabled(a,48));action(a,48);assertFalse((Boolean)get(a,"busy"));android.content.SharedPreferences prefs=(android.content.SharedPreferences)get(a,"comfort");prefs.edit().putBoolean("music",false).putInt("graphics",0).apply();action(a,308);assertEquals(1,prefs.getInt("graphics",-1));action(a,308);assertEquals(2,prefs.getInt("graphics",-1));action(a,308);assertEquals(0,prefs.getInt("graphics",-1));assertFalse(prefs.getBoolean("music",true));}
    }


    @Test @Config(sdk=29) public void packPerformanceReviewUsesControllerPageAndPreservesSelection()throws Exception {
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity activity=controller.get();initialize(activity);
            ((QuestRuntimeOwnership)get(activity,"gameOwner")).rejected();
            JSONObject selected=create(activity,"1.21.8","fabric");
            JSONArray content=new JSONArray().put(new JSONObject().put("path","mods/iris-fixture.jar").put("fileSize",5_000_000));
            JSONObject requirements=new JSONObject().put("minecraftVersion","1.21.8").put("loader","fabric").put("loaderVersion","0.19.5").put("files",content);
            JSONObject review=new JSONObject().put("pack",true).put("quest",true).put("packRequirements",requirements).put("files",new JSONArray().put(new JSONObject().put("name","Fixture pack").put("version","1").put("size",1000).put("pack",true)));
            set(activity,"review",review);set(activity,"page","Review Downloads");capture(activity,"cross115-quest-pack-review.png");
            assertTrue(enabled(activity,6400));action(activity,6400);assertEquals("Pack Performance",get(activity,"page"));capture(activity,"cross115-quest-pack-performance.png");
            assertTrue(enabled(activity,6401));assertEquals(selected.getString("id"),selected(activity).getString("id"));
            action(activity,6401);assertEquals("Review Downloads",get(activity,"page"));
        }
    }
}
