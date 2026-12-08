package net.spudzware.launcher.quest;

import android.content.Context;
import net.spudzware.nativecore.NativeCatalog;
import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.QuestVRCompatibilityResolver;
import net.spudzware.nativecore.runtime.ModpackImport;
import net.spudzware.nativecore.runtime.ModpackReleasePolicy;
import net.spudzware.nativecore.runtime.RuntimeDevice;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=29)
public class QuestModpack4115Test {
    @Test public void largeForgeWarningUsesSizeAndEnabledModCount() throws Exception {
        JSONArray small = new JSONArray().put(new JSONObject().put("size", 1024));
        assertFalse(QuestActivity.largeForgeContent("forge",small));
        JSONArray large = new JSONArray().put(new JSONObject().put("size", 50L*1024*1024));
        assertTrue(QuestActivity.largeForgeContent("forge",large));
        assertFalse(QuestActivity.largeForgeContent("fabric",large));
        JSONArray many = new JSONArray();
        for (int i=0;i<49;i++) many.put(new JSONObject());
        many.put(new JSONObject().put("enabled",false));
        assertFalse(QuestActivity.largeForgeContent("forge",many));
        many.put(new JSONObject());
        assertTrue(QuestActivity.largeForgeContent("forge",many));
    }

    @Test public void exactExperimentalRecipesReachReviewForAllFourLoaders()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        File temp=Files.createTempDirectory(context.getCacheDir().toPath(),"quest-pack").toFile();
        File metadata=new File(new File(System.getProperty("spudzware.evidence.dir")).getParentFile(),
            "compatibility-release4091/upstream/mc-1.21.11.json");
        assertTrue(metadata.isFile());
        String sha=RuntimeFiles.hex(MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(metadata.toPath())));
        JSONArray official=new JSONArray().put(new JSONObject().put("id","1.21.11")
            .put("url","https://piston-meta.mojang.com/fixture.json").put("sha1",sha));
        NativeInstances instances=new NativeInstances(temp);
        Method preflight=NativeCatalog.class.getDeclaredMethod("packRuntimeProfile",
            JSONObject.class,JSONArray.class,RuntimeFiles.class,long.class,boolean.class,RuntimeDevice.class);
        preflight.setAccessible(true);
        try(NativeCatalog catalog=new NativeCatalog(context,instances);
            RuntimeFiles files=new RuntimeFiles(new File(temp,"cache"),null){
                @Override public File fetch(JSONObject artifact,long deadline)throws Exception{
                    assertEquals(sha,artifact.getString("checksum"));
                    return metadata;
                }
            }){
            for(String[] pair:new String[][]{{"fabric-loader","0.19.5"},{"quilt-loader","0.30.1"},{"forge","61.2.4"},{"neoforge","21.11.48"}}){
                JSONObject requirements=pack(temp,pair[0],pair[1]);
                assertTrue(ModpackReleasePolicy.questLoader(requirements.getString("loader")));
                JSONObject recipe=(JSONObject)preflight.invoke(catalog,requirements,official,files,
                    System.nanoTime()+TimeUnit.SECONDS.toNanos(10),true,new RuntimeDevice("arm64-v8a",32,0x30000,6144));
                assertEquals(requirements.getString("minecraftVersion"),recipe.getString("minecraftVersion"));
                assertEquals(requirements.getString("loader"),recipe.getString("loaderType"));
                assertEquals(pair[1],recipe.getString("loaderVersion"));
                assertTrue(QuestVRCompatibilityResolver.selectable(recipe));
                assertFalse(QuestVRCompatibilityResolver.verified(recipe));
            }
            JSONObject vanilla=pack(temp,"","");
            assertFalse(ModpackReleasePolicy.questLoader(vanilla.getString("loader")));
            InvocationTargetException failure=assertThrows(InvocationTargetException.class,()->preflight.invoke(
                catalog,vanilla,official,files,System.nanoTime()+TimeUnit.SECONDS.toNanos(10),true,
                new RuntimeDevice("arm64-v8a",32,0x30000,6144)));
            assertTrue(failure.getCause() instanceof IOException);
            assertTrue(failure.getCause().getMessage().contains("requires vanilla"));
            assertEquals(0,instances.read().length());
        }
    }

    @Test public void updateReviewsTheLatestPackBeforeIndividualMods()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        NativeInstances instances=new NativeInstances(Files.createTempDirectory(context.getCacheDir().toPath(),"quest-pack-update").toFile());
        JSONObject latest=new JSONObject().put("pack",true).put("autoInstance",true)
            .put("files",new JSONArray().put(new JSONObject().put("versionId","newest")))
            .put("packRequirements",new JSONObject().put("minecraftVersion","1.21.11").put("loader","forge").put("loaderVersion","61.2.4"));
        try(NativeCatalog catalog=new NativeCatalog(context,instances){
            @Override public JSONObject plan(JSONObject instance,String project,boolean pack){
                assertEquals("PackExample",project);assertTrue(pack);return latest;
            }
        }){
            JSONObject selected=NativeInstances.create("Current pack","1.21.8",2048).put("loader","fabric");
            selected.getJSONArray("mods").put(new JSONObject().put("projectId","UserMod").put("url","fixture"));
            selected.getJSONArray("mods").put(new JSONObject().put("projectId","PackExample").put("versionId","old").put("url","fixture").put("pack",true));
            assertSame(latest,catalog.updatePlan(selected));
        }
    }

    private static JSONObject pack(File folder,String loader,String version)throws Exception{
        File archive=new File(folder,(loader.isEmpty()?"vanilla":loader)+".mrpack");
        JSONObject dependencies=new JSONObject().put("minecraft","1.21.11");
        if(!loader.isEmpty())dependencies.put(loader,version);
        JSONObject index=new JSONObject().put("formatVersion",1).put("game","minecraft")
            .put("name","Exact loader fixture").put("versionId","1").put("files",new JSONArray())
            .put("dependencies",dependencies);
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(archive.toPath()))){
            zip.putNextEntry(new ZipEntry("modrinth.index.json"));
            zip.write(index.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return ModpackImport.review(archive);
    }
}
