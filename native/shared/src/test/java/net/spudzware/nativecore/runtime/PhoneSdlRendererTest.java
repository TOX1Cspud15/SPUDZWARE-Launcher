package net.spudzware.nativecore.runtime;

import java.io.*;
import java.nio.file.*;
import java.lang.reflect.Constructor;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import net.spudzware.nativecore.NativeInstances;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import static org.junit.Assert.*;

/** Actual provider integrity/staging and launch-plan checks; no native/GPU execution. */
public class PhoneSdlRendererTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private File root(){return new File(System.getProperty("spudzware.project.root"));}
    private JSONObject pin()throws Exception{return RuntimeFiles.object(new File(root(),"scripts/mobile-shader4028/provider.json"));}
    private RuntimeManifest manifest()throws Exception {
        JSONObject data=RuntimeFiles.object(new File(root(),"native/shared/src/main/assets/spudzware-runtime.json"));
        data.put("phone",new JSONObject().put("sdlShaderCompilerFix",pin()));return new RuntimeManifest(data);
    }
    private File provider(){return new File(root(),"Build/mobile-shader4028/provider/libmobileglues.so");}
    private long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(30);}
    private boolean suppliesPhoneManifestAndCache(byte[] code) {
        ClassNode node=new ClassNode();new ClassReader(code).accept(node,0);int sites=0;
        for(MethodNode method:node.methods)for(AbstractInsnNode start:method.instructions.toArray()) {
            if(!(start instanceof TypeInsnNode type)||start.getOpcode()!=Opcodes.NEW||!type.desc.equals("net/spudzware/nativecore/runtime/RuntimeLaunchPlan"))continue;
            sites++;int manifests=0,caches=0;
            for(AbstractInsnNode current=start.getNext();current!=null;current=current.getNext()) {
                if(current.getOpcode()==Opcodes.ACONST_NULL)return false;
                if(current instanceof FieldInsnNode field&&field.name.equals("manifest")&&field.desc.endsWith("/RuntimeManifest;"))manifests++;
                if(current instanceof MethodInsnNode call&&call.name.equals("cacheDirectory"))caches++;
                if(current instanceof MethodInsnNode call&&call.owner.equals(type.desc)&&call.name.equals("<init>"))break;
            }
            if(manifests!=1||caches!=1)return false;
        }
        return sites==1;
    }
    @Test public void actualGameActivityNoLongerPassesNullPhoneRendererConfiguration()throws Exception {
        byte[] before=Files.readAllBytes(new File(root(),"Build/mobile-shader4028/RuntimeGameActivity-before-phone-provider.class").toPath());
        assertFalse("Previous Activity discarded both phone renderer configuration arguments",suppliesPhoneManifestAndCache(before));
        try(InputStream in=getClass().getClassLoader().getResourceAsStream("net/spudzware/nativecore/runtime/RuntimeGameActivity.class")) {
            assertNotNull(in);assertTrue("Actual Activity must pass manifest and cache unconditionally to launch plan",suppliesPhoneManifestAndCache(in.readAllBytes()));
        }
    }
    @Test public void onlyArm64PhoneSdlSelectsCorrectionAndQuestSelectionIsUnchanged()throws Exception {
        RuntimeManifest manifest=manifest();JSONObject selected=PhoneSdlRenderer.select(manifest,false,"ANDROID_LWJGL34","arm64-v8a");assertEquals(pin().toString(),selected.toString());
        assertNull(PhoneSdlRenderer.select(manifest,true,"ANDROID_LWJGL34","arm64-v8a"));
        assertNull(PhoneSdlRenderer.select(manifest,false,"ANDROID_GLFW_LWJGL33","arm64-v8a"));
        assertNull(PhoneSdlRenderer.select(manifest,false,"ANDROID_LWJGL34","x86_64"));
        assertNull(PhoneSdlRenderer.select(null,false,"ANDROID_LWJGL34","arm64-v8a"));
        RuntimeManifest original=new RuntimeManifest(RuntimeFiles.object(new File(root(),"native/shared/src/main/assets/spudzware-runtime.json")));
        assertEquals(String.valueOf(QuestSdlRenderer.select(original,true,"ANDROID_LWJGL34")),String.valueOf(QuestSdlRenderer.select(manifest,true,"ANDROID_LWJGL34")));
        selected.put("checksum","changed");assertEquals(pin().getString("checksum"),PhoneSdlRenderer.select(manifest,false,"ANDROID_LWJGL34","arm64-v8a").getString("checksum"));
    }
    @Test public void absentPhonePinKeepsPackagedProvider()throws Exception {
        RuntimeManifest original=new RuntimeManifest(RuntimeFiles.object(new File(root(),"native/shared/src/main/assets/spudzware-runtime.json")));
        assertNull(PhoneSdlRenderer.select(original,false,"ANDROID_LWJGL34","arm64-v8a"));
    }
    @Test public void stagesActualPinnedElfAndRepairsCorruptionWithoutTouchingOldCache()throws Exception {
        JSONObject pin=pin();File cache=temp.newFolder(),destination=PhoneSdlRenderer.library(pin,cache),old=new File(cache,"old-renderer.bin");Files.write(old.toPath(),new byte[]{9,8,7});
        PhoneSdlRenderer.prepare(pin,cache,destination,path->new FileInputStream(provider()),deadline());assertTrue(SpudzwareJavaRuntimeManager.elf(destination,"arm64-v8a"));assertEquals(pin.getString("checksum"),RuntimeFiles.sha256(destination,deadline()));
        PhoneSdlRenderer.prepare(pin,cache,destination,path->{throw new IOException("Valid cached file should not reopen asset");},deadline());
        Files.write(destination.toPath(),new byte[]{1});PhoneSdlRenderer.prepare(pin,cache,destination,path->new FileInputStream(provider()),deadline());
        assertEquals(pin.getString("checksum"),RuntimeFiles.sha256(destination,deadline()));assertArrayEquals(new byte[]{9,8,7},Files.readAllBytes(old.toPath()));
    }
    @Test public void rejectsCorruptAssetsAndCleansPartialFile()throws Exception {
        JSONObject pin=pin();File cache=temp.newFolder(),destination=PhoneSdlRenderer.library(pin,cache);
        assertThrows(IOException.class,()->PhoneSdlRenderer.prepare(pin,cache,destination,path->new ByteArrayInputStream(new byte[]{1,2,3}),deadline()));
        assertFalse(destination.exists());assertFalse(new File(destination.getParentFile(),"libmobileglues.so.partial").exists());
    }
    @Test public void refusesWrongDestinationAndExpiredDeadline()throws Exception {
        JSONObject pin=pin();File cache=temp.newFolder(),destination=PhoneSdlRenderer.library(pin,cache);
        assertThrows(IOException.class,()->PhoneSdlRenderer.prepare(pin,cache,temp.newFile(),path->new FileInputStream(provider()),deadline()));
        assertThrows(IOException.class,()->PhoneSdlRenderer.prepare(pin,cache,destination,path->new FileInputStream(provider()),System.nanoTime()-1));assertFalse(destination.exists());
    }
    @Test public void rejectsUnreviewedAssetPathsAbiPinsAndSizes()throws Exception {
        for(JSONObject bad:Arrays.asList(pin().put("asset","runtime/../other.so"),pin().put("abi","x86_64"),pin().put("checksum","bad"),pin().put("size",64L*1024*1024))) {
            assertThrows(IOException.class,()->PhoneSdlRenderer.library(bad,temp.getRoot()));
        }
    }
    @Test public void realPhoneLaunchPlanSelectsSingleProviderAndKeepsGameConfiguration()throws Exception {
        NativeInstances instances=new NativeInstances(temp.getRoot());JSONObject instance=NativeInstances.create("Shader fixture","26.3",1536);File dir=instances.directory(instance.getString("id")),metadata=new File(dir,"version.json"),natives=new File(dir,"natives"),cache=new File(temp.getRoot(),"minecraft-runtime-cache");
        RuntimeFiles.write(metadata,new JSONObject().put("arguments",new JSONObject().put("game",new JSONArray().put("--version").put("${version_name}"))));
        JSONObject receipt=new JSONObject().put("javaHome",new File(dir,"java").getAbsolutePath()).put("metadataPath",metadata.getAbsolutePath()).put("profile",new JSONObject().put("quest",false).put("abi","arm64-v8a").put("javaMajor",25).put("windowSystem","SDL3")).put("nativeGeneration","ANDROID_LWJGL34").put("classpath",new JSONArray().put(new File(dir,"client.jar").getAbsolutePath())).put("mainClass","net.minecraft.client.main.Main").put("assetRoot",new File(dir,"assets").getAbsolutePath()).put("assetIndex","fixture");
        Constructor<MinecraftSession> constructor=MinecraftSession.class.getDeclaredConstructor(JSONObject.class);constructor.setAccessible(true);
        MinecraftSession session=constructor.newInstance(new JSONObject().put("username","PhoneTester").put("uuid","0".repeat(32)).put("minecraft","fixture-token").put("expiresAt",System.currentTimeMillis()+60000));
        String instanceBefore=instance.toString(),receiptBefore=receipt.toString();RuntimeLaunchPlan plan=new RuntimeLaunchPlan(instance,receipt,instances,natives,session,1080,2340,manifest(),cache,"net.spudzware.launcher.mobile");
        assertNull(plan.questSdlRenderer);assertNotNull(plan.phoneSdlRenderer);assertEquals(PhoneSdlRenderer.library(pin(),cache),plan.graphicsLibrary);
        List<String> args=Arrays.asList(plan.arguments);assertTrue(args.contains("-Dorg.lwjgl.opengl.libname="+plan.graphicsLibrary.getAbsolutePath()));assertTrue(args.contains("-Xmx1536m"));assertTrue(args.contains("--graphicsBackend"));assertTrue(args.contains("opengl"));assertEquals("libmobileglues.so",plan.graphicsLibrary.getName());assertEquals(instanceBefore,instance.toString());assertEquals(receiptBefore,receipt.toString());
    }
}
