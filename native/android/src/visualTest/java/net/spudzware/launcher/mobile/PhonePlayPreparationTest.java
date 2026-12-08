package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.content.Intent;
import android.os.Looper;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Actual phone Play entry/dialog/worker/Activity routing; no JVM, network or user data. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhonePlayPreparationTest {
    private ActivityController<Activity> controller;private Activity activity;private RuntimeScreen screen;
    private NativeInstances instances;private NativeCatalog catalog;private JSONObject instance;
    private final AtomicReference<JSONObject> selected=new AtomicReference<>();
    private FakeRuntime runtime;private byte[] metadataBefore;
    private static class FakeRuntime extends SpudzwareMinecraftRuntime {
        volatile int preparationCalls,verificationCalls;volatile boolean reject,block,completed;
        final CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        FakeRuntime(Activity a,NativeInstances instances)throws Exception {
            super(a,instances,false,new RuntimeDevice("arm64-v8a",34,0x30002,8192),RuntimeManifest.load(a),new File(a.getCacheDir(),"native-fixture"));
        }
        @Override public InstanceInstallState state(JSONObject i){return InstanceInstallState.INSTALLED;}
        @Override public JSONObject progressSnapshot(JSONObject i){return null;}
        @Override public JSONObject verifyLocal(JSONObject i,RuntimeFiles.Progress p){verificationCalls++;return new JSONObject();}
        @Override public JSONObject prepareForLaunch(JSONObject i,boolean owned,LaunchMetadata metadata,RuntimeFiles.Progress p)throws Exception {
            assertTrue("Ownership must remain required",owned);preparationCalls++;entered.countDown();
            if(block&&!release.await(8,TimeUnit.SECONDS))throw new IOException("Fixture preparation timed out");
            if(reject)throw new IOException("Fixture bridge refresh refused");
            completed=true;return new JSONObject().put("phoneSdlJavaBridge","verified-fixture");
        }
    }
    @Before public void setup()throws Exception {
        controller=Robolectric.buildActivity(Activity.class).setup().visible();activity=controller.get();
        activity.getApplicationInfo().nativeLibraryDir=new File(activity.getCacheDir(),"apk-native-fixture").getAbsolutePath();
        instances=new NativeInstances(activity);instance=NativeInstances.create("Existing phone game","26.3",1536);instances.add(instance);selected.set(instance);
        metadataBefore=java.nio.file.Files.readAllBytes(new File(activity.getFilesDir(),"native-instances.json").toPath());
        catalog=new NativeCatalog(activity,instances);
        Constructor<?> ctor=MicrosoftAuth.Snapshot.class.getDeclaredConstructors()[0];ctor.setAccessible(true);
        MicrosoftAuth.Snapshot account=(MicrosoftAuth.Snapshot)ctor.newInstance("connected","Verified",null,0L,"FixturePlayer","12345678123412341234123456789abc","complete","",true,true,true,System.currentTimeMillis()+600000L);
        screen=new RuntimeScreen(activity,instances,catalog,()->account,selected::get,()->{});
        runtime=new FakeRuntime(activity,instances);screen.runtime.close();
        Field field=RuntimeScreen.class.getDeclaredField("runtime");field.setAccessible(true);field.set(screen,runtime);
    }
    private void pump(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private void awaitDone()throws Exception {
        long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(screen.isBusy()&&System.nanoTime()<limit){pump();Thread.sleep(10);}pump();assertFalse("Play worker did not finish",screen.isBusy());
    }
    @After public void close()throws Exception {
        if(runtime!=null)runtime.release.countDown();if(screen!=null)screen.close();
        if(metadataBefore!=null)assertArrayEquals("Play must preserve instance metadata",metadataBefore,java.nio.file.Files.readAllBytes(new File(activity.getFilesDir(),"native-instances.json").toPath()));
        if(controller!=null)controller.close();
    }
    @Test public void normalPlayRoutesSameInstanceWithoutDoingLauncherValidation()throws Exception {
        screen.playSelected();pump();assertEquals(0,runtime.preparationCalls);assertEquals(0,runtime.verificationCalls);
        Intent next=Shadows.shadowOf(activity).getNextStartedActivity();assertNotNull(next);
        assertEquals(RuntimeGameActivity.class.getName(),next.getComponent().getClassName());assertEquals(instance.getString("id"),next.getStringExtra("instanceId"));assertFalse(next.getBooleanExtra("quest",true));
        assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }
    @Test public void reopeningAndRedrawingCannotStartValidationOrAnInstaller()throws Exception {
        for(int n=0;n<5;n++){screen.refresh(true);screen.refresh(false);}pump();
        assertEquals(0,runtime.preparationCalls);assertEquals(0,runtime.verificationCalls);assertNull(Shadows.shadowOf(activity).getNextStartedActivity());assertFalse(screen.isBusy());
    }
    @Test public void phoneGameVerifierRunsCoreCheckWithoutInstallJournal()throws Exception {
        SpudzwareMinecraftRuntime game=new SpudzwareMinecraftRuntime(activity,instances,false){
            @Override public JSONObject verify(JSONObject i,RuntimeFiles.Progress p)throws Exception{
                runtime.verificationCalls++;JSONArray cp=new JSONArray();JSONObject manifest=RuntimeManifest.load(activity).data;JSONArray assets=new JSONArray(manifest.getJSONArray("javaAssets").toString());
                JSONArray mappings=manifest.optJSONArray("phoneJavaAssets");if(mappings!=null)for(int n=0;n<mappings.length();n++)assets.put(mappings.getJSONObject(n));
                for(int n=0;n<assets.length();n++)cp.put(new File(cacheDirectory(),"java-assets/"+assets.getJSONObject(n).getString("checksum")+".jar").getAbsolutePath());
                return new JSONObject().put("nativeGeneration","ANDROID_GLFW_LWJGL33").put("classpath",cp);
            }
        };
        try(RuntimeLease instanceLease=RuntimeLease.acquire(instances.directory(instance.getString("id")));RuntimeLease cacheLease=RuntimeLease.acquire(game.cacheDirectory())){
            assertNotNull(game.verifyPhoneLaunch(instance,null));assertEquals(1,runtime.verificationCalls);assertEquals(0,runtime.preparationCalls);
            assertFalse(new File(game.runtimeBase(instance),"install-progress.json").exists());
        }finally{game.close();}
    }
    @Test public void incompleteModpackCannotRouteGame()throws Exception {
        JSONObject pending=new JSONObject(instance.toString()).put("modpackProjectId","fixture").put("modpackInstallState","PENDING");selected.set(pending);
        java.lang.reflect.Method launch=RuntimeScreen.class.getDeclaredMethod("launch");launch.setAccessible(true);launch.invoke(screen);pump();assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
    }
}
