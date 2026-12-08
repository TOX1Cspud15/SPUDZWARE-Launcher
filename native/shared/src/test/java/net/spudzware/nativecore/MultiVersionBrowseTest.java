package net.spudzware.nativecore;
import org.json.*;
import org.junit.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;
public final class MultiVersionBrowseTest {
    private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
    private String read(String path)throws Exception{return new String(Files.readAllBytes(root().resolve(path)),java.nio.charset.StandardCharsets.UTF_8);}
    @Test public void realOfficialIndexRetainsEveryGenerationAndSnapshotOptIn()throws Exception{
        MinecraftVersions v=new MinecraftVersions(new JSONObject(read("native/shared/src/main/assets/runtime/mojang-version-manifest.json")));assertEquals(918,v.all.length());assertEquals(103,v.releases.length());assertEquals(754,v.snapshots.length());assertEquals(61,v.legacy.length());assertEquals(164,v.visible(false).length());assertEquals(918,v.visible(true).length());
    }
    @Test public void filtersPageToTheEndAndDoNotHideExperimentalProfiles()throws Exception{
        JSONArray rows=new JSONArray();for(int i=0;i<918;i++)rows.put(new JSONObject().put("minecraftVersion","TEST-"+i).put("type",i<754?"snapshot":"release").put("selectable",i==917));
        assertEquals(1,VersionBrowsePolicy.filter(rows,"VR COMPATIBLE",true,Collections.emptySet()).length());assertEquals(164,VersionBrowsePolicy.filter(rows,"ALL",false,Collections.emptySet()).length());assertEquals(18,VersionBrowsePolicy.page(rows,900,50).length());assertEquals(1,VersionBrowsePolicy.filter(rows,"INSTALLED",true,Collections.singleton("TEST-917")).length());assertEquals(0,VersionBrowsePolicy.filter(rows,"SNAPSHOTS",false,Collections.emptySet()).length());
    }
    @Test public void newestExperimentalIsExplicitAndNeverMasqueradesAsVerified()throws Exception{
        QuestVersionManifest q=new QuestVersionManifest(new JSONObject(read("native/shared/src/main/assets/quest-vr-profiles.json")));
        MinecraftVersions v=new MinecraftVersions(new JSONObject(read("native/shared/src/main/assets/runtime/mojang-version-manifest.json")));
        assertEquals("1.21.11",q.newestExperimental(v.all).getString("minecraftVersion"));
        assertNull(QuestVRCompatibilityResolver.latest(v.all,q,null));
        assertEquals("quilt",q.profile("1.21.11","quilt").getString("loaderType"));
        JSONArray profiles=q.profiles();
        for(int i=0;i<profiles.length();i++)assertFalse(QuestVRCompatibilityResolver.verified(profiles.getJSONObject(i)));
        JSONArray rows=q.loaders("1.21.11");
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);String type=row.getString("type");
            assertTrue(row.getBoolean("resolverImplemented"));
            if(type.equals("vanilla")||type.equals("fabric")||type.equals("quilt")){
                assertEquals("EXPERIMENTAL",row.getString("status"));assertTrue(row.getBoolean("selectable"));
            }else{
                assertEquals("PENDING",row.getString("status"));assertFalse(row.getBoolean("selectable"));
                assertTrue(row.getString("reason").length()>40);
            }
        }
    }
}
