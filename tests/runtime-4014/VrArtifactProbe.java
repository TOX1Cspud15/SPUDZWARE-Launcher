import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.jar.*;
import java.util.zip.*;

/** Run against the actual pinned publisher artifacts; no device/game execution is implied. */
public final class VrArtifactProbe {
    public static void main(String[] args)throws Exception {
        File source=new File(args[0]),inputs=new File(args[1]),ports=new File(args[2]);
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(45);
        JSONObject catalog=RuntimeFiles.object(new File(source,"native/shared/src/main/assets/quest-vivecraft-components.json"));
        JSONArray results=new JSONArray();
        for(String mc:Arrays.asList("1.19.2","1.20.1","1.21.1")) {
            File upstream=new File(inputs,"quest-"+mc+".jar");String pin=RuntimeFiles.sha256(upstream,deadline);JSONObject component=null;
            JSONArray rows=catalog.getJSONArray("components");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getJSONObject("artifact").getString("checksum").equals(pin))component=rows.getJSONObject(i);
            if(component==null)throw new IOException("Publisher artifact not in reviewed catalog: "+mc);
            File port=VrArchivePort.install(upstream,ports,component.getJSONObject("artifact"),component.getJSONObject("adapterContract"),deadline);
            int unchanged=0;try(ZipFile original=new ZipFile(upstream);ZipFile mobile=new ZipFile(port)) {
                Enumeration<? extends ZipEntry> entries=original.entries();while(entries.hasMoreElements()){ZipEntry e=entries.nextElement();if(!e.getName().endsWith(".class"))continue;ZipEntry kept=mobile.getEntry(e.getName());if(kept==null||!Arrays.equals(original.getInputStream(e).readAllBytes(),mobile.getInputStream(kept).readAllBytes()))throw new IOException("Gameplay class changed: "+e.getName());unchanged++;}
            }
            JSONObject receipt=RuntimeFiles.object(new File(port+".json"));
            results.put(new JSONObject().put("minecraft",mc).put("publisherSha256",pin).put("mobileSha256",RuntimeFiles.sha256(port,deadline)).put("unchangedGameplayClasses",unchanged).put("removedDesktopEntries",receipt.getJSONArray("removed").length()).put("approvedOpenxrBinding",true));
        }
        JSONArray bridges=new JSONArray();
        for(String mc:Arrays.asList("1.20.1","1.21.1")) {
            File artifact=new File(inputs,"connector-"+mc+".jar");String loader=mc.equals("1.20.1")?"forge":"neoforge",version=mc.equals("1.20.1")?"47.4.26":"21.1.259";
            MobileModPolicy.inspect(artifact);JSONArray requirements=new JSONArray();String fabric;
            try(JarFile jar=new JarFile(artifact)) {
                fabric=jar.getManifest().getMainAttributes().getValue("Fabric-Loader-Version");if(!ModDependencyGraph.compatible(fabric,">=0.16.1"))throw new IOException("Missing Fabric API compatibility");
                Enumeration<JarEntry> entries=jar.entries();while(entries.hasMoreElements()){JarEntry e=entries.nextElement();if(!e.getName().endsWith("-mod.jar"))continue;try(ZipInputStream child=new ZipInputStream(jar.getInputStream(e))){ZipEntry n;while((n=child.getNextEntry())!=null)if(n.getName().endsWith("mods.toml"))VrLoaderAdapters.validateFmlToml(new String(child.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8),mc,loader,version,requirements);}}
            }
            if(requirements.length()<2)throw new IOException("Actual embedded platform requirements missing");
            bridges.put(new JSONObject().put("minecraft",mc).put("actualLoader",loader).put("selectedLoaderVersion",version).put("fabricApiCompatibility",fabric).put("requirements",requirements).put("mobileArchivePolicyPassed",true));
        }
        JSONObject report=new JSONObject().put("vivecraftArtifacts",results).put("fmlComponents",bridges).put("minecraftProcessStarted",false).put("openxrInitializedOnDevice",false).put("physicalVrGameplayVerified",false);
        RuntimeFiles.write(new File(source,"tests/runtime-4014/actual-vr-artifacts.json"),report);System.out.println(report.toString(2));
    }
}
