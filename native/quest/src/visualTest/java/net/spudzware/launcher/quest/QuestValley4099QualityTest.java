package net.spudzware.launcher.quest;
import org.junit.Test;
import static org.junit.Assert.*;
public final class QuestValley4099QualityTest {
 @Test public void constrainedAndUnknownModelsStartLow(){
  assertEquals(0,QuestEnvironmentQuality.initial("Quest 2"));assertEquals(0,QuestEnvironmentQuality.initial("Quest_2"));
  assertEquals(0,QuestEnvironmentQuality.initial(null));assertEquals(0,QuestEnvironmentQuality.initial("Unknown headset"));
 }
 @Test public void supportedNewerModelsStartBalancedRatherThanHigh(){
  assertEquals(1,QuestEnvironmentQuality.initial("Quest Pro"));assertEquals(1,QuestEnvironmentQuality.initial("Quest 3"));
  assertEquals(1,QuestEnvironmentQuality.initial("Quest 3S"));assertEquals(1,QuestEnvironmentQuality.initial("Meta Quest 3S"));
 }
}
