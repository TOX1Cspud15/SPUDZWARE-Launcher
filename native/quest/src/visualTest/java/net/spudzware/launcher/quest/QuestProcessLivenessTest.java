package net.spudzware.launcher.quest;
import android.app.ActivityManager.RunningAppProcessInfo;import java.util.*;import org.junit.*;import static org.junit.Assert.*;import org.junit.runner.RunWith;import org.robolectric.RobolectricTestRunner;import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestProcessLivenessTest {
 private final String name="net.fixture:minecraft";
 @Test public void omittedAmRowCannotFailALiveKnownRuntime(){assertEquals(QuestProcessLiveness.State.ALIVE,QuestProcessLiveness.evaluate(Collections.emptyList(),name,8682,(p,n,l)->QuestProcessLiveness.State.ALIVE).state);}
 @Test public void unavailableAmListCannotFailALiveKnownRuntime(){assertEquals(QuestProcessLiveness.State.ALIVE,QuestProcessLiveness.evaluate(null,name,8682,(p,n,l)->QuestProcessLiveness.State.ALIVE).state);}
 @Test public void unavailableKernelEvidenceRemainsUnknown(){assertEquals(QuestProcessLiveness.State.UNKNOWN,QuestProcessLiveness.evaluate(Collections.emptyList(),name,8682,(p,n,l)->QuestProcessLiveness.State.UNKNOWN).state);}
 @Test public void actualKnownPidAbsenceIsTerminalEvidence(){assertEquals(QuestProcessLiveness.State.ENDED,QuestProcessLiveness.evaluate(Collections.emptyList(),name,8682,(p,n,l)->QuestProcessLiveness.State.ENDED).state);}
 @Test public void noObservedPidIsNotADeathFinding(){assertEquals(QuestProcessLiveness.State.NONE,QuestProcessLiveness.evaluate(Collections.emptyList(),name,0,(p,n,l)->{fail();return null;}).state);}
 @Test public void unavailableListAndNoPidStaysUnknown(){assertEquals(QuestProcessLiveness.State.UNKNOWN,QuestProcessLiveness.evaluate(null,name,0,(p,n,l)->{fail();return null;}).state);}
 @Test public void differentProcessNameDoesNotBecomeMinecraft(){List<RunningAppProcessInfo> rows=Collections.singletonList(new RunningAppProcessInfo("net.other:minecraft",8682,new String[]{"net.other"}));assertEquals(QuestProcessLiveness.State.NONE,QuestProcessLiveness.evaluate(rows,name,0,(p,n,l)->{fail();return null;}).state);}
 @Test public void staleAmEntryCannotOverrideKernelDeath(){List<RunningAppProcessInfo> rows=Collections.singletonList(new RunningAppProcessInfo(name,8682,new String[]{"net.fixture"}));assertEquals(QuestProcessLiveness.State.ENDED,QuestProcessLiveness.evaluate(rows,name,8682,(p,n,l)->QuestProcessLiveness.State.ENDED).state);}
}
