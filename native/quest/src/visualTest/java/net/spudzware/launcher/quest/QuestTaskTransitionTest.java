package net.spudzware.launcher.quest;
import android.content.*;
import android.os.*;
import net.spudzware.nativecore.runtime.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLog;
import java.lang.reflect.*;
import static org.junit.Assert.*;

/** Actual Activity callbacks under Robolectric; no Meta shell/native/headset simulation claim. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestTaskTransitionTest {
 @Test public void focusPlaceholderAndResumeNeverReleaseRuntimeOwnership(){
  QuestRuntimeOwnership owner=new QuestRuntimeOwnership();owner.requested(100);
  for(int i=0;i<10;i++){assertEquals("MINECRAFT_PROCESS_ALIVE",owner.reconcile(true,false));assertTrue(owner.blocksHome());}
 }
 @Test public void pendingHandoffDoesNotTurnIntoExitOnMissingProcessSample(){
  QuestRuntimeOwnership owner=new QuestRuntimeOwnership();owner.requested(100);
  assertEquals("HANDOFF_PENDING_NO_EXIT_EVIDENCE",owner.reconcile(false,false));assertTrue(owner.blocksHome());
 }
 @Test public void recreatedLauncherKeepsExistingMinecraftProcess(){
  QuestRuntimeOwnership owner=new QuestRuntimeOwnership();assertTrue(owner.blocksHome());owner.reconcile(true,false);assertTrue(owner.blocksHome());
 }
 @Test public void actualTerminalOrUserExitCanReleaseHomeEvenBeforeProcessDies(){
  QuestRuntimeOwnership owner=new QuestRuntimeOwnership();owner.requested(100);owner.reconcile(true,false);
  assertEquals("PROVEN_TERMINAL_OR_USER_EXIT",owner.reconcile(true,true));assertFalse(owner.blocksHome());
 }
 @Test public void observedProcessDeathPermitsHomeWithoutInventingExitCode(){
  QuestRuntimeOwnership owner=new QuestRuntimeOwnership();owner.requested(100);owner.reconcile(true,false);
  assertEquals("MINECRAFT_PROCESS_ENDED",owner.reconcile(false,false));assertFalse(owner.blocksHome());
 }
 @Test public void freshLauncherAndRejectedDispatchPermitHome(){
  QuestRuntimeOwnership owner=new QuestRuntimeOwnership();owner.reconcile(false,false);assertFalse(owner.blocksHome());
  owner.requested(100);owner.rejected();assertFalse(owner.blocksHome());
 }
 @Test public void questIntentUsesTheOriginalTaskWithoutClearingAnything(){
  Intent quest=RuntimeGameActivity.intent(RuntimeEnvironment.getApplication(),"fixture",true);
  assertTrue(quest.hasCategory("com.oculus.intent.category.VR"));assertEquals(0,quest.getFlags());
  assertEquals(0,quest.getFlags()&(Intent.FLAG_ACTIVITY_CLEAR_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_NO_HISTORY|Intent.FLAG_ACTIVITY_MULTIPLE_TASK));
  assertEquals(0,RuntimeGameActivity.intent(RuntimeEnvironment.getApplication(),"fixture",false).getFlags());
 }
 @Test public void actualRuntimePauseStopAndTopFocusCallbacksDoNotFinishOrShutDown()throws Exception{
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();ShadowLog.clear();
  activity.onTopResumedActivityChanged(false);activity.onWindowFocusChanged(false);
  invoke(activity,"onPause");invoke(activity,"onStop");activity.onTopResumedActivityChanged(true);
  assertFalse(activity.isFinishing());Field closed=RuntimeGameActivity.class.getDeclaredField("closed");closed.setAccessible(true);assertFalse(closed.getBoolean(activity));
  assertTrue(ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(l->l.msg.contains("onPause RETURN")));
  invoke(activity,"onDestroy");
 }
 @Test public void launcherSurfaceRecreationCannotClaimVrWhileGameIsAlive()throws Exception{
  QuestActivity activity=Robolectric.buildActivity(QuestActivity.class).get();Field field=QuestActivity.class.getDeclaredField("gameOwner");field.setAccessible(true);
  QuestRuntimeOwnership owner=(QuestRuntimeOwnership)field.get(activity);owner.requested(100);owner.reconcile(true,false);
  android.app.ActivityManager manager=(android.app.ActivityManager)activity.getSystemService(android.content.Context.ACTIVITY_SERVICE);
  org.robolectric.Shadows.shadowOf(manager).setProcesses(java.util.Collections.singletonList(new android.app.ActivityManager.RunningAppProcessInfo(activity.getPackageName()+":minecraft",8682,new String[]{activity.getPackageName()})));
  activity.surfaceCreated(null);activity.surfaceDestroyed(null);assertTrue(owner.blocksHome());assertFalse(activity.isFinishing());invoke(activity,"onDestroy");
 }
 @Test public void explicitFinishReportsCallerAndReason(){
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();ShadowLog.clear();activity.finish();
  assertTrue(activity.isFinishing());assertTrue(ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(l->l.msg.contains("finish caller")&&l.throwable!=null));
 }
 @Test public void actualLauncherResumeDoesNotClearPlayGuard()throws Exception{
  QuestActivity activity=Robolectric.buildActivity(QuestActivity.class).get();
  Field owner=QuestActivity.class.getDeclaredField("gameOwner");owner.setAccessible(true);((QuestRuntimeOwnership)owner.get(activity)).requested(System.currentTimeMillis());
  Field launching=QuestActivity.class.getDeclaredField("gameLaunching");launching.setAccessible(true);launching.setBoolean(activity,true);
  Field pending=QuestActivity.class.getDeclaredField("runtimeProbePending");pending.setAccessible(true);((java.util.concurrent.atomic.AtomicBoolean)pending.get(activity)).set(true);
  invoke(activity,"onResume");assertTrue(launching.getBoolean(activity));
  invoke(activity,"onPause");assertTrue(launching.getBoolean(activity));invoke(activity,"onDestroy");
 }
 private static void invoke(Object instance,String name)throws Exception{Method m=instance.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(instance);}
}
