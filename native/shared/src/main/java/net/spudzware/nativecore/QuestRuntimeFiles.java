package net.spudzware.nativecore;

import org.json.*;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;
import okhttp3.*;
import java.util.concurrent.TimeUnit;

/** Public, checksum-pinned runtime material. Never sends account tokens or writes user worlds/configs. */
public final class QuestRuntimeFiles implements AutoCloseable {
    private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(8,TimeUnit.SECONDS).readTimeout(15,TimeUnit.SECONDS).callTimeout(90,TimeUnit.SECONDS).followRedirects(false).retryOnConnectionFailure(false).build();
    private volatile Call active;private volatile boolean cancelled;
    private static final Set<String> HOSTS=new HashSet<>(Arrays.asList("piston-meta.mojang.com","piston-data.mojang.com","launchermeta.mojang.com","launcher.mojang.com","libraries.minecraft.net","resources.download.minecraft.net","meta.fabricmc.net","maven.fabricmc.net","repo.maven.apache.org","cdn.modrinth.com","github.com","release-assets.githubusercontent.com"));
    public static void trusted(String value)throws Exception{URI u=new URI(value);if(!"https".equals(u.getScheme())||u.getUserInfo()!=null||u.getFragment()!=null||u.getPort()!=-1&&u.getPort()!=443||!HOSTS.contains(u.getHost()))throw new IOException("Untrusted Quest runtime download endpoint.");if(u.getHost().equals("github.com")&&!u.getPath().startsWith("/QuestCraftPlusPlus/"))throw new IOException("Untrusted Quest component repository.");}
    private Response request(String url,long deadline)throws Exception{
        for(int redirect=0;redirect<=4;redirect++){check(deadline);trusted(url);active=client.newCall(new Request.Builder().url(url).header("User-Agent","SPUDZWARE-Launcher/4008").build());Response r=active.execute();if(r.isRedirect()){String next=r.header("Location");r.close();if(next==null)throw new IOException("Missing runtime redirect.");url=new URI(url).resolve(next).toString();continue;}if(!r.isSuccessful()||r.body()==null){int code=r.code();r.close();throw new IOException("Runtime component unavailable (HTTP "+code+").");}return r;}throw new IOException("Too many runtime redirects.");
    }
    public JSONObject json(String url,long deadline)throws Exception{try(Response r=request(url,deadline);InputStream in=r.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){check(deadline);if(out.size()+n>8*1024*1024)throw new IOException("Runtime metadata limit.");out.write(b,0,n);}return new JSONObject(out.toString("UTF-8"));}finally{active=null;}}
    public static String hash(File file,String algorithm,long deadline)throws Exception{MessageDigest digest=MessageDigest.getInstance(algorithm);try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new IOException("Runtime validation timed out or cancelled.");digest.update(b,0,n);}}StringBuilder s=new StringBuilder();for(byte b:digest.digest())s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    public static String algorithm(String hash)throws IOException{if(hash.matches("[a-f0-9]{40}"))return "SHA-1";if(hash.matches("[a-f0-9]{64}"))return "SHA-256";if(hash.matches("[a-f0-9]{128}"))return "SHA-512";throw new IOException("Runtime checksum missing.");}
    public void install(JSONObject artifact,File target,long deadline)throws Exception{
        String checksum=artifact.getString("checksum"),algorithm=algorithm(checksum);if(target.isFile()&&hash(target,algorithm,deadline).equals(checksum))return;
        if(!target.getParentFile().isDirectory()&&!target.getParentFile().mkdirs())throw new IOException("Runtime storage unavailable.");File partial=new File(target+".partial");long size=0,max=artifact.optLong("size",192L*1024*1024);if(max<=0||max>192L*1024*1024)throw new IOException("Invalid runtime artifact size.");
        try(Response r=request(artifact.getString("url"),deadline);InputStream in=r.body().byteStream();OutputStream out=new FileOutputStream(partial)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){check(deadline);if((size+=n)>max)throw new IOException("Runtime download exceeds declared size.");out.write(b,0,n);}}
        catch(Exception e){Files.deleteIfExists(partial.toPath());throw e;}finally{active=null;}
        try{check(deadline);if(artifact.has("size")&&size!=max||!hash(partial,algorithm,deadline).equals(checksum))throw new IOException("Runtime checksum/size mismatch; rejected.");Files.move(partial.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{Files.deleteIfExists(partial.toPath());}
    }
    /** Only the private managed JRE directory is extracted. No game/user archive overlays. */
    public static void extractJava(File archive,File destination,long deadline)throws Exception{
        if(!destination.isDirectory()&&!destination.mkdirs())throw new IOException("Java directory unavailable.");String prefix=destination.getCanonicalPath()+File.separator;long total=0;int count=0;Set<String> seen=new HashSet<>();
        try(ZipFile zip=new ZipFile(archive)){Enumeration<? extends ZipEntry> entries=zip.entries();while(entries.hasMoreElements()){ZipEntry e=entries.nextElement();ContentPolicy.archivePath(e.getName());if(++count>4000||!seen.add(e.getName()))throw new IOException("Java archive exceeds limits.");File to=new File(destination,e.getName());if(!to.getCanonicalPath().startsWith(prefix))throw new IOException("Java archive escapes runtime directory.");if(e.isDirectory()){if(!to.isDirectory()&&!to.mkdirs())throw new IOException("Java directory creation failed.");continue;}if(!to.getParentFile().isDirectory()&&!to.getParentFile().mkdirs())throw new IOException("Java directory creation failed.");if(to.isFile()&&to.length()==e.getSize()){CRC32 crc=new CRC32();try(InputStream existing=new FileInputStream(to)){byte[] b=new byte[65536];int n;while((n=existing.read(b))!=-1){if(System.nanoTime()>deadline||Thread.currentThread().isInterrupted())throw new IOException("Java integrity check timed out.");crc.update(b,0,n);}}if(crc.getValue()==e.getCrc())continue;}File partial=new File(to+".partial");try(InputStream in=zip.getInputStream(e);OutputStream out=new FileOutputStream(partial)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(System.nanoTime()>deadline||Thread.currentThread().isInterrupted()||(total+=n)>256L*1024*1024)throw new IOException("Java extraction timed out or exceeds limit.");out.write(b,0,n);}}Files.move(partial.toPath(),to.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}}
    }
    public static boolean arm64(File binary)throws Exception{try(InputStream in=new FileInputStream(binary)){byte[] h=new byte[20];return in.read(h)==20&&h[0]==127&&h[1]=='E'&&h[2]=='L'&&h[3]=='F'&&h[4]==2&&h[5]==1&&(h[18]&255)==183&&h[19]==0;}}
    private void check(long deadline)throws IOException{if(cancelled||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new IOException("Runtime preparation timed out or cancelled. Completed components are kept.");}
    public void cancel(){cancelled=true;Call c=active;if(c!=null)c.cancel();}
    @Override public void close(){cancel();client.connectionPool().evictAll();client.dispatcher().executorService().shutdown();}
}
