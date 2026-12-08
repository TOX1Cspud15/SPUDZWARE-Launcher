package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.PackPresentation;
import net.spudzware.nativecore.ContentPolicy;
import net.spudzware.nativecore.NativeInstances;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

public class ModpackImport4116Test {
    @Rule public TemporaryFolder temp=new TemporaryFolder();

    @Test public void forgeLabelUsesTheArchiveEvenWhenFabricIsSelected()throws Exception{
        JSONObject requirements=ModpackImport.review(pack("forge","61.2.4",new JSONArray()));
        JSONObject fabric=new JSONObject().put("loader","fabric").put("minecraftVersion","26.3");
        JSONObject plan=new JSONObject().put("loader","fabric").put("packRequirements",requirements);
        assertEquals("forge",requirements.getString("loader"));
        assertEquals("PACK REQUIREMENTS: Minecraft 1.21.11 · FORGE 61.2.4 · Quest ARM64",PackPresentation.reviewedTarget(plan,fabric));
        JSONObject advertised=new JSONObject().put("display_categories",new JSONArray().put("adventure"))
            .put("categories",new JSONArray().put("forge"));
        assertEquals("FORGE",PackPresentation.advertisedLoaders(advertised));
        assertEquals("Loader shown in review",PackPresentation.advertisedLoaders(new JSONObject()));
        JSONObject release=new JSONObject().put("game_versions",new JSONArray().put("1.21.11"))
            .put("loaders",new JSONArray().put("forge"));
        assertTrue(ModpackReleasePolicy.matchesReleaseRequirements(release,requirements));
        release.put("loaders",new JSONArray().put("fabric"));
        assertFalse(ModpackReleasePolicy.matchesReleaseRequirements(release,requirements));
        assertEquals("neoforge",ModpackImport.review(pack("neoforge","21.11.48",new JSONArray())).getString("loader"));
    }

    @Test public void sizeHintsCanBeZeroMissingOrLargerThanOldLimit()throws Exception{
        JSONArray rows=new JSONArray().put(item("config/zero.txt").put("fileSize",0)).put(item("config/missing.txt"))
            .put(item("resourcepacks/large.zip").put("fileSize",180L*1024*1024));
        JSONObject plan=ModpackImport.review(pack("forge","61.2.4",rows));
        assertEquals(2,plan.getInt("unknownFileSizes"));
        assertEquals(180L*1024*1024,plan.getLong("downloadBytes"));
        IOException error=assertThrows(IOException.class,()->ModpackImport.review(pack("forge","61.2.4",new JSONArray()
            .put(item("resourcepacks/oversized.zip").put("fileSize",RuntimeFiles.MAX_ARTIFACT_BYTES+1)))));
        assertTrue(error.getMessage().contains("resourcepacks/oversized.zip"));
        assertThrows(IOException.class,()->ModpackImport.review(pack("forge","61.2.4",new JSONArray()
            .put(item("config/negative.txt").put("fileSize",-1)))));
    }

