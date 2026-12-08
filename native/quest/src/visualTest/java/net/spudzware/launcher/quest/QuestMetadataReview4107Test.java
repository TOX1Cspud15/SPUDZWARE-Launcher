package net.spudzware.launcher.quest;

import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

public class QuestMetadataReview4107Test {
    private JSONObject catalog() throws Exception {
        File source=new File(System.getProperty("spudzware.project.root"),"native/quest/src/main/assets/quest-vr-profiles.json");
        assertTrue(source.length()<=8*1024*1024);
        return new JSONObject(new String(java.nio.file.Files.readAllBytes(source.toPath()),"UTF-8"));
    }
    private JSONObject row(String loader) throws Exception {
        JSONArray rows=catalog().getJSONArray("profiles");
        for(int n=0;n<rows.length();n++)if(loader.equals(rows.getJSONObject(n).optString("loaderType")))return rows.getJSONObject(n);
        throw new AssertionError(loader);
    }
    private JSONObject metadata(JSONObject recipe) throws Exception {
        return recipe.optString("loaderType").equals("vanilla")?recipe.getJSONObject("compatibilityRuntime").getJSONObject("launchMetadata"):recipe.getJSONObject("resolvedLoaderMetadata");
    }
    @Test public void everyExistingFabricQuiltAndInternalBootstrapHasAnExactPinnedSnapshot() throws Exception {
        JSONArray rows=catalog().getJSONArray("profiles");Map<String,Integer> counts=new HashMap<>();int pinned=0,fml=0;
        for(int n=0;n<rows.length();n++) {
            JSONObject r=rows.getJSONObject(n);String loader=r.getString("loaderType"),before=QuestExperimentalReview.identity(r);
            counts.put(loader,counts.getOrDefault(loader,0)+1);JSONObject frozen=QuestReviewedLoaderMetadata.reviewedSnapshot(r);
            if(loader.equals("forge")||loader.equals("neoforge")){assertNull(frozen);fml++;}
            else {assertNotNull(r.getString("minecraftVersion")+"/"+loader,frozen);assertEquals(metadata(r).toString(),frozen.toString());pinned++;}
            assertEquals(before,QuestExperimentalReview.identity(r));
        }
        assertEquals(Integer.valueOf(25),counts.get("fabric"));assertEquals(Integer.valueOf(25),counts.get("quilt"));
        assertEquals(Integer.valueOf(4),counts.get("vanilla"));assertEquals(54,pinned);assertEquals(31,fml);
    }
    @Test public void recoveredProfilesRetainTheReviewedExecutableArgumentsAndEveryLibraryPin() throws Exception {
        JSONArray rows=catalog().getJSONArray("profiles");int found=0;
        for(int n=0;n<rows.length();n++) {
            JSONObject r=rows.getJSONObject(n);
            if(!r.optString("loaderType").equals("fabric")||!Arrays.asList("1.21.10","1.21.9","1.21.8").contains(r.optString("minecraftVersion")))continue;
            JSONObject m=QuestReviewedLoaderMetadata.reviewedSnapshot(r);
            assertEquals("-DFabricMcEmu= net.minecraft.client.main.Main ",m.getJSONObject("arguments").getJSONArray("jvm").getString(0));
            assertEquals(r.getJSONObject("loaderChecksums").length(),m.getJSONArray("libraries").length());
            assertEquals("EXPERIMENTAL",r.getString("status"));found++;
        }
        assertEquals(3,found);
    }
    @Test public void quiltAndInternalBootstrapCannotBorrowAnotherSelectionOrEntrypoint() throws Exception {
        for(String loader:new String[]{"quilt","vanilla"})for(String field:new String[]{"inheritsFrom","spudzwareLoaderType","spudzwareLoaderVersion","id","mainClass"}) {
            JSONObject r=row(loader);metadata(r).put(field,"different");
            assertThrows(loader+"/"+field,Exception.class,()->QuestReviewedLoaderMetadata.reviewedSnapshot(r));
        }
    }
    @Test public void quiltAndInternalBootstrapRequireEveryBinaryPinAndRejectExtras() throws Exception {
        for(String loader:new String[]{"quilt","vanilla"}) {
            JSONObject missing=row(loader);missing.getJSONObject("loaderChecksums").remove(metadata(missing).getJSONArray("libraries").getJSONObject(0).getString("name"));
            assertThrows(IOException.class,()->QuestReviewedLoaderMetadata.reviewedSnapshot(missing));
            JSONObject extra=row(loader);extra.getJSONObject("loaderChecksums").put("unexpected:binary:1",new JSONObject().put("size",1).put("checksum","sha256:"+"0".repeat(64)));
            assertThrows(IOException.class,()->QuestReviewedLoaderMetadata.reviewedSnapshot(extra));
        }
    }
    @Test public void returnedQuiltAndBootstrapSnapshotsCannotChangeReviewedRecipe() throws Exception {
        for(String loader:new String[]{"quilt","vanilla"}) {
            JSONObject r=row(loader);String before=QuestExperimentalReview.identity(r);QuestReviewedLoaderMetadata.reviewedSnapshot(r).put("mainClass","changed");
            assertEquals(before,QuestExperimentalReview.identity(r));
        }
    }
}
