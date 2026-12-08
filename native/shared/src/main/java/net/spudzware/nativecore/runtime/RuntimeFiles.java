package net.spudzware.nativecore.runtime;

import okhttp3.*;
import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Bounded, pinned content cache. No shell commands or credentials in metadata. */
public class RuntimeFiles implements AutoCloseable {
    static final long MAX_ARTIFACT_BYTES = 512L * 1024 * 1024;
    public interface Progress { void update(String stage,long done,long total); default void transfer(String id,long network,long size,boolean reused,boolean complete){} default void wire(long bytes){} }
    public interface AssetSource { InputStream open(String path)throws IOException; }
    private final OkHttpClient http; private volatile Call active; private volatile boolean cancelled;
    private final AssetSource assets;
    private final File cache; private final Progress progress; private String component="Managed components";
    private final LinkedHashMap<String,JSONObject> repairSources=new LinkedHashMap<>();
    private final Set<RuntimeFiles> workers=java.util.concurrent.ConcurrentHashMap.newKeySet();
    public RuntimeFiles(File cache,Progress progress){this(cache,progress,new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(25,TimeUnit.SECONDS).callTimeout(120,TimeUnit.SECONDS).followRedirects(false).build());}
    RuntimeFiles(File cache,Progress progress,OkHttpClient http){this(cache,progress,http,null);}
    public RuntimeFiles(File cache,Progress progress,AssetSource assets){this(cache,progress,new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(25,TimeUnit.SECONDS).callTimeout(120,TimeUnit.SECONDS).followRedirects(false).build(),assets);}
    private RuntimeFiles(File cache,Progress progress,OkHttpClient http,AssetSource assets){this.cache=cache;this.progress=progress;this.http=http;this.assets=assets;}
    public static String artifactSource(JSONObject artifact)throws Exception {
        if(artifact.has("asset")){
            String path=artifact.getString("asset");
            if(artifact.has("url")||!path.matches("runtime/vivecraft/[0-9A-Za-z._-]+/[0-9A-Za-z._-]+\\.jar")||path.contains(".."))throw new IOException("Untrusted bundled runtime artifact.");
            return "apk:"+path;
        }
        String address=artifact.getString("url");url(address);return address;
    }
    public static void url(String address)throws IOException {
        try {URI u=new URI(address);String h=u.getHost();
            if(!"https".equals(u.getScheme())||h==null||u.getUserInfo()!=null||u.getFragment()!=null||u.getPort()!=-1&&u.getPort()!=443)throw new IOException("Runtime URL must be trusted HTTPS.");
            if(!Arrays.asList("piston-meta.mojang.com","piston-data.mojang.com","launchermeta.mojang.com","launcher.mojang.com","libraries.minecraft.net","resources.download.minecraft.net","files.minecraftforge.net","maven.minecraftforge.net","maven.neoforged.net","meta.fabricmc.net","maven.fabricmc.net","meta.quiltmc.org","maven.quiltmc.org","repo.maven.apache.org","cdn.modrinth.com","api.modrinth.com","api.github.com","github.com","release-assets.githubusercontent.com","api.spudzware.net").contains(h))throw new IOException("Untrusted runtime host.");
            if(h.equals("api.github.com")&&!u.getPath().startsWith("/repos/QuestCraftPlusPlus/VivecraftMod/"))throw new IOException("Untrusted runtime metadata repository.");
            if(h.equals("api.modrinth.com")&&!u.getPath().startsWith("/v2/project/")&&!u.getPath().startsWith("/v2/version/"))throw new IOException("Untrusted runtime metadata path.");
            if(h.equals("github.com")&&!u.getPath().startsWith("/AngelAuraMC/angelauramc-openjdk-build/")&&!u.getPath().startsWith("/QuestCraftPlusPlus/")&&!u.getPath().startsWith("/MobileGL-Dev/")&&!u.getPath().startsWith("/MrEnglish1996/QuestCraftPlus-VivecraftMod/releases/download/"))throw new IOException("Untrusted runtime repository.");
        } catch(java.net.URISyntaxException e){throw new IOException("Invalid runtime URL.",e);}
    }
    public void check(long deadline)throws IOException {if(cancelled||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Runtime operation cancelled.");if(System.nanoTime()>deadline)throw new InterruptedIOException("Runtime operation reached its time limit; retry reuses checked files.");}
    public void stage(String value,long done,long total){component=value;if(progress!=null)progress.update(value,done,total);}
    public File directory(){return cache;}
    protected RuntimeFiles newWorker(){return new RuntimeFiles(cache,null,http,assets);}
    public RuntimeFiles worker(){RuntimeFiles child=newWorker();workers.add(child);if(cancelled)child.cancel();return child;}
    public void releaseWorker(RuntimeFiles child){child.close();workers.remove(child);}
    public void cancelWorkers(){for(RuntimeFiles child:workers)child.cancel();}
    public void recordRepairSource(File target,JSONObject artifact)throws Exception {if(!target.getPath().replace(File.separatorChar,'/').contains("/assets/objects/"))repairSources.put(target.getCanonicalPath(),new JSONObject(artifact.toString()));}
    public JSONArray repairSources(File root)throws Exception {JSONArray rows=new JSONArray();for(Map.Entry<String,JSONObject> e:repairSources.entrySet()){File target=new File(e.getKey());rows.put(new JSONObject().put("path",relative(root,target)).put("artifact",e.getValue()));}return rows;}
    public byte[] read(String address,int max,long deadline)throws Exception {
        check(deadline);url(address);String current=address;
        for(int hop=0;hop<6;hop++){check(deadline);url(current);Call call=http.newCall(new Request.Builder().url(current).header("User-Agent","SPUDZWARE/4010").build());call.timeout().timeout(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);active=call;
            try(Response response=call.execute()){
                if(response.isRedirect()){String location=response.header("Location");if(location==null)throw new IOException("Runtime redirect missing.");current=URI.create(current).resolve(location).toString();continue;}
                if(!response.isSuccessful()||response.body()==null)throw new IOException("Runtime server returned HTTP "+response.code()+".");
                try(InputStream in=response.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1){check(deadline);if(progress!=null)progress.wire(n);if(out.size()+n>max)throw new IOException("Runtime metadata exceeds limit.");out.write(b,0,n);}return out.toByteArray();}
            } finally {active=null;}
        }throw new IOException("Too many runtime redirects.");
    }
    public JSONObject json(String address,long deadline)throws Exception {return new JSONObject(new String(read(address,4*1024*1024,deadline),StandardCharsets.UTF_8));}
    public File fetch(JSONObject artifact,long deadline)throws Exception {
        check(deadline);
        String address=artifactSource(artifact),pin=artifact.optString("checksum",artifact.optString("sha256",artifact.optString("sha1")));algorithm(pin);
        long expected=artifact.optLong("size",-1),max=expected<0?256L*1024*1024:Math.min(MAX_ARTIFACT_BYTES,expected);
        if(expected==0||expected>max)throw new IOException("Invalid runtime artifact size.");
        File result=safe(cache,pin);if(result.isFile()&&(expected<0||result.length()==expected)&&hash(result,pin,deadline).equals(pin)){if(progress!=null)progress.transfer(pin,0,result.length(),true,true);return result;}
        if(artifact.has("asset")){
            if(assets==null)throw new IOException("Bundled runtime artifact source is unavailable.");
            StorageGuard.require(result,expected>0?expected:16L*1024*1024);result.getParentFile().mkdirs();File part=new File(result+".bundled.partial");long count=0;
            try{
                try(InputStream in=assets.open(artifact.getString("asset"));OutputStream out=StorageGuard.output(part)){
                    byte[] buffer=new byte[65536];int n;while((n=in.read(buffer))!=-1){check(deadline);count+=n;if(count>max)throw new IOException("Bundled runtime artifact exceeds limit.");out.write(buffer,0,n);if(progress!=null)progress.update(component+" · bundled component",count,expected);}
                }
                if(expected<=0||count!=expected||!hash(part,pin,deadline).equals(pin))throw new IOException("Bundled runtime artifact size/checksum mismatch.");
                check(deadline);move(part,result);return result;
            }finally{part.delete();}
        }
        StorageGuard.require(result,expected>0?Math.max(0,expected-new File(result+".partial").length()):16L*1024*1024);result.getParentFile().mkdirs();File partial=new File(result+".partial"),resume=new File(result+".resume.json");
        JSONObject saved=null;try{saved=object(resume);}catch(Exception ignored){}
        if(saved==null||!address.equals(saved.optString("url"))||expected!=saved.optLong("size",-2)||partial.length()>max){partial.delete();resume.delete();saved=new JSONObject().put("url",address).put("size",expected).put("checksum",pin);write(resume,saved);}
        if(expected>0&&partial.isFile()&&partial.length()==expected){if(hash(partial,pin,deadline).equals(pin)){move(partial,result);resume.delete();if(progress!=null)progress.transfer(pin,0,result.length(),true,true);return result;}partial.delete();}
        String current=address;String path=URI.create(address).getPath();String name=path.substring(path.lastIndexOf('/')+1);String label=component+" · "+(name.isEmpty()?"current file":name);
        int networkRetries=0;
        for(int hop=0;hop<9;hop++){
            check(deadline);url(current);long offset=partial.isFile()?partial.length():0;
            Request.Builder request=new Request.Builder().url(current).header("User-Agent","SPUDZWARE/4011").header("Accept-Encoding","identity");
            if(offset>0){request.header("Range","bytes="+offset+"-");String etag=saved.optString("etag");if(!etag.isEmpty())request.header("If-Range",etag);}
            Call call=http.newCall(request.build());call.timeout().timeout(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS);active=call;
            try(Response response=call.execute()){
                if(response.isRedirect()){String location=response.header("Location");if(location==null)throw new IOException("Runtime redirect missing.");current=URI.create(current).resolve(location).toString();continue;}
                if(response.code()==416&&offset>0){partial.delete();saved.remove("etag");write(resume,saved);continue;}
                if(!response.isSuccessful()||response.body()==null)throw new IOException("Runtime artifact HTTP "+response.code()+". Checked files and resumable downloads are preserved.");
                boolean append=response.code()==206;
                if(append){String range=response.header("Content-Range","");java.util.regex.Matcher match=java.util.regex.Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(range);
                    if(!match.matches()||Long.parseLong(match.group(1))!=offset||Long.parseLong(match.group(2))<offset||expected>0&&Long.parseLong(match.group(3))!=expected)throw new IOException("Invalid download resume range.");
                    String prior=saved.optString("etag"),now=response.header("ETag","");if(!prior.isEmpty()&&!now.isEmpty()&&!prior.equals(now)){partial.delete();saved.remove("etag");write(resume,saved);continue;}
                }else{if(response.code()!=200)throw new IOException("Unexpected artifact response.");offset=0;}
                String etag=response.header("ETag","");if(!etag.startsWith("W/"))saved.put("etag",etag);write(resume,saved);
                long count=offset,network=0;
                try(InputStream in=response.body().byteStream();OutputStream out=StorageGuard.output(partial,append)){byte[] buffer=new byte[65536];int n;
                    while((n=in.read(buffer))!=-1){check(deadline);count+=n;network+=n;if(progress!=null)progress.wire(n);if(progress!=null)progress.transfer(pin,network,expected,false,false);if(count>max){partial.delete();resume.delete();throw new IOException("Runtime artifact exceeds limit.");}out.write(buffer,0,n);if(progress!=null)progress.update(label+" · download",count,expected);}
                }
                if(expected>=0&&count!=expected)throw new IOException("Download interrupted; use Resume Install.");
                if(!hash(partial,pin,deadline).equals(pin)){partial.delete();resume.delete();throw new IOException("Runtime checksum mismatch. Only this invalid download was discarded.");}
                move(partial,result);resume.delete();if(progress!=null)progress.transfer(pin,network,result.length(),false,true);return result;
            } catch(java.net.SocketException | java.net.SocketTimeoutException | java.io.EOFException dropped) {
                check(deadline);if(networkRetries++>=2)throw new IOException("Connection interrupted. Resume reuses downloaded bytes.",dropped);
                if(progress!=null)progress.update("Reconnecting · keeping downloaded bytes",partial.length(),expected);
                Thread.sleep(250L*networkRetries);current=address;
            } finally {active=null;}
        }throw new IOException("Too many runtime artifact redirects or resume retries.");
    }
    public File install(JSONObject artifact,File target,long deadline)throws Exception {
        recordRepairSource(target,artifact);
        String pin=artifact.optString("checksum",artifact.optString("sha256",artifact.optString("sha1")));
        if(target.isFile()&&(artifact.optLong("size",-1)<0||target.length()==artifact.getLong("size"))&&hash(target,pin,deadline).equals(pin)){if(progress!=null)progress.transfer(pin,0,target.length(),true,true);return target;}
        File source=fetch(artifact,deadline);copy(source,target);return target;
    }
    public static String algorithm(String pin)throws IOException {if(pin.matches("[a-f0-9]{40}"))return "SHA-1";if(pin.matches("[a-f0-9]{64}"))return "SHA-256";if(pin.matches("[a-f0-9]{128}"))return "SHA-512";throw new IOException("Runtime checksum is missing or invalid.");}
    public static String hash(File file,String pin,long deadline)throws Exception {return digest(file,algorithm(pin),deadline);}
    public static String sha256(File file,long deadline)throws Exception {return digest(file,"SHA-256",deadline);}
    public static String digest(File file,String algorithm,long deadline)throws Exception {RuntimeValidation.at(algorithm+" checksum",file);MessageDigest d=MessageDigest.getInstance(algorithm);long done=0;try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){done+=n;RuntimeValidation.bytes(file,done,file.length());if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Integrity check reached its time limit.");d.update(b,0,n);}}return hex(d.digest());}
    public static String hex(byte[] bytes){char[] digits="0123456789abcdef".toCharArray(),out=new char[bytes.length*2];for(int i=0;i<bytes.length;i++){int value=bytes[i]&255;out[i*2]=digits[value>>>4];out[i*2+1]=digits[value&15];}return new String(out);}
    /** Serialize only canonical descendants: Android app-private aliases must not become ../ paths. */
    public static String relative(File root,File candidate)throws IOException {
        File base=root.getCanonicalFile(),file=candidate.getCanonicalFile();
        if(!file.getPath().startsWith(base.getPath()+File.separator))throw new IOException("Runtime path escape: "+candidate);
        return base.toPath().relativize(file.toPath()).toString().replace(File.separatorChar,'/');
    }
    public static File safe(File root,String relative)throws IOException {if(relative==null||relative.isEmpty()||relative.indexOf('\\')>=0||relative.indexOf('\0')>=0||new File(relative).isAbsolute())throw new IOException("Unsafe managed path.");File result=new File(root,relative).getCanonicalFile();if(!result.getPath().startsWith(root.getCanonicalPath()+File.separator))throw new IOException("Runtime path escape.");return result;}
    public static void move(File from,File to)throws IOException {try{Files.move(from.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException e){Files.move(from.toPath(),to.toPath(),StandardCopyOption.REPLACE_EXISTING);}}
    public static void copy(File from,File to)throws IOException {to.getParentFile().mkdirs();File partial=new File(to+".partial");try{StorageGuard.require(to,from.length());try(InputStream in=new FileInputStream(from);OutputStream out=StorageGuard.output(partial)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Copy cancelled.");out.write(b,0,n);}}move(partial,to);}finally{partial.delete();}}
    public static void write(File to,JSONObject value)throws IOException {to.getParentFile().mkdirs();File partial=new File(to+".partial");try{byte[] data=value.toString().getBytes(StandardCharsets.UTF_8);StorageGuard.require(to,data.length);try(OutputStream out=StorageGuard.output(partial)){out.write(data);}move(partial,to);}finally{partial.delete();}}
    public static JSONObject object(File file)throws Exception {RuntimeValidation.at("Read JSON metadata",file);if(!file.isFile()||file.length()>16*1024*1024)throw new IOException("Managed runtime metadata unavailable.");return new JSONObject(new String(Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));}
    public void cancel(){cancelled=true;Call c=active;if(c!=null)c.cancel();cancelWorkers();}
    @Override public void close(){cancel();}
}
