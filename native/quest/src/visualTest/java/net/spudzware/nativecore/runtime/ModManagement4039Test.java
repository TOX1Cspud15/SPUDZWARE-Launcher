package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class ModManagement4039Test {
    private File root;private NativeInstances instances;private InstanceContentInstaller installer;private JSONObject a,b;
    private long limit(){return System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);}
    @Before public void setup()throws Exception{root=Files.createTempDirectory("mods4039").toFile();instances=new NativeInstances(root);installer=new InstanceContentInstaller(instances,root);a=NativeInstances.create("A","1.21.11",1536).put("loader","fabric").put("loaderVersion","0.19.5");b=NativeInstances.create("B","1.21.10",1536).put("loader","fabric").put("loaderVersion","0.18.4");instances.add(a);instances.add(b);instances.select(a.getString("id"));}
    private File jar(JSONObject p,String name,String id,JSONObject depends)throws Exception{File f=new File(instances.gameDirectory(p.getString("id")),"mods/"+name);f.getParentFile().mkdirs();try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(f))){zip.putNextEntry(new ZipEntry("fabric.mod.json"));zip.write(new JSONObject().put("schemaVersion",1).put("id",id).put("name","Readable "+id).put("version","1.0").put("depends",depends).toString().getBytes(StandardCharsets.UTF_8));zip.closeEntry();}return f;}
    private JSONObject item(JSONObject p,String name)throws Exception{JSONArray rows=InstanceModInventory.scan(instances,instances.get(p.getString("id")));for(int i=0;i<rows.length();i++)if(name.equals(rows.getJSONObject(i).optString("filename")))return rows.getJSONObject(i);throw new AssertionError("Missing inventory file "+name);}
    @Test public void manualModToggleUninstallRestoreSurvivesRestartAndPreservesOtherInstance()throws Exception{
        File f=jar(a,"My Manual Mod.jar","manual_mod",new JSONObject()),other=jar(b,"other.jar","other",new JSONObject()),world=new File(instances.gameDirectory(a.getString("id")),"saves/world/level.dat");world.getParentFile().mkdirs();Files.write(world.toPath(),"WORLD".getBytes(StandardCharsets.UTF_8));String otherHash=RuntimeFiles.sha256(other,limit());
        JSONObject inventory=item(a,f.getName());assertEquals("Readable manual_mod",inventory.getString("name"));assertEquals("Manual import",inventory.getString("provenance"));String project=inventory.getString("projectId");
        installer.toggle(a.getString("id"),project,false);assertFalse(f.exists());assertFalse(instances.get(a.getString("id")).getJSONArray("mods").getJSONObject(0).getBoolean("enabled"));
        instances=new NativeInstances(root);installer=new InstanceContentInstaller(instances,root);installer.toggle(a.getString("id"),project,false);assertTrue(f.isFile());
        installer.toggle(a.getString("id"),project,true);assertFalse(f.exists());assertTrue(item(a,f.getName()).getBoolean("removed"));
        installer.toggle(a.getString("id"),project,false);assertTrue(f.isFile());assertEquals(0,instances.get(a.getString("id")).getJSONArray("removedMods").length());assertEquals(otherHash,RuntimeFiles.sha256(other,limit()));assertEquals("WORLD",new String(Files.readAllBytes(world.toPath()),StandardCharsets.UTF_8));assertEquals(0,instances.get(b.getString("id")).getJSONArray("mods").length());
        assertTrue(new File(instances.directory(a.getString("id")),"content/history").listFiles().length>=4);
    }
    @Test public void dependencyRemovalExplainsDependentWithoutChangingFiles()throws Exception{
        File library=jar(a,"library.jar","needed",new JSONObject()),client=jar(a,"client.jar","client",new JSONObject().put("needed","*"));String project=item(a,library.getName()).getString("projectId");
        IOException blocked=assertThrows(IOException.class,()->installer.toggle(a.getString("id"),project,true));assertTrue(blocked.getMessage().contains("client"));assertTrue(blocked.getMessage().contains("needed"));assertTrue(library.isFile());assertTrue(client.isFile());assertEquals(0,instances.get(a.getString("id")).getJSONArray("mods").length());
    }
    @Test public void activeRuntimeLeasePreventsMutation()throws Exception{
        File f=jar(a,"client.jar","client",new JSONObject());String project=item(a,f.getName()).getString("projectId");try(RuntimeLease game=RuntimeLease.acquire(instances.directory(a.getString("id")))){assertThrows(IOException.class,()->installer.toggle(a.getString("id"),project,true));}assertTrue(f.exists());
    }
    @Test public void failedReceiptCommitRollsBackModAndMetadata()throws Exception{
        File f=jar(a,"client.jar","client",new JSONObject());String project=item(a,f.getName()).getString("projectId");InstanceContentInstaller failing=new InstanceContentInstaller(instances,root,(next,tx)->{throw new IOException("Injected receipt failure");});
        assertThrows(IOException.class,()->failing.toggle(a.getString("id"),project,true));assertTrue(f.isFile());assertEquals(0,instances.get(a.getString("id")).getJSONArray("mods").length());assertFalse(new File(instances.directory(a.getString("id")),"content-transaction.json").exists());
    }
    @Test public void requiredRuntimeFileCannotBeToggledOrUninstalled()throws Exception{
        File f=jar(a,"vivecraft.jar","vivecraft",new JSONObject()),instanceRoot=instances.directory(a.getString("id"));String generation=UUID.randomUUID().toString();File dir=ManagedRuntimePaths.generation(instanceRoot,generation);
        RuntimeFiles.write(new File(dir,"installed.json"),new JSONObject().put("questVrRuntime",new JSONObject().put("vivecraftInstalledFile",f.getName())).put("userModFiles",new JSONArray()).put("profile",new JSONObject().put("javaMajor",21)));
        RuntimeFiles.write(new File(dir,"managed-mods.json"),new JSONObject().put(f.getName(),RuntimeFiles.sha256(f,limit())));RuntimeFiles.write(new File(instanceRoot,"runtime4010/current.json"),new JSONObject().put("generation",generation));
        JSONObject row=item(a,f.getName());assertTrue(row.getBoolean("protected"));assertEquals("Bundled runtime",row.getString("provenance"));assertThrows(IOException.class,()->installer.toggle(a.getString("id"),row.getString("projectId"),false));assertThrows(IOException.class,()->installer.toggle(a.getString("id"),row.getString("projectId"),true));assertTrue(f.isFile());
    }
    @Test public void unknownManualMetadataStillVisibleAndCanBeUninstalledReversibly()throws Exception{
        File f=new File(instances.gameDirectory(a.getString("id")),"mods/unknown.jar");f.getParentFile().mkdirs();Files.write(f.toPath(),"NOT A ZIP".getBytes(StandardCharsets.UTF_8));JSONObject row=item(a,f.getName());assertEquals("UNKNOWN",row.getString("version"));assertTrue(row.has("metadataError"));installer.toggle(a.getString("id"),row.getString("projectId"),true);assertFalse(f.isFile());assertTrue(item(a,f.getName()).getBoolean("removed"));
    }
    @Test public void modifiedRetainedFileIsNotSilentlyAcceptedOnEnable()throws Exception{
        File f=jar(a,"client.jar","client",new JSONObject());String project=item(a,f.getName()).getString("projectId");installer.toggle(a.getString("id"),project,false);JSONObject saved=instances.get(a.getString("id")).getJSONArray("mods").getJSONObject(0);Files.write(RuntimeFiles.safe(instances.directory(a.getString("id")),saved.getString("sourcePath")).toPath(),"CHANGED".getBytes(StandardCharsets.UTF_8));assertThrows(IOException.class,()->installer.toggle(a.getString("id"),project,false));assertFalse(f.exists());
    }
    @Test public void requiredRuntimeHealthUsesOnlySameInstanceAndReceiptHistory()throws Exception {
        File f=jar(a,"vivecraft.jar","vivecraft",new JSONObject()),instanceRoot=instances.directory(a.getString("id"));String generation=UUID.randomUUID().toString(),session="20261016-120627-"+UUID.randomUUID();File dir=ManagedRuntimePaths.generation(instanceRoot,generation);
        RuntimeFiles.write(new File(dir,"installed.json"),new JSONObject().put("questVrRuntime",new JSONObject().put("vivecraftInstalledFile",f.getName())).put("userModFiles",new JSONArray()));RuntimeFiles.write(new File(dir,"managed-mods.json"),new JSONObject().put(f.getName(),RuntimeFiles.sha256(f,limit())));RuntimeFiles.write(new File(instanceRoot,"runtime4010/current.json"),new JSONObject().put("generation",generation));
        RuntimeFiles.write(new File(instanceRoot,"launches/current.json"),new JSONObject().put("sessionId",session));File evidence=new File(instanceRoot,"launches/"+session);JSONObject info=new JSONObject().put("instanceId",a.getString("id")).put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5").put("receiptGeneration",generation);RuntimeFiles.write(new File(evidence,"instance.json"),info);RuntimeFiles.write(new File(evidence,"runtime.json"),new JSONObject().put("state","FAILED").put("classification","ANDROID_LOW_MEMORY").put("gameFramesObserved",true).put("facets",new JSONObject().put("Vivecraft","INITIALIZATION_OBSERVED").put("GameOpenXRInstance","CREATED")));
        JSONObject row=item(a,"vivecraft.jar");assertTrue(row.getString("runtimeLoaded").contains("observed"));assertTrue(row.getString("runtimeVrReady").contains("visibility unverified"));assertEquals("UNVERIFIED",row.getString("gameplayState"));
        info.put("receiptGeneration",UUID.randomUUID().toString());RuntimeFiles.write(new File(evidence,"instance.json"),info);row=item(a,"vivecraft.jar");assertTrue(row.getString("runtimeState").startsWith("HISTORICAL"));assertEquals("NOT OBSERVED",row.getString("runtimeLoaded"));assertEquals("NOT VERIFIED",row.getString("runtimeVrReady"));
    }

}
