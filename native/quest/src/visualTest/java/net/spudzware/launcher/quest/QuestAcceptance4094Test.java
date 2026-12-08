package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestAcceptance4094Test {
 private JSONObject catalog()throws Exception{try(InputStream i=RuntimeEnvironment.getApplication().getAssets().open("quest-confirmed-play.json")){return new JSONObject(new String(i.readAllBytes(),"UTF-8"));}}
 @Test public void everyConfirmedVersionKeepsOtherLoadersUnverified()throws Exception{
  QuestVersionManifest m=QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),QuestVersionManifest.load(RuntimeEnvironment.getApplication()));
  for(String mc:new String[]{"1.21.11","26.3","26.2","26.1.2"}){assertTrue(QuestVRCompatibilityResolver.verified(m.profile(mc,"fabric")));for(String type:new String[]{"forge","neoforge","quilt"})assertFalse(mc+" "+type,QuestVRCompatibilityResolver.verified(m.profile(mc,type)));}
 }
 @Test public void audioSpecificAcceptanceRejectsTheDefaultOrIncorrectVersionBridge()throws Exception{
  JSONObject c=catalog(),pin=null;for(int i=0;i<c.getJSONArray("profiles").length();i++){JSONObject p=c.getJSONArray("profiles").getJSONObject(i);if(p.getString("minecraftVersion").equals("26.1.2"))pin=p;}assertNotNull(pin);
  JSONObject data=new JSONObject(RuntimeManifest.load(RuntimeEnvironment.getApplication()).data.toString());assertTrue(QuestReleasePolicy.runtimeMatches(pin,new RuntimeManifest(data)));
  JSONObject generation=data.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34");generation.remove("javaAssetsByMinecraft");assertFalse(QuestReleasePolicy.runtimeMatches(pin,new RuntimeManifest(data)));
  data=new JSONObject(RuntimeManifest.load(RuntimeEnvironment.getApplication()).data.toString());data.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34").getJSONObject("javaAssetsByMinecraft").getJSONArray("26.1.2").getJSONObject(0).put("minecraftVersion","26.1.1");assertFalse(QuestReleasePolicy.runtimeMatches(pin,new RuntimeManifest(data)));
 }
}
