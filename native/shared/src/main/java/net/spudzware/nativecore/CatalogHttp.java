package net.spudzware.nativecore;

import okhttp3.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

/** Public content only. Microsoft/SPUDZWARE credentials are never attached. */
public final class CatalogHttp implements AutoCloseable {
    private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS).callTimeout(45,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
    private volatile boolean cancelled;private volatile Call call;
    public Object json(String url) throws Exception {
        ContentPolicy.url(url,false);byte[] data=read(url,4*1024*1024);
        try{return new JSONTokener(new String(data,StandardCharsets.UTF_8)).nextValue();}catch(Exception e){throw new IOException("Content metadata is invalid.");}
    }
    public static final class HttpFailure extends IOException {
        public final int status;public final long retryAfterMillis;
        public HttpFailure(int code,String retryAfter){super("Content service unavailable (HTTP "+code+")."+(code==429?" Rate limited; retry later.":""));status=code;long seconds=60;try{seconds=Long.parseLong(retryAfter==null?"60":retryAfter);}catch(NumberFormatException ignored){}retryAfterMillis=Math.max(1,Math.min(3600,seconds))*1000;}
    }
    private Request request(String url){return new Request.Builder().url(url).header("User-Agent","SPUDZWARE-Launcher/0.4.0 (https://spudzware.net)").header("Accept","application/json").build();}
    private byte[] read(String url,int max) throws Exception {
        if(cancelled)throw new IOException("Content request cancelled.");Call active=client.newCall(request(url));call=active;
        try(Response response=active.execute()){
            if(!response.isSuccessful()||response.body()==null)throw new HttpFailure(response.code(),response.header("Retry-After"));
            try(InputStream in=response.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(cancelled||out.size()+n>max)throw new IOException("Content request cancelled or exceeds metadata limit.");out.write(b,0,n);}return out.toByteArray();}
        }catch(IOException e){if(cancelled)throw new IOException("Content request cancelled.",e);throw e;}finally{if(call==active)call=null;}
    }
    public void download(String url,File target,String hash) throws Exception {
        ContentPolicy.url(url,true);if(!hash.matches("[a-f0-9]{128}"))throw new IOException("A SHA-512 checksum is required.");
        if(cancelled)throw new IOException("Download cancelled.");Call active=client.newBuilder().callTimeout(180,TimeUnit.SECONDS).build().newCall(request(url));call=active;
        File partial=new File(target+".partial");MessageDigest digest=MessageDigest.getInstance("SHA-512");long size=0;
        try(Response response=active.execute()){
            if(!response.isSuccessful()||response.body()==null||response.body().contentLength()>128L*1024*1024)throw new IOException("Download unavailable or too large.");
            try(InputStream in=response.body().byteStream();OutputStream out=new FileOutputStream(partial)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1){if(cancelled||Thread.currentThread().isInterrupted()||(size+=n)>128L*1024*1024)throw new IOException("Download cancelled or exceeds size limit.");digest.update(b,0,n);out.write(b,0,n);}}
            if(!hex(digest.digest()).equals(hash))throw new IOException("Download hash mismatch; file rejected.");
            Files.move(partial.toPath(),target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }catch(IOException e){throw new IOException(cancelled?"Download cancelled.":"Download failed, timed out or failed checksum verification.");}
        finally{Files.deleteIfExists(partial.toPath());if(call==active)call=null;}
    }
    public static String hash(File file) throws Exception{MessageDigest digest=MessageDigest.getInstance("SHA-512");try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}return hex(digest.digest());}
    private static String hex(byte[] bytes){StringBuilder s=new StringBuilder();for(byte b:bytes)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();}
    public void cancel(){cancelled=true;Call active=call;if(active!=null)active.cancel();}
    @Override public void close(){cancel();client.connectionPool().evictAll();client.dispatcher().executorService().shutdown();}
}
