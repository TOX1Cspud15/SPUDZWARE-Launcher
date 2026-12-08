package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.Test;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

public class QuestLoaderCatalog4095Test {
    private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
    private JSONObject read(String name)throws Exception {
        return new JSONObject(new String(Files.readAllBytes(root().resolve(name)),java.nio.charset.StandardCharsets.UTF_8));
    }
    private JSONObject profiles()throws Exception{return read("native/quest/src/main/assets/quest-vr-profiles.json");}
    @Test public void existingRecipesAndPhysicalAcceptanceArePreserved()throws Exception {
        JSONObject current=profiles();QuestVersionManifest manifest=new QuestVersionManifest(current);
        assertEquals(63,manifest.profiles().length());
        assertTrue(Files.size(root().resolve("native/quest/src/main/assets/quest-vr-profiles.json"))<4*1024*1024);
        try(ZipFile old=new ZipFile(root().resolve("Output/SPUDZWARE-QUEST-4094-LOADERS-AND-MENUS-SIGNED.apk").toFile())) {
            JSONObject prior=new JSONObject(new String(old.getInputStream(old.getEntry("assets/quest-vr-profiles.json")).readAllBytes(),"UTF-8"));
            JSONArray recipes=prior.getJSONArray("profiles");int unchanged=0;
            for(int i=0;i<recipes.length();i++) {
                JSONObject p=recipes.getJSONObject(i);
                if(p.getString("minecraftVersion").equals("1.21.1")&&p.getString("loaderType").equals("neoforge"))continue;
                assertEquals(QuestExperimentalReview.identity(p),QuestExperimentalReview.identity(manifest.profile(p.getString("minecraftVersion"),p.getString("loaderType"))));unchanged++;
            }
            assertEquals(61,unchanged);
            assertArrayEquals(old.getInputStream(old.getEntry("assets/quest-confirmed-play.json")).readAllBytes(),Files.readAllBytes(root().resolve("native/quest/src/main/assets/quest-confirmed-play.json")));
        }
    }
    @Test public void newNeoForgeRecipeAndCorrectedDependencyPairRemainUntested()throws Exception {
        QuestVersionManifest manifest=new QuestVersionManifest(profiles());
        JSONObject legacy=manifest.profile("1.20.1","neoforge"),modern=manifest.profile("1.21.1","neoforge");
        assertEquals("47.1.106",legacy.getString("loaderVersion"));assertEquals("21.1.264",modern.getString("loaderVersion"));
        for(JSONObject p:new JSONObject[]{legacy,modern}) {
            assertEquals("SINYTRA_CONNECTOR",p.getJSONObject("compatibilityRuntime").getString("type"));
            assertEquals("EXPERIMENTAL",p.getString("status"));assertFalse(p.getJSONObject("validation").getBoolean("headsetPassed"));assertFalse(QuestVRCompatibilityResolver.verified(p));
            assertTrue(p.getJSONArray("requiredMods").length()>0);
        }
    }
    @Test public void supportExplanationCannotEnableASelectionOrReplaceResolvedProfiles()throws Exception {
        QuestVersionManifest manifest=new QuestVersionManifest(profiles());
        JSONObject audit=read("native/quest/src/main/assets/quest-loader-support.json");
        JSONArray original=new JSONArray().put(new JSONObject().put("type","forge").put("status","PENDING").put("selectable",false).put("upstreamAvailable",true));
        String before=original.toString();JSONArray explained=QuestLoaderSupport.annotate(audit,"1.19.3",manifest,original);
        assertEquals("VR COMPONENT REQUIRED",explained.getJSONObject(0).getString("status"));assertFalse(explained.getJSONObject(0).getBoolean("selectable"));assertEquals(before,original.toString());
        JSONArray ready=new JSONArray().put(new JSONObject().put("type","fabric").put("status","VERIFIED").put("selectable",true));
        assertEquals(ready.toString(),QuestLoaderSupport.annotate(audit,"26.3",manifest,ready).toString());
    }
}
