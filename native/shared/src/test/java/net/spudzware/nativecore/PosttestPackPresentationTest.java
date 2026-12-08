package net.spudzware.nativecore;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;

public class PosttestPackPresentationTest {
 @Test public void realWorkerBeatsStalePausedState()throws Exception {JSONObject job=new JSONObject().put("kind","modpack").put("status","PAUSED").put("workerActive",true);assertEquals(Arrays.asList("pause","cancel"),PackPresentation.actions(job));assertFalse(PackPresentation.actions(job).contains("resume"));}
 @Test public void attentionFailureAndCompleteHaveDifferentNextActions()throws Exception {JSONObject job=new JSONObject().put("kind","modpack");job.put("status","NEEDS ATTENTION");assertTrue(PackPresentation.actions(job).contains("resolve"));job.put("status","FAILED");assertTrue(PackPresentation.actions(job).contains("retry"));job.put("status","READY");assertEquals(Arrays.asList("open"),PackPresentation.actions(job));}
 @Test public void proposalIsHumanAndBounded()throws Exception {JSONObject proposal=new JSONObject().put("minecraftVersion","1.20.1").put("loader","forge").put("loaderVersion","47.4.10").put("recommended",true).put("removals",new JSONArray().put(new JSONObject().put("modId","chunksfadein").put("reason","Mod loader mismatch: chunksfadein.jar cannot be loaded by forge"))).put("facts",new JSONArray().put(new JSONObject().put("nested",true).put("depends",new JSONObject().put("minecraft","*"))));String text=PackPresentation.summary(proposal);assertTrue(text.contains("chunksfadein"));assertTrue(text.contains("1.20.1"));assertTrue(text.contains("embedded"));assertFalse(text.contains("_source"));assertFalse(text.contains("\"facts\""));assertTrue(text.length()<2000);assertFalse(PackPresentation.issue("{\"resolver\": []}").startsWith("{"));}
 @Test public void removingNonPackOnlyRemovesItsDownloadEntry()throws Exception {assertEquals("REMOVE DOWNLOAD ENTRY",PackPresentation.title("remove",new JSONObject().put("kind","mod")));assertEquals("REMOVE INCOMPLETE INSTANCE",PackPresentation.title("remove",new JSONObject().put("kind","modpack")));}
}
