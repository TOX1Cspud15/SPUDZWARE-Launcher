package net.spudzware.launcher.quest;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Exact metadata and packaged artifacts; physical compatibility remains a separate test. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestVersionFamily4103Test {
    File root=new File(System.getProperty("spudzware.project.root"));
    JSONObject object(String path)throws Exception {
        File source=new File(root,path);
        if(path.endsWith("quest-vr-profiles.json")){assertTrue(source.length()<=8*1024*1024);return new JSONObject(new String(Files.readAllBytes(source.toPath()),"UTF-8"));}
        return RuntimeFiles.object(source);
    }
    @Test public void exact26_1MetadataSelectsScopedOptionalAudioBridge()throws Exception {
        RuntimeManifest manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());
        for(String mc:new String[]{"26.1","26.1.1"}) {
            MinecraftVersionFamily family=new MinecraftVersionFamily(object("Build/quest-versions4103/"+mc+".json"));
            assertTrue(family.implemented);assertEquals("GLFW",family.windowSystem);assertEquals(25,object("Build/quest-versions4103/"+mc+".json").getJSONObject("javaVersion").getInt("majorVersion"));
            JSONArray assets=NativeRuntimeSelection.javaAssets(manifest,family,"arm64-v8a");int scoped=0;
            for(int i=0;i<assets.length();i++)if(assets.getJSONObject(i).has("replacesAsset")) {
                JSONObject a=assets.getJSONObject(i);assertEquals(mc,a.getString("minecraftVersion"));assertEquals("GLFW",a.getString("windowSystem"));assertTrue(QuestSdlJavaReceipt.bridgeAsset(a));scoped++;
                try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open(a.getString("asset"))) {
                    File f=Files.createTempFile("quest-family-bridge", ".jar").toFile();Files.copy(in,f.toPath(),StandardCopyOption.REPLACE_EXISTING);
                    assertEquals(a.getString("checksum"),RuntimeFiles.sha256(f,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30)));assertEquals(a.getLong("size"),f.length());
                }
            }
            assertEquals(1,scoped);
        }
    }
    @Test public void bothFabricRecipesPinTheReviewedAndroidFamilyAndRemainUnverified()throws Exception {
        JSONObject profiles=object("native/quest/src/main/assets/quest-vr-profiles.json");
        for(String mc:new String[]{"26.1","26.1.1"}) {
            int found=0;
            for(int i=0;i<profiles.getJSONArray("profiles").length();i++) {
                JSONObject p=profiles.getJSONArray("profiles").getJSONObject(i);
                if(mc.equals(p.optString("minecraftVersion"))&&"fabric".equals(p.optString("loaderType"))) {
                    found++;assertEquals("0.19.5",p.getString("loaderVersion"));assertTrue(p.getBoolean("complete"));assertFalse(p.optBoolean("headsetPassed"));assertEquals("EXPERIMENTAL",p.getString("status"));
                    JSONObject a=p.getJSONObject("questVivecraft");File mod=new File(root,"native/quest/src/main/assets/"+a.getString("asset"));
                    assertEquals(a.getString("checksum"),RuntimeFiles.sha256(mod,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30)));assertEquals(a.getLong("size"),mod.length());
                    try(ZipFile z=new ZipFile(mod)) {JSONObject metadata=new JSONObject(new String(z.getInputStream(z.getEntry("fabric.mod.json")).readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));assertEquals("26.1.x",metadata.getJSONObject("depends").getJSONArray("minecraft").getString(0));}
                }
            }
            assertEquals(1,found);
        }
    }
    @Test public void fourExactPhysicalConfirmationsAreRetained()throws Exception {
        JSONObject pins=object("native/quest/src/main/assets/quest-confirmed-play.json");assertTrue(pins.getJSONArray("profiles").length()>=4);
        java.util.Set<String> versions=new java.util.HashSet<>();
        for(int i=0;i<4;i++){JSONObject p=pins.getJSONArray("profiles").getJSONObject(i);assertTrue(p.getBoolean("userConfirmed"));assertEquals("fabric",p.getString("loaderType"));assertEquals("0.19.5",p.getString("loaderVersion"));versions.add(p.getString("minecraftVersion"));}
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("1.21.11","26.1.2","26.2","26.3")),versions);
    }
}
