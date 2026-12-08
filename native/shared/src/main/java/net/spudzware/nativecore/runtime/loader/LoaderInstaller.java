package net.spudzware.nativecore.runtime.loader;

import android.content.Context;
import net.spudzware.nativecore.ContentPolicy;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** Real client installer/processor execution, followed by output checks before activation. */
public final class LoaderInstaller {
    public interface Stamp { void file(File file)throws Exception; }
    public interface ProcessorExecutor { void run(File job,File javaHome,LoaderMetadata metadata)throws Exception; }
    public static JSONObject json(File archive,String name)throws Exception {
        ContentPolicy.archivePath(name);try(ZipFile zip=new ZipFile(archive)){
            ZipEntry e=zip.getEntry(name);if(e==null)throw new IOException("Installer metadata missing: "+name);
            ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=zip.getInputStream(e)){byte[] b=new byte[16384];int n;while((n=in.read(b))!=-1){if(out.size()+n>4*1024*1024)throw new IOException("Installer metadata too large");out.write(b,0,n);}}
            return new JSONObject(out.toString("UTF-8"));
        }
    }
    public static void extract(ZipFile zip,ZipEntry entry,File output,long deadline)throws Exception {
        ContentPolicy.archivePath(entry.getName());output.getParentFile().mkdirs();long total=0;
        try(InputStream in=zip.getInputStream(entry);OutputStream out=new FileOutputStream(output)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(System.nanoTime()>deadline||Thread.currentThread().isInterrupted()||(total+=n)>128L*1024*1024)throw new IOException("Installer extraction deadline/size exceeded");out.write(b,0,n);}}
    }
    private static boolean client(JSONObject processor){JSONArray sides=processor.optJSONArray("sides");if(sides==null)return true;for(int i=0;i<sides.length();i++)if("client".equals(sides.optString(i)))return true;return false;}
    private static JSONObject library(JSONArray rows,String name)throws Exception{for(int i=0;i<rows.length();i++){JSONObject l=rows.getJSONObject(i);if(name.equals(l.getString("name")))return l;}throw new IOException("Installer library not declared: "+name);}
    private static String expand(String value,Map<String,String> data,File libraries)throws Exception {
        if(value.startsWith("'")&&value.endsWith("'"))return value.substring(1,value.length()-1);
        if(value.startsWith("[")&&value.endsWith("]"))return RuntimeFiles.safe(libraries,LoaderLibraries.path(value.substring(1,value.length()-1))).getAbsolutePath();
        for(int n=0;n<20;n++){String before=value;for(Map.Entry<String,String> e:data.entrySet())value=value.replace("{"+e.getKey()+"}",e.getValue());if(value.equals(before))break;}
        if(value.contains("{")||value.contains("}"))throw new IOException("Unknown installer data parameter: "+value);
        if(value.indexOf('\0')>=0||value.length()>65536)throw new IOException("Invalid processor argument");return value;
    }
    public static JSONObject install(ResolvedLoader resolved,JSONObject recipe,File stage,File clientJar,File javaHome,LoaderMetadata metadata,JSONArray cp,Stamp stamp,ProcessorExecutor processors,String abi,JSONObject minecraftMetadata)throws Exception {
        if(resolved.launch==null)return null;
        File libraries=new File(stage,"libraries");libraries.mkdirs();JSONObject pins=recipe==null?null:recipe.getJSONObject("loaderChecksums");
        JSONArray installerLibraries=resolved.installer==null?new JSONArray():resolved.installer.optJSONArray("libraries");if(installerLibraries==null)installerLibraries=new JSONArray();
        JSONArray launchLibraries=resolved.launch.getJSONArray("libraries");
        if(launchLibraries.length()+installerLibraries.length()>1500)throw new IOException("Loader library count exceeds budget");
        for(JSONArray list:new JSONArray[]{installerLibraries,launchLibraries})for(int i=0;i<list.length();i++){
            metadata.files.check(metadata.deadline);JSONObject l=list.getJSONObject(i);String name=l.getString("name");
            if(MinecraftMetadata.desktopNative(name)||MinecraftMetadata.replacement(name)||!MinecraftMetadata.allowed(l,abi))continue;
            LoaderLibraries.install(l,libraries,resolved.archive,pins,metadata);
        }
        if(resolved.installer!=null){
            String mc=resolved.launch.optString("inheritsFrom",resolved.installer.optString("minecraft"));
            File mcJar=RuntimeFiles.safe(libraries,LoaderLibraries.path("net.minecraft:client:"+mc));RuntimeFiles.copy(clientJar,mcJar);
            Map<String,String> data=new LinkedHashMap<>();data.put("SIDE","client");data.put("MINECRAFT_VERSION",mc);data.put("MINECRAFT_JAR",mcJar.getAbsolutePath());data.put("ROOT",stage.getAbsolutePath());data.put("LIBRARY_DIR",libraries.getAbsolutePath());data.put("INSTALLER",resolved.archive.getAbsolutePath());
            JSONObject declared=resolved.installer.optJSONObject("data");
            if(declared!=null){Iterator<String> keys=declared.keys();while(keys.hasNext()){String key=keys.next();JSONObject item=declared.optJSONObject(key);if(item!=null&&item.has("client"))data.put(key,item.getString("client"));}}
            try(ZipFile zip=new ZipFile(resolved.archive)){
                for(Map.Entry<String,String> e:data.entrySet()){
                    String v=e.getValue();if(v.startsWith("/")&&zip.getEntry(v.substring(1))!=null){File f=RuntimeFiles.safe(new File(stage,"installer-data"),v.substring(1));extract(zip,zip.getEntry(v.substring(1)),f,metadata.deadline);e.setValue(f.getAbsolutePath());}
                }
            }
            // Resolve references recursively, including [Maven:coordinates@zip].
            for(int pass=0;pass<20;pass++)for(Map.Entry<String,String> e:data.entrySet()){
                String v=e.getValue();if(v.startsWith("'")&&v.endsWith("'"))e.setValue(v.substring(1,v.length()-1));
                else if(v.startsWith("[")&&v.endsWith("]"))e.setValue(RuntimeFiles.safe(libraries,LoaderLibraries.path(v.substring(1,v.length()-1))).getAbsolutePath());
                else for(Map.Entry<String,String> other:data.entrySet())if(!e.getKey().equals(other.getKey()))v=v.replace("{"+other.getKey()+"}",other.getValue());
                if(!v.startsWith("[")&&!v.startsWith("'"))e.setValue(v);
            }
            for(String path:data.values())if(path.startsWith(libraries.getAbsolutePath()+File.separator))new File(path).getParentFile().mkdirs();
            JSONObject downloads=minecraftMetadata==null?null:minecraftMetadata.optJSONObject("downloads"),mojmaps=downloads==null?null:downloads.optJSONObject("client_mappings");
            if(mojmaps!=null&&data.containsKey("MOJMAPS"))metadata.files.install(new JSONObject().put("url",mojmaps.getString("url")).put("checksum",mojmaps.getString("sha1")).put("size",mojmaps.getLong("size")),new File(data.get("MOJMAPS")),metadata.deadline);
            JSONArray steps=resolved.installer.optJSONArray("processors");Properties job=new Properties();int count=0;Set<File> generated=new LinkedHashSet<>();
            if(steps!=null){if(steps.length()>64)throw new IOException("Processor count exceeds budget");for(int i=0;i<steps.length();i++){
                JSONObject step=steps.getJSONObject(i);if(!client(step))continue;
                ArrayList<File> jars=new ArrayList<>();String jar=step.getString("jar");File main=RuntimeFiles.safe(libraries,LoaderLibraries.path(jar));jars.add(main);
                JSONArray extra=step.getJSONArray("classpath");for(int j=0;j<extra.length();j++)jars.add(RuntimeFiles.safe(libraries,LoaderLibraries.path(extra.getString(j))));
                for(File f:jars)if(!f.isFile())throw new IOException("Processor library missing: "+f.getName());
                String mainClass;try(java.util.jar.JarFile jf=new java.util.jar.JarFile(main)){mainClass=jf.getManifest().getMainAttributes().getValue("Main-Class");}if(mainClass==null||!mainClass.matches("[A-Za-z_$][A-Za-z0-9_.$]+"))throw new IOException("Processor entry point missing");
                String prefix="step."+count+".";job.setProperty(prefix+"main",mainClass);job.setProperty(prefix+"cp.count",Integer.toString(jars.size()));for(int j=0;j<jars.size();j++)job.setProperty(prefix+"cp."+j,jars.get(j).getAbsolutePath());
                JSONArray args=step.getJSONArray("args");job.setProperty(prefix+"args.count",Integer.toString(args.length()));for(int j=0;j<args.length();j++){String value=expand(args.getString(j),data,libraries);job.setProperty(prefix+"arg."+j,value);if(j>0&&Arrays.asList("--output","--slim","--extra").contains(args.getString(j-1))){File output=new File(value).getCanonicalFile();if(!output.getPath().startsWith(stage.getCanonicalPath()+File.separator))throw new IOException("Processor output escapes stage");output.getParentFile().mkdirs();generated.add(output);}}
                JSONObject outputs=step.optJSONObject("outputs");int n=0;if(outputs!=null){Iterator<String> keys=outputs.keys();while(keys.hasNext()){String key=keys.next(),path=expand(key,data,libraries),hash=expand(outputs.getString(key),data,libraries).toLowerCase(Locale.ROOT);RuntimeFiles.algorithm(hash);File f=new File(path).getCanonicalFile();if(!f.getPath().startsWith(stage.getCanonicalPath()+File.separator))throw new IOException("Processor output escapes stage");job.setProperty(prefix+"output."+n,path);job.setProperty(prefix+"hash."+n,hash);n++;}}
                n = addForgePatchPin(job, prefix, n, mainClass, data, generated);
                job.setProperty(prefix+"outputs.count",Integer.toString(n));count++;
            }}
            if(count>0){job.setProperty("steps",Integer.toString(count));job.setProperty("nonce",UUID.randomUUID().toString());File jobFile=new File(stage,"loader-processors.properties");try(OutputStream out=new FileOutputStream(jobFile)){job.store(out,"SPUDZWARE client processor job; no account/session credentials");}processors.run(jobFile,javaHome,metadata);stamp.file(jobFile);
                for(int i=0;i<count;i++){String p="step."+i+".";for(int j=0;j<Integer.parseInt(job.getProperty(p+"outputs.count"));j++){File f=new File(job.getProperty(p+"output."+j));String hash=job.getProperty(p+"hash."+j);if(!f.isFile()||!RuntimeFiles.hash(f,hash,metadata.deadline).equals(hash))throw new IOException("Processor output verification failed: "+f.getName());stamp.file(f);}}
            }
            if(mojmaps!=null&&data.containsKey("MOJMAPS")&&!RuntimeFiles.hash(new File(data.get("MOJMAPS")),mojmaps.getString("sha1"),metadata.deadline).equals(mojmaps.getString("sha1")))throw new IOException("Official client mappings checksum mismatch");
            for(File f:generated){metadata.files.check(metadata.deadline);if(!f.isFile()||f.length()==0)throw new IOException("Client processor did not produce "+f.getName());if(f.getName().endsWith(".jar"))try(ZipFile ignored=new ZipFile(f)){}stamp.file(f);}
            if(data.containsKey("PATCHED_SHA")&&data.containsKey("PATCHED")){String hash=data.get("PATCHED_SHA");File output=new File(data.get("PATCHED"));if(!RuntimeFiles.hash(output,hash,metadata.deadline).equals(hash))throw new IOException("Patched client checksum mismatch");}
            // FML also discovers language providers/universal jars by Maven path.
            for(int i=0;i<installerLibraries.length();i++){JSONObject l=installerLibraries.getJSONObject(i);File f=RuntimeFiles.safe(libraries,LoaderLibraries.path(l.getString("name")));if(f.isFile())stamp.file(f);}
        }
        for(int i=0;i<launchLibraries.length();i++){
            JSONObject l=launchLibraries.getJSONObject(i);String name=l.getString("name");if(MinecraftMetadata.desktopNative(name)||MinecraftMetadata.replacement(name)||!MinecraftMetadata.allowed(l,abi))continue;
            File f=RuntimeFiles.safe(libraries,LoaderLibraries.path(name));if(!f.isFile())throw new IOException("Installed loader library missing: "+name);
            JSONObject downloads=l.optJSONObject("downloads"),a=downloads==null?null:downloads.optJSONObject("artifact");if(a!=null&&!a.optString("sha1").isEmpty()&&!RuntimeFiles.hash(f,a.getString("sha1"),metadata.deadline).equals(a.getString("sha1")))throw new IOException("Loader output checksum mismatch: "+name);
            cp.put(f.getAbsolutePath());stamp.file(f);
        }
        JSONObject launch=new JSONObject(resolved.launch.toString()).put("spudzwareLibraryRoot",libraries.getAbsolutePath());File record=new File(stage,"loader.json");RuntimeFiles.write(record,launch);net.spudzware.nativecore.runtime.vr.VrRepairPlanner.inline(metadata.files,record,metadata.deadline);stamp.file(record);return launch;
    }

    static int addForgePatchPin(Properties job, String prefix, int count, String mainClass,
                                Map<String,String> data, Set<File> generated) throws IOException {
        String path = data.get("PATCHED");
        String hash = data.get("PATCHED_SHA");
        if (!"net.minecraftforge.binarypatcher.ConsoleTool".equals(mainClass) || path == null || hash == null) return count;
        File patched = new File(path).getCanonicalFile();
        if (!generated.contains(patched)) return count;
        int args = Integer.parseInt(job.getProperty(prefix+"args.count"));
        for (int i = 0; i + 1 < args; i++) {
            if (!"--output".equals(job.getProperty(prefix+"arg."+i))) continue;
            if (!patched.equals(new File(job.getProperty(prefix+"arg."+(i+1))).getCanonicalFile())) return count;
            for (int j = 0; j < count; j++) {
                if (patched.equals(new File(job.getProperty(prefix+"output."+j)).getCanonicalFile())) return count;
            }
            RuntimeFiles.algorithm(hash);
            job.setProperty(prefix+"output."+count, patched.getPath());
            job.setProperty(prefix+"hash."+count, hash.toLowerCase(Locale.ROOT));
            return count+1;
        }
        return count;
    }
}
