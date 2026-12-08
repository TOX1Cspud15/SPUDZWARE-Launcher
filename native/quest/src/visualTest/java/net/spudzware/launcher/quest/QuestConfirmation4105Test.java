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
public class QuestConfirmation4105Test {
    JSONObject catalog()throws Exception{try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open("quest-confirmed-play.json")){return new JSONObject(new String(in.readAllBytes(),"UTF-8"));}}
    JSONObject pin()throws Exception{JSONArray rows=catalog().getJSONArray("profiles");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getString("minecraftVersion").equals("26.1.1"))return rows.getJSONObject(i);throw new AssertionError("26.1.1 confirmation missing");}
    JSONObject instance()throws Exception{return NativeInstances.create("Confirmed26.1.1","26.1.1",2048).put("loader","fabric").put("loaderVersion","0.19.5").put("questStack",new JSONObject(pin().getJSONObject("recipe").toString())).put("vr",new JSONObject().put("enabled",true));}
    @Test public void exactPhysicalCombinationIsVerifiedAndItsInstanceIsNotRewritten()throws Exception {
        JSONObject i=instance();String before=i.toString();assertTrue(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),i));assertEquals(before,i.toString());
        QuestVersionManifest base=QuestVersionManifest.load(RuntimeEnvironment.getApplication()),confirmed=QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),base);assertTrue(QuestVRCompatibilityResolver.verified(confirmed.profile("26.1.1","fabric")));assertEquals("EXPERIMENTAL",base.profile("26.1.1","fabric").getString("status"));assertEquals(4104,pin().getInt("testedBuild"));
    }
    @Test public void otherVersionsAndLoadersCannotBorrowThisConfirmation()throws Exception {
        JSONObject i=instance();i.put("minecraftVersion","26.1");assertFalse(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),i));
        for(String type:new String[]{"forge","neoforge","quilt"}){i=instance();i.put("loader",type);assertFalse(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),i));}
    }
    @Test public void wrongVersionBridgeCannotBorrowPhysicalAcceptance()throws Exception {
        RuntimeManifest manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());assertTrue(QuestReleasePolicy.runtimeMatches(pin(),manifest));JSONObject changed=new JSONObject(manifest.data.toString());changed.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34").getJSONObject("javaAssetsByMinecraft").remove("26.1.1");assertFalse(QuestReleasePolicy.runtimeMatches(pin(),new RuntimeManifest(changed)));
    }
    @Test public void actualNormalPlayGateAdmitsConfirmed26_1_1()throws Exception {
        QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();try{Method gate=QuestActivity.class.getDeclaredMethod("publicPlayAllowed",JSONObject.class);gate.setAccessible(true);assertEquals(true,gate.invoke(a,instance()));}
        finally{Field worker=QuestActivity.class.getDeclaredField("worker");worker.setAccessible(true);((java.util.concurrent.ExecutorService)worker.get(a)).shutdownNow();}
    }
    @Test public void compactCatalogStaysWithinItsEnforcedReadBudget()throws Exception {
        try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open("quest-confirmed-play.json")){assertTrue(in.readAllBytes().length<1024*1024);}assertEquals(6,catalog().getJSONArray("profiles").length());
    }
}
