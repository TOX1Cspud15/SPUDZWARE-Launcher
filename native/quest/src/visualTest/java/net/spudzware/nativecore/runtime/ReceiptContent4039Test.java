package net.spudzware.nativecore.runtime;

import android.content.Context;
import net.spudzware.nativecore.NativeInstances;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.lang.reflect.Method;
import java.util.*;
import static org.junit.Assert.*;

/** Real production receipt reconciliation with a filesystem verifier; Java/native device checks are not mocked as passed. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class ReceiptContent4039Test {
    private Context context;private NativeInstances instances;private File files;private Fixture runtime;
    private long limit(){return System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);}
    private File file(String relative,String text)throws Exception{File f=RuntimeFiles.safe(files,relative);f.getParentFile().mkdirs();Files.write(f.toPath(),text.getBytes(java.nio.charset.StandardCharsets.UTF_8));return f;}
    private JSONObject row(File f)throws Exception{return new JSONObject().put("path",RuntimeFiles.relative(files,f)).put("size",f.length()).put("sha256",RuntimeFiles.sha256(f,limit()));}
    private class Fixture extends SpudzwareMinecraftRuntime {
        Fixture()throws Exception{super(ReceiptContent4039Test.this.context,ReceiptContent4039Test.this.instances,true,new RuntimeDevice("arm64-v8a",34,0x30002,8192),RuntimeManifest.load(ReceiptContent4039Test.this.context),ReceiptContent4039Test.this.files);}
        @Override protected JSONObject verifyReceipt(JSONObject instance,JSONObject receipt,RuntimeFiles.Progress progress)throws Exception {
            ManagedRuntimePaths.migrateReceipt(files,instances.directory(instance.getString("id")),receipt);
            QuestReceiptRecovery.validate(receipt,instance,receipt.getString("generation"));
            File meta=ManagedRuntimePaths.metadata(files,instances.directory(instance.getString("id")),receipt);
            if(!RuntimeFiles.object(meta).getString("id").equals(instance.getString("minecraftVersion")))throw new IOException("Minecraft metadata mismatch");
            for(int i=0;i<receipt.getJSONArray("files").length();i++){JSONObject r=receipt.getJSONArray("files").getJSONObject(i);File f=RuntimeFiles.safe(files,r.getString("path"));if(!RuntimeFiles.sha256(f,limit()).equals(r.getString("sha256")))throw new IOException("Checksum mismatch");}
            return receipt;
        }
    }
    @Before public void setup()throws Exception{context=RuntimeEnvironment.getApplication();files=context.getFilesDir();instances=new NativeInstances(context);runtime=new Fixture();}
    private JSONObject instance(String name,String mc)throws Exception{JSONObject p=NativeInstances.create(name,mc,1536).put("loader","fabric").put("loaderVersion","0.19.5");instances.add(p);return p;}
    private JSONObject install(JSONObject p)throws Exception {
        String id=p.getString("id"),gen=UUID.randomUUID().toString(),prefix="native-content/"+id+"/runtime4010/generations/"+gen+"/";
        File meta=file(prefix+"version.json",new JSONObject().put("id",p.getString("minecraftVersion")).toString()),core=file(prefix+"core.jar","immutable-core"),managed=file(prefix+"managed-mods.json","{}");
        Method method=SpudzwareMinecraftRuntime.class.getDeclaredMethod("coreFingerprint",JSONObject.class);method.setAccessible(true);
        JSONObject r=new JSONObject().put("schemaVersion",3).put("generation",gen).put("coreFingerprint",method.invoke(null,p)).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(p)).put("minecraftVersion",p.getString("minecraftVersion"))
            .put("metadataPath",meta.toString()).put("files",new JSONArray().put(row(meta)).put(row(core)).put(row(managed))).put("classpath",new JSONArray().put(core.toString())).put("mainClass","test.Main")
            .put("profile",new JSONObject().put("quest",true).put("complete",true).put("abi","arm64-v8a").put("javaMajor",21)).put("javaArtifact",new JSONObject()).put("javaHome",files.toString()).put("assetRoot",files.toString()).put("assetIndex","test").put("questRecipe",new JSONObject()).put("questVrRuntime",new JSONObject()).put("userModFiles",new JSONArray());
        QuestReceiptRecovery.write(managed.getParentFile(),r);RuntimeFiles.write(new File(instances.directory(id),"runtime4010/current.json"),new JSONObject().put("generation",gen));return r;
    }
    private JSONObject addMod(JSONObject p)throws Exception{File mod=file("native-content/"+p.getString("id")+"/game/mods/client.jar","mod bytes");JSONObject changed=new JSONObject(p.toString());changed.getJSONArray("mods").put(new JSONObject().put("projectId","test").put("filename",mod.getName()).put("name","Client").put("enabled",true).put("sha512",RuntimeFiles.digest(mod,"SHA-512",limit())));instances.replace(p.getString("id"),changed);return changed;}
    @Test public void reproducesOldOrderingAndRepairsModSelectionWithoutTouchingWorlds()throws Exception{
        JSONObject p=instance("My VR World","1.21.11"),old=install(p),changed=addMod(p);File world=file("native-content/"+p.getString("id")+"/game/saves/world/level.dat","WORLD");
        IOException original=assertThrows(IOException.class,()->QuestReceiptRecovery.validate(old,changed,old.getString("generation")));assertTrue(original.getMessage().contains("selection mismatch"));
        JSONObject receipt=runtime.verify(changed,null);assertEquals(SpudzwareMinecraftRuntime.selectionFingerprint(changed),receipt.getString("selectionFingerprint"));assertNotEquals(old.getString("generation"),receipt.getString("generation"));
        assertEquals("WORLD",new String(Files.readAllBytes(world.toPath()),java.nio.charset.StandardCharsets.UTF_8));assertTrue(new File(instances.directory(p.getString("id")),"runtime4010/generations/"+old.getString("generation")+"/installed.json").isFile());
        assertEquals(old.getString("generation"),RuntimeFiles.object(new File(runtime.runtimeBase(p),"current.json")).getString("previous"));
        assertTrue(new File(runtime.runtimeDirectory(p),"receipt-recovery-pin.json").isFile());
    }
    @Test public void versionOrInstanceMismatchCannotBeRestamped()throws Exception{
        JSONObject a=instance("A","1.21.11"),r=install(a),b=instance("B","1.21.10");install(b);
        JSONObject wrong=new JSONObject(a.toString()).put("minecraftVersion","1.21.10");instances.replace(a.getString("id"),wrong);assertThrows(IOException.class,()->runtime.verify(wrong,null));
        RuntimeFiles.write(new File(runtime.runtimeDirectory(b),"installed.json"),r);assertThrows(IOException.class,()->runtime.verify(b,null));
    }
    @Test public void corruptedOwnershipProofDoesNotActivateCandidate()throws Exception{
        JSONObject p=instance("A","1.21.11"),old=install(p),changed=addMod(p);Files.write(new File(runtime.runtimeDirectory(p),"managed-mods.json").toPath(),"{\"forged.jar\":\"bad\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThrows(IOException.class,()->runtime.verify(changed,null));assertEquals(old.getString("generation"),runtime.runtimeDirectory(p).getName());
    }
    @Test public void contentPointerRollsBackWithFilesAfterInterruptedCommit()throws Exception{
        JSONObject p=instance("A","1.21.11"),old=install(p),changed=addMod(p);instances.replace(p.getString("id"),p);
        try(InstanceTransaction tx=new InstanceTransaction(instances.directory(p.getString("id")),"content",limit())){runtime.stageContentChange(changed,tx);assertNotEquals(old.getString("generation"),runtime.runtimeDirectory(p).getName());}
        assertEquals(old.getString("generation"),runtime.runtimeDirectory(p).getName());assertEquals(0,instances.get(p.getString("id")).getJSONArray("mods").length());
    }
    private JSONObject sodiumReceipt(JSONObject p)throws Exception {
        File bad=new File(instances.gameDirectory(p.getString("id")),"mods/sodium.jar");bad.getParentFile().mkdirs();
        try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(new FileOutputStream(bad))){zip.putNextEntry(new java.util.zip.ZipEntry("fabric.mod.json"));zip.write("{\"schemaVersion\":1,\"id\":\"sodium\",\"version\":\"0.8.14+mc1.21.11\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));zip.closeEntry();}
        p.getJSONArray("mods").put(new JSONObject().put("projectId","AANobbMI").put("versionId","rkdTcxoT").put("filename","sodium.jar").put("enabled",true).put("sha512",RuntimeFiles.digest(bad,"SHA-512",limit())));instances.replace(p.getString("id"),p);
        JSONObject receipt=install(p);File managed=new File(runtime.runtimeDirectory(p),"managed-mods.json");RuntimeFiles.write(managed,new JSONObject().put("sodium.jar",RuntimeFiles.sha256(bad,limit())));
        receipt.getJSONArray("files").remove(2);receipt.getJSONArray("files").put(row(managed)).put(row(bad));receipt.put("userModFiles",new JSONArray().put("sodium.jar"));QuestReceiptRecovery.write(managed.getParentFile(),receipt);runtime.trimDiscretionaryMemory();return receipt;
    }
    @Test public void quarantineCommitsMatchingReceiptAndPreservesPreviousGeneration()throws Exception {
        JSONObject p=instance("My VR World","1.21.11"),old=sodiumReceipt(p);QuestModCompatibility policy=QuestModCompatibility.load(context);
        InstanceContentInstaller installer=new InstanceContentInstaller(instances,files,runtime::stageContentChange,policy);assertEquals(1,installer.quarantineIncompatible(p.getString("id")));
        JSONObject current=instances.get(p.getString("id")),receipt=runtime.verify(current,null);assertEquals(SpudzwareMinecraftRuntime.selectionFingerprint(current),receipt.getString("selectionFingerprint"));assertNotEquals(old.getString("generation"),receipt.getString("generation"));assertEquals(0,receipt.getJSONArray("userModFiles").length());assertFalse(new File(instances.gameDirectory(p.getString("id")),"mods/sodium.jar").exists());assertEquals(old.getString("generation"),RuntimeFiles.object(new File(runtime.runtimeBase(p),"current.json")).getString("previous"));
    }
    @Test public void interruptedQuarantineRollsBackReceiptPointerFilesAndMetadataTogether()throws Exception {
        JSONObject p=instance("My VR World","1.21.11"),old=sodiumReceipt(p);QuestModCompatibility policy=QuestModCompatibility.load(context);
        InstanceContentInstaller installer=new InstanceContentInstaller(instances,files,(next,tx)->{runtime.stageContentChange(next,tx);throw new IOException("Injected interruption after pointer write");},policy);
        assertThrows(IOException.class,()->installer.quarantineIncompatible(p.getString("id")));assertEquals(old.getString("generation"),runtime.runtimeDirectory(p).getName());assertTrue(new File(instances.gameDirectory(p.getString("id")),"mods/sodium.jar").isFile());assertTrue(instances.get(p.getString("id")).getJSONArray("mods").getJSONObject(0).getBoolean("enabled"));
    }

    @Test public void legacyAutoPerformanceModIsOptionalAndCanBeQuarantinedWithMatchingReceipt()throws Exception {
        JSONObject p=instance("Legacy My VR World","1.21.11"),old=sodiumReceipt(p);p.put("mods",new JSONArray());instances.replace(p.getString("id"),p);old.put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(p)).put("userModFiles",new JSONArray());old.getJSONObject("questRecipe").put("recommendedMods",new JSONArray().put(new JSONObject().put("filename","sodium.jar")));QuestReceiptRecovery.write(runtime.runtimeDirectory(p),old);runtime.trimDiscretionaryMemory();
        assertEquals("Auto-performance · legacy recipe",InstanceModInventory.scan(instances,p).getJSONObject(0).getString("provenance"));
        assertFalse(InstanceModInventory.required(instances.directory(p.getString("id"))).contains("sodium.jar"));
        assertEquals(1,new InstanceContentInstaller(instances,files,runtime::stageContentChange,QuestModCompatibility.load(context)).quarantineIncompatible(p.getString("id")));
        JSONObject receipt=runtime.verify(instances.get(p.getString("id")),null);assertEquals(0,RuntimeFiles.object(new File(runtime.runtimeDirectory(p),"managed-mods.json")).length());assertEquals(0,receipt.getJSONArray("userModFiles").length());
    }
    @Test public void cachedOldReceiptCannotRestoreSodiumIntoLiveModsDirectory()throws Exception {
        JSONObject p=instance("A","1.21.11"),receipt=sodiumReceipt(p);File bad=new File(instances.gameDirectory(p.getString("id")),"mods/sodium.jar");String pin=RuntimeFiles.sha256(bad,limit()),path=RuntimeFiles.relative(files,bad);File cached=new File(files,"minecraft-runtime-cache/artifacts/"+pin);cached.getParentFile().mkdirs();Files.copy(bad.toPath(),cached.toPath());Files.delete(bad.toPath());
        receipt.getJSONObject("questVrRuntime").put("vivecraftInstalledFile","vivecraft.jar");receipt.getJSONObject("questRecipe").put("recommendedMods",new JSONArray().put(new JSONObject().put("filename","sodium.jar")));receipt.put("repairSources",new JSONArray().put(new JSONObject().put("path",path).put("artifact",new JSONObject().put("checksum",pin))));
        IOException blocked=assertThrows(IOException.class,()->QuestReceiptRecovery.restore(receipt,files,new File(files,"minecraft-runtime-cache"),instances.directory(p.getString("id")),runtime.runtimeDirectory(p),null,QuestModCompatibility.load(context),p));assertTrue(blocked.getMessage().contains("INCOMPATIBLE QUEST MOD"));assertFalse(bad.exists());assertTrue(cached.isFile());
    }

    @Test public void repairPreservesUnchangedExistingOptionalModWithoutRedownloadingOrCertifyingIt()throws Exception {
        JSONObject p=instance("A","1.21.11").put("recommendedMods",true);instances.replace(p.getString("id"),p);JSONObject old=install(p);File mod=new File(instances.gameDirectory(p.getString("id")),"mods/legacy.jar");mod.getParentFile().mkdirs();try(java.util.zip.ZipOutputStream zip=new java.util.zip.ZipOutputStream(new FileOutputStream(mod))){zip.putNextEntry(new java.util.zip.ZipEntry("fabric.mod.json"));zip.write("{\"schemaVersion\":1,\"id\":\"legacy_optional\",\"version\":\"1.0\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));zip.closeEntry();}
        String hash=RuntimeFiles.sha256(mod,limit());RuntimeFiles.write(new File(runtime.runtimeDirectory(p),"managed-mods.json"),new JSONObject().put("legacy.jar",hash));old.getJSONObject("questRecipe").put("recommendedMods",new JSONArray().put(new JSONObject().put("filename","legacy.jar")));File next=ManagedRuntimePaths.generation(instances.directory(p.getString("id")),UUID.randomUUID().toString());next.mkdirs();
        Method sync=SpudzwareMinecraftRuntime.class.getDeclaredMethod("syncMods",JSONObject.class,File.class,File.class,JSONArray.class,JSONArray.class,long.class,InstanceTransaction.class,JSONObject.class);sync.setAccessible(true);
        try(InstanceTransaction tx=new InstanceTransaction(instances.directory(p.getString("id")),"runtime",limit())){sync.invoke(runtime,p,instances.gameDirectory(p.getString("id")),next,new JSONArray(),new JSONArray(),limit(),tx,old);assertEquals(hash,RuntimeFiles.sha256(mod,limit()));assertEquals(hash,RuntimeFiles.object(new File(next,"managed-mods.json")).getString("legacy.jar"));}
    }

}
