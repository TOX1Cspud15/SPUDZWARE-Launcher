package net.spudzware.launcher.quest;
import android.content.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestEnvironmentTime4102Test {
 private SharedPreferences prefs(){return RuntimeEnvironment.getApplication().getSharedPreferences("time4102",Context.MODE_PRIVATE);}
 @Before public void clear(){prefs().edit().clear().commit();}
 @Test public void upgradingWithoutAPreferenceKeepsSunsetAndDoesNotWriteAnySettings(){
  assertEquals(QuestEnvironmentTime.SUNSET,QuestEnvironmentTime.preset(prefs()));
  assertEquals("Sunset",QuestEnvironmentTime.label(QuestEnvironmentTime.preset(prefs())));assertTrue(prefs().getAll().isEmpty());
 }
 @Test public void everyPresetPersistsAcrossPreferenceReopenWithoutChangingOtherSettings(){
  SharedPreferences p=prefs();p.edit().putInt("graphics",0).putInt("worldDistance",2).putInt("memory",2048).putString("instance","keep-instance").putInt(QuestHomeAppearance.SIDE,0).putInt(QuestHomeAppearance.POSE,2).commit();
  Map<String,?> before=new HashMap<>(p.getAll());
  for(int time=0;time<3;time++){
   QuestEnvironmentTime.save(p,time);SharedPreferences reopened=RuntimeEnvironment.getApplication().getSharedPreferences("time4102",Context.MODE_PRIVATE);
   assertEquals(time,QuestEnvironmentTime.preset(reopened));Map<String,Object> after=new HashMap<>(reopened.getAll());after.remove(QuestEnvironmentTime.KEY);assertEquals(before,after);
  }
 }
 @Test public void invalidOrWrongTypePreferenceFallsBackSafelyToSunset(){
  for(int value:new int[]{-1,3,Integer.MIN_VALUE,Integer.MAX_VALUE}){prefs().edit().putInt(QuestEnvironmentTime.KEY,value).commit();assertEquals(QuestEnvironmentTime.SUNSET,QuestEnvironmentTime.preset(prefs()));}
  prefs().edit().putString(QuestEnvironmentTime.KEY,"bad-old-value").commit();assertEquals(QuestEnvironmentTime.SUNSET,QuestEnvironmentTime.preset(prefs()));
  QuestEnvironmentTime.save(prefs(),QuestEnvironmentTime.NIGHT);assertEquals(QuestEnvironmentTime.NIGHT,QuestEnvironmentTime.preset(prefs()));
 }
 @Test public void selectingAnInvalidPresetNeverStoresAnOutOfRangeValue(){
  QuestEnvironmentTime.save(prefs(),-10);assertEquals(1,prefs().getInt(QuestEnvironmentTime.KEY,-1));
  QuestEnvironmentTime.save(prefs(),99);assertEquals("Sunset",QuestEnvironmentTime.label(QuestEnvironmentTime.preset(prefs())));
  assertEquals("Day",QuestEnvironmentTime.label(0));assertEquals("Night",QuestEnvironmentTime.label(2));
 }
}
