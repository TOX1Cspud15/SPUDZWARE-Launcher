package net.spudzware.launcher.quest;

import android.os.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSystemClock;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29)
public class QuestLauncherHandoff4061Test {
    private static void writeText(Path path,String value)throws Exception{Files.write(path,value.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    private static String readText(Path path)throws Exception{return new String(Files.readAllBytes(path),java.nio.charset.StandardCharsets.UTF_8);}
    private final List<QuestActivity> activities=new ArrayList<>();
    private Object get(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String n,Object v)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v);}
    private Object call(Object o,String n,Class<?>[] types,Object...values)throws Exception{Method m=o.getClass().getDeclaredMethod(n,types);m.setAccessible(true);return m.invoke(o,values);}
    private LaunchSession session(QuestActivity a)throws Exception{
        NativeInstances store=new NativeInstances(a);JSONObject p=NativeInstances.create("Preserved world","1.21.11",1536);store.add(p);store.select(p.getString("id"));set(a,"instances",store);
        LaunchSession session=LaunchSession.create(store.directory(p.getString("id")),p,Collections.emptyList());session.attachRuntime(42);session.task("launcherTaskId",a.getTaskId());session.task("runtimeTaskId",a.getTaskId());set(a,"launchHistory",session);return session;
    }
    private QuestActivity fixture()throws Exception{
        QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();activities.add(a);Shadows.shadowOf(a).setIsTaskRoot(true);
        set(a,"runtimeDispatched",true);set(a,"homeReleasedForRetirement",true);set(a,"runtimeObservedPid",42);((QuestRuntimeOwnership)get(a,"gameOwner")).reconcile(true,false);return a;
    }
    @After public void close()throws Exception{
        for(QuestActivity a:activities){call(a,"closeRetirementTest",new Class<?>[]{});((ExecutorService)get(a,"worker")).shutdownNow();}
    }
    @Test public void defaultDoesNotCreateAnObserverOrFinishActivity()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);call(a,"prepareRetirementTest",new Class<?>[]{LaunchSession.class,boolean.class},s,false);
        assertNull(get(a,"retirementTest"));assertFalse(a.isFinishing());
    }
    @Test public void productionGuardRefusesWrongIdentityRootTaskForegroundOrWork()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);int task=a.getTaskId();
        assertEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),42,task));
        assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},"wrong",42,task));
        assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),43,task));
        assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),42,task+1));
        for(String n:new String[]{"resumed","busy","deletionInProgress","closed"}){set(a,n,true);assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),42,task));set(a,n,false);}
        for(String n:new String[]{"runtimeDispatched","homeReleasedForRetirement"}){set(a,n,false);assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),42,task));set(a,n,true);}
        Shadows.shadowOf(a).setIsTaskRoot(false);assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),42,task));
    }
    private JSONObject visual(LaunchSession s,int frame)throws Exception{
        return new JSONObject().put("sessionId",s.id()).put("pid",42).put("sampledAtMonotonicMs",SystemClock.elapsedRealtime())
            .put("receivedClock","CLOCK_BOOTTIME").put("sessionRunning",true).put("visibleSession",true).put("sessionState",5)
            .put("contextMatches",true).put("frame",frame).put("acceptedStereoFrames",30).put("viewCount",2).put("layerCount",1)
            .put("latestXrResult",0).put("firstApiFailure","").put("activeComposition",new JSONObject().put("owner","MINECRAFT_VIVECRAFT"));
    }
    @Test public void activeHostingOrInstallationPreventsLauncherRetirement()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        ExecutorService pool=Executors.newSingleThreadExecutor();
        Future<?> job=pool.submit(()->{try{NativeOperations.run(a.getFilesDir(),new JSONObject().put("operationKind","server").put("instanceId",s.info.getString("instanceId")).put("files",new JSONArray()),null,()->{},progress->{entered.countDown();release.await(3,TimeUnit.SECONDS);return new JSONObject();});}catch(Exception e){throw new RuntimeException(e);}});
        try{assertTrue(entered.await(2,TimeUnit.SECONDS));assertTrue(NativeOperations.hasActiveJobs());assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),42,a.getTaskId()));}
        finally{release.countDown();job.get(3,TimeUnit.SECONDS);pool.shutdownNow();}
        assertFalse(NativeOperations.hasActiveJobs());
    }
    private QuestLauncherRetirement manual(QuestActivity a,LaunchSession s)throws Exception{
        call(a,"prepareRetirementTest",new Class<?>[]{LaunchSession.class,boolean.class},s,true);
        QuestLauncherRetirement production=(QuestLauncherRetirement)get(a,"retirementTest");
        QuestLauncherRetirement.Owner owner=(QuestLauncherRetirement.Owner)get(production,"owner");production.close();
        QuestLauncherRetirement test=new QuestLauncherRetirement(s,a.getTaskId(),new Handler(Looper.getMainLooper()),owner,pid->true);
        set(test,"pid",42);set(test,"death",new Binder());set(test,"started",SystemClock.elapsedRealtime());set(test,"worker",Executors.newSingleThreadScheduledExecutor());set(a,"retirementTest",test);
        writeText(new File(s.directory,"native-diagnostic-profile.json").toPath(),new JSONObject().put("developmentOnly",true).put("retireLauncherActivityTest",true).toString());return test;
    }
    @Test public void qualifiedBaselineFinishesOnlyOldLauncherAndLeavesGameActivityAlone()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);RuntimeGameActivity game=Robolectric.buildActivity(RuntimeGameActivity.class).get();
        QuestLauncherRetirement test=manual(a,s);
        for(int i=0;i<=8;i++){writeText(new File(s.directory,"xr-visual-state.json").toPath(),visual(s,i+1).toString());call(test,"poll",new Class<?>[]{});if(i<8){Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(a.isFinishing());ShadowSystemClock.advanceBy(Duration.ofMillis(2500));}}
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(a.isFinishing());assertFalse(game.isFinishing());
        assertFalse(Shadows.shadowOf(a).isTaskMovedToBack());assertNull(Shadows.shadowOf(a).getNextStartedActivity());
        String events=readText(new File(s.directory,"events.ndjson").toPath());assertTrue(events.contains("LAUNCHER_HANDOFF_BASELINE_BEGIN"));assertTrue(events.contains("LAUNCHER_HANDOFF_BASELINE_COMPLETE"));
        ((ExecutorService)get(game,"worker")).shutdownNow();((ExecutorService)get(game,"evidenceWorker")).shutdownNow();
    }
    @Test public void reopeningLauncherUsesPersistedSelectionAndDestroyDoesNotSignOutOrTouchWorlds()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);NativeInstances store=(NativeInstances)get(a,"instances");String id=s.info.getString("instanceId");
        File world=new File(store.directory(id),"worlds/preserved/level.dat");world.getParentFile().mkdirs();Files.write(world.toPath(),new byte[]{1,4,9});
        File encrypted=new File(a.getNoBackupFilesDir(),"microsoft-session.enc");encrypted.getParentFile().mkdirs();Files.write(encrypted.toPath(),new byte[]{8,7,6,5});
        final int[] deletes={0},saves={0};MicrosoftAuth.Vault vault=new MicrosoftAuth.Vault(){public JSONObject read(){return new JSONObject();}public void save(JSONObject v){saves[0]++;}public void clear(){deletes[0]++;}};
        MicrosoftAuth auth=MicrosoftAuth.forQuest(vault,v->{});set(a,"auth",auth);
        RuntimeLease gameLease=RuntimeLease.acquire(store.directory(id));
        try {
            a.finish();a.onDestroy();ExecutorService worker=(ExecutorService)get(a,"worker");worker.awaitTermination(2,TimeUnit.SECONDS);
            long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(2);while(!(Boolean)get(auth,"closed")&&System.nanoTime()<until)Thread.sleep(5);
            assertTrue((Boolean)get(auth,"closed"));assertEquals(0,deletes[0]);assertEquals(0,saves[0]);
            assertThrows(IOException.class,()->RuntimeLease.acquire(store.directory(id)));
        } finally {gameLease.close();auth.close();}
        QuestActivity reopened=Robolectric.buildActivity(QuestActivity.class).get();activities.add(reopened);NativeInstances reloaded=new NativeInstances(reopened);
        assertEquals(id,reloaded.selected("").getString("id"));assertEquals(1536,reloaded.get(id).getInt("ramMb"));assertArrayEquals(new byte[]{1,4,9},Files.readAllBytes(world.toPath()));assertArrayEquals(new byte[]{8,7,6,5},Files.readAllBytes(encrypted.toPath()));
        assertFalse(reopened.isFinishing());assertNull(get(reopened,"retirementTest"));
    }
    @Test public void focusChangeWhileUiInterventionIsQueuedPreventsRetirement()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);QuestLauncherRetirement test=manual(a,s);
        for(int i=0;i<=8;i++){writeText(new File(s.directory,"xr-visual-state.json").toPath(),visual(s,i+1).toString());call(test,"poll",new Class<?>[]{});if(i<8)ShadowSystemClock.advanceBy(Duration.ofMillis(2500));}
        set(a,"resumed",true);Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(a.isFinishing());
    }
    @Test public void elapsedRuntimeLimitAndWrongRuntimeProfileNeverFinishLauncher()throws Exception{
        for(boolean timeout:new boolean[]{false,true}){
            QuestActivity a=fixture();LaunchSession s=session(a);QuestLauncherRetirement test=manual(a,s);
            if(timeout)ShadowSystemClock.advanceBy(Duration.ofMillis(151000));else writeText(new File(s.directory,"native-diagnostic-profile.json").toPath(),"{\"developmentOnly\":true,\"retireLauncherActivityTest\":false}");
            call(test,"poll",new Class<?>[]{});Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(a.isFinishing());assertTrue(((java.util.concurrent.atomic.AtomicBoolean)get(test,"closed")).get());
        }
    }
    @Test public void accountWorkDoesNotGetCancelledByTheIntervention()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);
        MicrosoftAuth auth=MicrosoftAuth.forQuest(new MicrosoftAuth.Vault(){public JSONObject read(){return null;}public void save(JSONObject v){}public void clear(){throw new AssertionError("No account removal");}},v->{});
        try{set(a,"auth",auth);assertNotEquals("",call(a,"retirementRefusal",new Class<?>[]{String.class,int.class,int.class},s.id(),42,a.getTaskId()));assertFalse(a.isFinishing());}finally{auth.close();}
    }
    @Test public void oversizedMetadataIsRejectedAndMissingMetadataDoesNotTrigger()throws Exception{
        QuestActivity a=fixture();LaunchSession s=session(a);QuestLauncherRetirement test=manual(a,s);
        call(test,"poll",new Class<?>[]{});Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(a.isFinishing());
        File large=new File(s.directory,"oversized.json");Files.write(large.toPath(),new byte[65537]);assertThrows(IOException.class,()->QuestLauncherRetirement.read(large));
    }
}
