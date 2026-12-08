package net.spudzware.launcher.quest;

import android.app.Activity;
import android.content.*;
import android.content.pm.ActivityInfo;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.lang.reflect.*;
import java.util.Collections;
import java.util.concurrent.ExecutorService;
import static org.junit.Assert.*;

/** Host manifest/routing/callback checks; does not emulate system-server task or Meta selection. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestTaskIdentity4063Test {
    private static Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private static void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    private static void call(Object o,String name,Class<?>[] types,Object...args)throws Exception{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);m.invoke(o,args);}
    private static void closeWorkers(Object o)throws Exception{
        for(String name:new String[]{"worker","evidenceWorker"})try{((ExecutorService)get(o,name)).shutdownNow();}catch(NoSuchFieldException ignored){}
    }
    @Test public void packagedLauncherFlagMatchesBuildSelectionAndGameKeepsItsIdentity()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        ActivityInfo launcher=context.getPackageManager().getActivityInfo(new ComponentName(context,QuestActivity.class),0);
        ActivityInfo game=context.getPackageManager().getActivityInfo(new ComponentName(context,RuntimeGameActivity.class),0);
        // FLAG_RELINQUISH_TASK_IDENTITY is hidden in the SDK; use its platform constant reflectively.
        Field field=ActivityInfo.class.getDeclaredField("FLAG_RELINQUISH_TASK_IDENTITY");field.setAccessible(true);int flag=field.getInt(null);
        assertEquals(Boolean.parseBoolean(System.getProperty("spudzware.quest.taskIdentityExpected","false")),(launcher.flags&flag)!=0);
        assertEquals(0,game.flags&flag);assertEquals(context.getPackageName()+":minecraft",game.processName);
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP,game.launchMode);
    }
    @Test public void copiedTaskIntentRetainsBoundInstanceSessionAndOriginalTask()throws Exception{
        Context context=RuntimeEnvironment.getApplication();NativeInstances store=new NativeInstances(context);
        JSONObject selected=NativeInstances.create("Selected","fixture",2048),other=NativeInstances.create("Other","fixture",2048);
        store.add(selected);store.add(other);store.select(selected.getString("id"));
        LaunchSession session=LaunchSession.create(store.directory(selected.getString("id")),selected,Collections.emptyList());
        QuestLaunchIdentity.selected(selected,session);
        Intent launch=RuntimeGameActivity.intent(context,selected.getString("id"),true);
        launch.putExtra("launchSessionId",session.id());QuestLaunchIdentity.dispatch(launch,session,73);
        Intent taskBase=new Intent(launch);
        QuestLaunchIdentity.runtime(taskBase,selected,session,73);
        assertEquals(session.id(),taskBase.getStringExtra("launchSessionId"));assertEquals(0,taskBase.getFlags());
        assertEquals(selected.getString("id"),store.selected("").getString("id"));
        assertThrows(java.io.IOException.class,()->QuestLaunchIdentity.runtime(new Intent(taskBase).putExtra("instanceId",other.getString("id")),other,session,73));
        assertEquals(selected.getString("id"),store.selected("").getString("id"));
    }
    @Test public void taskReentryIntoExistingGameDoesNotReplaceIntentOrStartAnotherJvm()throws Exception{
        Intent original=RuntimeGameActivity.intent(RuntimeEnvironment.getApplication(),"bound-instance",true);
        RuntimeGameActivity game=Robolectric.buildActivity(RuntimeGameActivity.class,original).get();
        try{
            java.util.concurrent.atomic.AtomicBoolean started=(java.util.concurrent.atomic.AtomicBoolean)get(game,"started");started.set(true);
            Intent bound=game.getIntent();
            call(game,"onNewIntent",new Class<?>[]{Intent.class},new Intent(original).putExtra("instanceId","unexpected-instance"));
            assertSame(bound,game.getIntent());assertEquals("bound-instance",game.getIntent().getStringExtra("instanceId"));
            assertSame(started,get(game,"started"));assertTrue(started.get());assertFalse((Boolean)get(game,"closed"));assertFalse(game.isFinishing());
            assertNull(Shadows.shadowOf(game).getNextStartedActivity());
        }finally{closeWorkers(game);}
    }
    @Test public void launcherReturnAcceptsOnlyItsBoundSessionAndInstance()throws Exception{
        QuestActivity launcher=Robolectric.buildActivity(QuestActivity.class).get();
        try{
            NativeInstances store=new NativeInstances(launcher);JSONObject profile=NativeInstances.create("Existing","fixture",1536);
            store.add(profile);store.select(profile.getString("id"));set(launcher,"instances",store);
            LaunchSession session=LaunchSession.create(store.directory(profile.getString("id")),profile,Collections.emptyList());
            set(launcher,"launchHistory",session);
            ((java.util.concurrent.atomic.AtomicBoolean)get(launcher,"runtimeProbePending")).set(true);
            Intent returned=new Intent().putExtra("launchSessionId",session.id()).putExtra("spudzwareRetryInstance",profile.getString("id"));
            call(launcher,"runtimeActivityResult",new Class<?>[]{int.class,Intent.class},Activity.RESULT_OK,returned);
            assertEquals(profile.getString("id"),get(launcher,"pendingRetry"));
            set(launcher,"pendingRetry","");
            call(launcher,"runtimeActivityResult",new Class<?>[]{int.class,Intent.class},Activity.RESULT_OK,new Intent(returned).putExtra("launchSessionId","wrong-session"));
            assertEquals("",get(launcher,"pendingRetry"));assertEquals(profile.getString("id"),store.selected("").getString("id"));
            assertFalse(launcher.isFinishing());assertNull(Shadows.shadowOf(launcher).getNextStartedActivity());
        }finally{closeWorkers(launcher);}
    }
}
