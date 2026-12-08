package net.spudzware.launcher.mobile.hosting;

import android.content.Context;
import android.os.Build;
import org.json.*;
import org.apache.commons.compress.archivers.tar.*;
import org.tukaani.xz.XZInputStream;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Downloads upstream Android OpenJDK, preserves its legal files, and launches only the APK-installed runner. */
public final class RuntimeManager {
    public interface Progress {void update(String message);}
    private final Context context;private final HostHttp http;private final Progress progress;
    public RuntimeManager(Context context,HostHttp http,Progress progress){this.context=context.getApplicationContext();this.http=http;this.progress=progress;}
    public File ensure(int major) throws Exception {
        String abi=null;for(String supported:Build.SUPPORTED_ABIS)if(supported.equals("arm64-v8a")||supported.equals("x86_64")){abi=supported;break;}
        if(abi==null)throw new IOException("Unsupported architecture: Android hosting needs ARM64 or x86_64.");
        JSONObject catalog;try(InputStream in=context.getAssets().open("hosting-runtimes.json")){ByteArrayOutputStream data=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)data.write(buf,0,n);catalog=new JSONObject(data.toString("UTF-8"));}
        JSONObject selected=null;JSONArray items=catalog.getJSONArray("runtimes");for(int i=0;i<items.length();i++){JSONObject value=items.getJSONObject(i);if(value.getInt("major")==major&&value.getString("abi").equals(abi))selected=value;}
        if(selected==null)throw new IOException("No verified Android Java "+major+" runtime is configured for this version.");
        String hash=selected.getString("sha256");File root=new File(context.getFilesDir(),"hosting-runtimes");root.mkdirs();File runtime=new File(root,"java-"+major+"-"+abi+"-"+hash.substring(0,12));
        if(new File(runtime,"spudzware-verified.sha256").isFile()&&hash.equals(new String(Files.readAllBytes(new File(runtime,"spudzware-verified.sha256").toPath()),StandardCharsets.US_ASCII))&&new File(runtime,"lib/server/libjvm.so").isFile())return runtime;
        File download=new File(context.getCacheDir(),"java-"+major+"-"+abi+".tar.xz");progress.update("Downloading Android Java "+major+"…");
        http.download(selected.getString("url"),download,"SHA-256",hash,128L*1024*1024,(done,total)->progress.update("Preparing Java "+major+": "+(total>0?done*100/total+"%":done/1024/1024+" MB")));
        File stage=new File(root,runtime.getName()+".staging");if(stage.exists())HostFiles.deleteTree(stage);if(!stage.mkdirs())throw new IOException("Runtime storage unavailable.");
        try{extract(download,stage);if(!new File(stage,"lib/server/libjvm.so").isFile()||!new File(stage,"lib/libjli.so").isFile()||!new File(stage,"lib/modules").isFile()||!new File(stage,"legal/java.base/LICENSE").isFile())throw new IOException("Android Java runtime is incomplete.");
            HostFiles.atomic(new File(stage,"spudzware-verified.sha256"),hash.getBytes(StandardCharsets.US_ASCII));if(runtime.exists())HostFiles.deleteTree(runtime);Files.move(stage.toPath(),runtime.toPath(),StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception e){if(stage.exists())HostFiles.deleteTree(stage);throw e;}finally{Files.deleteIfExists(download.toPath());}
        return runtime;
    }
    public static void extract(File archive,File stage) throws Exception {
        long bytes=0;int count=0;long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);Map<File,File> links=new LinkedHashMap<>();Set<String> names=new HashSet<>();
        try(InputStream file=new BufferedInputStream(new FileInputStream(archive));XZInputStream xz=new XZInputStream(file,256*1024);TarArchiveInputStream tar=new TarArchiveInputStream(xz)){
            TarArchiveEntry entry;byte[] buffer=new byte[65536];while((entry=tar.getNextTarEntry())!=null){
                if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new IOException("Runtime extraction cancelled or timed out.");String name=entry.getName();while(name.startsWith("./"))name=name.substring(2);if(name.isEmpty())continue;
                if(++count>20000||!names.add(name))throw new IOException("Runtime archive count or duplicate limit exceeded.");File target=HostFiles.child(stage,name);
                if(entry.isDirectory()){if(!target.isDirectory()&&!target.mkdirs())throw new IOException("Runtime storage unavailable.");continue;}
                if(!target.getParentFile().isDirectory()&&!target.getParentFile().mkdirs())throw new IOException("Runtime storage unavailable.");
                if(entry.isSymbolicLink()||entry.isLink()){String linked=entry.getLinkName();if(linked.startsWith("/")||linked.contains("\\")||linked.contains(":"))throw new IOException("Runtime link leaves staging.");File source=new File(entry.isLink()?stage:target.getParentFile(),linked).getCanonicalFile();if(!source.getPath().startsWith(stage.getCanonicalPath()+File.separator))throw new IOException("Runtime link leaves staging.");links.put(target,source);continue;}
                if(!entry.isFile()||entry.getSize()<0||entry.getSize()>256L*1024*1024)throw new IOException("Unsupported runtime archive entry.");
                try(OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){int n;while((n=tar.read(buffer))!=-1){bytes+=n;if(bytes>768L*1024*1024||bytes>Math.max(16L*1024*1024,archive.length()*100))throw new IOException("Runtime decompression exceeds limit.");out.write(buffer,0,n);}}
            }
        }
        for(int pass=0;pass<8&&!links.isEmpty();pass++){Iterator<Map.Entry<File,File>> iterator=links.entrySet().iterator();while(iterator.hasNext()){Map.Entry<File,File> link=iterator.next();if(link.getValue().isFile()&&!Files.isSymbolicLink(link.getValue().toPath())){Files.copy(link.getValue().toPath(),link.getKey().toPath());iterator.remove();}}}
        if(!links.isEmpty())throw new IOException("Runtime archive has unresolved links.");
    }
    public File runner() throws IOException {File file=new File(context.getApplicationInfo().nativeLibraryDir,"libspudzware_java.so");if(!file.isFile()||!file.canExecute())throw new IOException("Android Java launcher is unavailable for this architecture.");return file;}
    public List<String> command(File runtime,File server,int ram) throws Exception {
        List<String> args=new ArrayList<>(Arrays.asList(runner().getAbsolutePath(),"--runtime",runtime.getAbsolutePath(),"--workdir",server.getAbsolutePath(),"-Xms"+Math.min(256,ram/4)+"M","-Xmx"+ram+"M","-XX:ActiveProcessorCount=2","-Djava.awt.headless=true","-Djava.io.tmpdir="+new File(server,"tmp").getAbsolutePath(),"-Duser.home="+server.getAbsolutePath(),"-Djava.library.path="+runtime.getAbsolutePath()+"/lib:"+runtime.getAbsolutePath()+"/lib/server","-jar",new File(server,"server.jar").getAbsolutePath(),"nogui"));return args;
    }
    public Map<String,String> environment(File runtime){return environment(runtime,context.getFilesDir(),new File(context.getApplicationInfo().nativeLibraryDir));}
    /** Bionic reads this when exec starts, before java_runner.main/dlopen. Setting it inside main is too late. */
    public static Map<String,String> environment(File runtime,File home,File apkLibraries){
        Map<String,String> env=new HashMap<>();env.put("JAVA_HOME",runtime.getAbsolutePath());env.put("HOME",home.getAbsolutePath());
        // JLI's RequiresSetenv checks the selected JVM directory prefix. Keep
        // it first to avoid re-execing bin/java from Android's non-executable app data.
        env.put("LD_LIBRARY_PATH",new File(runtime,"lib/server").getAbsolutePath()+":"+new File(runtime,"lib").getAbsolutePath()+":"+apkLibraries.getAbsolutePath());return env;
    }
}
