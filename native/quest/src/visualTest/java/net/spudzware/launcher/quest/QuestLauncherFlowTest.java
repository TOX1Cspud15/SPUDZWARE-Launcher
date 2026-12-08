package net.spudzware.launcher.quest;

import android.graphics.*;
import android.os.Looper;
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
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

/** Actual production Canvas, controller actions and AtomicFile persistence. Metadata transport is controlled. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34)
public final class QuestLauncherFlowTest {
    private static java.net.ProxySelector originalProxy;
    @org.junit.AfterClass public static void restoreNetworkProxy(){java.net.ProxySelector.setDefault(originalProxy);}

    @BeforeClass public static void offline(){originalProxy=java.net.ProxySelector.getDefault();java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI u){if(Arrays.asList("localhost","127.0.0.1","::1").contains(u.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Controlled UI test prohibits external requests");}public void connectFailed(java.net.URI u,java.net.SocketAddress a,IOException e){}});}
    @Before public void nativeDirectory(){RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir");}
    private Object get(Object o,String key)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String key,Object value)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);}
    private void call(Object o,String name)throws Exception{Method m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(o);}
    private void action(QuestActivity a,int code){a.onVrAction(code);Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private void ready(QuestActivity a)throws Exception{((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);set(a,"notice","");}
    private void waitWork(QuestActivity a)throws Exception{long end=System.nanoTime()+10_000_000_000L;while((Boolean)get(a,"busy")&&System.nanoTime()<end){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertFalse("Metadata worker finished",(Boolean)get(a,"busy"));}
    private void capture(QuestActivity a,String name)throws Exception{call(a,"draw");File dir=new File(System.getProperty("spudzware.evidence.dir"));dir.mkdirs();try(OutputStream out=new FileOutputStream(new File(dir,name))){assertTrue(((Bitmap)get(a,"panelBitmap")).compress(Bitmap.CompressFormat.PNG,100,out));}}
    private void validTargets(QuestActivity a)throws Exception{
        @SuppressWarnings("unchecked")ArrayList<Integer> rows=(ArrayList<Integer>)get(a,"buttons");
        for(int i=0;i<rows.size();i+=5){assertTrue("Large controller hitbox for "+rows.get(i),rows.get(i+4)>=48);assertTrue(rows.get(i+1)>=0&&rows.get(i+2)>=0&&rows.get(i+1)+rows.get(i+3)<=1280&&rows.get(i+2)+rows.get(i+4)<=720);
            for(int j=i+5;j<rows.size();j+=5){boolean overlap=rows.get(i+1)<rows.get(j+1)+rows.get(j+3)&&rows.get(j+1)<rows.get(i+1)+rows.get(i+3)&&rows.get(i+2)<rows.get(j+2)+rows.get(j+4)&&rows.get(j+2)<rows.get(i+2)+rows.get(i+4);assertFalse("No overlapping controller targets "+rows.get(i)+" / "+rows.get(j),overlap);}}
    }
    private static final class Catalog extends NativeCatalog {
        private final QuestVersionManifest manifest;
        Catalog(QuestActivity a,NativeInstances model)throws Exception{super(a,model);manifest=QuestVersionManifest.load(a);}
        @Override public JSONArray loaderAvailability(String mc)throws Exception{return manifest.loaders(mc);}
        @Override public JSONObject questRuntimeRecipe(String mc,String loader,String version)throws Exception{JSONObject p=manifest.profile(mc,loader);if(p==null)throw new IOException("No known compatible recipe in controlled metadata");if(!version.isEmpty()&&!version.equals(p.optString("loaderVersion")))throw new IOException("Unknown compatible loader version");return p;}
    }
    @Test public void eachLoaderClickNextAndApplyUpdateTheSameInstanceAndNeverStartInstallation()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();ready(a);NativeInstances model=(NativeInstances)get(a,"instances");QuestVersionManifest manifest=QuestVersionManifest.load(a);
            JSONObject original=NativeInstances.create("SPUDZ SMP","1.21.11",2048).put("loader","fabric").put("loaderVersion","0.19.5");model.add(original);model.select(original.getString("id"));set(a,"catalog",new Catalog(a,model));
            File world=new File(model.gameDirectory(original.getString("id")),"saves/keep/level.dat");world.getParentFile().mkdirs();Files.write(world.toPath(),"USER WORLD".getBytes());
            for(String type:ContentPolicy.LOADERS){String mc=type.equals("forge")?"1.20.1":type.equals("neoforge")?"1.21.1":"1.21.11";
                JSONObject current=model.selected("");set(a,"configurationOriginal",new JSONObject(current.toString()));set(a,"loaderOrigin","Home");set(a,"loaderVersion",mc);set(a,"loaderChoices",manifest.loaders(mc));set(a,"page","Loader Picker");
                JSONArray options=(JSONArray)get(a,"loaderChoices");int at=-1;for(int i=0;i<options.length();i++)if(type.equals(options.getJSONObject(i).optString("type")))at=i;assertTrue(at>=0);
                action(a,5000+at);waitWork(a);assertEquals(type,get(a,"loaderSelection"));assertEquals(type,((JSONObject)get(a,"loaderCandidateProfile")).getString("loaderType"));
                assertEquals(current.optString("loader"),model.selected("").optString("loader"));validTargets(a);if(type.equals("quilt"))capture(a,"quest-loader-selected.png");
                action(a,5200);assertEquals("Runtime Summary",get(a,"page"));if(type.equals("quilt"))capture(a,"quest-apply-review.png");
                action(a,5201);assertEquals("Home",get(a,"page"));JSONObject saved=new NativeInstances(a).selected("");assertEquals(original.getString("id"),saved.getString("id"));assertEquals(type,saved.getString("loader"));assertEquals(mc,saved.getString("minecraftVersion"));assertEquals(1,model.read().length());assertFalse((Boolean)get(a,"busy"));
                assertFalse(new File(model.directory(original.getString("id")),"runtime4010/install-state.json").exists());assertEquals("USER WORLD",new String(Files.readAllBytes(world.toPath())));validTargets(a);
            }
            capture(a,"quest-home-current.png");
        }
    }
    @Test public void selectorSwitchesEverySummaryAndSelectionSurvivesAnActivityRestart()throws Exception{
        String selectedId;
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();ready(a);NativeInstances model=(NativeInstances)get(a,"instances");QuestVersionManifest manifest=QuestVersionManifest.load(a);JSONObject one=QuestVRCompatibilityResolver.select(NativeInstances.create("SPUDZ SMP","1.21.11",2048).put("loader","fabric").put("loaderVersion","0.19.5"),manifest.profile("1.21.11","fabric"),"MANUAL"),two=QuestVRCompatibilityResolver.select(NativeInstances.create("Quest VR","1.21.1",2048).put("loader","neoforge").put("loaderVersion","21.1.259"),manifest.profile("1.21.1","neoforge"),"MANUAL");model.add(one);model.add(two);model.select(one.getString("id"));
            capture(a,"quest-home-install.png");validTargets(a);action(a,4);assertEquals("Instances",get(a,"page"));capture(a,"quest-instance-selector.png");validTargets(a);action(a,101);selectedId=two.getString("id");assertEquals(selectedId,model.selected("").getString("id"));assertEquals("neoforge",get(a,"filterLoader"));assertNull(get(a,"review"));assertNull(get(a,"loaderCandidateProfile"));assertEquals(0,((JSONArray)get(a,"results")).length());capture(a,"quest-home-second.png");
        }
        try(ActivityController<QuestActivity> restarted=Robolectric.buildActivity(QuestActivity.class).create()){ready(restarted.get());assertEquals(selectedId,new NativeInstances(restarted.get()).selected("").getString("id"));}
    }
    @Test public void applyingAnOldReviewAfterSwitchingInstancesIsRejectedWithoutChangingEither()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();ready(a);NativeInstances model=(NativeInstances)get(a,"instances");JSONObject one=NativeInstances.create("One","1.21.11",2048),two=NativeInstances.create("Two","1.20.1",2048);model.add(one);model.add(two);model.select(one.getString("id"));JSONObject draft=InstanceConfiguration.draft(one,"1.21.11","fabric","0.19.5",QuestVersionManifest.load(a).profile("1.21.11","fabric"),21);model.select(two.getString("id"));assertThrows(IOException.class,()->InstanceConfiguration.apply(model,one,draft));assertEquals("vanilla",model.get(one.getString("id")).getString("loader"));assertEquals(two.getString("id"),model.selected("").getString("id"));
        }
    }
    @Test public void creationUsesTheControllerWizardAndConfirmedLoaderBeforePersistingTheNewInstance()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();ready(a);NativeInstances model=(NativeInstances)get(a,"instances");set(a,"catalog",new Catalog(a,model));
            action(a,20);set(a,"draftName","New Quest World");action(a,78);waitWork(a);JSONArray choices=(JSONArray)get(a,"vrChoices");int version=-1;for(int i=0;i<choices.length();i++)if(choices.getJSONObject(i).optString("minecraftVersion").equals("1.21.11"))version=i;assertTrue(version>=0);action(a,3000+version);assertEquals(2,get(a,"createStep"));action(a,84);waitWork(a);
            JSONArray loaders=(JSONArray)get(a,"loaderChoices");int quilt=-1;for(int i=0;i<loaders.length();i++)if(loaders.getJSONObject(i).optString("type").equals("quilt"))quilt=i;action(a,5000+quilt);waitWork(a);action(a,5200);assertEquals(0,model.read().length());action(a,5201);assertEquals("New Instance",get(a,"page"));assertEquals(0,model.read().length());action(a,78);action(a,78);action(a,78);
            JSONObject saved=new NativeInstances(a).selected("");assertNotNull(saved);assertEquals("New Quest World",saved.getString("name"));assertEquals("1.21.11",saved.getString("minecraftVersion"));assertEquals("quilt",saved.getString("loader"));assertEquals("0.30.1",saved.getString("loaderVersion"));assertFalse(new File(model.directory(saved.getString("id")),"runtime4010/install-state.json").exists());capture(a,"quest-created-instance.png");
        }
    }
    @Test public void installationChecklistPausedAndFailureDetailsRenderFromThePersistedJournal()throws Exception{
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();ready(a);NativeInstances model=(NativeInstances)get(a,"instances");QuestVersionManifest manifest=QuestVersionManifest.load(a);JSONObject p=QuestVRCompatibilityResolver.select(NativeInstances.create("SPUDZ SMP","1.21.11",2048).put("loader","fabric"),manifest.profile("1.21.11","fabric"),"MANUAL");model.add(p);model.select(p.getString("id"));SpudzwareMinecraftRuntime runtime=(SpudzwareMinecraftRuntime)get(a,"gameRuntime");assertNotNull(runtime);
            File base=runtime.runtimeBase(p);InstallProgress journal=new InstallProgress(new File(base,"install-progress.json"),p,true,"CONTROLLED-JOURNAL-ONLY");
            for(String stage:new String[]{"Preparation verified","Java runtime verified","Native libraries verified","Minecraft client verified","Minecraft libraries verified","Minecraft assets verified","Loader verified","Quest VR component verified"})journal.update(stage,1,1);
            journal.update("Verifying mobile renderer",2,4);set(a,"page","Installation");set(a,"busy",true);capture(a,"quest-install-progress.png");validTargets(a);assertEquals(8,runtime.progressSnapshot(p).getInt("completedSteps"));
            journal.failed(new InterruptedIOException("Controlled pause"));RuntimeFiles.write(new File(base,"install-state.json"),new JSONObject().put("resumable",true).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(p)));set(a,"busy",false);capture(a,"quest-install-paused.png");validTargets(a);
            journal.failed(new IOException("Controlled renderer integrity failure"));capture(a,"quest-install-failed.png");action(a,5212);assertEquals("Install Details",get(a,"page"));capture(a,"quest-install-details.png");
        }
    }

}
