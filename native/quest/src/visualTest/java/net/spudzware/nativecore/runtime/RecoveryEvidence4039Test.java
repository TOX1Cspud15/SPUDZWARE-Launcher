package net.spudzware.nativecore.runtime;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import net.spudzware.nativecore.NativeInstances;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class RecoveryEvidence4039Test {
    @Test public void lowMemoryIsDistinctAndForeignPidCannotEndRuntime()throws Exception{
        LaunchStateMachine state=new LaunchStateMachine();state.apply(new JSONObject().put("type","JLI_ENTERED"));state.apply(new JSONObject().put("type","GAME_FRAME"));
        state.apply(new JSONObject().put("type","ANDROID_LOW_MEMORY").put("pid",41).put("detail","child"),42);assertFalse(state.snapshot().getBoolean("terminal"));
        state.apply(new JSONObject().put("type","ANDROID_LOW_MEMORY").put("pid",42).put("detail","Android reason=3"),42);assertEquals("ANDROID_LOW_MEMORY",state.snapshot().getString("classification"));assertEquals("FAILED",state.snapshot().getString("state"));assertTrue(state.snapshot().isNull("exitCode"));
    }
    @Test public void failedPreparationExportsOldMinecraftLogAsHistoricalEvenWithNewMtime()throws Exception{
        File root=Files.createTempDirectory("history4039").toFile();JSONObject p=NativeInstances.create("My VR World","1.21.11",1536);File instance=new File(root,p.getString("id"));instance.mkdirs();LaunchSession session=LaunchSession.create(instance,p,Collections.emptyList());session.fact("PREPARATION_FAILED","Receipt check failed before Java");
        File game=new File(instance,"game"),latest=new File(game,"logs/latest.log");latest.getParentFile().mkdirs();Files.write(latest.toPath(),"EARLIER SESSION\n".getBytes(StandardCharsets.UTF_8));assertTrue(latest.setLastModified(System.currentTimeMillis()+10000));
        File exported=session.export(game,new File(root,"exports"));try(ZipFile zip=new ZipFile(exported)){assertNotNull(zip.getEntry("HISTORICAL/minecraft/latest.log"));assertNull(zip.getEntry("minecraft/latest.log"));String sources=new String(zip.getInputStream(zip.getEntry("log-sources.json")).readAllBytes(),StandardCharsets.UTF_8);assertTrue(sources.contains("HISTORICAL"));assertTrue(sources.contains("Java never dispatched"));}
    }
    @Test public void additiveJnaMappingsMatchCoreVersionAndContainNoDesktopNativePayload()throws Exception{
        android.content.Context context=org.robolectric.RuntimeEnvironment.getApplication();RuntimeManifest manifest=RuntimeManifest.load(context);JSONObject asset=manifest.data.getJSONArray("questJavaAssets").getJSONObject(0);assertEquals("runtime/jna-platform-5.13.0.jar",asset.getString("asset"));
        boolean sysinfo=false;try(ZipInputStream zip=new ZipInputStream(context.getAssets().open(asset.getString("asset")))){ZipEntry e;while((e=zip.getNextEntry())!=null){String name=e.getName();sysinfo|=name.equals("com/sun/jna/platform/linux/LibC$Sysinfo.class");assertFalse(name.endsWith(".so")||name.endsWith(".dll")||name.endsWith(".dylib"));}}
        assertTrue(sysinfo);try(java.util.jar.JarInputStream jar=new java.util.jar.JarInputStream(context.getAssets().open("runtime/jna-java.jar"))){assertTrue(jar.getManifest().getMainAttributes().getValue("Implementation-Version").startsWith("5.13.0"));}
    }
}
