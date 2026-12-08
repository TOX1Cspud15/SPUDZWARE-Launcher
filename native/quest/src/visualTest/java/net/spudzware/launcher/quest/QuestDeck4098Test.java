package net.spudzware.launcher.quest;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import android.content.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestDeck4098Test {
 @Test public void normalPlayConsentRequiresFreshReviewExactInstanceAndRecipeAndNeverSurvivesRevocation(){
  QuestPlayConsent c=new QuestPlayConsent();assertFalse(c.confirm("a","r",true,false));assertFalse(c.permits("a","r",true,false));
  c.reviewed("a","r");assertFalse(c.permits("a","r",true,false));assertTrue(c.confirm("a","r",true,false));assertTrue(c.permits("a","r",true,false));
  assertFalse(c.permits("b","r",true,false));assertFalse(c.permits("a","changed",true,false));assertFalse(c.permits("a","r",false,false));assertFalse(c.permits("a","r",true,true));
  c.clear();assertFalse(c.permits("a","r",true,false));assertFalse(new QuestPlayConsent().permits("a","r",true,false));
 }
 @Test public void invalidReviewDoesNotGrantConsentAndEveryNewReviewClearsPriorConsent(){
  QuestPlayConsent c=new QuestPlayConsent();c.reviewed("a","r");assertFalse(c.confirm("a","r",false,false));assertFalse(c.confirm("a","r",true,true));
  c.reviewed("a","r");assertTrue(c.confirm("a","r",true,false));c.reviewed("b","s");assertFalse(c.permits("a","r",true,false));assertFalse(c.permits("b","s",true,false));
  c.reviewed("","");assertFalse(c.confirm("","",true,false));c.reviewed(null,null);assertFalse(c.confirm(null,null,true,false));
 }
 @Test public void allSixCosmeticChoicesPersistWithoutChangingExistingComfortOrGameSettings(){
  SharedPreferences p=RuntimeEnvironment.getApplication().getSharedPreferences("deck4098-test",Context.MODE_PRIVATE);p.edit().clear().putInt("musicVolume",17).putFloat("uiDistance",2.4f).apply();
  assertEquals(1,QuestHomeAppearance.side(p));assertEquals(0,QuestHomeAppearance.pose(p));
  for(int side=0;side<2;side++)for(int pose=0;pose<3;pose++){QuestHomeAppearance.saveSide(p,side);QuestHomeAppearance.savePose(p,pose);assertEquals(side,QuestHomeAppearance.side(p));assertEquals(pose,QuestHomeAppearance.pose(p));assertFalse(QuestHomeAppearance.poseLabel(pose).isEmpty());}
  assertEquals(17,p.getInt("musicVolume",0));assertEquals(2.4f,p.getFloat("uiDistance",0),.001f);assertEquals(4,p.getAll().size());
  QuestHomeAppearance.saveSide(p,-99);QuestHomeAppearance.savePose(p,99);assertEquals(0,QuestHomeAppearance.side(p));assertEquals(2,QuestHomeAppearance.pose(p));
 }
}
