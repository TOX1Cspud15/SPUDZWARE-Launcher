package net.spudzware.nativecore.runtime;
import org.json.*;
import org.junit.Test;
import java.io.IOException;
import static org.junit.Assert.*;

public class QuestModCompatibility4039Test {
    private JSONObject instance()throws Exception{return new JSONObject().put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5");}
    private JSONObject version(String id,String label,String date)throws Exception{return new JSONObject().put("project_id","project").put("id",id).put("version_number",label).put("date_published",date).put("version_type","release").put("game_versions",new JSONArray().put("1.21.11")).put("loaders",new JSONArray().put("fabric")).put("files",new JSONArray().put(new JSONObject().put("primary",true).put("hashes",new JSONObject().put("sha512","a".repeat(128)))));}
    private JSONObject review(String id)throws Exception{return new JSONObject().put("projectId","project").put("versionId",id).put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5").put("verification","DEVICE_TESTED").put("platform","quest").put("abi","arm64-v8a").put("renderer","MobileGlues/OpenXR").put("bridgeVersionCode",4044).put("sha512","a".repeat(128));}
    private QuestModCompatibility policy(JSONArray reviews)throws Exception{return new QuestModCompatibility(new JSONObject().put("schemaVersion",1).put("bridgeVersionCode",4044).put("reviewedReleases",reviews).put("evaluations",new JSONArray()));}
    @Test public void matchingDesktopMetadataDoesNotBecomeQuestCertification()throws Exception{assertThrows(IOException.class,()->policy(new JSONArray()).newest(instance(),new JSONArray().put(version("latest","99","2026-10-16T00:00:00Z"))));}
    @Test public void publicationDateSelectsNewestApprovedStableRegardlessOfVersionLabel()throws Exception{QuestModCompatibility p=policy(new JSONArray().put(review("older")).put(review("newer")));JSONObject selected=p.newest(instance(),new JSONArray().put(version("older","999.0","2026-01-01T00:00:00Z")).put(version("newer","release-A","2026-10-01T00:00:00Z")));assertEquals("newer",selected.getString("id"));}
    @Test public void wrongHashLoaderPlatformOrPrereleaseIsRejected()throws Exception{JSONObject v=version("v","1","2026-10-01T00:00:00Z");JSONObject[] bad={review("v").put("sha512","b".repeat(128)),review("v").put("loaderVersion","0.18.4"),review("v").put("abi","x86_64"),review("v").put("verification","METADATA_ONLY")};for(JSONObject r:bad)assertThrows(IOException.class,()->policy(new JSONArray().put(r)).newest(instance(),new JSONArray().put(v)));v.put("version_type","beta");assertThrows(IOException.class,()->policy(new JSONArray().put(review("v"))).newest(instance(),new JSONArray().put(v)));}
    @Test public void zeroVerifiedBaselineIsExplicitAndDoesNotModifyExistingInstance()throws Exception{JSONObject i=instance();String before=i.toString();JSONObject b=policy(new JSONArray()).baseline(i,true);assertEquals(0,b.getInt("installedCount"));assertEquals("No verified compatible performance mods available yet",b.getString("status"));assertEquals(before,i.toString());}
    @Test public void cosmeticModMetadataDoesNotInvalidateRuntimeButContentDoes()throws Exception{JSONObject i=instance().put("id",java.util.UUID.randomUUID().toString()).put("mods",new JSONArray().put(new JSONObject().put("projectId","test").put("filename","test.jar").put("sha512","a".repeat(128)).put("enabled",true)));String before=SpudzwareMinecraftRuntime.selectionFingerprint(i);JSONObject mod=i.getJSONArray("mods").getJSONObject(0);mod.put("name","New readable name").put("iconUrl","https://cdn.modrinth.com/icon.png").put("status","Artwork downloaded");assertEquals(before,SpudzwareMinecraftRuntime.selectionFingerprint(i));mod.put("enabled",false);assertNotEquals(before,SpudzwareMinecraftRuntime.selectionFingerprint(i));}

    @Test public void legacyRecipeRecommendationsRequireCurrentExactDeviceReview()throws Exception {
        JSONObject artifact=new JSONObject().put("filename","optional.jar").put("checksum","a".repeat(128));JSONObject reviewed=review("reviewed").put("releaseChannel","release");
        assertEquals(0,policy(new JSONArray()).reviewedRecommendations(instance(),new JSONArray().put(artifact)).length());
        assertEquals(1,policy(new JSONArray().put(reviewed)).reviewedRecommendations(instance(),new JSONArray().put(artifact)).length());
        reviewed.put("abi","x86_64");assertEquals(0,policy(new JSONArray().put(reviewed)).reviewedRecommendations(instance(),new JSONArray().put(artifact)).length());
    }

}
