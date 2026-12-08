package net.spudzware.launcher.quest;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class QuestFabricReview4105Test {
    JSONObject recipe()throws Exception{return RuntimeFiles.object(new File(System.getProperty("spudzware.project.root"),"Reports/quest-version4105/26.1-DEVICE_RECIPE.json"));}
    @Test public void exactFailing26_1RecipeUsesItsFrozenMetadataDespiteDateOnlyUpstreamChange()throws Exception {
        JSONObject r=recipe();String before=QuestExperimentalReview.identity(r);File upstream=new File(System.getProperty("spudzware.project.root"),"Reports/quest-version4105/26.1-loaderProfile-UPSTREAM.json");
        assertNotEquals(r.getJSONObject("loaderProfile").getString("checksum"),RuntimeFiles.sha256(upstream,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30)));
        JSONObject frozen=QuestReviewedLoaderMetadata.fabricSnapshot(r),fresh=RuntimeFiles.object(upstream);
        assertEquals(r.getJSONObject("resolvedLoaderMetadata").getString("time"),frozen.getString("time"));assertNotEquals(fresh.getString("time"),frozen.getString("time"));
        assertEquals(fresh.getJSONArray("libraries").toString(),frozen.getJSONArray("libraries").toString());assertEquals(before,QuestExperimentalReview.identity(r));
    }
    @Test public void wrongMinecraftLoaderVersionAndEntrypointFailClosed()throws Exception {
        for(String key:new String[]{"inheritsFrom","spudzwareLoaderType","spudzwareLoaderVersion","id","mainClass"}) {JSONObject r=recipe();r.getJSONObject("resolvedLoaderMetadata").put(key,"wrong");assertThrows(key,IOException.class,()->QuestReviewedLoaderMetadata.fabricSnapshot(r));}
    }
    @Test public void missingMalformedOrDuplicateLibraryPinsFailClosed()throws Exception {
        JSONObject r=recipe();String name=r.getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").getJSONObject(0).getString("name");r.getJSONObject("loaderChecksums").remove(name);JSONObject absent=r;assertThrows(IOException.class,()->QuestReviewedLoaderMetadata.fabricSnapshot(absent));
        r=recipe();r.getJSONObject("loaderChecksums").getJSONObject(name).put("checksum","bad");JSONObject bad=r;assertThrows(IOException.class,()->QuestReviewedLoaderMetadata.fabricSnapshot(bad));
        r=recipe();JSONArray libs=r.getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries");libs.put(libs.getJSONObject(0));JSONObject duplicate=r;assertThrows(IOException.class,()->QuestReviewedLoaderMetadata.fabricSnapshot(duplicate));
    }
    @Test public void addedOrRemovedExecutableLibraryRequiresNewResolution()throws Exception {
        JSONObject extra=recipe();extra.getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").put(new JSONObject().put("name","unreviewed:agent:1"));assertThrows(IOException.class,()->QuestReviewedLoaderMetadata.fabricSnapshot(extra));
        JSONObject missing=recipe();missing.getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").remove(0);assertThrows(IOException.class,()->QuestReviewedLoaderMetadata.fabricSnapshot(missing));
    }
    @Test public void returnedMetadataCannotMutateReviewedRecipe()throws Exception {
        JSONObject r=recipe();String before=QuestExperimentalReview.identity(r);QuestReviewedLoaderMetadata.fabricSnapshot(r).put("mainClass","changed");assertEquals(before,QuestExperimentalReview.identity(r));
    }
    @Test public void absentSnapshotAndOtherLoadersKeepTheirExistingPinnedFetchPath()throws Exception {
        JSONObject r=recipe();r.remove("resolvedLoaderMetadata");assertNull(QuestReviewedLoaderMetadata.fabricSnapshot(r));r=recipe();r.put("loaderType","quilt");assertNull(QuestReviewedLoaderMetadata.fabricSnapshot(r));
    }
    @Test public void published26_1FamilyConstraintIncludesBare26_1()throws Exception {
        assertTrue(ModDependencyGraph.compatible("26.1",new JSONArray().put("26.1.x")));assertFalse(ModDependencyGraph.compatible("26.2",new JSONArray().put("26.1.x")));
    }
}
