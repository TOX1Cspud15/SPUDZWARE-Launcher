package net.spudzware.launcher.mobile.hosting;

import okhttp3.*;
import org.json.JSONObject;
import java.io.*;
import java.net.URI;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;

/** Separate SPUDZWARE service/download adapter. Never used by Microsoft auth. */
public final class HostHttp implements AutoCloseable {
    public static final String ORIGIN=net.spudzware.nativecore.ProductionConfig.API_ORIGIN,USER_AGENT="SPUDZWARE-Launcher/0.4.0 (https://spudzware.net)";
    private final OkHttpClient client;
    public HostHttp(){this(new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).callTimeout(45,TimeUnit.SECONDS).retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).build());}
    HostHttp(OkHttpClient transport){client=transport;}
    private volatile Call active;private volatile boolean cancelled;
    public static final class ServiceError extends IOException {public final int status;ServiceError(int status){super(status==401||status==403?"Reconnect your SPUDZWARE account to use this server.":"SPUDZWARE request failed (HTTP "+status+").");this.status=status;}}
    public JSONObject api(String path,String method,JSONObject value,String session) throws Exception {
        net.spudzware.nativecore.ServiceLoginPolicy.request(path,method,session!=null);
        Request.Builder builder=new Request.Builder().url(ORIGIN+path).header("User-Agent",USER_AGENT);
        if(session!=null){credential(session);builder.header("Authorization","Bearer "+session);}
        builder.method(method,value==null?(method.equals("GET")?null:RequestBody.create("{}",MediaType.get("application/json"))):RequestBody.create(value.toString(),MediaType.get("application/json")));
        return readWithRetry(builder.build(),true);
    }
    public JSONObject metadata(String url) throws Exception {trustedDownload(url);return readWithRetry(new Request.Builder().url(url).header("User-Agent",USER_AGENT).build(),false);}
    private JSONObject readWithRetry(Request request,boolean service)throws Exception {
        for(int attempt=0;;attempt++)try{return json(request,service);}catch(IOException e){
            if(cancelled||Thread.currentThread().isInterrupted()||!request.method().equals("GET")||attempt>=2||e instanceof ServiceError)throw e;
            Thread.sleep(300L*(attempt+1));
        }
    }
    private JSONObject json(Request request,boolean service) throws Exception {
        if(cancelled)throw new IOException("Operation cancelled.");Call call=client.newCall(request);active=call;
        try(Response response=call.execute()){
            if(!response.isSuccessful())throw service?new ServiceError(response.code()):new IOException("Download metadata unavailable (HTTP "+response.code()+").");
            if(response.body()==null)throw new IOException("Empty service response.");
            try(InputStream in=response.body().byteStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){net.spudzware.nativecore.NativeOperations.wire(n);if(out.size()+n>2*1024*1024)throw new IOException("Service response exceeds limit.");out.write(buf,0,n);}return new JSONObject(out.toString("UTF-8"));
            }
        }catch(IOException e){if(e instanceof ServiceError)throw e;throw new IOException(cancelled?"Operation cancelled.":"Network request failed or timed out.",e);}
        finally{if(active==call)active=null;}
    }
    public interface Progress {void update(long done,long total);}
    public void download(String url,File target,String algorithm,String expected,long max,Progress progress) throws Exception {
        trustedDownload(url);if(max<=0||!expected.matches(algorithm.equals("SHA-1")?"[a-f0-9]{40}":algorithm.equals("SHA-256")?"[a-f0-9]{64}":"a^"))throw new IOException("Download checksum is missing.");
        if(target.isFile()&&checksum(target,algorithm).equals(expected))return;
        File partial=new File(target.getPath()+".partial"),receipt=new File(target.getPath()+".resume.json");
        if(!target.getParentFile().isDirectory()&&!target.getParentFile().mkdirs())throw new IOException("Download storage unavailable.");
        JSONObject saved=null;try{saved=net.spudzware.nativecore.runtime.RuntimeFiles.object(receipt);}catch(Exception ignored){}
        if(saved==null||!url.equals(saved.optString("url"))||!expected.equals(saved.optString("checksum"))||partial.length()>max){java.nio.file.Files.deleteIfExists(partial.toPath());saved=new JSONObject().put("url",url).put("checksum",expected);net.spudzware.nativecore.runtime.RuntimeFiles.write(receipt,saved);}
        String current=url;long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(5);int retry=0;
        for(int redirects=0;redirects<9;redirects++){
            if(cancelled||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Download paused. Downloaded bytes are kept for Resume.");trustedDownload(current);
            long offset=partial.length();Request.Builder request=new Request.Builder().url(current).header("User-Agent",USER_AGENT).header("Accept-Encoding","identity");
            if(offset>0){request.header("Range","bytes="+offset+"-");if(!saved.optString("etag").isEmpty())request.header("If-Range",saved.optString("etag"));}
            Call call=client.newBuilder().callTimeout(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS).build().newCall(request.build());active=call;
            try(Response response=call.execute()){
                if(response.isRedirect()){String next=response.header("Location");if(next==null)throw new IOException("Invalid download redirect.");current=URI.create(current).resolve(next).toString();continue;}
                if(response.code()==416&&offset>0){if(checksum(partial,algorithm).equals(expected)){net.spudzware.nativecore.runtime.RuntimeFiles.move(partial,target);receipt.delete();return;}partial.delete();saved.remove("etag");continue;}
                if(!response.isSuccessful()||response.body()==null)throw new IOException("Download failed (HTTP "+response.code()+"). Resume is available.");
                boolean append=response.code()==206;long total=response.body().contentLength();
                if(append){java.util.regex.Matcher m=java.util.regex.Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(response.header("Content-Range",""));if(!m.matches()||Long.parseLong(m.group(1))!=offset||Long.parseLong(m.group(2))<offset)throw new IOException("Invalid download resume range.");total=Long.parseLong(m.group(3));String tag=response.header("ETag","");if(!saved.optString("etag").isEmpty()&&!tag.isEmpty()&&!tag.equals(saved.optString("etag"))){partial.delete();saved.remove("etag");continue;}}
                else{if(response.code()!=200)throw new IOException("Unexpected download response.");offset=0;}
                if(total>max)throw new IOException("Download exceeds storage limit.");String etag=response.header("ETag","");if(!etag.isEmpty()&&!etag.startsWith("W/"))saved.put("etag",etag);net.spudzware.nativecore.runtime.RuntimeFiles.write(receipt,saved);
                long bytes=offset;try(InputStream in=response.body().byteStream();OutputStream out=new BufferedOutputStream(net.spudzware.nativecore.runtime.StorageGuard.output(partial,append))){byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){if(cancelled||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Download paused. Downloaded bytes are kept for Resume.");bytes+=n;if(bytes>max){partial.delete();receipt.delete();throw new IOException("Download exceeds size limit.");}out.write(buf,0,n);net.spudzware.nativecore.NativeOperations.wire(n);progress.update(bytes,total);}}
                if(total>=0&&bytes!=total)throw new java.io.EOFException("Connection interrupted before download completed.");
                if(!checksum(partial,algorithm).equals(expected)){partial.delete();receipt.delete();throw new IOException("Download checksum did not match; file rejected.");}
                net.spudzware.nativecore.runtime.RuntimeFiles.move(partial,target);receipt.delete();return;
            }catch(java.net.SocketException|java.net.SocketTimeoutException|java.io.EOFException e){if(cancelled||Thread.currentThread().isInterrupted()||retry++>=2)throw new IOException("Connection interrupted. Resume keeps downloaded bytes.",e);Thread.sleep(300L*retry);current=url;}
            finally{if(active==call)active=null;}
        }throw new IOException("Too many download redirects or resume attempts.");
    }
    public static String checksum(File file,String algorithm) throws Exception {MessageDigest digest=MessageDigest.getInstance(algorithm);try(InputStream in=new FileInputStream(file)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)digest.update(b,0,n);}return hex(digest.digest());}
    private static String hex(byte[] value){StringBuilder out=new StringBuilder();for(byte b:value)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();}
    private static void trustedDownload(String value) throws IOException {
        try {URI uri=new URI(value);String host=uri.getHost();if(!"https".equals(uri.getScheme())||uri.getUserInfo()!=null||uri.getFragment()!=null||(uri.getPort()!=-1&&uri.getPort()!=443)||host==null||!(host.equals("piston-meta.mojang.com")||host.equals("piston-data.mojang.com")||host.equals("launchermeta.mojang.com")||host.equals("launcher.mojang.com")||host.equals("fill.papermc.io")||host.equals("fill-data.papermc.io")||host.equals("api.papermc.io")||host.equals("github.com")||host.equals("release-assets.githubusercontent.com")||host.equals("objects.githubusercontent.com")||host.endsWith(".githubusercontent.com")||host.equals("raw.githubusercontent.com")))throw new Exception();}
        catch(Exception e){throw new IOException("Download URL is not a trusted HTTPS origin.");}
    }
    public static void credential(String value) throws IOException {if(value.length()<16||value.length()>8192||value.chars().anyMatch(c->c<33||c>126))throw new IOException("Invalid service credential.");}
    public void cancel(){cancelled=true;Call call=active;if(call!=null)call.cancel();}
    @Override public void close(){cancel();client.connectionPool().evictAll();client.dispatcher().executorService().shutdown();}
}
