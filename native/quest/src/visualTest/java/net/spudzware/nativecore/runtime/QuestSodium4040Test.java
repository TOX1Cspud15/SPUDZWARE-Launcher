package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Filesystem/transaction tests. Minimal mod fixtures are not Minecraft or headset gameplay. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestSodium4040Test {
    private File root;private NativeInstances instances;private QuestModCompatibility policy;private InstanceContentInstaller installer;private JSONObject a,b;
    private long limit(){return System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);}
    @Before public void setup()throws Exception{
        root=Files.createTempDirectory("quest4040-").toFile();instances=new NativeInstances(root);policy=QuestModCompatibility.load(RuntimeEnvironment.getApplication());installer=new InstanceContentInstaller(instances,root,null,policy);
        a=NativeInstances.create("My VR World","1.21.11",1536).put("loader","fabric").put("loaderVersion","0.19.5");b=NativeInstances.create("Other world","1.21.11",1536).put("loader","fabric").put("loaderVersion","0.19.5");instances.add(a);instances.add(b);instances.select(a.getString("id"));
    }
    private File mod(JSONObject p,String name,String id,String version,JSONObject depends)throws Exception{
        File f=new File(instances.gameDirectory(p.getString("id")),"mods/"+name);f.getParentFile().mkdirs();
        try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(f))){zip.putNextEntry(new ZipEntry("fabric.mod.json"));zip.write(new JSONObject().put("schemaVersion",1).put("id",id).put("name",id).put("version",version).put("depends",depends).toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();}return f;
    }
    private File sodium(JSONObject p,String name)throws Exception{return mod(p,name,"sodium","0.8.14+mc1.21.11",new JSONObject());}
    private JSONObject record(File f)throws Exception{return new JSONObject().put("projectId","AANobbMI").put("versionId","rkdTcxoT").put("name","Sodium").put("filename",f.getName()).put("version","mc1.21.11-0.8.14-fabric").put("enabled",true).put("provider","Modrinth").put("url","https://cdn.modrinth.com/blocked.jar").put("sha512",RuntimeFiles.digest(f,"SHA-512",limit())).put("sourcePath","content/mods/"+f.getName());}
    private JSONObject find(JSONObject p,String name)throws Exception{JSONArray rows=InstanceModInventory.scan(instances,instances.get(p.getString("id")),policy);for(int i=0;i<rows.length();i++)if(name.equals(rows.getJSONObject(i).optString("filename")))return rows.getJSONObject(i);throw new AssertionError(name);}
    @Test public void selectedManagedSodiumIsQuarantinedOnceWithWorldAndOtherInstanceUnchanged()throws Exception{
        File bad=sodium(a,"AANobbMI-sodium.jar"),other=sodium(b,"other-sodium.jar"),world=new File(instances.gameDirectory(a.getString("id")),"saves/world/level.dat");world.getParentFile().mkdirs();Files.write(world.toPath(),"WORLD".getBytes(StandardCharsets.UTF_8));String original=RuntimeFiles.sha256(bad,limit()),otherHash=RuntimeFiles.sha256(other,limit());a.getJSONArray("mods").put(record(bad));instances.replace(a.getString("id"),a);
        assertEquals(1,installer.quarantineIncompatible(a.getString("id")));assertFalse(bad.exists());JSONObject saved=instances.get(a.getString("id")).getJSONArray("mods").getJSONObject(0);assertFalse(saved.getBoolean("enabled"));assertTrue(saved.getBoolean("quarantined"));File kept=RuntimeFiles.safe(instances.directory(a.getString("id")),saved.getString("sourcePath"));assertEquals(original,RuntimeFiles.sha256(kept,limit()));assertEquals("WORLD",new String(Files.readAllBytes(world.toPath()),StandardCharsets.UTF_8));assertEquals(otherHash,RuntimeFiles.sha256(other,limit()));assertEquals(0,installer.quarantineIncompatible(a.getString("id")));
        instances=new NativeInstances(root);installer=new InstanceContentInstaller(instances,root,null,policy);assertEquals(0,installer.quarantineIncompatible(a.getString("id")));assertEquals(1,instances.get(a.getString("id")).getJSONArray("compatibilityActions").length());assertTrue(new File(instances.directory(a.getString("id")),"content/history").listFiles().length>0);
    }
    @Test public void renamedManualJarIsDetectedByManifestAndCannotBeEnabledOrRestored()throws Exception{
        File bad=sodium(a,"Totally Renamed.jar");assertEquals(1,installer.quarantineIncompatible(a.getString("id")));JSONObject row=find(a,bad.getName());assertTrue(row.getBoolean("blocked"));assertTrue(row.getBoolean("manual"));assertEquals("QUARANTINED · INCOMPATIBLE",InstanceModInventory.stateLabel(row));String project=row.getString("projectId");
        IOException denied=assertThrows(IOException.class,()->installer.toggle(a.getString("id"),project,false));assertTrue(denied.getMessage().contains("INCOMPATIBLE QUEST MOD"));assertFalse(bad.exists());installer.toggle(a.getString("id"),project,true);row=find(a,bad.getName());assertTrue(row.getBoolean("removed"));assertTrue(row.getBoolean("blocked"));assertEquals("REMOVED · RESTORE BLOCKED",InstanceModInventory.stateLabel(row));assertThrows(IOException.class,()->installer.toggle(a.getString("id"),project,false));assertFalse(bad.exists());
    }
    @Test public void knownRetainedRecordIsBlockedWithoutPretendingItIsInstalled()throws Exception{
        File bad=sodium(a,"sodium.jar");JSONObject removed=record(bad).put("removed",true).put("enabled",false);File retained=RuntimeFiles.safe(instances.directory(a.getString("id")),removed.getString("sourcePath"));retained.getParentFile().mkdirs();Files.move(bad.toPath(),retained.toPath());a.put("removedMods",new JSONArray().put(removed));instances.replace(a.getString("id"),a);
        JSONObject row=find(a,"sodium.jar");assertFalse(row.getBoolean("installed"));assertTrue(row.getBoolean("present"));assertTrue(row.getBoolean("removed"));assertTrue(row.getBoolean("blocked"));assertTrue(InstanceModInventory.summary(new JSONArray().put(row)).contains("0 active"));assertThrows(IOException.class,()->installer.toggle(a.getString("id"),"AANobbMI",false));
    }
    @Test public void liveFileWinsOverStaleRemovedHistoryWithoutDuplicateCounts()throws Exception{
        File bad=sodium(a,"sodium.jar");a.put("removedMods",new JSONArray().put(record(bad).put("removed",true)));instances.replace(a.getString("id"),a);JSONArray rows=InstanceModInventory.scan(instances,a,policy);assertEquals(1,rows.length());assertTrue(rows.getJSONObject(0).getBoolean("installed"));assertFalse(rows.getJSONObject(0).optBoolean("removed"));
    }
    @Test public void noMutationWhileGameLeaseIsHeld()throws Exception{
        File bad=sodium(a,"sodium.jar");try(RuntimeLease game=RuntimeLease.acquire(instances.directory(a.getString("id")))){assertThrows(IOException.class,()->installer.quarantineIncompatible(a.getString("id")));}assertTrue(bad.exists());assertEquals(0,instances.get(a.getString("id")).getJSONArray("mods").length());
    }
    @Test public void failedReceiptCommitRollsBackQuarantineAndMetadata()throws Exception{
        File bad=sodium(a,"sodium.jar");String pin=RuntimeFiles.sha256(bad,limit());installer=new InstanceContentInstaller(instances,root,(next,tx)->{throw new IOException("Injected receipt failure");},policy);assertThrows(IOException.class,()->installer.quarantineIncompatible(a.getString("id")));assertEquals(pin,RuntimeFiles.sha256(bad,limit()));assertEquals(0,instances.get(a.getString("id")).getJSONArray("mods").length());assertFalse(new File(instances.directory(a.getString("id")),"content-transaction.json").exists());
    }
    @Test public void dependentMustBeManagedBeforeQuarantineRatherThanLeavingBrokenSelection()throws Exception{
        File bad=sodium(a,"sodium.jar"),dependent=mod(a,"dependent.jar","dependent","1.0",new JSONObject().put("sodium",">=0.8"));IOException issue=assertThrows(IOException.class,()->installer.quarantineIncompatible(a.getString("id")));assertTrue(issue.getMessage().contains("dependents"));assertTrue(bad.isFile());assertTrue(dependent.isFile());
    }
    @Test public void repairOrForgedInstallPlanIsRejectedBeforeAnyDownload()throws Exception{
        File bad=sodium(a,"sodium.jar");JSONObject plan=new JSONObject().put("instanceId",a.getString("id")).put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5").put("quest",true).put("acceptUnknownCompatibility",true).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(a)).put("requiredJava",21).put("files",new JSONArray().put(record(bad)));
        try(RuntimeFiles files=new RuntimeFiles(new File(root,"test-cache"),null,(RuntimeFiles.AssetSource)null)){IOException issue=assertThrows(IOException.class,()->installer.install(plan,files));assertTrue(issue.getMessage().contains("sodium-upstream-0.8.14-pojav"));}assertTrue(bad.exists());assertEquals(0,instances.get(a.getString("id")).getJSONArray("mods").length());
    }
    @Test public void corruptManualAndRetainedFilesRemainVisibleWithSafeErrors()throws Exception{
        File file=new File(instances.gameDirectory(a.getString("id")),"mods/broken.jar");file.getParentFile().mkdirs();Files.write(file.toPath(),"BROKEN".getBytes(StandardCharsets.UTF_8));JSONObject row=find(a,"broken.jar");assertTrue(row.has("metadataError"));assertFalse(row.optBoolean("blocked"));installer.toggle(a.getString("id"),row.getString("projectId"),true);assertTrue(find(a,"broken.jar").getBoolean("removed"));
    }
    @Test public void emptyApprovedBaselineAndMetadataMatchNeverAuthorizeKnownBadSodium()throws Exception{
        JSONObject api=new JSONObject().put("project_id","AANobbMI").put("id","rkdTcxoT").put("version_number","mc1.21.11-0.8.14-fabric").put("version_type","release").put("date_published","2026-08-28T21:00:18Z").put("game_versions",new JSONArray().put("1.21.11")).put("loaders",new JSONArray().put("fabric")).put("files",new JSONArray());
        assertNotNull(policy.rejection(a,api));assertThrows(IOException.class,()->policy.newest(a,new JSONArray().put(api)));assertEquals(0,policy.baseline(a,true).getInt("installedCount"));assertNull(policy.rejection(new JSONObject(a.toString()).put("minecraftVersion","1.21.10"),api));
    }
}
