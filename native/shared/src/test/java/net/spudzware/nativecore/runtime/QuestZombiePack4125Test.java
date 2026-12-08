package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.NativeInstances;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class QuestZombiePack4125Test {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void reviewedFmlSetupUsesTheSavedCompositionWithTheExactLauncher()throws Exception {
        String path=System.getProperty("spudzware.quest.forge.resume.fixture","");
        assumeTrue("Run with the approved Forge recipe and Minecraft metadata fixture",!path.isEmpty());
        File directory=new File(path);
        JSONObject recipe=RuntimeFiles.object(new File(directory,"reviewed-recipe.json"));
        JSONObject minecraft=RuntimeFiles.object(new File(directory,"official-minecraft.json"));
        RuntimeManifest manifest=new RuntimeManifest(RuntimeFiles.object(new File(directory,"runtime-manifest.json")));
        JSONObject instance=new JSONObject().put("minecraftVersion","1.20.1").put("loader","forge").put("loaderVersion","47.4.10");
        JSONObject actualLaunch=new JSONObject(recipe.getJSONObject("resolvedLoaderMetadata").toString());
        net.spudzware.nativecore.runtime.loader.ResolvedLoader loader=
            new net.spudzware.nativecore.runtime.loader.ResolvedLoader("forge","47.4.10",actualLaunch,null,null);
        net.spudzware.nativecore.runtime.vr.QuestVrRuntimeProfile profile=
            net.spudzware.nativecore.runtime.vr.SpudzwareVrRuntime.reviewedPack(instance,minecraft,loader,manifest,recipe);
        assertEquals("47.4.10",profile.value.getString("loaderVersion"));
        assertEquals("FORGE_CONNECTOR_OPENXR",profile.value.getString("vivecraftVariant"));
        assertFalse(profile.value.getJSONObject("validationResults").getBoolean("vrGameplayVerified"));
        actualLaunch.put("arguments",new JSONObject().put("game",new JSONArray().put("different")));
        assertThrows(java.io.IOException.class,()->net.spudzware.nativecore.runtime.vr.SpudzwareVrRuntime.reviewedPack(instance,minecraft,loader,manifest,recipe));
    }

    @Test public void exactPackResolvesAndInstallsWithOneVerifiedConnectorPair() throws Exception {
        String fixturePath = System.getProperty("spudzware.quest.zombie.fixture", "");
        assumeTrue("Run with the checksum-verified pack fixture", !fixturePath.isEmpty());
        File fixture = new File(fixturePath);
        File archive = new File(fixture, "Zombie Invade 100 Days 2.3.mrpack");
        File cache = new File(fixture, "fixture-cache");
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(3);
        assertEquals("08009b835fb731fde69cded2df4e6d75f270e8814315c4fb4471518b64940751c297b7d0180cb9c5d91cf6aaf6f6fbeafdcf0b9dd2bf56b7405b02c66d744f0c",
            RuntimeFiles.digest(archive, "SHA-512", deadline));
        JSONObject pack = ModpackImport.review(archive);
        assertEquals("1.20.1", pack.getString("minecraftVersion"));
        assertEquals("forge", pack.getString("loader"));
        assertEquals("47.4.10", pack.getString("loaderVersion"));

        String connector="Connector-1.0.0-beta.49+1.20.1.jar",api="fabric-api-0.92.6+1.11.15+1.20.1.jar";
        String connectorHash="c6f029b95bbb868a37eb3fe1dc71d696e7016584b10cadec36357b03c710f0f715d57c0bba5c467c0679bc32e6e5d8e366cf4edbb7d7b3edcf47f7794191e626";
        String apiHash="da1e59fa754edb24d8a3b6023ef648d6431a8297a9e873d18bfe866aca9384f491af1b438c2c4b75dbf9bd4b9a11daf717a8d1469e9efaed145e5c53f9cbcf37";
        String archiveHash=RuntimeFiles.digest(archive,"SHA-512",deadline);
        JSONArray pins=new JSONArray()
            .put(new JSONObject().put("filename",connector).put("checksum",connectorHash))
            .put(new JSONObject().put("filename",api).put("checksum",apiHash));
        File root=temp.newFolder(),localArtifacts=new File(root,"minecraft-runtime-cache/artifacts");
        RuntimeFiles.copy(new File(cache,connectorHash),new File(localArtifacts,connectorHash));
        RuntimeFiles.copy(new File(cache,apiHash),new File(localArtifacts,apiHash));
        RuntimeFiles.copy(archive,new File(cache,archiveHash));
        NativeInstances store=new NativeInstances(root);
        JSONObject profile=NativeInstances.create("Fixture", "1.20.1", 2048).put("loader","forge").put("loaderVersion","47.4.10")
            .put("modpackProjectId","l9m9tuPN").put("questStack",new JSONObject().put("requiredMods",pins)
                .put("compatibilityRuntime",new JSONObject().put("type","SINYTRA_CONNECTOR").put("fabricLoaderVersion","0.19.3")));
        store.add(profile);
        String id=profile.getString("id");
        File game=store.gameDirectory(id);
        JSONObject item=new JSONObject().put("pack",true).put("name","Zombie Invade 100 Days").put("filename","zombie-fixture.mrpack")
            .put("projectId","l9m9tuPN").put("versionId","M8j2mfGj").put("sha512",archiveHash).put("size",archive.length())
            .put("url","https://cdn.modrinth.com/data/l9m9tuPN/versions/M8j2mfGj/Zombie%20Invade%20100%20Days%202.3.mrpack");
        JSONObject plan=new JSONObject().put("instanceId",id).put("pack",true).put("quest",true).put("enableVr",true)
            .put("minecraftVersion","1.20.1").put("loader","forge").put("requiredJava",17)
            .put("acceptUnknownCompatibility",true).put("files",new JSONArray().put(item));
        assertTrue(QuestConnectorPack.matches(profile,plan));
        assertFalse(QuestConnectorPack.matches(profile,new JSONObject(plan.toString()).put("enableVr",false)));
        InstanceContentInstaller installer=new InstanceContentInstaller(store,root);
        StorageGuard.testProbe(file->64L*1024*1024*1024);
        try (RuntimeFiles files=new RuntimeFiles(cache,null)) {
            PackStaging.Attention blocked=assertThrows(PackStaging.Attention.class,()->installer.install(plan,files));
            assertTrue(blocked.getMessage().contains("physics-mod-3.0.14-mc-1.20.1-forge.jar"));
            assertFalse(new File(game,"mods/armorchroma-1.2.6.jar").exists());
            JSONObject proposal=PackStaging.resolve(store,id);
            assertTrue(proposal.getString("summary"),proposal.getBoolean("recommended"));
            Set<String> excluded=new HashSet<>();
            JSONArray removals=proposal.getJSONArray("removals");
            for(int i=0;i<removals.length();i++)excluded.add(removals.getJSONObject(i).getString("filename"));
            assertEquals(new HashSet<>(Arrays.asList("physics-mod-3.0.14-mc-1.20.1-forge.jar",
                "Connector-1.0.0-beta.47+1.20.1.jar","fabric-api-0.92.6+1.11.14+1.20.1.jar")),excluded);
            assertThrows(java.io.IOException.class,()->PackStaging.apply(store,id,"unapproved"));
            PackStaging.apply(store,id,proposal.getString("id"));
            PackStaging.discard(store,id);
            JSONObject installed=installer.install(plan,files);
            assertTrue(installed.getBoolean("modpackContentReady"));
            for(String filename:excluded)assertFalse(new File(game,"mods/"+filename).exists());
            assertTrue(new File(game,"mods/armorchroma-1.2.6.jar").isFile());
            assertTrue(new File(game,"global_packs/optional_data/Flat_Dimensions_1.0.1.zip").isFile());
            assertTrue(new File(game,"kubejs/startup_scripts/ZI100D.js").isFile());
            assertTrue(new File(game,"patchouli_books/notebook/book.json").isFile());
            assertEquals(140,new File(game,"mods").listFiles().length);

            // Check the same dependency path after the runtime has installed its bridge JARs.
            RuntimeFiles.copy(new File(cache,connectorHash),new File(game,"mods/"+connector));
            RuntimeFiles.copy(new File(cache,apiHash),new File(game,"mods/"+api));
            QuestConnectorPack.validate(Arrays.asList(new File(game,"mods").listFiles()),installed,17,null,null,
                new File(game,QuestConnectorPack.configPath()),new JSONArray());
            System.out.println("Pack imported 140 mods and passed dependency checks with the two exact Quest bridge components.");
        } finally {
            StorageGuard.testProbe(null);
        }
    }
}
