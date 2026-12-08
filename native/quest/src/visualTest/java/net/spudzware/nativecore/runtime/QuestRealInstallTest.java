package net.spudzware.nativecore.runtime;

import android.content.Context;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Publisher binary file checks on an API29 ARM64 model; synthetic assets are explicit. No native execution. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=29)
public final class QuestRealInstallTest {
    private static long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(40);}
    /** Optional source-asset ZIP attachment for the isolated host harness, through the actual API29 AssetManager. */
    @Before public void attachActualSourceAssetsToHostAssetManager()throws Exception {
        String path=System.getProperty("spudzware.quest.install.source.asset.zip");if(path==null)return;
        android.content.res.AssetManager assets=RuntimeEnvironment.getApplication().getAssets();
        Object cookie=android.content.res.AssetManager.class.getMethod("addAssetPath",String.class).invoke(assets,path);
        assertTrue("Actual source asset archive must attach to the API29 AssetManager",((Number)cookie).intValue()>0);
        try(InputStream stream=assets.open("spudzware-runtime.json")){assertTrue(stream.read()!=-1);}
    }
    private static class HostInstall extends SpudzwareMinecraftRuntime {
        private final File inputs;
        private final JSONObject fixture,urls;
        private int hostLoaderProcessorRuns;
        HostInstall(Context c,NativeInstances instances,File inputs,JSONObject fixture)throws Exception {
            super(c,instances,true,new RuntimeDevice("arm64-v8a",29,0x30002,8192),RuntimeManifest.load(c),new File(inputs,"arm64"));
            this.inputs=inputs;this.fixture=fixture;this.urls=fixture.getJSONObject("urls");
        }
        @Override protected RuntimeFiles downloader(RuntimeFiles.Progress progress){return fixtureFiles(progress);}
        /** Runs the same included pure-Java bootstrap on an explicit host JDK; never substitutes the installed ARM64 JRE. */
        @Override protected void runLoaderProcessors(File job,File javaHome,net.spudzware.nativecore.runtime.loader.LoaderMetadata metadata)throws Exception {
            String binary=System.getProperty("spudzware.quest.install.host.processor.java");
            if(binary==null)throw new IOException("Native FML host fixture requires an explicit host JDK25 processor executable; ARM64 Java execution remains unverified");
            File project=new File(System.getProperty("spudzware.project.root"));
            File bootstrap=new File(project,"native/shared/build/generated/loader-assets/runtime/loader-processor-bootstrap.jar"),pinFile=new File(bootstrap+".sha256");
            String pin=new String(Files.readAllBytes(pinFile.toPath()),StandardCharsets.UTF_8).trim();
            if(!RuntimeFiles.sha256(bootstrap,metadata.deadline).equals(pin))throw new IOException("Current-source loader processor bootstrap pin mismatch");
            Properties request=new Properties();try(InputStream in=new FileInputStream(job)){request.load(in);}
            File result=new File(job+".result");result.delete();
            // Windows CreateProcess rejects Robolectric's long temporary directory as cwd.
            // Processor jobs keep their original absolute paths and pinned output checks.
            File temporary=new File(project,"../../../host-processors/"+request.getProperty("nonce")).getCanonicalFile();temporary.mkdirs();
            ProcessBuilder builder=new ProcessBuilder(binary,"-Xmx1536m","-Djava.awt.headless=true","-Duser.dir="+job.getParentFile(),"-Djava.io.tmpdir="+temporary,"-cp",bootstrap.getAbsolutePath(),"net.spudzware.processor.LoaderProcessorMain",job.getAbsolutePath());
            builder.directory(temporary).redirectErrorStream(true).redirectOutput(new File(job.getParentFile(),"host-loader-processors.log"));
            Process process=builder.start();hostLoaderProcessorRuns++;
            try{
                long remaining=Math.min(TimeUnit.MINUTES.toMillis(5),Math.max(1,TimeUnit.NANOSECONDS.toMillis(metadata.deadline-System.nanoTime())));
                if(!process.waitFor(remaining,TimeUnit.MILLISECONDS))throw new IOException("Host client processor deadline exceeded");
                if(process.exitValue()!=0||!result.isFile())throw new IOException("Host client processor did not produce a verified result; see host-loader-processors.log (ARM64 execution remains unverified)");
                Properties checked=new Properties();try(InputStream in=new FileInputStream(result)){checked.load(in);}
                if(!request.getProperty("nonce").equals(checked.getProperty("nonce"))||!Boolean.parseBoolean(checked.getProperty("success")))throw new IOException(checked.getProperty("message","Host client processor nonce/result mismatch"));
            }finally{if(process.isAlive())process.destroyForcibly();}
        }
        private void captured(String address,File source,boolean artifact)throws Exception {
            String pin=RuntimeFiles.sha256(source,deadline()),relative=(artifact?"artifacts/":"metadata/")+pin;
            File target=RuntimeFiles.safe(inputs,relative);if(!source.getCanonicalFile().equals(target.getCanonicalFile()))RuntimeFiles.copy(source,target);
            synchronized(fixture){
                if(!urls.has(address)){JSONArray captured=fixture.optJSONArray("capturedPublisherInputs");if(captured==null){captured=new JSONArray();fixture.put("capturedPublisherInputs",captured);}captured.put(new JSONObject().put("url",address).put("sha256",pin).put("size",source.length()).put("kind",artifact?"PUBLISHER_BINARY":"PUBLISHER_METADATA"));}
                urls.put(address,relative);RuntimeFiles.write(new File(inputs,"inputs.json"),fixture);
            }
        }
        private RuntimeFiles fixtureFiles(RuntimeFiles.Progress progress){
            return new RuntimeFiles(new File(cacheDirectory(),"artifacts"),progress,path->context.getAssets().open(path)){
                @Override protected RuntimeFiles newWorker(){return fixtureFiles(null);}
                @Override public byte[] read(String address,int max,long limit)throws Exception {
                    check(limit);RuntimeFiles.url(address);String relative;
                    synchronized(fixture){relative=urls.optString(address);}
                    if(!relative.isEmpty()){
                        byte[] data=Files.readAllBytes(RuntimeFiles.safe(inputs,relative).toPath());
                        if(data.length>max)throw new IOException("Fixture metadata budget exceeded");return data;
                    }
                    if(!fixture.optBoolean("capturePublisherInputs"))throw new IOException("Publisher fixture metadata missing: "+address);
                    byte[] data=super.read(address,max,limit);File file=new File(inputs,"metadata/"+RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(data)));
                    file.getParentFile().mkdirs();Files.write(file.toPath(),data);captured(address,file,false);return data;
                }
                @Override public File fetch(JSONObject a,long limit)throws Exception {
                    check(limit);String sourceAddress=RuntimeFiles.artifactSource(a);
                    if(a.has("asset"))return super.fetch(a,limit);
                    String pin=a.getString("checksum"),relative;
                    synchronized(fixture){relative=urls.optString(sourceAddress);}
                    File source=new File(inputs,"artifacts/"+pin);
                    if(!source.isFile()&&!relative.isEmpty())source=RuntimeFiles.safe(inputs,relative);
                    if(!source.isFile()){
                        if(sourceAddress.startsWith("https://resources.download.minecraft.net/"))throw new IOException("Synthetic/local asset fixture missing; asset CDN is deliberately not contacted");
                        if(!fixture.optBoolean("capturePublisherInputs"))throw new IOException("Publisher fixture artifact missing: "+sourceAddress);
                        source=super.fetch(a,limit);captured(sourceAddress,source,true);
                    }
                    if(!RuntimeFiles.hash(source,pin,limit).equals(pin)||a.optLong("size",-1)>0&&source.length()!=a.getLong("size"))throw new IOException("Publisher fixture checksum/size mismatch");
                    File target=new File(directory(),pin);
                    if(!source.getCanonicalFile().equals(target.getCanonicalFile())&&(!target.isFile()||!RuntimeFiles.hash(target,pin,limit).equals(pin)))RuntimeFiles.copy(source,target);
                    return target;
                }
            };
        }
    }
    private static Map<File,byte[]> preserve(File game)throws Exception {
        Map<File,byte[]> saved=new LinkedHashMap<>();
        for(String path:Arrays.asList("saves/preserve/level.dat","screenshots/preserve.png","resourcepacks/preserve.zip","config/arbitrary-user-config.toml","options.txt")){
            File file=new File(game,path);file.getParentFile().mkdirs();byte[] data=("User-owned fixture: "+path).getBytes(StandardCharsets.UTF_8);Files.write(file.toPath(),data);saved.put(file,data);
        }
        RuntimeFiles.write(new File(game,"config/vivecraft-client-config.json"),new JSONObject().put("seated",true).put("worldScale",1.5).put("customUserSetting","preserve").put("vrEnabled","false").put("stereoProviderPluginID","OPENVR"));
        return saved;
    }
    private static void assertPreserved(Map<File,byte[]> saved,File game)throws Exception {
        for(Map.Entry<File,byte[]> row:saved.entrySet())assertArrayEquals("Preserve "+row.getKey(),row.getValue(),Files.readAllBytes(row.getKey().toPath()));
        JSONObject config=RuntimeFiles.object(new File(game,"config/vivecraft-client-config.json"));assertTrue(config.getBoolean("seated"));assertEquals(1.5,config.getDouble("worldScale"),0);assertEquals("preserve",config.getString("customUserSetting"));assertEquals("OPENXR",config.getString("stereoProviderPluginID"));
    }
    private static File firstReceiptFile(Context context,JSONObject receipt,String contains)throws Exception {
        JSONArray rows=receipt.getJSONArray("files");for(int i=0;i<rows.length();i++){String path=rows.getJSONObject(i).getString("path");if(path.contains(contains))return RuntimeFiles.safe(context.getFilesDir(),path);}throw new AssertionError("Expected managed fixture component "+contains);
    }
    private static File minecraftLibrary(Context context,JSONObject receipt)throws Exception {
        JSONArray libraries=RuntimeFiles.object(new File(receipt.getString("metadataPath"))).getJSONArray("libraries");
        for(int i=0;i<libraries.length();i++){
            JSONObject library=libraries.getJSONObject(i);String coordinate=library.getString("name");
            if(!MinecraftMetadata.allowed(library,"arm64-v8a")||MinecraftMetadata.replacement(coordinate)||MinecraftMetadata.desktopNative(coordinate))continue;
            JSONObject artifact=library.getJSONObject("downloads").getJSONObject("artifact");return firstReceiptFile(context,receipt,"minecraft-runtime-cache/artifacts/"+artifact.getString("sha1"));
        }
        throw new AssertionError("Publisher metadata has no managed Minecraft library");
    }
    private static File selectedLoaderLibrary(Context context,JSONObject receipt)throws Exception {
        String entry=receipt.getString("mainClass").replace('.','/')+".class";JSONArray classpath=receipt.getJSONArray("classpath");
        for(int i=0;i<classpath.length();i++){
            File library=new File(classpath.getString(i));try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(library)){
                if(zip.getEntry(entry)!=null){String relative=context.getFilesDir().toPath().relativize(library.toPath()).toString().replace(File.separatorChar,'/');return firstReceiptFile(context,receipt,relative);}
            }
        }
        throw new AssertionError("Actual selected loader entrypoint binary missing from the managed classpath");
    }
    private static File rendererJavaBridge(Context context,JSONObject receipt)throws Exception {
        MinecraftVersionFamily family=new MinecraftVersionFamily(RuntimeFiles.object(new File(receipt.getString("metadataPath"))));
        JSONArray assets=NativeRuntimeSelection.javaAssets(RuntimeManifest.load(context),family,"arm64-v8a");
        for(int i=0;i<assets.length();i++){JSONObject a=assets.getJSONObject(i);if(a.getString("asset").contains("lwjgl"))return firstReceiptFile(context,receipt,"/java-assets/"+a.getString("checksum")+".jar");}
        throw new AssertionError("Selected generation has no LWJGL Java bridge");
    }
    private static void damage(File file,boolean missing)throws Exception {
        if(missing)Files.delete(file.toPath());else try(RandomAccessFile bytes=new RandomAccessFile(file,"rw")){
            long offset=bytes.length()/2;bytes.seek(offset);int value=bytes.read();bytes.seek(offset);bytes.write(value^0x80);
        }
    }
    private static void repairCheck(HostInstall runtime,NativeInstances instances,JSONObject instance,JSONObject sample,Map<File,byte[]> saved,File game,Map<String,File> targets,boolean missing,JSONArray checks)throws Exception {
        Map<File,String> originals=new LinkedHashMap<>();
        for(File file:targets.values()){originals.put(file,RuntimeFiles.sha256(file,deadline()));damage(file,missing);}
        // One complete scan identifies every damaged receipt-owned component independently.
        JSONObject before=runtime.savedReceipt(instance);
        JSONArray plan=net.spudzware.nativecore.runtime.vr.VrRepairPlanner.missing(before,RuntimeEnvironment.getApplication().getFilesDir(),runtime.cacheDirectory(),instances.directory(instance.getString("id")),System.nanoTime()+TimeUnit.MINUTES.toNanos(4));
        Set<String> detected=new HashSet<>();for(int i=0;i<plan.length();i++)detected.add(RuntimeFiles.safe(RuntimeEnvironment.getApplication().getFilesDir(),plan.getJSONObject(i).getString("path")).getCanonicalPath());
        for(Map.Entry<String,File> target:targets.entrySet()){
            if(target.getKey().equals("Java"))assertThrows(IOException.class,()->SpudzwareJavaRuntimeManager.verify(new File(before.getString("javaHome")),before.getJSONObject("profile").getInt("javaMajor"),"arm64-v8a",before.getJSONObject("javaArtifact").getString("checksum"),System.nanoTime()+TimeUnit.MINUTES.toNanos(4)));
            else if(target.getKey().startsWith("Managed "))assertThrows(IOException.class,()->NativeRuntimeSelection.verify(RuntimeManifest.load(RuntimeEnvironment.getApplication()),new MinecraftVersionFamily(RuntimeFiles.object(new File(before.getString("metadataPath")))),"arm64-v8a",new File(before.getString("lwjglNativeDirectory")),new File(runtime.inputs,"arm64"),deadline()));
            else assertTrue(target.getKey()+" must be detected",detected.contains(target.getValue().getCanonicalPath()));
        }
        assertThrows("Corruption must block PLAY verification",IOException.class,()->runtime.verifyLocal(instances.get(instance.getString("id")),null));
        assertNull(runtime.installed(instance));
        JSONObject checked=runtime.repair(instance,sample.getJSONObject("official"),true,null);
        // Repair already performs full production verification before issuing this ticket.
        assertNotNull(runtime.installed(instance));assertTrue(checked.getJSONObject("vrValidation").getBoolean("filesValidated"));assertPreserved(saved,game);
        for(Map.Entry<String,File> target:targets.entrySet()){
            assertEquals(target.getKey()+" repair pin",originals.get(target.getValue()),RuntimeFiles.sha256(target.getValue(),deadline()));
            checks.put(new JSONObject().put("component",target.getKey()).put("damage",missing?"MISSING":"SAME_SIZE_CORRUPT").put("plannerDetected",true).put("verificationRejected",true).put("repairPassed",true));
        }
    }
    @Test(timeout=720000) public void completePinnedQuestInstallationAndRepairUseTheProductionPipeline()throws Exception {
        String path=System.getProperty("spudzware.quest.install.inputs");Assume.assumeNotNull(path);
        File inputs=new File(path);JSONObject fixture=RuntimeFiles.object(new File(inputs,"inputs.json"));
        assertEquals("Fixture preparation failures",0,fixture.getJSONArray("failures").length());
        assertTrue("Asset provenance must be explicit",fixture.has("assetMode"));boolean synthetic=fixture.getString("assetMode").startsWith("SYNTHETIC");
        if(synthetic)assertEquals(256,fixture.getInt("syntheticAssetObjects"));
        Context context=RuntimeEnvironment.getApplication();NativeInstances instances=new NativeInstances(context);JSONArray results=new JSONArray();
        assertTrue("At least one explicit test case",fixture.getJSONArray("cases").length()>0);
        for(int i=0;i<fixture.getJSONArray("cases").length();i++){
            JSONObject sample=fixture.getJSONArray("cases").getJSONObject(i);
            String selectedCase=System.getProperty("spudzware.quest.install.case");if(selectedCase!=null&&!selectedCase.equals(sample.getString("minecraftVersion")+"/"+sample.getString("loader")))continue;
            System.out.println("INSTALL_CASE "+sample.getString("minecraftVersion")+"/"+sample.getString("loader"));
            JSONObject instance=NativeInstances.create("Quest file validation",sample.getString("minecraftVersion"),2048).put("loader",sample.getString("loader")).put("loaderVersion",sample.getString("loaderVersion")).put("recommendedMods",false).put("vr",new JSONObject().put("enabled",true));instances.add(instance);
            File game=instances.gameDirectory(instance.getString("id"));Map<File,byte[]> saved=preserve(game);JSONArray repairs=new JSONArray();
            try(HostInstall runtime=new HostInstall(context,instances,inputs,fixture)){
                assertThrows(IOException.class,()->runtime.prepare(instance,sample.getJSONObject("official"),false,null));
                JSONObject receipt=runtime.prepare(instance,sample.getJSONObject("official"),true,null);
                assertTrue(receipt.getJSONObject("vrValidation").getBoolean("filesValidated"));assertFalse(receipt.getBoolean("gameStartupVerified"));
                assertEquals(sample.getString("loader"),receipt.getJSONObject("questVrRuntime").getString("loaderType"));assertEquals(InstanceInstallState.INSTALLED,runtime.state(instances.get(instance.getString("id"))));
                if(sample.getString("loader").equals("vanilla")){assertEquals("",receipt.getJSONObject("questVrRuntime").getString("loaderVersion"));assertEquals("fabric",receipt.getJSONObject("loaderMetadata").getString("spudzwareBootstrapLoaderType"));assertTrue(receipt.getString("mainClass").contains("KnotClient"));}
                File userMod=new File(game,"mods/user-preserved.jar");byte[] userModBytes="arbitrary user mod preserved during repair".getBytes(StandardCharsets.UTF_8);Files.write(userMod.toPath(),userModBytes);saved.put(userMod,userModBytes);assertPreserved(saved,game);
                String vrName=receipt.getJSONObject("questVrRuntime").getString("vivecraftInstalledFile");Map<String,File> targets=new LinkedHashMap<>();
                targets.put("Vivecraft",new File(game,"mods/"+vrName));targets.put("Java",new File(receipt.getString("javaHome"),"bin/java"));targets.put("Minecraft client",firstReceiptFile(context,receipt,"/client.jar"));targets.put("Minecraft library",minecraftLibrary(context,receipt));targets.put("Loader library",selectedLoaderLibrary(context,receipt));targets.put("Loader metadata",firstReceiptFile(context,receipt,"/loader.json"));targets.put("Controller configuration",new File(receipt.getJSONObject("questVrRuntime").getString("controllerConfig")));targets.put("Runtime configuration",new File(receipt.getJSONObject("questVrRuntime").getString("runtimeConfig")));targets.put("Asset",firstReceiptFile(context,receipt,"/assets/objects/"));targets.put("Java renderer bridge",rendererJavaBridge(context,receipt));
                if(receipt.getString("nativeGeneration").equals("ANDROID_LWJGL34")){targets.put("Managed SDL3",new File(receipt.getString("lwjglNativeDirectory"),"libSDL3.so"));targets.put("Managed OpenGL",new File(receipt.getString("lwjglNativeDirectory"),"liblwjgl_opengl.so"));}
                Set<String> uniqueTargets=new HashSet<>();for(Map.Entry<String,File> target:targets.entrySet())assertTrue("Distinct component target: "+target.getKey(),uniqueTargets.add(target.getValue().getCanonicalPath()));
                for(boolean missing:new boolean[]{false,true})repairCheck(runtime,instances,instance,sample,saved,game,targets,missing,repairs);
                JSONObject userConfig=RuntimeFiles.object(new File(game,"config/vivecraft-client-config.json"));userConfig.put("vrEnabled","false").put("stereoProviderPluginID","OPENVR");RuntimeFiles.write(new File(game,"config/vivecraft-client-config.json"),userConfig);assertThrows(IOException.class,()->runtime.verifyLocal(instance,null));runtime.repair(instance,sample.getJSONObject("official"),true,null);assertPreserved(saved,game);repairs.put(new JSONObject().put("component","Required Vivecraft configuration keys").put("repairPassed",true).put("userOptionsPreserved",true));
                List<String> apkTargets=new ArrayList<>(Arrays.asList("libmobileglues.so","libopenxr_loader.so","libspudzware_openxr.so"));if(receipt.getString("nativeGeneration").equals("ANDROID_LWJGL34"))apkTargets.add("libspudzware_lwjgl34.so");
                for(String name:apkTargets){
                    File packaged=new File(inputs,"arm64/"+name);byte[] original=Files.readAllBytes(packaged.toPath());
                    try{Files.write(packaged.toPath(),new byte[]{1,2,3});IOException invalid=assertThrows(IOException.class,()->runtime.verifyLocal(instance,null));assertTrue(invalid.getMessage().contains("reinstall the launcher APK"));IOException refusal=assertThrows(IOException.class,()->runtime.repair(instance,sample.getJSONObject("official"),true,null));assertTrue(refusal.getMessage().contains("instance REPAIR cannot replace packaged libraries"));assertArrayEquals(new byte[]{1,2,3},Files.readAllBytes(packaged.toPath()));assertPreserved(saved,game);repairs.put(new JSONObject().put("component",name).put("owner","APK").put("repairRefused",true).put("installationGuidance",true));}finally{Files.write(packaged.toPath(),original);}
                }
                JSONObject checked=runtime.verifyLocal(instances.get(instance.getString("id")),null);assertTrue(checked.getJSONObject("vrValidation").getBoolean("filesValidated"));assertPreserved(saved,game);
                results.put(new JSONObject().put("minecraftVersion",sample.getString("minecraftVersion")).put("loader",sample.getString("loader")).put("loaderVersion",checked.getJSONObject("questVrRuntime").getString("loaderVersion")).put("java",checked.getJSONObject("profile").getInt("javaMajor")).put("managedFiles",checked.getJSONArray("files").length()).put("metadataResolved",true).put("runtimeGenerated",true).put("publisherBinaryPinsValidated",true).put("assetMode",fixture.getString("assetMode")).put("assetCdnValidated",!synthetic).put("apkNativeHeaderFixtures",fixture.optJSONArray("apkNativeHeaderFixtures")).put("apkNativeFixtureMode",fixture.optString("apkNativeFixtureMode")).put("apkNativeFileInputs",fixture.optJSONArray("apkNativeFileInputs")).put("arm64NativeCodeExecuted",false).put("hostLoaderProcessorRuns",runtime.hostLoaderProcessorRuns).put("arm64LoaderProcessorsExecuted",false).put("installPassed",true).put("validationPassed",true).put("repairPassed",true).put("userFilesPreserved",true).put("ownershipGuardRejectedFalse",true).put("actualAccountEntitlementVerified",false).put("repairs",repairs).put("arm64JavaStarted",false).put("minecraftStarted",false).put("openxrInitialized",false).put("menuReached",false).put("vrGameplayReached",false).put("physicalQuestVerified",false));
                File root=new File(System.getProperty("spudzware.project.root"));RuntimeFiles.write(new File(root,"tests/runtime-4016/real-quest-install-results.json"),new JSONObject().put("scope",fixture.getString("scope")).put("results",results));
            }
        }
    }
}
