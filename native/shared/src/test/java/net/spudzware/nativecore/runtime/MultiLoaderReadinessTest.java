package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Production resolver/host contracts. No claim of Android JVM or headset execution. */
public class MultiLoaderReadinessTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private File root(){return new File(System.getProperty("spudzware.project.root"));}
    private long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(60);}
    private JSONObject object(File file)throws Exception{return new JSONObject(new String(Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8));}
    private static JSONObject launch(String type,String version,String main)throws Exception{return new JSONObject().put("mainClass",main).put("spudzwareLoaderType",type).put("spudzwareLoaderVersion",version).put("libraries",new JSONArray());}
    private static JSONObject recipe(String type,String version,String bridge)throws Exception{return new JSONObject().put("loaderType",type).put("loaderVersion",version).put("compatibilityRuntime",new JSONObject().put("type",bridge)).put("requiredMods",new JSONArray());}
    @Test public void inlinePublisherChecksumsDoNotRequireASidecar()throws Exception {
        try(RuntimeFiles files=new RuntimeFiles(temp.newFolder(),null){@Override public byte[] read(String u,int max,long d)throws Exception{throw new IOException("No sidecar is published in this fixture");}}){
            LoaderMetadata m=new LoaderMetadata(files,temp.newFolder(),deadline());
            JSONObject library=new JSONObject().put("name","org.ow2.asm:asm:9.10.1").put("url","https://maven.fabricmc.net/").put("sha1","1".repeat(40)).put("sha256","2".repeat(64)).put("sha512","3".repeat(128)).put("size",126151);
            JSONObject resolved=LoaderLibraries.artifact(library,null,m);assertEquals("3".repeat(128),resolved.getString("checksum"));assertEquals(126151,resolved.getLong("size"));
            library.remove("sha512");assertEquals("2".repeat(64),LoaderLibraries.artifact(library,null,m).getString("checksum"));library.remove("sha256");assertEquals("1".repeat(40),LoaderLibraries.artifact(library,null,m).getString("checksum"));
            JSONObject pins=new JSONObject().put(library.getString("name"),new JSONObject().put("checksum","4".repeat(64)));assertEquals("4".repeat(64),LoaderLibraries.artifact(library,pins,m).getString("checksum"));
            library.put("sha512","5".repeat(40));assertThrows(IOException.class,()->LoaderLibraries.artifact(library,null,m));
        }
    }
    @Test public void publisherLoaderJavaMinimumIsPreservedForFabricAndQuilt()throws Exception {
        for(String type:Arrays.asList("fabric","quilt"))try(RuntimeFiles files=new RuntimeFiles(temp.newFolder(),null){@Override public byte[] read(String u,int max,long d)throws Exception{
            Object response=u.endsWith("profile/json")?new JSONObject().put("inheritsFrom","1.16.5").put("mainClass","client.Main").put("libraries",new JSONArray()):new JSONArray().put(new JSONObject().put("loader",new JSONObject().put("version","1.0.0").put("stable",true)).put("launcherMeta",new JSONObject().put("min_java_version",21)));
            return response.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
        }}){ResolvedLoader loader=new LoaderRegistry().resolve(type,"1.16.5","",new LoaderMetadata(files,temp.newFolder(),deadline()));assertEquals(type,loader.type);assertEquals(21,loader.javaRequired(8));assertEquals(25,loader.javaRequired(25));}
    }
    @Test public void actualPublisherProfilesResolveAcrossAllPublishedStableGameVersions()throws Exception {
        JSONObject inputs=object(new File(root(),"Reports/loader-readiness/INPUTS.json"));JSONObject matrix=object(new File(root(),"Reports/loader-readiness/MATRIX.json"));
        try(RuntimeFiles files=new RuntimeFiles(temp.newFolder(),null){@Override public byte[] read(String url,int max,long d)throws Exception{String relative=inputs.optString(url);if(relative.isEmpty())throw new IOException("Unrecorded upstream response: "+url);byte[] bytes=Files.readAllBytes(new File(root(),relative).toPath());if(bytes.length>max)throw new IOException("Metadata byte budget");return bytes;}}){
            LoaderRegistry registry=new LoaderRegistry();LoaderMetadata m=new LoaderMetadata(files,temp.newFolder(),deadline());int resolved=0,forgeRows=0;
            JSONArray versions=matrix.getJSONArray("versions");
            for(int i=0;i<versions.length();i++){JSONObject row=versions.getJSONObject(i);if(!row.getString("type").equals("release"))continue;String mc=row.getString("minecraftVersion");
                for(String type:Arrays.asList("fabric","quilt")){JSONObject advertised=row.getJSONObject("loaders").getJSONObject(type);if(!advertised.optBoolean("profileResolved"))continue;ResolvedLoader loader=registry.resolve(type,mc,"",m);assertEquals(advertised.getString("latestStable"),loader.version);assertEquals(advertised.getString("mainClass"),loader.launch.getString("mainClass"));assertEquals(mc,loader.launch.getString("inheritsFrom"));assertEquals(type,loader.launch.getString("spudzwareLoaderType"));assertTrue(loader.javaRequired(8)>=advertised.optInt("loaderMinimumJava",8));resolved++;}
                JSONArray forge=registry.resolver("forge").versions(mc,m);assertEquals(row.getJSONObject("loaders").getJSONObject("forge").getInt("advertisedVersions"),forge.length());forgeRows++;
            }
            assertEquals(103,forgeRows);assertEquals(matrix.getJSONObject("summary").getJSONObject("resolvedStableProfiles").getInt("fabric")+matrix.getJSONObject("summary").getJSONObject("resolvedStableProfiles").getInt("quilt"),resolved);
        }
    }
    @Test public void reviewedQuiltClientIsAdmittedWithoutRelabellingFabric()throws Exception {
        JSONObject p=recipe("quilt","0.30.1","QUILT").put("fabricCompatibilityVersion","0.16.14");p.getJSONObject("compatibilityRuntime").put("actualEntrypoint","org.quiltmc.loader.impl.launch.knot.KnotClient").put("fabricLoaderVersion","0.16.14");
        JSONObject installed=launch("quilt","0.30.1","org.quiltmc.loader.impl.launch.knot.KnotClient");installed.getJSONArray("libraries").put(new JSONObject().put("name","org.quiltmc:quilt-loader:0.30.1"));
        QuestHostLoaderContract.validate("quilt","0.30.1",p,installed);
        installed.put("mainClass","net.fabricmc.loader.impl.launch.knot.KnotClient");assertThrows(IOException.class,()->QuestHostLoaderContract.validate("quilt","0.30.1",p,installed));
    }
    @Test public void incompleteQuiltBridgeOrWrongInstalledVersionIsRefused()throws Exception {
        JSONObject p=recipe("quilt","0.30.1","QUILT"),installed=launch("quilt","0.30.1","org.quiltmc.loader.impl.launch.knot.KnotClient");assertThrows(IOException.class,()->QuestHostLoaderContract.validate("quilt","0.30.1",p,installed));
        assertThrows(IOException.class,()->QuestHostLoaderContract.validate("quilt","0.29.0",p,installed));
    }
    @Test public void actualNeoForgeEntrypointsAndArgumentsMustMatchReviewedInstaller()throws Exception {
        JSONObject inputs=object(new File(root(),"Reports/loader-readiness/RECIPE_INPUTS.json"));JSONArray cases=inputs.getJSONArray("cases");int checked=0;
        for(int i=0;i<cases.length();i++){
            JSONObject sample=cases.getJSONObject(i);if(!sample.getString("loader").equals("neoforge"))continue;String version=sample.getString("loaderVersion");
            String url="https://maven.neoforged.net/releases/"+LoaderLibraries.path("net.neoforged:neoforge:"+version+":installer");
            JSONObject installed=LoaderInstaller.json(new File(inputs.getJSONObject("responses").getJSONObject(url).getString("path")),"version.json");checked++;
            installed.put("spudzwareLoaderType","neoforge").put("spudzwareLoaderVersion",version);
            JSONObject p=recipe("neoforge",version,"NATIVE_FML").put("resolvedLoaderMetadata",new JSONObject(installed.toString()));p.getJSONObject("compatibilityRuntime").put("loaderType","neoforge");
            QuestHostLoaderContract.validate("neoforge",version,p,installed);
            installed.getJSONObject("arguments").getJSONArray("jvm").put("-Dorg.lwjgl.opengl.libname=desktop");assertThrows(IOException.class,()->QuestHostLoaderContract.validate("neoforge",version,p,installed));
        }
        assertTrue(checked>0);
    }
    @Test public void fmlRequiresExplicitNativeOrConnectorVrComposition()throws Exception {
        JSONObject installed=launch("forge","47.4.26","cpw.mods.bootstraplauncher.BootstrapLauncher"),p=recipe("forge","47.4.26","FABRIC");assertThrows(IOException.class,()->QuestHostLoaderContract.validate("forge","47.4.26",p,installed));
        p.getJSONObject("compatibilityRuntime").put("type","SINYTRA_CONNECTOR");assertThrows(IOException.class,()->QuestHostLoaderContract.validate("forge","47.4.26",p,installed));
        p.getJSONArray("requiredMods").put(new JSONObject().put("filename","connector.jar"));p.put("resolvedLoaderMetadata",new JSONObject(installed.toString()));QuestHostLoaderContract.validate("forge","47.4.26",p,installed);
    }
    @Test public void selectedForgeCannotConsumeNeoForgeVrAdapter()throws Exception {
        JSONObject p=recipe("forge","47.4.26","NATIVE_FML"),installed=launch("forge","47.4.26","cpw.mods.bootstraplauncher.BootstrapLauncher");p.getJSONObject("compatibilityRuntime").put("loaderType","neoforge");assertThrows(IOException.class,()->QuestHostLoaderContract.validate("forge","47.4.26",p,installed));
    }
}
