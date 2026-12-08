package net.spudzware.nativecore.runtime;

import android.content.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Production Quest verifier/recovery on Android host paths. Synthetic bytecode/ELFs are
 * structural fixtures, not Minecraft, Java execution, headset or gameplay acceptance. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public final class QuestValidationFlowTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private static String coreFingerprint(JSONObject instance)throws Exception{JSONObject core=new JSONObject(instance.toString());core.remove("mods");return SpudzwareMinecraftRuntime.selectionFingerprint(core);}
    private static long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(10);}
    private static File write(File f,byte[] bytes)throws Exception{f.getParentFile().mkdirs();Files.write(f.toPath(),bytes);return f;}
    private static File text(File f,String s)throws Exception{return write(f,s.getBytes("UTF-8"));}
    private static byte[] elf(){byte[] b=new byte[64];b[0]=127;b[1]='E';b[2]='L';b[3]='F';b[4]=2;b[5]=1;b[18]=(byte)183;return b;}
    private static String hash(byte[] b)throws Exception{return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(b));}
    private static byte[] zip(Map<String,byte[]> entries)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();try(ZipOutputStream z=new ZipOutputStream(out)){for(Map.Entry<String,byte[]> e:entries.entrySet()){z.putNextEntry(new ZipEntry(e.getKey()));z.write(e.getValue());z.closeEntry();}}return out.toByteArray();}
    private static JSONObject artifact(File f)throws Exception{return new JSONObject().put("url","https://cdn.modrinth.com/data/fixture/"+f.getName()).put("checksum",RuntimeFiles.sha256(f,deadline())).put("size",f.length()).put("filename",f.getName());}
    private static JSONObject stamp(File root,File f)throws Exception{return new JSONObject().put("path",root.toPath().relativize(f.toPath()).toString().replace(File.separatorChar,'/')).put("size",f.length()).put("sha256",RuntimeFiles.sha256(f,deadline()));}
    private final class World implements AutoCloseable {
        final File root=temp.newFolder(),natives=new File(root,"apk-native"),base,dir,game,client,library,asset,javaHome;
        final Context context;final NativeInstances instances;final SpudzwareMinecraftRuntime runtime;
        final RuntimeManifest runtimeManifest;final JSONObject instance,receipt;final ArrayList<String> phases=new ArrayList<>();
        World()throws Exception {this(false);}
        World(boolean modern)throws Exception {
            String mc=modern?"26.3":"1.21.8";int major=modern?25:21;
            context=new ContextWrapper(RuntimeEnvironment.getApplication()){@Override public File getFilesDir(){return root;}};
            instances=new NativeInstances(context);
            JSONObject data=new JSONObject(RuntimeManifest.load(context).data.toString());
            JSONObject recipe=QuestVersionManifest.load(context).profile("1.21.8","fabric");recipe=new JSONObject(recipe.toString()).put("minecraftVersion",mc);if(modern)recipe.put("nativeGeneration","ANDROID_LWJGL34");
            instance=NativeInstances.create("Validation fixture",mc,2048).put("loader","fabric").put("loaderVersion",recipe.getString("loaderVersion"));instances.add(instance);
            base=new File(instances.directory(instance.getString("id")),"runtime4010");String generation=UUID.randomUUID().toString();dir=new File(base,"generations/"+generation);game=instances.gameDirectory(instance.getString("id"));
            JSONArray nativeRows=new JSONArray();for(String name:new String[]{"liblwjgl.so","liblwjgl_opengl.so","libmobileglues.so","libopenal.so","libpojavexec.so","libvloader.so","libopenxr_loader.so","libspudzware_openxr.so","libspudzware_lwjgl34.so"}){
                File f=write(new File(natives,name),elf());nativeRows.put(new JSONObject().put("filename",name).put("checksum",RuntimeFiles.sha256(f,deadline())));
            }
            data.put("nativeLibraries",new JSONObject().put("arm64-v8a",nativeRows));recipe.put("nativeLibraries",nativeRows);
            JSONObject java=new JSONObject(data.getJSONArray("javaRuntimes").getJSONObject(0).toString());
            java.put("majorVersion",major).put("abi","arm64-v8a").put("checksum",String.join("",Collections.nCopies(64,"a"))).put("size",1);
            data.put("javaRuntimes",new JSONArray().put(java));recipe.put("javaRuntime",new JSONObject().put("majorVersion",major).put("artifact",java));
            javaHome=new File(root,"minecraft-runtime-cache/java/java"+major+"-arm64-v8a-fixture");
            File release=text(new File(javaHome,"release"),"JAVA_VERSION=\""+major+".0.1\"\n"),jvm=write(new File(javaHome,"lib/server/libjvm.so"),elf()),jli=write(new File(javaHome,"lib/libjli.so"),elf());
            JSONArray javaFiles=new JSONArray();for(File f:Arrays.asList(release,jvm,jli))javaFiles.put(stamp(javaHome,f));
            RuntimeFiles.write(new File(javaHome,"spudzware-java-receipt.json"),new JSONObject().put("majorVersion",major).put("abi","arm64-v8a").put("artifactSha256",java.getString("checksum")).put("files",javaFiles));
            String main="net.fabricmc.loader.impl.launch.knot.KnotClient";
            client=write(new File(dir,"client.jar"),zip(new LinkedHashMap<String,byte[]>(){{put(main.replace('.','/')+".class",new byte[]{1});put("net/minecraft/client/main/Main.class",new byte[]{2});}}));
            library=write(new File(dir,"libraries/test.jar"),zip(Collections.singletonMap("fixture.class",new byte[]{3})));
            File metadata=new File(dir,"version.json");RuntimeFiles.write(metadata,new JSONObject().put("id",mc).put("javaVersion",new JSONObject().put("majorVersion",major)).put("libraries",new JSONArray().put(new JSONObject().put("name","org.lwjgl:lwjgl:"+(modern?"3.4.3":"3.3.3"))).put(new JSONObject().put("name",modern?"org.lwjgl:lwjgl-sdl:3.4.3":"fixture:empty:1"))));
            File assets=new File(root,"minecraft-runtime-cache/assets");byte[] pixels="fixture asset".getBytes("UTF-8");String assetHash=RuntimeFiles.hex(MessageDigest.getInstance("SHA-1").digest(pixels));
            asset=write(new File(assets,"objects/"+assetHash.substring(0,2)+"/"+assetHash),pixels);
            File index=new File(assets,"indexes/test.json");RuntimeFiles.write(index,new JSONObject().put("objects",new JSONObject().put("fixture",new JSONObject().put("hash",assetHash).put("size",pixels.length))));
            String bridge="org/vivecraft/client_vr/provider/openxr/VLoader.class",binding="META-INF/jars/lwjgl-openxr.jar";
            byte[] bridgeBytes={4},bindingBytes=zip(Collections.singletonMap("org/lwjgl/openxr/XR.class",new byte[]{5}));
            JSONObject contract=new JSONObject().put("classes",new JSONObject().put(bridge,hash(bridgeBytes))).put("bindings",new JSONObject().put(binding,hash(bindingBytes)));
            data.getJSONObject("quest").put("adapterContract",contract);recipe.put("adapterContract",contract);
            File vr=write(new File(game,"mods/vivecraft.jar"),zip(new LinkedHashMap<String,byte[]>(){{put(bridge,bridgeBytes);put(binding,bindingBytes);put("org/vivecraft/client_vr/provider/openxr/MCOpenXR.class",new byte[]{6});}}));
            JSONObject vrArtifact=artifact(vr).put("sourceRevision",String.join("",Collections.nCopies(40,"b"))).put("version","fixture");recipe.put("questVivecraft",vrArtifact);
            File compatibility=write(new File(game,"mods/compatibility.jar"),zip(Collections.singletonMap("fixture.class",new byte[]{7})));
            JSONArray required=new JSONArray().put(artifact(compatibility));recipe.put("requiredMods",required).put("recommendedMods",new JSONArray());
            File controllers=new File(dir,"controllers.json"),configuration=new File(dir,"quest-runtime.json");RuntimeFiles.write(controllers,recipe.getJSONObject("controllerBindings"));
            JSONObject vrProfile=new JSONObject().put("minecraftVersion",mc).put("loaderType","fabric").put("loaderVersion",instance.getString("loaderVersion")).put("complete",true).put("standalone",true).put("desktopVrRequired",false).put("javaVersion",major).put("javaRuntimePackage",java).put("vivecraftInstalledFile","vivecraft.jar").put("vivecraftInstalledSha256",vrArtifact.getString("checksum")).put("requiredMods",required).put("controllerConfig",controllers.getAbsolutePath()).put("runtimeConfig",configuration.getAbsolutePath());
            RuntimeFiles.write(configuration,vrProfile);
            File userConfig=new File(game,"config/vivecraft-client-config.json");RuntimeFiles.write(userConfig,new JSONObject().put("vrEnabled","false").put("stereoProviderPluginID","OPENVR").put("keepUserOption",true));
            InstanceTransaction crash=new InstanceTransaction(instances.directory(instance.getString("id")),"runtime",deadline());
            // Stage actual managed mods transactionally, then simulate process death before final validation.
            for(File mod:Arrays.asList(vr,compatibility)){File cached=new File(root,"minecraft-runtime-cache/artifacts/"+RuntimeFiles.sha256(mod,deadline()));RuntimeFiles.copy(mod,cached);assertTrue(mod.delete());crash.put("game/mods/"+mod.getName(),cached,false,null);}
            File staged=QuestVrValidator.stageConfig(game,dir);crash.put("game/config/vivecraft-client-config.json",staged,false,RuntimeFiles.sha256(userConfig,deadline())); // Simulated death before commit: do not close.
            JSONArray files=new JSONArray();for(File f:Arrays.asList(client,library,metadata,index,asset,vr,compatibility,controllers,configuration))files.put(stamp(root,f));
            receipt=new JSONObject().put("schemaVersion",3).put("revision",4016).put("generation",generation).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance)).put("coreFingerprint",coreFingerprint(instance)).put("files",files).put("metadataPath",metadata.getAbsolutePath()).put("classpath",new JSONArray().put(library.getAbsolutePath()).put(client.getAbsolutePath())).put("mainClass",main).put("profile",new JSONObject().put("javaMajor",major).put("windowSystem",modern?"SDL3":"GLFW").put("abi","arm64-v8a").put("quest",true).put("complete",true).put("catalogueRevision",4016)).put("javaArtifact",java).put("javaHome",javaHome.getAbsolutePath()).put("assetRoot",assets.getAbsolutePath()).put("assetIndex","test").put("lwjglNativeDirectory",natives.getAbsolutePath()).put("questRecipe",recipe).put("questVrRuntime",vrProfile);
            JSONArray sources=new JSONArray();
            for(File f:Arrays.asList(controllers,configuration))sources.put(new JSONObject().put("path",stamp(root,f).getString("path")).put("artifact",new JSONObject().put("repairType","INLINE_BYTES").put("checksum",RuntimeFiles.sha256(f,deadline())).put("bytes",Base64.getEncoder().encodeToString(Files.readAllBytes(f.toPath())))));
            sources.put(new JSONObject().put("path",stamp(root,compatibility).getString("path")).put("artifact",artifact(compatibility)));
            File port=new File(root,"minecraft-runtime-cache/vr-ports/"+vrArtifact.getString("checksum")+"-mobile-v1.jar");RuntimeFiles.copy(vr,port);
            sources.put(new JSONObject().put("path",stamp(root,vr).getString("path")).put("artifact",new JSONObject().put("repairType","VIVECRAFT_PORT").put("upstreamArtifact",vrArtifact).put("contract",contract)));
            receipt.put("repairSources",sources);
            // Exactly 61 completed transfer files; metadata/configs above are generated locally.
            for(int i=0;i<61;i++){File downloaded=text(new File(root,"minecraft-runtime-cache/artifacts/fixture-"+i),"download "+i);files.put(stamp(root,downloaded));}
            QuestReceiptRecovery.write(dir,receipt);
            if(modern){JSONObject selected=data.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34");JSONArray recipeNatives=new JSONArray(nativeRows.toString()),nativeAssets=new JSONArray();for(String name:new String[]{"liblwjgl.so","libSDL3.so","libfreetype.so","libshaderc.so","libspirv-cross-c-shared.so"}){JSONObject asset=new JSONObject().put("filename",name).put("asset","fixture/"+name).put("size",elf().length).put("checksum",hash(elf()));nativeAssets.put(asset);recipeNatives.put(new JSONObject(asset.toString()).put("location","MANAGED_NATIVE_GENERATION"));}selected.put("nativeAssets",nativeAssets);recipe.put("nativeLibraries",recipeNatives);receipt.put("questRecipe",recipe);receipt.put("nativeGeneration","ANDROID_LWJGL34");}
            runtimeManifest=new RuntimeManifest(data);
            if(modern){try(RuntimeFiles local=new RuntimeFiles(new File(root,"minecraft-runtime-cache/artifacts"),null)){File chosen=NativeRuntimeSelection.install(runtimeManifest,new MinecraftVersionFamily(RuntimeFiles.object(metadata)),"arm64-v8a",natives,new File(root,"minecraft-runtime-cache"),local,path->new ByteArrayInputStream(elf()),deadline());receipt.put("lwjglNativeDirectory",chosen.getCanonicalPath());}QuestReceiptRecovery.write(dir,receipt);}
            runtime=newRuntime();
            InstallProgress journal=new InstallProgress(new File(base,"install-progress.json"),instance,true,generation);
            JSONArray steps=InstallProgress.steps(true,"fabric");for(int n=0;n<steps.length()-1;n++){String id=steps.getJSONObject(n).getString("id");journal.begin(id);phases.add(journal.phase());if(id.equals("java")){journal.wire(64);phases.add(journal.phase());for(int i=0;i<61;i++)journal.transfer("fixture-"+i,0,new File(root,"minecraft-runtime-cache/artifacts/fixture-"+i).length(),true,true);phases.add(journal.phase());}journal.complete(id,false);}journal.begin("validate");phases.add(journal.phase());
        }
        SpudzwareMinecraftRuntime newRuntime(){return new SpudzwareMinecraftRuntime(context,instances,true,new RuntimeDevice("arm64-v8a",29,0x30002,8192),runtimeManifest,natives){@Override protected RuntimeFiles downloader(RuntimeFiles.Progress p){throw new AssertionError("Validation retry must never create a downloader");}};}
        void legacyRollback()throws Exception {InstanceTransaction.recover(instances.directory(instance.getString("id")),"");assertFalse(new File(game,"mods/vivecraft.jar").exists());assertEquals("OPENVR",RuntimeFiles.object(new File(game,"config/vivecraft-client-config.json")).getString("stereoProviderPluginID"));}
        JSONObject validate()throws Exception{return runtime.retryValidation(instance,(stage,done,total)->{assertEquals("VALIDATING",runtime.progressSnapshot(instance).optString("status"));});}
        void capture(String name)throws Exception {
            File output=new File(System.getProperty("spudzware.evidence.dir"),name);output.mkdirs();
            for(String file:new String[]{"validation-status.json","validation-diagnostics.jsonl","install-progress.json"})
                if(new File(base,file).isFile())Files.copy(new File(base,file).toPath(),new File(output,file).toPath(),StandardCopyOption.REPLACE_EXISTING);
        }
        public void close(){runtime.close();}
    }
    @Test public void apkUpdateRelocationMigratesReceiptAndKeeps61CompletedFiles()throws Exception {
        try(World w=new World()) {
            String old="/data/app/~~previous-install/"+w.context.getPackageName()+"-previous-signature/lib/arm64";
            w.receipt.put("nativeGeneration","ANDROID_GLFW_LWJGL33").put("lwjglNativeDirectory",old);QuestReceiptRecovery.write(w.dir,w.receipt);
            String before=RuntimeFiles.sha256(w.client,deadline());long modified=w.client.lastModified();w.validate();
            JSONObject saved=RuntimeFiles.object(new File(w.dir,"installed.json"));assertEquals("APK_NATIVE",saved.getJSONObject("nativeBinding").getString("kind"));assertFalse(saved.has("lwjglNativeDirectory"));assertEquals("READY",w.runtime.progressSnapshot(w.instance).getString("status"));assertEquals(11,w.runtime.progressSnapshot(w.instance).getInt("completedSteps"));assertEquals(61,w.runtime.progressSnapshot(w.instance).getJSONObject("downloads").getInt("filesComplete"));assertEquals(before,RuntimeFiles.sha256(w.client,deadline()));assertEquals(modified,w.client.lastModified());
            try(SpudzwareMinecraftRuntime reopened=w.newRuntime()){reopened.verifyLocal(w.instances.get(w.instance.getString("id")),null);assertEquals(InstanceInstallState.INSTALLED,reopened.state(w.instance));}
            w.capture("apk-update-relocation-keeps-61-files-ready");
        }
    }
    @Test public void currentJava25Sdl3GenerationValidatesAndLaunchPlanKeepsManagedNatives()throws Exception {
        try(World w=new World(true)){w.validate();JSONObject ready=w.runtime.verifyLocal(w.instances.get(w.instance.getString("id")),null);assertEquals("READY",w.runtime.progressSnapshot(w.instance).getString("status"));assertEquals(11,w.runtime.progressSnapshot(w.instance).getInt("completedSteps"));assertEquals("MANAGED_CACHE",ready.getJSONObject("nativeBinding").getString("kind"));assertEquals(25,ready.getJSONObject("profile").getInt("javaMajor"));
            java.lang.reflect.Constructor<MinecraftSession> constructor=MinecraftSession.class.getDeclaredConstructor(JSONObject.class);constructor.setAccessible(true);MinecraftSession session=constructor.newInstance(new JSONObject().put("username","QuestTester").put("uuid","0".repeat(32)).put("minecraft","test-token").put("expiresAt",System.currentTimeMillis()+60000));
            RuntimeLaunchPlan plan=new RuntimeLaunchPlan(w.instance,ready,w.instances,w.natives,session,1440,1600,w.runtimeManifest,w.runtime.cacheDirectory(),w.context.getPackageName());assertEquals("ANDROID_LWJGL34",plan.nativeGeneration);assertEquals("SDL3",plan.windowSystem);assertEquals(new File(ready.getString("lwjglNativeDirectory")).getCanonicalFile(),plan.lwjglNativeDir);assertTrue(Arrays.asList(plan.arguments).contains("-Dorg.lwjgl.sdl.libname="+plan.lwjglNativeDir+"/libSDL3.so"));w.capture("java25-sdl3-current-generation-ready");}
    }
    @Test public void missingVersionJsonFailsWithoutRedownloadOrNativeDeletion()throws Exception{try(World w=new World()){File metadata=new File(w.receipt.getString("metadataPath"));assertTrue(metadata.delete());IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("Missing managed component:")&&e.getMessage().contains("version.json"));assertEquals(61,w.runtime.progressSnapshot(w.instance).getJSONObject("downloads").getInt("filesComplete"));assertTrue(w.client.isFile());w.capture("missing-version-json-keeps-runtime");}}
    @Test public void corruptVersionJsonFailsItsOriginalHash()throws Exception{try(World w=new World()){text(new File(w.receipt.getString("metadataPath")),"{broken");IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("version.json")&&e.getMessage().contains("mismatch"));assertEquals("REPAIR REQUIRED",w.runtime.progressSnapshot(w.instance).getString("status"));w.capture("corrupt-version-json-rejected");}}
    @Test public void malformedPinnedVersionJsonIsReportedAsJsonError()throws Exception{try(World w=new World()){File metadata=new File(w.receipt.getString("metadataPath"));text(metadata,"{broken");JSONArray rows=w.receipt.getJSONArray("files");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getString("path").equals(RuntimeFiles.relative(w.root,metadata)))rows.put(i,stamp(w.root,metadata));QuestReceiptRecovery.write(w.dir,w.receipt);IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("JSON"));assertEquals("REPAIR REQUIRED",w.runtime.progressSnapshot(w.instance).getString("status"));w.capture("malformed-version-json-explicit-error");}}
    @Test public void wrongReceiptGenerationCannotActivate()throws Exception{try(World w=new World()){w.receipt.put("generation",UUID.randomUUID().toString());RuntimeFiles.write(new File(w.dir,"installed.json"),w.receipt);IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("generation mismatch"));assertFalse(new File(w.base,"current.json").exists());w.capture("wrong-receipt-generation-rejected");}}
    @Test public void outsideNativePathFailsBeforeBindingMigrationIsSaved()throws Exception{try(World w=new World()){w.receipt.put("lwjglNativeDirectory","/sdcard/not-managed/lib/arm64");QuestReceiptRecovery.write(w.dir,w.receipt);IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("unrecognized old APK native directory")&&e.getMessage().contains("expected="));assertFalse(RuntimeFiles.object(new File(w.dir,"installed.json")).has("nativeBinding"));assertEquals(61,w.runtime.progressSnapshot(w.instance).getJSONObject("downloads").getInt("filesComplete"));w.capture("outside-native-path-preserves-61-files");}}
    @Test public void interruptedValidationCompletesTheSameGenerationWithoutDownloadsOrRollback()throws Exception {
        try(World w=new World()) {
            assertTrue(w.runtime.interruptedValidation(w.instance));long modified=w.client.lastModified();String generation=w.receipt.getString("generation");
            w.validate();w.phases.add(w.runtime.progressSnapshot(w.instance).getString("status"));
            assertTrue(w.phases.containsAll(Arrays.asList("PREPARING","DOWNLOADING","INSTALLING","VALIDATING","READY")));
            assertEquals("READY",w.runtime.progressSnapshot(w.instance).getString("status"));assertEquals(InstanceInstallState.INSTALLED,w.runtime.state(w.instance));
            assertEquals(generation,w.runtime.savedReceipt(w.instance).getString("generation"));assertEquals(1,new File(w.base,"generations").list().length);assertEquals(modified,w.client.lastModified());
            assertFalse(new File(w.instances.directory(w.instance.getString("id")),"content-transaction.json").exists());
            w.runtime.verifyLocal(w.instances.get(w.instance.getString("id")),null);
            JSONObject config=RuntimeFiles.object(new File(w.game,"config/vivecraft-client-config.json"));assertEquals("OPENXR",config.getString("stereoProviderPluginID"));assertTrue(config.getBoolean("keepUserOption"));
            assertEquals("PASS",RuntimeFiles.object(new File(w.base,"validation-status.json")).getString("state"));w.capture("ready-after-restart");
        }
    }
    @Test public void missingAssetFailsWithItsActualAndroidPathAndNeverActivates()throws Exception {
        try(World w=new World()) {assertTrue(w.asset.delete());IOException e=assertThrows(IOException.class,w::validate);
            assertTrue(e.getMessage(),e.getMessage().contains(w.asset.getAbsolutePath()));assertEquals("REPAIR REQUIRED",w.runtime.progressSnapshot(w.instance).getString("status"));
            assertFalse(new File(w.base,"current.json").exists());assertNull(w.runtime.installed(w.instance));w.capture("missing-asset");
        }
    }
    @Test public void corruptClientFailsChecksumAndPreservesUnrelatedFiles()throws Exception {
        try(World w=new World()) {File world=text(new File(w.game,"saves/world/level.dat"),"KEEP WORLD");byte[] broken=Files.readAllBytes(w.client.toPath());broken[broken.length-1]^=1;write(w.client,broken);
            IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("checksum mismatch"));assertTrue(e.getMessage().contains("client.jar"));
            assertEquals("REPAIR REQUIRED",w.runtime.progressSnapshot(w.instance).getString("status"));assertEquals("KEEP WORLD",new String(Files.readAllBytes(world.toPath()),"UTF-8"));w.capture("corrupt-client");
        }
    }
    @Test public void windowsReceiptPathIsRejectedExplicitly()throws Exception {
        try(World w=new World()) {w.receipt.getJSONArray("files").getJSONObject(0).put("path","C:\\Minecraft\\client.jar");RuntimeFiles.write(new File(w.dir,"installed.json"),w.receipt);
            IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("Unsafe managed path"));assertEquals("REPAIR REQUIRED",w.runtime.progressSnapshot(w.instance).getString("status"));w.capture("windows-path-rejected");
        }
    }
    @Test public void legacy4022RollbackWith61CompleteDownloadsRecoversWithoutNetworkAndReopensReady()throws Exception {
        try(World w=new World()) {
            w.legacyRollback();Files.delete(new File(w.dir,"receipt-recovery.json").toPath());Files.delete(new File(w.dir,"receipt-recovery-pin.json").toPath());
            JSONObject before=w.runtime.progressSnapshot(w.instance);assertEquals(10,before.getInt("completedSteps"));assertEquals(61,before.getJSONObject("downloads").getInt("filesComplete"));
            long clientTime=w.client.lastModified();String generation=w.receipt.getString("generation");w.validate();
            JSONObject after=w.runtime.progressSnapshot(w.instance);assertEquals("READY",after.getString("status"));assertEquals(11,after.getInt("completedSteps"));assertEquals(100,after.getInt("overallPercent"));assertEquals(61,after.getJSONObject("downloads").getInt("filesComplete"));assertEquals(clientTime,w.client.lastModified());assertEquals(1,new File(w.base,"generations").list().length);
            try(SpudzwareMinecraftRuntime reopened=w.newRuntime()){reopened.verifyLocal(w.instances.get(w.instance.getString("id")),null);assertEquals(InstanceInstallState.INSTALLED,reopened.state(w.instance));assertEquals(generation,reopened.savedReceipt(w.instance).getString("generation"));}
            w.capture("61-files-legacy-rollback-recovered-ready");
        }
    }
    @Test public void missingReceiptAndGeneratedConfigurationRecoverOnlyFromRetainedProof()throws Exception {
        try(World w=new World()) {Files.delete(new File(w.dir,"installed.json").toPath());Files.delete(new File(w.dir,"quest-runtime.json").toPath());
            assertTrue(w.runtime.canRetryValidation(w.instance));w.validate();assertEquals("READY",w.runtime.progressSnapshot(w.instance).getString("status"));w.capture("missing-receipt-config-recovered");}
    }
    @Test public void malformedReceiptRecoversAndRevalidatesEveryComponent()throws Exception {
        try(World w=new World()) {text(new File(w.dir,"installed.json"),"{ malformed json");w.validate();assertEquals("READY",w.runtime.progressSnapshot(w.instance).getString("status"));w.capture("malformed-receipt-recovered");}
    }
    @Test public void missingReceiptWithoutRecoveryProofFailsExactlyAndKeeps61Downloads()throws Exception {
        try(World w=new World()) {for(String name:new String[]{"installed.json","receipt-recovery.json","receipt-recovery-pin.json"})Files.delete(new File(w.dir,name).toPath());
            IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("Receipt missing:"));assertTrue(e.getMessage().contains("no retained receipt recovery proof"));assertEquals("REPAIR REQUIRED",w.runtime.progressSnapshot(w.instance).getString("status"));assertEquals(61,w.runtime.progressSnapshot(w.instance).getJSONObject("downloads").getInt("filesComplete"));w.capture("missing-proof-explicit-failure");}
    }
    @Test public void unsupportedSchemaAndMissingFieldAreNotSilentlyAccepted()throws Exception {
        try(World w=new World()) {w.receipt.put("schemaVersion",99);RuntimeFiles.write(new File(w.dir,"installed.json"),w.receipt);IOException schema=assertThrows(IOException.class,w::validate);assertTrue(schema.getMessage(),schema.getMessage().contains("Receipt schema mismatch: expected 3, found 99"));
            w.receipt.put("schemaVersion",3);w.receipt.remove("javaHome");RuntimeFiles.write(new File(w.dir,"installed.json"),w.receipt);IOException field=assertThrows(IOException.class,w::validate);assertTrue(field.getMessage(),field.getMessage().contains("Receipt missing required field: javaHome"));w.capture("receipt-schema-field-failure");}
    }
    @Test public void corruptRecoveryProofCannotBlessMissingReceipt()throws Exception {
        try(World w=new World()) {Files.delete(new File(w.dir,"installed.json").toPath());text(new File(w.dir,"receipt-recovery.json"),"{}");IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("Receipt recovery checksum mismatch"));assertFalse(new File(w.base,"current.json").exists());}
    }
    @Test public void missingLocalModRecoveryFailsWithoutDownloadOrActivation()throws Exception {
        try(World w=new World()) {w.legacyRollback();JSONArray mods=w.receipt.getJSONObject("questRecipe").getJSONArray("requiredMods");String pin=mods.getJSONObject(0).getString("checksum");Files.delete(new File(w.root,"minecraft-runtime-cache/artifacts/"+pin).toPath());IOException e=assertThrows(IOException.class,w::validate);assertTrue(e.getMessage(),e.getMessage().contains("No verified local recovery source"));assertEquals("REPAIR REQUIRED",w.runtime.progressSnapshot(w.instance).getString("status"));assertFalse(new File(w.base,"current.json").exists());w.capture("missing-local-source-explicit-failure");}
    }
    @Test public void fullyStagedQuestTransactionSurvivesValidationFailureUntilActivation()throws Exception {
        File root=temp.newFolder();File src=text(new File(temp.newFolder(),"mod.jar"),"managed");String token;
        try(InstanceTransaction tx=new InstanceTransaction(root,"runtime",deadline())){token=tx.token;tx.put("game/mods/managed.jar",src,false,null);tx.retainForValidation();}
        assertTrue(new File(root,"game/mods/managed.jar").isFile());assertTrue(InstanceTransaction.awaitingValidation(root));InstanceTransaction.recover(root,token);assertTrue(new File(root,"game/mods/managed.jar").isFile());assertFalse(new File(root,"content-transaction.json").exists());
    }

    @Test public void repairedFailureReachesReadyWithoutStaleRepairError()throws Exception {
        try(World w=new World()) {byte[] bytes=Files.readAllBytes(w.asset.toPath());assertTrue(w.asset.delete());assertThrows(IOException.class,w::validate);assertTrue(w.runtime.progressSnapshot(w.instance).has("error"));
            write(w.asset,bytes);w.validate();JSONObject ready=w.runtime.progressSnapshot(w.instance);assertEquals("READY",ready.getString("status"));assertEquals(11,ready.getInt("completedSteps"));assertFalse(ready.has("error"));w.capture("failed-then-repaired-without-stale-error");}
    }

    @Test public void actualAndroidAliasReceiptWith5208RowsMigrates61CompleteDownloadsToReadyAndReopens()throws Exception {
        try(World w=new World()) {
            File alias=new File(temp.newFolder(),"data/user/0/net.spudzware.launcher.quest/files");alias.getParentFile().mkdirs();Files.createSymbolicLink(alias.toPath(),w.root.toPath());
            JSONArray rows=w.receipt.getJSONArray("files");JSONObject first=rows.getJSONObject(0);while(rows.length()<5208)rows.put(new JSONObject(first.toString()));
            for(String key:new String[]{"files","repairSources"}){JSONArray entries=w.receipt.getJSONArray(key);for(int i=0;i<entries.length();i++){JSONObject row=entries.getJSONObject(i);File target=RuntimeFiles.safe(w.root,row.getString("path"));row.put("path",alias.toPath().relativize(target.toPath()).toString());}}
            RuntimeFiles.write(new File(w.dir,"installed.json"),w.receipt);w.legacyRollback();
            Context aliasContext=new ContextWrapper(w.context){@Override public File getFilesDir(){return alias;}};
            try(SpudzwareMinecraftRuntime runtime=new SpudzwareMinecraftRuntime(aliasContext,w.instances,true,new RuntimeDevice("arm64-v8a",29,0x30002,8192),w.runtimeManifest,w.natives){@Override protected RuntimeFiles downloader(RuntimeFiles.Progress p){throw new AssertionError("Path migration must not download");}}){
                assertEquals(10,runtime.progressSnapshot(w.instance).getInt("completedSteps"));runtime.retryValidation(w.instance,null);
                JSONObject ready=runtime.progressSnapshot(w.instance);assertEquals("READY",ready.getString("status"));assertEquals(11,ready.getInt("completedSteps"));assertEquals(100,ready.getInt("overallPercent"));assertEquals(61,ready.getJSONObject("downloads").getInt("filesComplete"));
                JSONObject migrated=RuntimeFiles.object(new File(w.dir,"installed.json"));assertTrue(migrated.has("pathMigration"));for(int i=0;i<migrated.getJSONArray("files").length();i++)assertFalse(migrated.getJSONArray("files").getJSONObject(i).getString("path").contains(".."));
                runtime.verifyLocal(w.instances.get(w.instance.getString("id")),null);assertEquals(1,new File(w.base,"generations").list().length);w.capture("5208-alias-paths-61-downloads-recovered-ready");
            }
        }
    }

    @Test public void normalAndroidRuntimeAlsoMigratesAliasesUnderItsOwnAppRoot()throws Exception {
        try(World w=new World()) {
            File alias=new File(temp.newFolder(),"data/user/0/net.spudzware.launcher.mobile/files");alias.getParentFile().mkdirs();Files.createSymbolicLink(alias.toPath(),w.root.toPath());
            w.receipt.getJSONObject("profile").put("quest",false);
            for(String key:new String[]{"files","repairSources"}){JSONArray entries=w.receipt.getJSONArray(key);for(int i=0;i<entries.length();i++){JSONObject row=entries.getJSONObject(i);row.put("path",alias.toPath().relativize(RuntimeFiles.safe(w.root,row.getString("path")).toPath()).toString());}}
            RuntimeFiles.write(new File(w.dir,"installed.json"),w.receipt);
            Context phone=new ContextWrapper(w.context){@Override public File getFilesDir(){return alias;}};
            try(SpudzwareMinecraftRuntime runtime=new SpudzwareMinecraftRuntime(phone,w.instances,false,new RuntimeDevice("arm64-v8a",29,0x30002,8192),w.runtimeManifest,w.natives){@Override protected RuntimeFiles downloader(RuntimeFiles.Progress p){throw new AssertionError("Phone path migration must not download");}}){
                runtime.retryValidation(w.instance,null);assertEquals("READY",runtime.progressSnapshot(w.instance).getString("status"));assertTrue(RuntimeFiles.object(new File(w.dir,"installed.json")).has("pathMigration"));w.capture("phone-own-root-path-recovery");
            }
        }
    }

    @Test public void readyReceiptProceedsThroughRealQuestArgumentPreparationWithoutRegex()throws Exception {
        try(World w=new World()) {
            JSONObject metadata=RuntimeFiles.object(new File(w.receipt.getString("metadataPath")));
            metadata.put("arguments",new JSONObject().put("game",new JSONArray().put("--username").put("${auth_player_name}").put("--gameDir").put("${game_directory}").put("--version").put("${version_name}")));
            File meta=new File(w.receipt.getString("metadataPath"));RuntimeFiles.write(meta,metadata);
            JSONArray files=w.receipt.getJSONArray("files");String path=RuntimeFiles.relative(w.root,meta);
            for(int n=0;n<files.length();n++)if(path.equals(files.getJSONObject(n).getString("path")))files.put(n,stamp(w.root,meta));
            QuestReceiptRecovery.write(w.dir,w.receipt);w.validate();
            JSONObject progress=w.runtime.progressSnapshot(w.instance);assertEquals("READY",progress.getString("status"));assertEquals(11,progress.getInt("completedSteps"));assertEquals(11,progress.getInt("totalSteps"));
            JSONObject ready=w.runtime.verifyLocal(w.instances.get(w.instance.getString("id")),null);
            java.lang.reflect.Constructor<MinecraftSession> factory=MinecraftSession.class.getDeclaredConstructor(JSONObject.class);factory.setAccessible(true);
            MinecraftSession session=factory.newInstance(new JSONObject().put("username","QuestTester").put("uuid","0".repeat(32)).put("minecraft","test-token").put("expiresAt",System.currentTimeMillis()+60000));
            RuntimeLaunchPlan plan=new RuntimeLaunchPlan(w.instance,ready,w.instances,w.natives,session,1440,1600,w.runtimeManifest,w.runtime.cacheDirectory(),w.context.getPackageName());
            List<String> argv=Arrays.asList(plan.arguments);assertTrue(plan.quest);assertEquals("QuestTester",argv.get(argv.indexOf("--username")+1));
            assertEquals(w.game.getAbsolutePath(),argv.get(argv.indexOf("--gameDir")+1));
            assertTrue(argv.contains("-Dspudzware.vr.controllers="+ready.getJSONObject("questVrRuntime").getString("controllerConfig")));
            assertTrue(argv.contains("-Dorg.lwjgl.openxr.libname="+w.natives.getAbsolutePath()+"/libspudzware_openxr.so"));
            w.capture("ready-then-real-launch-arguments"); // Deliberately stops before JNI/JVM/game startup.
        }
    }
    @Test public void badControllerConfigurationReturnsUsefulFailureInsteadOfRegexpCrash()throws Exception {
        try(World w=new World()) {
            w.validate();JSONObject ready=w.runtime.savedReceipt(w.instance);File controllers=new File(ready.getJSONObject("questVrRuntime").getString("controllerConfig"));
            JSONObject bad=RuntimeFiles.object(controllers).put("interactionProfile","/interaction_profiles/oculus/touch_controller(.*)");RuntimeFiles.write(controllers,bad);
            VrRuntimeFailure failure=assertThrows(VrRuntimeFailure.class,()->QuestVrValidator.validateAfterCoreChecks(w.instance,ready,w.game,w.natives,w.runtimeManifest,deadline()));
            assertEquals(VrRuntimeFailure.Stage.CONTROLLERS,failure.stage);assertTrue(failure.getMessage().contains("Touch controller bindings are incomplete"));
            text(controllers,"{\"paths\":[");
            JSONException malformed=assertThrows(JSONException.class,()->QuestVrValidator.validateAfterCoreChecks(w.instance,ready,w.game,w.natives,w.runtimeManifest,deadline()));
            assertNotNull(malformed.getMessage());assertFalse(malformed.getMessage().isEmpty());
        }
    }

}