    @Test public void sizeUnknownStillStagesOnlyHashCheckedContent()throws Exception{
        File archive=pack("forge","61.2.4",new JSONArray().put(item("config/zero.txt").put("fileSize",0)));
        JSONObject plan=ModpackImport.review(archive);
        File cache=temp.newFolder();
        String hash=plan.getJSONArray("files").getJSONObject(0).getJSONObject("hashes").getString("sha512");
        Files.write(new File(cache,hash).toPath(),new byte[]{1,2,3});
        try(RuntimeFiles files=new RuntimeFiles(cache,null)){
            File staged=ModpackImport.stage(archive,plan,temp.newFolder(),files,false,Long.MAX_VALUE).get("config/zero.txt");
            assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(staged.toPath()));
        }
        plan.getJSONArray("files").getJSONObject(0).getJSONObject("hashes").put("sha1","0".repeat(40));
        try(RuntimeFiles files=new RuntimeFiles(cache,null)){
            assertThrows(IOException.class,()->ModpackImport.stage(archive,plan,temp.newFolder(),files,false,Long.MAX_VALUE));
        }
    }

    @Test public void largeDownloadedJarStagesAndStillChecksNativeEntries()throws Exception{
        File jar=temp.newFile();
        // Three stored assets make a real archive larger than the former 128 MiB cap.
        byte[] block=new byte[64*1024];
        int blocksPerAsset=43*1024*1024/block.length;
        java.util.zip.CRC32 crc=new java.util.zip.CRC32();
        for(int i=0;i<blocksPerAsset;i++)crc.update(block);
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(jar.toPath()))){
            for(int i=0;i<3;i++){
                ZipEntry asset=new ZipEntry("assets/test/asset-"+i+".bin");
                asset.setMethod(ZipEntry.STORED);
                asset.setSize((long)blocksPerAsset*block.length);
                asset.setCrc(crc.getValue());
                zip.putNextEntry(asset);
                for(int n=0;n<blocksPerAsset;n++)zip.write(block);
                zip.closeEntry();
            }
        }
        assertTrue(jar.length()>128L*1024*1024);
        assertThrows(IOException.class,()->MobileModPolicy.inspect(jar));
        File cache=temp.newFolder(),staging=temp.newFolder();
        String hash=RuntimeFiles.digest(jar,"SHA-512",Long.MAX_VALUE);
        Files.move(jar.toPath(),new File(cache,hash).toPath());
        JSONObject row=item("mods/large-mod.jar").put("hashes",new JSONObject().put("sha512",hash));
        File archive=pack("forge","61.2.4",new JSONArray().put(row));
        try(RuntimeFiles files=new RuntimeFiles(cache,null)){
            File staged=ModpackImport.stage(archive,ModpackImport.review(archive),staging,files,false,Long.MAX_VALUE).get("mods/large-mod.jar");
            assertEquals(hash,RuntimeFiles.digest(staged,"SHA-512",Long.MAX_VALUE));
        }

        File nativeJar=temp.newFile();
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(nativeJar.toPath()))){
            zip.putNextEntry(new ZipEntry("native/test.dll"));
            zip.write(1);
        }
        IOException rejected=assertThrows(IOException.class,()->MobileModPolicy.inspectContent(nativeJar,"mods/native.jar",Long.MAX_VALUE));
        assertTrue(rejected.getMessage().contains("mods/native.jar"));
        assertTrue(rejected.getMessage().contains("platform binaries"));
    }

    @Test public void largerModLimitStillRejectsOversizedExpandedEntries()throws Exception{
        File archive=temp.newFile();
        byte[] block=new byte[64*1024];
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(archive.toPath()))){
            zip.putNextEntry(new ZipEntry("assets/too-large.bin"));
            for(int i=0;i<=128*1024*1024/block.length;i++)zip.write(block);
        }
        IOException rejected=assertThrows(IOException.class,()->MobileModPolicy.inspectContent(archive,"mods/oversized.jar",Long.MAX_VALUE));
        assertTrue(rejected.getMessage().contains("mods/oversized.jar"));
        assertTrue(rejected.getMessage().contains("decompression limit"));
    }

    @Test public void questPackCanResumeOnlyAfterApprovalToExcludeNativeMod()throws Exception{
        File root=temp.newFolder(),cache=new File(root,"minecraft-runtime-cache/artifacts");
        assertTrue(cache.mkdirs());
        String blocked="physics-mod-3.0.14-mc-1.20.1-forge.jar",allowed="normal-mod.jar";
        File nativeJar=testJar("native/windows/PhysX.dll","fixture");
        File normalJar=testJar("META-INF/mods.toml","[[mods]]\nmodId=\"normal_mod\"\nversion=\"1.0\"");
        JSONArray rows=new JSONArray().put(cachedMod(cache,nativeJar,blocked)).put(cachedMod(cache,normalJar,allowed));
        File archive=pack("forge","61.2.4",rows);
        String packHash=RuntimeFiles.digest(archive,"SHA-512",Long.MAX_VALUE);
        RuntimeFiles.copy(archive,new File(cache,packHash));
        NativeInstances instances=new NativeInstances(root);
        JSONObject instance=NativeInstances.create("Native review","1.21.11",2048).put("loader","forge").put("loaderVersion","61.2.4");
        instances.add(instance);
        String id=instance.getString("id");
        JSONObject pack=new JSONObject().put("projectId","Fixture").put("versionId","release").put("name","Fixture")
            .put("pack",true).put("filename","fixture.mrpack").put("sha512",packHash).put("size",archive.length())
            .put("url","https://cdn.modrinth.com/data/fixture.mrpack");
        JSONObject plan=new JSONObject().put("instanceId",id).put("minecraftVersion","1.21.11").put("loader","forge")
            .put("pack",true).put("quest",true).put("acceptUnknownCompatibility",true).put("requiredJava",21)
            .put("files",new JSONArray().put(pack));
        InstanceContentInstaller installer=new InstanceContentInstaller(instances,root);
        File live=new File(instances.gameDirectory(id),"mods");
        try(RuntimeFiles files=new RuntimeFiles(cache,null)){
            PackStaging.Attention error=assertThrows(PackStaging.Attention.class,()->installer.install(plan,files));
            assertTrue(error.getMessage().contains(blocked));
            assertFalse(new File(live,allowed).exists());
            assertFalse(new File(live,blocked).exists());
            JSONObject proposal=PackStaging.resolve(instances,id);
            assertTrue(proposal.getString("summary"),proposal.getBoolean("recommended"));
            assertEquals(1,proposal.getJSONArray("removals").length());
            assertEquals(blocked,proposal.getJSONArray("removals").getJSONObject(0).getString("filename"));
            assertThrows(IOException.class,()->PackStaging.apply(instances,id,"unapproved"));
            PackStaging.apply(instances,id,proposal.getString("id"));
            PackStaging.discard(instances,id);
            installer.install(plan,files);
            assertTrue(new File(live,allowed).isFile());
            assertFalse(new File(live,blocked).exists());
            assertEquals(packHash,RuntimeFiles.digest(archive,"SHA-512",Long.MAX_VALUE));
        }
    }

    private File testJar(String entry,String contents)throws IOException{
        File file=temp.newFile();
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(file.toPath()))){
            zip.putNextEntry(new ZipEntry(entry));
            zip.write(contents.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    private JSONObject cachedMod(File cache,File source,String name)throws Exception{
        String hash=RuntimeFiles.digest(source,"SHA-512",Long.MAX_VALUE);
        RuntimeFiles.copy(source,new File(cache,hash));
        return item("mods/"+name).put("hashes",new JSONObject().put("sha512",hash)).put("fileSize",source.length());
    }

    @Test public void packSeedsEmiDataInTheGameRootAndKeepsPlayerChanges()throws Exception{
        File root=temp.newFolder(),cache=new File(root,"minecraft-runtime-cache/artifacts");
        assertTrue(cache.mkdirs());
        String defaults="{\"favorites\":[]}",playerData="{\"favorites\":[\"player bookmark\"]}";
        File archive=pack("forge","61.2.4",new JSONArray(),"client-overrides/emi.json",defaults);
        assertEquals("emi.json",ModpackImport.path("emi.json"));
        for(String unsafe:new String[]{"../emi.json","emi.json/child","launcher.json","saves/world/level.dat"})
            assertThrows(IOException.class,()->ModpackImport.path(unsafe));
        String packHash=RuntimeFiles.digest(archive,"SHA-512",Long.MAX_VALUE);
        RuntimeFiles.copy(archive,new File(cache,packHash));
        NativeInstances instances=new NativeInstances(root);
        JSONObject instance=NativeInstances.create("EMI fixture","1.21.11",2048).put("loader","forge").put("loaderVersion","61.2.4");
        instances.add(instance);
        String id=instance.getString("id");
        JSONObject item=new JSONObject().put("projectId","EMIFixture").put("versionId","release").put("name","EMI fixture")
            .put("pack",true).put("filename","emi-fixture.mrpack").put("sha512",packHash).put("size",archive.length())
            .put("url","https://cdn.modrinth.com/data/emi-fixture.mrpack");
        JSONObject plan=new JSONObject().put("instanceId",id).put("minecraftVersion","1.21.11").put("loader","forge")
            .put("pack",true).put("quest",true).put("acceptUnknownCompatibility",true).put("requiredJava",21)
            .put("files",new JSONArray().put(item));
        File emi=new File(instances.gameDirectory(id),"emi.json");
        InstanceContentInstaller installer=new InstanceContentInstaller(instances,root);
        try(RuntimeFiles files=new RuntimeFiles(cache,null)){
            installer.install(plan,files);
            assertEquals(defaults,new String(Files.readAllBytes(emi.toPath()),StandardCharsets.UTF_8));
            Files.write(emi.toPath(),playerData.getBytes(StandardCharsets.UTF_8));
            installer.install(plan.put("allowConfigOverwrite",true),files);
            assertEquals(playerData,new String(Files.readAllBytes(emi.toPath()),StandardCharsets.UTF_8));
            installer.toggle(id,"EMIFixture",true);
            assertEquals(playerData,new String(Files.readAllBytes(emi.toPath()),StandardCharsets.UTF_8));
        }
    }

    @Test public void questArchivesUseTheirVerifiedIdentityAsTheLocalFilename()throws Exception{
        File archive=pack("forge","61.2.4",new JSONArray());
        String pin=RuntimeFiles.digest(archive,"SHA-512",Long.MAX_VALUE);
        String local=ModpackReleasePolicy.questArchiveStorageName(pin);
        assertEquals(local,ContentPolicy.fileName(local));
        assertNotEquals(local,ModpackReleasePolicy.questArchiveStorageName("b".repeat(128)));
        assertThrows(IOException.class,()->ModpackReleasePolicy.questArchiveStorageName("../pack"));
        for(String name:new String[]{"Sky Islands (Quest).mrpack","Montée des îles [VR].mrpack","a".repeat(180)+".mrpack","../escape.mrpack"}){
            JSONObject candidate=new JSONObject().put("filename",name).put("primary",true)
                .put("hashes",new JSONObject().put("sha512",pin));
            JSONObject release=new JSONObject().put("files",new JSONArray().put(candidate));
            assertThrows(IOException.class,()->ContentPolicy.fileName("Example-"+name));
            assertEquals(local,ModpackReleasePolicy.questArchiveStorageName(
                ModpackReleasePolicy.archive(release).getJSONObject("hashes").getString("sha512")));
        }

        File root=temp.newFolder(),cache=new File(root,"minecraft-runtime-cache/artifacts");
        assertTrue(cache.mkdirs());
        RuntimeFiles.copy(archive,new File(cache,pin));
        NativeInstances instances=new NativeInstances(new File(root,"native-content"));
        JSONObject instance=NativeInstances.create("Islands","1.21.11",2048).put("loader","forge").put("loaderVersion","61.2.4");
        instances.add(instance);
        String id=instance.getString("id");
        JSONObject item=new JSONObject().put("projectId","Example").put("versionId","release")
            .put("name","Sky Islands (Quest)").put("pack",true).put("filename",local).put("sha512",pin)
            .put("size",archive.length()).put("url","https://cdn.modrinth.com/data/Sky%20Islands%20(Quest).mrpack");
        JSONObject plan=new JSONObject().put("instanceId",id).put("minecraftVersion","1.21.11").put("loader","forge")
            .put("pack",true).put("quest",true).put("acceptUnknownCompatibility",true).put("requiredJava",21)
            .put("files",new JSONArray().put(item));
        try(RuntimeFiles files=new RuntimeFiles(cache,null)){
            JSONObject record=new InstanceContentInstaller(instances,root).install(plan,files).getJSONArray("mods").getJSONObject(0);
            assertEquals("Sky Islands (Quest)",record.getString("name"));
            assertEquals("content/packs/"+local,record.getString("sourcePath"));
            File installed=new File(instances.directory(id),record.getString("sourcePath"));
            assertEquals(pin,RuntimeFiles.digest(installed,"SHA-512",Long.MAX_VALUE));
        }
    }

    private JSONObject item(String path)throws Exception{
        JSONObject hashes=new JSONObject();
        for(String algorithm:new String[]{"SHA-1","SHA-512"})
            hashes.put(algorithm.toLowerCase().replace("-",""),RuntimeFiles.hex(MessageDigest.getInstance(algorithm).digest(new byte[]{1,2,3})));
        return new JSONObject().put("path",path).put("hashes",hashes)
            .put("downloads",new JSONArray().put("https://cdn.modrinth.com/data/file"));
    }

    private File pack(String loader,String version,JSONArray rows)throws Exception{
        return pack(loader,version,rows,null,null);
    }

    private File pack(String loader,String version,JSONArray rows,String overridePath,String overrideContents)throws Exception{
        File archive=temp.newFile();
        JSONObject index=new JSONObject().put("formatVersion",1).put("game","minecraft").put("name","Fixture")
            .put("files",rows).put("dependencies",new JSONObject().put("minecraft","1.21.11").put(loader,version));
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(archive.toPath()))){
            zip.putNextEntry(new ZipEntry("modrinth.index.json"));
            zip.write(index.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            if(overridePath!=null){
                zip.putNextEntry(new ZipEntry(overridePath));
                zip.write(overrideContents.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return archive;
    }
}
