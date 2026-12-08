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
public class QuestFml12111MetadataTest {
    private File root(){return new File(System.getProperty("spudzware.project.root"));}
    private JSONObject asset(String name)throws Exception{try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open(name)){return new JSONObject(new String(in.readAllBytes(),"UTF-8"));}}
    private JSONObject prior(String name)throws Exception{try(ZipFile z=new ZipFile(new File(root(),"Output/SPUDZWARE-QUEST-4096-LEGACY-LOADERS-SIGNED.apk"));InputStream in=z.getInputStream(z.getEntry("assets/"+name))){return new JSONObject(new String(in.readAllBytes(),"UTF-8"));}}
    @Test public void runtimeAllExistingComponentsProfilesAndPhysicalPinsRemainExact()throws Exception {
        for(String name:new String[]{"spudzware-runtime.json","quest-vr-profiles.json","quest-confirmed-play.json"})assertEquals(name,QuestExperimentalReview.identity(prior(name)),QuestExperimentalReview.identity(asset(name)));
        JSONArray before=prior("quest-vivecraft-components.json").getJSONArray("components"),after=asset("quest-vivecraft-components.json").getJSONArray("components");
        assertEquals(before.length()+2,after.length());
        for(int i=0;i<before.length();i++)assertEquals(QuestExperimentalReview.identity(before.getJSONObject(i)),QuestExperimentalReview.identity(after.getJSONObject(i)));
        for(int i=before.length();i<after.length();i++){
            JSONObject c=after.getJSONObject(i),a=c.getJSONObject("artifact");assertEquals("NATIVE_FML",c.getString("bootstrap"));assertEquals("[\"1.21.11\"]",c.getJSONArray("minecraftVersions").toString());
            File f=new File(root(),"native/quest/src/main/assets/"+a.getString("asset"));assertEquals(a.getString("checksum"),RuntimeFiles.sha256(f,System.nanoTime()+60000000000L));
            try(ZipFile z=new ZipFile(f)){
                assertNotNull(z.getEntry("LICENSE-SPUDZWARE-COMPONENT.md"));assertNotNull(z.getEntry("SOURCE-SPUDZWARE-COMPONENT.json"));assertNull(z.getEntry("fabric.mod.json"));
                java.util.Enumeration<? extends ZipEntry> rows=z.entries();while(rows.hasMoreElements())assertFalse(rows.nextElement().getName().toLowerCase().matches(".*\\.(dll|dylib|so|exe|jnilib)$"));
            }
        }
    }
    @Test public void onlyTwoNewDisplayRowsChangeAndNeitherGrantsPlay()throws Exception {
        JSONArray before=prior("quest-loader-support.json").getJSONArray("rows"),after=asset("quest-loader-support.json").getJSONArray("rows");assertEquals(before.length(),after.length());int changed=0;
        QuestVersionManifest profiles=QuestVersionManifest.load(RuntimeEnvironment.getApplication());
        for(int i=0;i<before.length();i++)if(!QuestExperimentalReview.identity(before.getJSONObject(i)).equals(QuestExperimentalReview.identity(after.getJSONObject(i)))){
            JSONObject row=after.getJSONObject(i);assertEquals("1.21.11",row.getString("minecraftVersion"));assertTrue(row.getString("loader").matches("forge|neoforge"));assertFalse(row.getBoolean("physicalVerified"));
            assertEquals("SOURCE_COMPONENT_AVAILABLE",row.getString("status"));changed++;
            JSONArray input=new JSONArray().put(new JSONObject().put("type",row.getString("loader")).put("status","PENDING").put("selectable",false).put("upstreamAvailable",true));String unchanged=input.toString();
            JSONObject explained=QuestLoaderSupport.annotate(asset("quest-loader-support.json"),"1.21.11",profiles,input).getJSONObject(0);
            assertEquals("VR COMPONENT AVAILABLE",explained.getString("status"));assertFalse(explained.getBoolean("selectable"));assertEquals(unchanged,input.toString());
        }
        assertEquals(2,changed);
    }
}
