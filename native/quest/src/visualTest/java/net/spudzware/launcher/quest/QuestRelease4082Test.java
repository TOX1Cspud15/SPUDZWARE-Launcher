package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.lang.reflect.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestRelease4082Test {
 private JSONObject pin()throws Exception{return QuestRuntimeHost.profile(RuntimeEnvironment.getApplication());}
 private JSONObject recipe()throws Exception{return QuestVersionManifest.load(RuntimeEnvironment.getApplication()).profile("1.21.11","fabric");}
 private JSONObject instance()throws Exception{return new JSONObject().put("id","existing").put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5").put("questStack",recipe());}
 @After public void cleanup(){new java.io.File(RuntimeEnvironment.getApplication().getFilesDir(),"quest-native-diagnostics.json").delete();}
 @Test public void exactRepeatPlayableRecipeUsesNormalPlayWithoutDeveloperConsent()throws Exception {
  assertTrue(BuildConfig.QUEST_RELEASE_UI);JSONObject i=instance();String before=i.toString();assertTrue(QuestReleasePolicy.matches(i,pin()));
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();Method m=QuestActivity.class.getDeclaredMethod("publicPlayAllowed",JSONObject.class);m.setAccessible(true);
  try{assertEquals(true,m.invoke(a,i));assertEquals(before,i.toString());}
  finally{Field worker=QuestActivity.class.getDeclaredField("worker");worker.setAccessible(true);((java.util.concurrent.ExecutorService)worker.get(a)).shutdownNow();}
  assertEquals("EXPERIMENTAL",recipe().getString("status"));assertFalse(pin().getBoolean("physicalVisibilityVerified"));
 }
 @Test public void wrongVersionLoaderOrRevocationCannotGainNormalPlay()throws Exception {
  assertFalse(QuestReleasePolicy.matches(null,pin()));assertFalse(QuestReleasePolicy.matches(new JSONObject(),pin()));
  for(String field:new String[]{"minecraftVersion","loaderVersion","loader"})assertFalse(field,QuestReleasePolicy.matches(instance().put(field,"different"),pin()));
  JSONObject i=instance();i.getJSONObject("questStack").put("status","BROKEN");assertFalse(QuestReleasePolicy.matches(i,pin()));
  i=instance();i.getJSONObject("questStack").put("minecraftVersion","1.20.1");assertFalse(QuestReleasePolicy.matches(i,pin()));
 }
 @Test public void alteredVivecraftJavaOrGraphicsCannotUseAcceptedRecipe()throws Exception {
  for(String key:new String[]{"version","checksum","sourceRevision"}){JSONObject i=instance();i.getJSONObject("questStack").getJSONObject("questVivecraft").put(key,"changed");assertFalse(key,QuestReleasePolicy.matches(i,pin()));}
  for(String key:new String[]{"name","version","windowSystem","nativeGeneration"}){JSONObject i=instance();i.getJSONObject("questStack").getJSONObject("questRenderer").put(key,"changed");assertFalse(key,QuestReleasePolicy.matches(i,pin()));}
  JSONObject i=instance();i.getJSONObject("questStack").getJSONObject("javaRuntime").put("majorVersion",25);assertFalse(QuestReleasePolicy.matches(i,pin()));
 }
 @Test public void explicitLegacyRouteCannotBorrowReleaseAdmission()throws Exception {
  RuntimeFiles.write(new java.io.File(RuntimeEnvironment.getApplication().getFilesDir(),"quest-native-diagnostics.json"),new JSONObject().put("profile","baseline").put(QuestRuntimeHost.FLAG,false));
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();Method m=QuestActivity.class.getDeclaredMethod("releasePlayAllowed",JSONObject.class);m.setAccessible(true);
  try{assertEquals(false,m.invoke(a,instance()));}finally{Field f=QuestActivity.class.getDeclaredField("worker");f.setAccessible(true);((java.util.concurrent.ExecutorService)f.get(a)).shutdownNow();}
 }
}
