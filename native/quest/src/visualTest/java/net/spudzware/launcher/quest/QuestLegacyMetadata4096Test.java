package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.util.zip.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestLegacyMetadata4096Test {
    private File root(){return new File(System.getProperty("spudzware.project.root"));}
    private JSONObject asset(String name)throws Exception{try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open(name)){return new JSONObject(new String(in.readAllBytes(),"UTF-8"));}}
    private JSONObject prior(String name)throws Exception{try(ZipFile zip=new ZipFile(new File(root(),"Output/SPUDZWARE-QUEST-4095-VERSION-AND-LOADER-CATALOG-SIGNED.apk"));InputStream in=zip.getInputStream(zip.getEntry("assets/"+name))){return new JSONObject(new String(in.readAllBytes(),"UTF-8"));}}
    @Test public void onlyOneExactContractIsAppendedAndEveryPriorRuntimeSettingIsPreserved()throws Exception {
        JSONObject old=prior("spudzware-runtime.json"),current=asset("spudzware-runtime.json");JSONArray before=old.getJSONObject("quest").getJSONArray("adapterContracts"),after=current.getJSONObject("quest").getJSONArray("adapterContracts");
        assertEquals(before.length()+1,after.length());JSONObject added=after.getJSONObject(after.length()-1);
        assertEquals("ROOT_SHADED",added.getString("bindingMode"));assertEquals(829,added.getJSONObject("bindingClasses").length());
        assertEquals(QuestExperimentalReview.identity(old.getJSONObject("quest").getJSONObject("adapterContract").getJSONObject("classes")),QuestExperimentalReview.identity(added.getJSONObject("classes")));
        after.remove(after.length()-1);assertEquals(QuestExperimentalReview.identity(old),QuestExperimentalReview.identity(current));
    }
    @Test public void oldComponentsAndAllBundledProfilesAndAcceptancePinsStayExact()throws Exception {
        JSONObject old=prior("quest-vivecraft-components.json"),current=asset("quest-vivecraft-components.json");JSONArray before=old.getJSONArray("components"),after=current.getJSONArray("components");assertEquals(before.length()+2,after.length());
        for(int i=0;i<before.length();i++)assertEquals(QuestExperimentalReview.identity(before.getJSONObject(i)),QuestExperimentalReview.identity(after.getJSONObject(i)));
        for(String name:new String[]{"quest-vr-profiles.json","quest-confirmed-play.json"})assertEquals(QuestExperimentalReview.identity(prior(name)),QuestExperimentalReview.identity(asset(name)));
        for(int i=before.length();i<after.length();i++){
            JSONObject c=after.getJSONObject(i),a=c.getJSONObject("artifact");assertEquals("NATIVE_FML",c.getString("bootstrap"));assertEquals("ARCHITECTURY_STATIC",c.getString("platformBootstrap"));
            File file=new File(root(),"native/quest/src/main/assets/"+a.getString("asset"));assertEquals(a.getString("checksum"),RuntimeFiles.sha256(file,System.nanoTime()+60000000000L));
            try(ZipFile zip=new ZipFile(file)){
                assertNull(zip.getEntry("fabric.mod.json"));assertNotNull(zip.getEntry("LICENSE-SPUDZWARE-COMPONENT.md"));assertNotNull(zip.getEntry("SOURCE-SPUDZWARE-COMPONENT.json"));
                java.util.Enumeration<? extends ZipEntry> rows=zip.entries();while(rows.hasMoreElements())assertFalse(rows.nextElement().getName().toLowerCase().matches(".*\\.(dll|dylib|so|exe|jnilib)$"));
            }
        }
    }
    @Test public void componentAvailabilityIsDisplayOnlyAndCannotGrantPlayOrAlterAResolvedChoice()throws Exception {
        QuestVersionManifest manifest=QuestVersionManifest.load(RuntimeEnvironment.getApplication());JSONObject audit=asset("quest-loader-support.json");
        for(String[] item:new String[][]{{"1.21.9","forge"},{"1.21.10","forge"},{"1.21.10","neoforge"}}){
            JSONArray input=new JSONArray().put(new JSONObject().put("type",item[1]).put("status","PENDING").put("selectable",false).put("upstreamAvailable",true));String unchanged=input.toString();
            JSONObject explained=QuestLoaderSupport.annotate(audit,item[0],manifest,input).getJSONObject(0);assertEquals("VR COMPONENT AVAILABLE",explained.getString("status"));assertFalse(explained.getBoolean("selectable"));assertEquals(unchanged,input.toString());
        }
        JSONArray existing=new JSONArray().put(new JSONObject().put("type","fabric").put("status","VERIFIED").put("selectable",true));
        assertEquals(existing.toString(),QuestLoaderSupport.annotate(audit,"26.3",manifest,existing).toString());
        assertFalse(QuestLoaderSupport.annotate(audit,"1.21.11",manifest,new JSONArray().put(new JSONObject().put("type","forge").put("selectable",false))).getJSONObject(0).getBoolean("selectable"));
    }
}
