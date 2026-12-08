package net.spudzware.launcher.quest;
import android.os.Looper;
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import static org.junit.Assert.*;

/** Runs the production Java lifecycle routing; no native compositor or visibility claim. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestContinuousLoadingTest {
 private void set(QuestActivity a,String name,Object value)throws Exception{Field f=QuestActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(a,value);}
 private void invoke(QuestActivity a,boolean retained,Runnable after)throws Exception{Method m=QuestActivity.class.getDeclaredMethod("handoffLoadingPanel",boolean.class,Runnable.class);m.setAccessible(true);m.invoke(a,retained,after);}
 private void drain()throws Exception{Field f=QuestActivity.class.getDeclaredField("VR_LIFECYCLE");f.setAccessible(true);((ExecutorService)f.get(null)).submit(()->{}).get(2,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();}
 @Before public void clearLogs(){ShadowLog.clear();}
 @Test public void retainedPathDispatchesOnceWithoutHomeStop()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();AtomicInteger calls=new AtomicInteger();invoke(a,true,calls::incrementAndGet);drain();assertEquals(1,calls.get());
  assertTrue(ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(l->l.msg.contains("LOADING_PANEL_RETAINED")));
  assertFalse(ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(l->l.msg.contains("OPENXR_HOME_STOP")));
 }
 @Test public void legacyRouteStillUsesCompletionCallback()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();AtomicInteger calls=new AtomicInteger();invoke(a,false,calls::incrementAndGet);drain();assertEquals(1,calls.get());
  assertFalse(ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(l->l.msg.contains("LOADING_PANEL_RETAINED")));
 }
 @Test public void cancelledPreparationNeverDispatchesRuntime()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();set(a,"pendingLaunchCancelled",true);AtomicInteger calls=new AtomicInteger();invoke(a,true,calls::incrementAndGet);drain();assertEquals(0,calls.get());
  assertFalse(ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(l->l.msg.contains("LOADING_PANEL_RETAINED")));
 }
 @Test public void closedLauncherNeverDispatchesRuntime()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();set(a,"closed",true);AtomicInteger calls=new AtomicInteger();invoke(a,true,calls::incrementAndGet);drain();assertEquals(0,calls.get());
 }
}
