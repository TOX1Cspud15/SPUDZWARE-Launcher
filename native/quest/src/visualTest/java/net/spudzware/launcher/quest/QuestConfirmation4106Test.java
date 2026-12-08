package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.lang.reflect.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestConfirmation4106Test {
    JSONObject catalog()throws Exception{try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open("quest-confirmed-play.json")){return new JSONObject(new String(in.readAllBytes(),"UTF-8"));}}
    JSONObject pin()throws Exception{JSONArray rows=catalog().getJSONArray("profiles");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getString("minecraftVersion").equals("26.1"))return rows.getJSONObject(i);throw new AssertionError("26.1 confirmation missing");}
    JSONObject instance()throws Exception{return NativeInstances.create("Confirmed26.1","26.1",2048).put("loader","fabric").put("loaderVersion","0.19.5").put("questStack",new JSONObject(pin().getJSONObject("recipe").toString())).put("vr",new JSONObject().put("enabled",true));}
    @Test public void exactWorldPlayable26_1TupleGainsNormalPlayWithoutRewritingTheInstance()throws Exception {
        JSONObject i=instance();String before=i.toString();assertTrue(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),i));assertEquals(before,i.toString());assertEquals(4105,pin().getInt("testedBuild"));assertTrue(pin().getString("evidence").contains("BOTH physical eyes"));
        QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();try{Method gate=QuestActivity.class.getDeclaredMethod("publicPlayAllowed",JSONObject.class);gate.setAccessible(true);assertEquals(true,gate.invoke(a,i));}finally{Field worker=QuestActivity.class.getDeclaredField("worker");worker.setAccessible(true);((java.util.concurrent.ExecutorService)worker.get(a)).shutdownNow();}
    }
    @Test public void differentLoaderVersionOrVivecraftBinaryCannotBorrowConfirmation()throws Exception {
        JSONObject i=instance();i.put("loaderVersion","changed");assertFalse(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),i));
        i=instance();i.getJSONObject("questStack").getJSONObject("questVivecraft").put("checksum","changed");assertFalse(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),i));
        QuestVersionManifest m=QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),QuestVersionManifest.load(RuntimeEnvironment.getApplication()));for(String loader:new String[]{"quilt","forge","neoforge"})assertFalse(QuestVRCompatibilityResolver.verified(m.profile("26.1",loader)));
    }
    @Test public void versionScopedBridgeAndRevocationRemainRequired()throws Exception {
        RuntimeManifest manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());assertTrue(QuestReleasePolicy.runtimeMatches(pin(),manifest));JSONObject wrong=new JSONObject(manifest.data.toString());wrong.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34").getJSONObject("javaAssetsByMinecraft").getJSONArray("26.1").getJSONObject(0).put("minecraftVersion","26.1.1");assertFalse(QuestReleasePolicy.runtimeMatches(pin(),new RuntimeManifest(wrong)));
        JSONObject broken=instance().getJSONObject("questStack").put("status","BROKEN");QuestVersionManifest revoked=new QuestVersionManifest(new JSONObject().put("schemaVersion",2).put("revision","revoked").put("profiles",new JSONArray().put(broken)));assertEquals("BROKEN",QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),revoked).profile("26.1","fabric").getString("status"));
    }
    @Test public void previousFiveExactPhysicalRecordsAreUnchanged()throws Exception {
        File f=new File(System.getProperty("spudzware.project.root"),"Reports/quest-confirmed4106/CONFIRMED_BEFORE.json");JSONArray old=RuntimeFiles.object(f).getJSONArray("profiles"),current=catalog().getJSONArray("profiles");assertEquals(5,old.length());assertEquals(6,current.length());
        for(int i=0;i<old.length();i++)assertEquals(old.getJSONObject(i).toString(),current.getJSONObject(i).toString());
    }
}
