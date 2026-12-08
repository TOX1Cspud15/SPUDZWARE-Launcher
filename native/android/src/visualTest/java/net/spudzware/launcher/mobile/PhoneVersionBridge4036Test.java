package net.spudzware.launcher.mobile;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class PhoneVersionBridge4036Test {
    private byte[] asset(String p)throws Exception{try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open(p)){return in.readAllBytes();}}
    private String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
    private JSONObject official(String v)throws Exception{return RuntimeFiles.object(new File(System.getProperty("spudzware.project.root"),"Reports/mobile-versions4036/"+v+"-version.json"));}
    private Map<String,byte[]> classes(byte[] bytes)throws Exception{Map<String,byte[]> result=new TreeMap<>();try(ZipInputStream zip=new ZipInputStream(new ByteArrayInputStream(bytes))){ZipEntry e;while((e=zip.getNextEntry())!=null)if(!e.isDirectory())result.put(e.getName(),zip.readAllBytes());}return result;}
    @Test public void actualOfficialVersionsSelectTheExactPinnedPhoneBridgeAndWindowSystem()throws Exception {
        RuntimeManifest m=RuntimeManifest.load(RuntimeEnvironment.getApplication());
        for(String v:PhoneVersionChoices.RELEASES){MinecraftVersionFamily family=new MinecraftVersionFamily(official(v));assertTrue(family.implemented);JSONArray assets=NativeRuntimeSelection.javaAssets(m,family,"arm64-v8a");JSONObject selected=null;for(int n=0;n<assets.length();n++)if(QuestSdlJavaReceipt.bridgeAsset(assets.getJSONObject(n)))selected=assets.getJSONObject(n);assertNotNull(v,selected);assertTrue(QuestSdlJavaReceipt.phoneBridgeAsset(selected));assertEquals(selected.getString("checksum"),sha(asset(selected.getString("asset"))));
            if(v.equals("26.3")){assertEquals("SDL3",family.windowSystem);assertEquals("f090ca6067b172b58469814b53cc4ca5724121f313589a5b808aa87cd169583a",selected.getString("checksum"));}
            else{assertEquals("GLFW",family.windowSystem);assertEquals(v,selected.getString("minecraftVersion"));assertEquals(family.windowSystem,selected.getString("windowSystem"));}
        }
    }
    @Test public void compatibleJarsChangeOnlyTheGLFWPollHookCameraNameAndOptionalAudioGuard()throws Exception {
        RuntimeManifest m=RuntimeManifest.load(RuntimeEnvironment.getApplication());Map<String,byte[]> base=classes(asset(QuestSdlJavaReceipt.ASSET));JSONObject versions=m.data.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34").getJSONObject("javaAssetsByMinecraft");assertEquals(4,versions.length());assertFalse(versions.has("26.3"));
        for(String v:new String[]{"26.2","26.1.2","26.1.1","26.1"}){Map<String,byte[]> patched=classes(asset(versions.getJSONArray(v).getJSONObject(0).getString("asset")));assertEquals(base.keySet(),patched.keySet());Set<String> changed=new TreeSet<>();for(String path:base.keySet())if(!Arrays.equals(base.get(path),patched.get(path)))changed.add(path);Set<String> expected=new TreeSet<>();expected.add("org/lwjgl/glfw/GLFW.class");if(!v.equals("26.2")){expected.add("net/spudzware/input/PhoneTouchActions.class");expected.add("org/lwjgl/openal/SOFTSystemEvents.class");}assertEquals(v,expected,changed);}
    }
    @Test public void provenRendererAndContextTransportStayUnchanged()throws Exception {
        RuntimeManifest m=RuntimeManifest.load(RuntimeEnvironment.getApplication());JSONObject provider=PhoneSdlRenderer.select(m,false,"ANDROID_LWJGL34","arm64-v8a");assertEquals("35504ed09efa0f437edb9f989eacea8bec272fb47ead36925dfa8eb5e9fa86e4",provider.getString("checksum"));assertEquals(provider.getString("checksum"),sha(asset(provider.getString("asset"))));assertNull(PhoneSdlRenderer.select(m,true,"ANDROID_LWJGL34","arm64-v8a"));
        Map<String,byte[]> base=classes(asset(QuestSdlJavaReceipt.ASSET));assertNotNull(base.get("net/spudzware/input/PhoneTouchContext.class"));
    }
}
