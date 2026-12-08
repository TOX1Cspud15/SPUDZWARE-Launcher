package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import org.junit.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Actual upstream client patch processors on host Java; not an Android or game launch. */
public final class RealClientInstallerTest {
    @Test(timeout=15000) public void actualQuiltProviderAndVivecraftNestedDependenciesResolveTogether()throws Exception{
        String input=System.getProperty("spudzware.real.loader.inputs");Assume.assumeNotNull(input);File dir=new File(input);JSONObject instance=new JSONObject().put("minecraftVersion","1.21.11").put("loader","quilt").put("loaderVersion","0.30.1").put("runtimeLoaderJar",new File(dir,"quilt-loader.jar").getAbsolutePath());ModDependencyGraph.validate(Collections.singletonList(new File(dir,"quest-vivecraft.jar")),instance,21);
        instance.put("loader","neoforge").remove("runtimeLoaderJar");assertThrows(IOException.class,()->ModDependencyGraph.validate(Collections.singletonList(new File(dir,"quest-vivecraft.jar")),instance,21));
    }
    @Test(timeout=180000) public void officialForgeAndNeoForgeClientProcessorsProduceValidatedFiles()throws Exception{
        String input=System.getProperty("spudzware.real.loader.inputs");Assume.assumeNotNull(input);File directory=new File(input);JSONObject data=RuntimeFiles.object(new File(directory,"inputs.json"));assertEquals(0,data.getJSONArray("failures").length());File root=new File(System.getProperty("spudzware.project.root"));JSONArray results=new JSONArray();
        for(int i=0;i<data.getJSONArray("cases").length();i++){JSONObject sample=data.getJSONArray("cases").getJSONObject(i);String type=sample.getString("type");File installer=new File(directory,sample.getString("installerSha1"));JSONObject install=LoaderInstaller.json(installer,"install_profile.json"),launch=LoaderInstaller.json(installer,"version.json");ResolvedLoader loader=new ResolvedLoader(type,type.equals("forge")?"47.4.26":"21.1.259",launch,install,installer);File stage=Files.createTempDirectory("real-"+type+"-client").toFile(),client=new File(directory,sample.getJSONObject("client").getString("sha1"));long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(150);ArrayList<File> stamped=new ArrayList<>();
            try(RuntimeFiles files=new RuntimeFiles(new File(directory,"unused-network-cache"),null){@Override public File fetch(JSONObject artifact,long end)throws Exception{File f=new File(directory,artifact.getString("checksum"));if(!f.isFile())throw new IOException("Input not predownloaded: "+artifact.getString("url"));assertEquals(artifact.getString("checksum"),RuntimeFiles.hash(f,artifact.getString("checksum"),end));return f;}}){
                LoaderMetadata metadata=new LoaderMetadata(files,new File(stage,"metadata"),deadline);JSONArray cp=new JSONArray();JSONObject configured=LoaderInstaller.install(loader,null,stage,client,new File(System.getProperty("java.home")),metadata,cp,stamped::add,(job,javaHome,m)->{
                    ArrayList<String> argv=new ArrayList<>(Arrays.asList(new File(javaHome,"bin/java").toString(),"-Xmx1024m","-Djava.security.manager=allow","-Djavax.net.ssl.trustStore=/etc/ssl/certs/java/cacerts"));String proxy=System.getenv("HTTPS_PROXY");if(proxy!=null){java.net.URI p=java.net.URI.create(proxy);argv.add("-Dhttps.proxyHost="+p.getHost());argv.add("-Dhttps.proxyPort="+p.getPort());argv.add("-Dhttp.proxyHost="+p.getHost());argv.add("-Dhttp.proxyPort="+p.getPort());}
                    Collections.addAll(argv,"-cp",new File(root,"native/shared/build/generated/loader-assets/runtime/loader-processor-bootstrap.jar").toString(),"net.spudzware.processor.LoaderProcessorMain",job.toString());File log=new File(root,"tests/runtime-4013/real-"+type+"-processors.log");Process p=new ProcessBuilder(argv).directory(stage).redirectErrorStream(true).redirectOutput(log).start();if(!p.waitFor(120,TimeUnit.SECONDS)){p.destroy();if(!p.waitFor(2,TimeUnit.SECONDS))p.destroyForcibly();throw new IOException("Real processor fixture deadline");}assertEquals("See "+log.getName(),0,p.exitValue());Properties result=new Properties();try(InputStream in=new FileInputStream(job+".result")){result.load(in);}assertEquals(result.getProperty("message"),"true",result.getProperty("success"));
                },"arm64-v8a",RuntimeFiles.object(new File(root,"tests/runtime-4013/fixtures/minecraft-"+sample.getString("minecraft"))));
                assertEquals(type,configured.getString("spudzwareLoaderType"));assertTrue(cp.length()>15);assertTrue(stamped.size()>20);assertTrue(new File(stage,"loader-processors.properties.result").isFile());Properties request=new Properties();try(InputStream in=new FileInputStream(new File(stage,"loader-processors.properties"))){request.load(in);}assertEquals("6",request.getProperty("steps"));
                results.put(new JSONObject().put("loader",type).put("minecraft",sample.getString("minecraft")).put("clientSha1",sample.getJSONObject("client").getString("sha1")).put("installerSha1",sample.getString("installerSha1")).put("clientProcessors",6).put("runtimeClasspath",cp.length()).put("stampedFiles",stamped.size()).put("hostInstallerVerified",true).put("androidInstallerVerified",false).put("minecraftLaunchVerified",false));
            }
        }
        RuntimeFiles.write(new File(root,"tests/runtime-4013/real-client-installers.json"),new JSONObject().put("scope","Actual Forge/NeoForge client processor installation on Linux host Java, using production LoaderInstaller and own Java bootstrap. No game, ART/JLI, mobile rendering, controller or headset launch.").put("results",results));
    }
}
