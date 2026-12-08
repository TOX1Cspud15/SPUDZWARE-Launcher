package net.spudzware.nativecore.runtime;

import android.content.Context;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import net.spudzware.nativecore.NativeInstances;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/** Real bundled Java mappings and production new-install/receipt selection; no native JNA calls. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class PhonePlatformMappings4038Test {
    private File root(){return new File(System.getProperty("spudzware.project.root"));}
    private static final String MAPPINGS="runtime/jna-platform-5.13.0.jar";
    private final class Runtime extends SpudzwareMinecraftRuntime {
        Runtime(boolean quest)throws Exception {super(RuntimeEnvironment.getApplication(),new NativeInstances(RuntimeEnvironment.getApplication()),quest,new RuntimeDevice("arm64-v8a",35,0x30002,8192),RuntimeManifest.load(RuntimeEnvironment.getApplication()),new File("unused-native"));}
    }
    private Object call(Runtime runtime,String name,Class<?>[] types,Object... args)throws Exception {
        Method m=SpudzwareMinecraftRuntime.class.getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(runtime,args);
    }
    private File asset(String name)throws Exception {
        File out=File.createTempFile("phone-mappings-", ".jar");out.deleteOnExit();try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open(name)){Files.copy(in,out.toPath(),StandardCopyOption.REPLACE_EXISTING);}return out;
    }
    @Test public void selectedPhoneMappingsResolveTheExactSysinfoClassMissingOnDevice()throws Exception {
        File core=asset("runtime/jna-java.jar");
        try(URLClassLoader previous=new URLClassLoader(new URL[]{core.toURI().toURL()},ClassLoader.getSystemClassLoader().getParent())) {
            assertThrows(ClassNotFoundException.class,()->Class.forName("com.sun.jna.platform.linux.LibC$Sysinfo",false,previous));
        }
        List<URL> urls=new ArrayList<>();urls.add(core.toURI().toURL());
        try(Runtime runtime=new Runtime(false)) {
            JSONArray mappings=(JSONArray)call(runtime,"questMappings",new Class<?>[0]);
            for(int n=0;n<mappings.length();n++)urls.add(asset(mappings.getJSONObject(n).getString("asset")).toURI().toURL());
        }
        try(URLClassLoader corrected=new URLClassLoader(urls.toArray(new URL[0]),ClassLoader.getSystemClassLoader().getParent())) {
            Class<?> info=Class.forName("com.sun.jna.platform.linux.LibC$Sysinfo",false,corrected);
            assertNotNull(info.getDeclaredField("totalram"));assertNotNull(info.getDeclaredField("freeram"));
        }
    }
    @Test public void mappingsMatchBundledJnaCoreAndContainNoNativePayload()throws Exception {
        RuntimeManifest manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());JSONArray rows=manifest.data.getJSONArray("phoneJavaAssets");assertEquals(1,rows.length());JSONObject a=rows.getJSONObject(0);assertEquals(MAPPINGS,a.getString("asset"));File jar=asset(MAPPINGS);assertEquals(a.getLong("size"),jar.length());assertEquals(a.getString("checksum"),RuntimeFiles.sha256(jar,System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(20)));
        try(java.util.jar.JarFile mappings=new java.util.jar.JarFile(jar);java.util.jar.JarFile core=new java.util.jar.JarFile(asset("runtime/jna-java.jar"))) {
            assertTrue(core.getManifest().getMainAttributes().getValue("Implementation-Version").startsWith("5.13.0"));
            assertTrue(mappings.getManifest().getMainAttributes().getValue("Implementation-Version").startsWith("5.13.0"));
            for(ZipEntry e:Collections.list(mappings.entries()))assertFalse(e.getName(),e.getName().endsWith(".so")||e.getName().endsWith(".dll")||e.getName().endsWith(".dylib"));
        }
    }
    @Test public void everyExistingPhoneVersionDetectsMissingMappingsAndAcceptsThemOnce()throws Exception {
        try(Runtime runtime=new Runtime(false)) {
            for(String game:new String[]{"26.3","26.2","26.1.2","26.1.1","26.1"}) {
                File metadata=new File(root(),"Reports/mobile-versions4036/"+game+"-version.json");
                JSONObject receipt=new JSONObject().put("minecraftVersion",game).put("nativeGeneration","ANDROID_LWJGL34").put("metadataPath",metadata.getAbsolutePath()).put("classpath",new JSONArray());
                JSONArray expected=(JSONArray)call(runtime,"questMappingsForReceipt",new Class<?>[]{JSONObject.class},receipt);JSONArray cp=receipt.getJSONArray("classpath");boolean platform=false;
                for(int n=0;n<expected.length();n++){JSONObject a=expected.getJSONObject(n);if(MAPPINGS.equals(a.getString("asset")))platform=true;else cp.put(new File(RuntimeEnvironment.getApplication().getFilesDir(),"minecraft-runtime-cache/java-assets/"+a.getString("checksum")+".jar").getAbsolutePath());}
                assertTrue(game,platform);assertEquals(Boolean.TRUE,call(runtime,"missingQuestMappings",new Class<?>[]{JSONObject.class},receipt));
                for(int n=0;n<expected.length();n++){JSONObject a=expected.getJSONObject(n);if(MAPPINGS.equals(a.getString("asset")))cp.put(new File(RuntimeEnvironment.getApplication().getFilesDir(),"minecraft-runtime-cache/java-assets/"+a.getString("checksum")+".jar").getAbsolutePath());}
                assertEquals(game,Boolean.FALSE,call(runtime,"missingQuestMappings",new Class<?>[]{JSONObject.class},receipt));
            }
        }
    }
    @Test public void questMappingSelectionStaysUnchanged()throws Exception {
        try(Runtime runtime=new Runtime(true)){JSONArray rows=(JSONArray)call(runtime,"questMappings",new Class<?>[0]);assertEquals(RuntimeManifest.load(RuntimeEnvironment.getApplication()).data.getJSONArray("questJavaAssets").toString(),rows.toString());}
    }
}
