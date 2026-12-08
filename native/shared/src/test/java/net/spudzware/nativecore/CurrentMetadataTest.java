package net.spudzware.nativecore;
import org.junit.Test;
import org.json.*;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.Files;

public final class CurrentMetadataTest {
    @Test public void publisherModFileNamesAllowVersionPlusButRejectPaths()throws Exception{
        assertEquals("fabric-api-0.136.1+1.21.8.jar",ContentPolicy.fileName("fabric-api-0.136.1+1.21.8.jar"));
        for(String name:new String[]{"../mod.jar","a/b.jar","a\\b.jar","a:mod.jar","a.jar?x=1","a..jar"})assertThrows(IOException.class,()->ContentPolicy.fileName(name));
    }
    private JSONObject entry(String id,String type,String date)throws Exception{return new JSONObject().put("id",id).put("type",type).put("releaseTime",date).put("url","https://piston-meta.mojang.com/v1/packages/fixture/"+id.replace(" ","%20")+".json");}
    private JSONObject manifest()throws Exception{return new JSONObject().put("latest",new JSONObject().put("release","99.8.7").put("snapshot","99w42a")).put("versions",new JSONArray().put(entry("1.0","release","2011-11-18T00:00:00Z")).put(entry("99w42a","snapshot","2099-10-10T00:00:00Z")).put(entry("99.8.7","release","2099-10-01T00:00:00Z")).put(entry("3D Shareware v1.34","snapshot","2019-04-01T00:00:00Z")));}
    @Test public void futureReleaseIsAutomaticallyListedAndSnapshotsSeparated()throws Exception{MinecraftVersions data=new MinecraftVersions(manifest());assertEquals("99.8.7",data.latestRelease);assertEquals("99w42a",data.latestSnapshot);assertEquals("99.8.7",data.releases.getJSONObject(0).getString("id"));assertEquals(2,data.releases.length());assertEquals(2,data.snapshots.length());}
    @Test public void malformedOrDuplicateFeedIsRejected()throws Exception{JSONObject absent=manifest();absent.getJSONObject("latest").put("release","99.8.8");assertThrows(Exception.class,()->new MinecraftVersions(absent));JSONObject duplicate=manifest();duplicate.getJSONArray("versions").put(duplicate.getJSONArray("versions").getJSONObject(0));assertThrows(Exception.class,()->new MinecraftVersions(duplicate));}
    @Test public void untrustedVersionEndpointIsRejected()throws Exception{JSONObject bad=manifest();bad.getJSONArray("versions").getJSONObject(0).put("url","https://example.test/version.json");assertThrows(Exception.class,()->new MinecraftVersions(bad));}
    @Test public void minecraftIdsRemainSeparateFromProviderIds()throws Exception{assertEquals("26.3",ContentPolicy.minecraftId("26.3"));assertEquals("3D Shareware v1.34",ContentPolicy.minecraftId("3D Shareware v1.34"));assertThrows(IOException.class,()->ContentPolicy.id("26.3"));for(String id:new String[]{"../world","a/b","a\\b","a\nb","a:version"})assertThrows(IOException.class,()->ContentPolicy.minecraftId(id));}
    @Test public void staleCacheRemainsAvailableAfterFreshnessExpires()throws Exception{File dir=Files.createTempDirectory("public-metadata-test-").toFile();PublicMetadataCache cache=new PublicMetadataCache(dir);byte[] bytes=manifest().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);long then=1000000;cache.write(ProductionConfig.MINECRAFT_MANIFEST,bytes,then);assertNull(cache.read(ProductionConfig.MINECRAFT_MANIFEST,then+600001,600000));assertArrayEquals(bytes,cache.read(ProductionConfig.MINECRAFT_MANIFEST,then+600001,Long.MAX_VALUE));for(File f:dir.listFiles())f.delete();dir.delete();}
    @Test public void metadataNeverCertifiesMissingQuestGameRuntime(){assertFalse(QuestVersionPolicy.usable(VRCompatibilityResolver.resolve("quest","99.8.7","fabric","Quest 3","arm64-v8a",21,1024,true,true,false,false)));}
}
