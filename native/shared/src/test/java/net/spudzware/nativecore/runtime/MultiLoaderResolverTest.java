package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

/** Real upstream metadata in explicit fixture containers; no game/device acceptance claim. */
public final class MultiLoaderResolverTest {
    private final File fixtures=new File(System.getProperty("spudzware.project.root"),"tests/runtime-4013/fixtures");
    private final class FixtureFiles extends RuntimeFiles {
        FixtureFiles()throws Exception{super(Files.createTempDirectory("loader-fixtures").toFile(),null);}
        @Override public byte[] read(String url,int max,long deadline)throws Exception{
            if(url.endsWith(".sha1")){File f=archive(url);return RuntimeFiles.digest(f,"SHA-1",deadline).getBytes(java.nio.charset.StandardCharsets.UTF_8);}
            String n=url.contains("maven-metadata.json")?"forge-versions":url.endsWith("maven-metadata.xml")?"neoforge-versions":url.contains("meta.fabricmc.net")?url.endsWith("profile/json")?"fabric-profile-1.21.10":"fabric-1.21.10":url.contains("meta.quiltmc.org")?url.endsWith("profile/json")?"quilt-profile-1.21.10":"quilt-1.21.10":null;
            if(n==null)throw new IOException("Fixture URL not declared");return Files.readAllBytes(new File(fixtures,n).toPath());
        }
        private File archive(String url){return new File(fixtures,(url.contains("maven.neoforged.net")?"neoforge":"forge")+"-installer-metadata.fixture.zip");}
        @Override public File fetch(JSONObject a,long deadline)throws Exception{File f=archive(a.getString("url"));assertEquals(a.getString("checksum"),RuntimeFiles.hash(f,a.getString("checksum"),deadline));return f;}
    }
    private LoaderMetadata metadata(FixtureFiles f)throws Exception{return new LoaderMetadata(f,Files.createTempDirectory("loader-metadata").toFile(),System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(20));}
    @Test public void independentResolversPreserveTheChosenLoaderAndEntrypoint()throws Exception{
        try(FixtureFiles f=new FixtureFiles()){LoaderMetadata m=metadata(f);LoaderRegistry r=new LoaderRegistry();assertEquals(5,r.types().size());assertNull(r.resolve("vanilla","1.21.10","",m).launch);
            ResolvedLoader fabric=r.resolve("fabric","1.21.10","",m),quilt=r.resolve("quilt","1.21.10","",m);assertEquals("0.19.5",fabric.version);assertEquals("0.30.1",quilt.version);assertEquals("fabric",fabric.type);assertEquals("quilt",quilt.type);assertEquals("org.quiltmc.loader.impl.launch.knot.KnotClient",quilt.launch.getString("mainClass"));assertFalse(fabric.launch.toString().contains("fabric-api"));
            ResolvedLoader forge=r.resolve("forge","1.20.1","",m),neo=r.resolve("neoforge","1.21.1","",m);assertEquals("47.4.26",forge.version);assertEquals("21.1.259",neo.version);assertNotNull(forge.installer);assertNotNull(neo.installer);assertTrue(forge.installer.getJSONArray("processors").length()>0);assertTrue(neo.installer.toString().contains("net.neoforged.installertools"));assertEquals("neoforge",neo.type);
            assertThrows(Exception.class,()->r.resolve("fabric","1.21.10","THIS-DOES-NOT-EXIST",m));
        }
    }
    @Test public void minecraftFamiliesFollowRealMetadataAcrossJavaGenerations()throws Exception{
        Map<String,Integer> required=new LinkedHashMap<>();required.put("1.16.5",8);required.put("1.20.1",17);required.put("1.21.1",21);required.put("1.21.10",21);required.put("1.21.11",21);required.put("26.3",25);
        for(Map.Entry<String,Integer> e:required.entrySet()){JSONObject meta=RuntimeFiles.object(new File(fixtures,"minecraft-"+e.getKey()));assertEquals((int)e.getValue(),MinecraftMetadata.javaMajor(meta));MinecraftVersionFamily family=new MinecraftVersionFamily(meta);assertTrue("Current pinned runtime generation implements "+e.getKey(),family.implemented);if(e.getKey().equals("26.3")){assertEquals("SDL3",family.windowSystem);assertEquals("3.4.3",family.lwjgl);}}
    }
    @Test public void moduleArgumentsAndMavenExtensionsArePreservedWithoutChangingMobileBindings()throws Exception{
        assertEquals("g/a/1/a-1-mappings.txt",LoaderLibraries.path("g:a:1:mappings@txt"));assertEquals("g/a/1/a-1.zip",LoaderLibraries.path("g:a:1@zip"));ArrayList<String> args=new ArrayList<>();LoaderLaunchArguments.append(args,Arrays.asList("-DlibraryDirectory=/actual/libraries","-p","/actual/a.jar:/actual/b.jar","--add-opens","java.base/java.util.jar=cpw.mods.securejarhandler","--add-modules","ALL-MODULE-PATH"));assertTrue(args.contains("/actual/a.jar:/actual/b.jar"));assertThrows(IOException.class,()->LoaderLaunchArguments.append(args,Arrays.asList("-Dorg.lwjgl.openxr.libname=desktop")));assertThrows(IOException.class,()->LoaderLibraries.path("g:../escape:1"));assertEquals("21.1.",NeoForgeResolver.prefix("1.21.1"));assertEquals("26.3.0.",NeoForgeResolver.prefix("26.3"));assertEquals("26.1.0.",NeoForgeResolver.prefix("26.1"));assertEquals("26.1.1.",NeoForgeResolver.prefix("26.1.1"));
    }
    @Test public void metadataAvailabilityIsSeparateFromQuestVrRecipes()throws Exception{
        try(FixtureFiles f=new FixtureFiles()){LoaderMetadata m=metadata(f);JSONArray rows=new LoaderRegistry().availability("1.21.10","android",new JSONObject().put("complete",true),m);assertEquals(5,rows.length());for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);assertTrue(row.getBoolean("resolverImplemented"));if(row.getBoolean("upstreamAvailable"))assertEquals("EXPERIMENTAL",row.getString("status"));}}
    }
}
