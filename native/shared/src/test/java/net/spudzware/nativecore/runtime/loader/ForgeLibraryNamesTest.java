package net.spudzware.nativecore.runtime.loader;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.List;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public final class ForgeLibraryNamesTest {
    @Rule public TemporaryFolder temporary = new TemporaryFolder();

    @Test public void preservesForgeModuleNameAndRepairsTheCachedCopy() throws Exception {
        File cache = temporary.newFolder("cache");
        File artifacts = new File(cache, "artifacts");
        assertTrue(artifacts.mkdir());
        byte[] bytes = {1, 2, 3, 4};
        String hash = RuntimeFiles.hex(MessageDigest.getInstance("SHA-1").digest(bytes));
        File cached = new File(artifacts, hash);
        Files.write(cached.toPath(), bytes);
        JSONObject jopt = new JSONObject().put("name", "net.sf.jopt-simple:jopt-simple:5.0.4")
            .put("downloads", new JSONObject().put("artifact", new JSONObject().put("sha1", hash)));
        JSONObject vanilla = new JSONObject().put("libraries", new JSONArray().put(jopt));
        JSONObject forge = new JSONObject().put("libraries", new JSONArray())
            .put("spudzwareLibraryRoot", temporary.newFolder("loader").getPath())
            .put("mainClass", "cpw.mods.bootstraplauncher.BootstrapLauncher");
        JSONArray classpath = new JSONArray().put(cached.getPath());

        List<String> paths = QuestLoaderClasspath.resolve(classpath, vanilla, forge, cache, "arm64-v8a");
        assertEquals(1, paths.size());
        File named = new File(paths.get(0));
        assertEquals("jopt-simple-5.0.4.jar", named.getName());
        assertArrayEquals(bytes, Files.readAllBytes(named.toPath()));
        Files.write(named.toPath(), new byte[]{0});
        assertEquals(paths, QuestLoaderClasspath.resolve(classpath, vanilla, forge, cache, "arm64-v8a"));
        assertArrayEquals(bytes, Files.readAllBytes(named.toPath()));
        assertArrayEquals(bytes, Files.readAllBytes(cached.toPath()));
        Files.write(cached.toPath(), new byte[]{1, 2});
        Files.delete(named.toPath());
        assertThrows(IOException.class, () -> QuestLoaderClasspath.resolve(classpath, vanilla, forge, cache, "arm64-v8a"));

        forge.put("mainClass", "net.fabricmc.loader.impl.launch.knot.KnotClient");
        assertEquals(cached.getPath(), QuestLoaderClasspath.resolve(classpath, vanilla, forge, cache, "arm64-v8a").get(0));
    }

    @Test public void givesOnlyTheVanillaClientTheNameForgeAlreadyIgnores() throws Exception {
        File stage=temporary.newFolder("generation");
        File loaderRoot=new File(stage,"libraries");
        File cache=temporary.newFolder("cache");
        File vanillaClient=new File(stage,"client.jar");
        File patchedClient=new File(loaderRoot,"forge-1.20.1-47.4.10-client.jar");
        byte[] bytes={7,8,9};
        Files.write(vanillaClient.toPath(),bytes);
        String hash=RuntimeFiles.hex(MessageDigest.getInstance("SHA-1").digest(bytes));
        JSONObject minecraft=new JSONObject().put("id","1.20.1").put("libraries",new JSONArray())
            .put("downloads",new JSONObject().put("client",new JSONObject().put("sha1",hash)));
        JSONObject loader=new JSONObject().put("mainClass","cpw.mods.bootstraplauncher.BootstrapLauncher")
            .put("libraries",new JSONArray()).put("spudzwareLibraryRoot",loaderRoot.getPath());
        JSONArray classpath=new JSONArray().put(vanillaClient.getPath()).put(patchedClient.getPath());

        assertEquals(vanillaClient.getPath(),QuestLoaderClasspath.resolve(classpath,minecraft,loader,cache,"arm64-v8a").get(0));
        loader.put("arguments",new JSONObject().put("jvm",new JSONArray().put("-DignoreList=asm,${version_name}.jar")));
        List<String> paths=QuestLoaderClasspath.resolve(classpath,minecraft,loader,cache,"arm64-v8a");
        assertEquals("1.20.1.jar",new File(paths.get(0)).getName());
        assertArrayEquals(bytes,Files.readAllBytes(new File(paths.get(0)).toPath()));
        assertEquals(patchedClient.getPath(),paths.get(1));
    }
}
