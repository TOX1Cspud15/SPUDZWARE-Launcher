package net.spudzware.launcher.quest;
import android.app.ActivityManager.RunningAppProcessInfo;
import net.spudzware.nativecore.runtime.LaunchSession;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.nio.file.Files;
import java.util.Collections;
import static org.junit.Assert.*;
/** Regression from Quest3S capture: old boot elapsed162278503, current boot133760, PID6355 unreadable. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestBootOwnership4059Test {
 private final String name="net.fixture:minecraft";
 private JSONObject legacy(long started)throws Exception{return new JSONObject().put("startedAtMonotonicMs",started).put("monotonicClock","CLOCK_BOOTTIME");}
 private JSONObject counted(int count)throws Exception{return legacy(100).put("bootCount",count).put("bootCountSource","Settings.Global.BOOT_COUNT");}
 @Test public void recordedFailureReproducesOldGuardAndCorrectedBootCheckReleasesHome()throws Exception{
  QuestRuntimeOwnership home=new QuestRuntimeOwnership();
  QuestProcessLiveness.Probe denied=(pid,n,listed)->QuestProcessLiveness.State.UNKNOWN;
  assertEquals(QuestProcessLiveness.State.UNKNOWN,QuestProcessLiveness.evaluate(Collections.emptyList(),name,6355,denied).state);
  assertTrue(home.blocksHome());
  boolean prior=QuestProcessLiveness.priorBoot(legacy(162278503),133760,598);assertTrue(prior);
  QuestProcessLiveness.Result result=QuestProcessLiveness.evaluate(Collections.emptyList(),name,6355,(p,n,l)->{fail("Prior-boot PID must not be probed");return null;},prior);
  assertEquals(QuestProcessLiveness.State.ENDED,result.state);assertEquals(0,result.pid);assertTrue(result.previousBoot);
  assertEquals("NO_RUNTIME_SESSION",home.reconcile(false,false));assertFalse(home.blocksHome());
 }
 @Test public void currentNamedMinecraftWinsEvenWhenHistoricalRecordIsOld(){
  RunningAppProcessInfo row=new RunningAppProcessInfo(name,9000,new String[]{"net.fixture"});
  QuestProcessLiveness.Result r=QuestProcessLiveness.evaluate(Collections.singletonList(row),name,6355,(p,n,l)->{assertEquals(9000,p);assertTrue(l);return QuestProcessLiveness.State.ALIVE;},true);
  assertEquals(QuestProcessLiveness.State.ALIVE,r.state);QuestRuntimeOwnership home=new QuestRuntimeOwnership();home.reconcile(true,false);assertTrue(home.blocksHome());
 }
 @Test public void unavailableCurrentProcessListRemainsUnknown(){
  assertEquals(QuestProcessLiveness.State.UNKNOWN,QuestProcessLiveness.evaluate(null,name,6355,(p,n,l)->{fail();return null;},true).state);
 }
 @Test public void sameBootUnreadablePidRetainsSafetyGuard()throws Exception{
  assertFalse(QuestProcessLiveness.priorBoot(legacy(100),200,598));
  assertEquals(QuestProcessLiveness.State.UNKNOWN,QuestProcessLiveness.evaluate(Collections.emptyList(),name,6355,(p,n,l)->QuestProcessLiveness.State.UNKNOWN,false).state);
 }
 @Test public void newBootCountDetectsRebootEvenWhenItsUptimeExceedsOldSession()throws Exception{
  assertTrue(QuestProcessLiveness.priorBoot(counted(597),999999999,598));
 }
 @Test public void sameBootCountOverridesAnInconsistentLegacyClock()throws Exception{
  JSONObject info=counted(598).put("startedAtMonotonicMs",999999999);
  assertFalse(QuestProcessLiveness.priorBoot(info,1000,598));
 }
 @Test public void unavailableBootCountUsesOnlyExplicitClockResetProof()throws Exception{
  assertTrue(QuestProcessLiveness.priorBoot(counted(597).put("startedAtMonotonicMs",2000),1000,-1));
  assertFalse(QuestProcessLiveness.priorBoot(counted(597),1000,-1));
 }
 @Test public void unknownClockMissingMetadataAndNegativeNowCannotProveReboot()throws Exception{
  assertFalse(QuestProcessLiveness.priorBoot(null,1000,598));
  assertFalse(QuestProcessLiveness.priorBoot(new JSONObject(),1000,598));
  assertFalse(QuestProcessLiveness.priorBoot(legacy(2000).put("monotonicClock","CLOCK_MONOTONIC"),1000,598));
  assertFalse(QuestProcessLiveness.priorBoot(legacy(2000),-1,598));
  assertFalse(QuestProcessLiveness.priorBoot(legacy(1000),1000,598));
 }
 @Test public void pendingCurrentHandoffStillBlocksHome(){
  QuestRuntimeOwnership home=new QuestRuntimeOwnership();home.requested(12345);
  assertEquals("HANDOFF_PENDING_NO_EXIT_EVIDENCE",home.reconcile(false,false));assertTrue(home.blocksHome());
 }
 @Test public void newLaunchPersistsBootCountAndOriginalApiStillWorks()throws Exception{
  java.io.File parent=Files.createTempDirectory("quest4059-boot").toFile();
  JSONObject profile=new JSONObject().put("id",parent.getName());
  LaunchSession s=LaunchSession.create(parent,profile,Collections.emptyList(),598);
  LaunchSession reopened=LaunchSession.open(parent,s.id(),Collections.emptyList());
  assertEquals(598,reopened.info.getInt("bootCount"));assertEquals("Settings.Global.BOOT_COUNT",reopened.info.getString("bootCountSource"));
  assertEquals("CLOCK_BOOTTIME",reopened.info.getString("monotonicClock"));
  LaunchSession oldApi=LaunchSession.create(parent,profile,Collections.emptyList());assertFalse(oldApi.info.has("bootCount"));
 }
 @Test public void historicalProcessEndTerminatesOldLoadingStateWithoutInventingJavaExitCode()throws Exception{
  java.io.File dir=Files.createTempDirectory("quest4059-history").toFile();
  LaunchSession session=LaunchSession.create(dir,new JSONObject().put("id",dir.getName()),Collections.emptyList(),597);
  session.attachRuntime(6355);session.fact("JLI_ENTERED","Historical fixture");
  session.processEnded("Saved runtime PID belongs to a previous boot; Java exit status unknown");
  JSONObject snapshot=session.refresh();assertTrue(snapshot.getBoolean("terminal"));assertTrue(snapshot.isNull("exitCode"));
 }
}
