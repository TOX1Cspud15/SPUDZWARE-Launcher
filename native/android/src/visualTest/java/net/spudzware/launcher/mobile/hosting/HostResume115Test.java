package net.spudzware.launcher.mobile.hosting;
import java.io.*;import java.nio.file.*;import java.nio.charset.StandardCharsets;import java.security.*;import java.util.*;import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;import okio.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.RobolectricTestRunner;import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=34)
public class HostResume115Test {
 @Test public void hostingDownloadResumesAfterDroppedConnectionAndVerifiesWholeFile()throws Exception {
  byte[] bytes="verified hosting fixture bytes".getBytes(StandardCharsets.UTF_8);String hash=net.spudzware.nativecore.runtime.RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(bytes));AtomicInteger calls=new AtomicInteger();
  OkHttpClient transport=new OkHttpClient.Builder().addInterceptor(chain->{
   Request request=chain.request();int attempt=calls.getAndIncrement();ResponseBody body;
   if(attempt==0){Source source=new Source(){int read;public long read(Buffer sink,long count)throws IOException{if(read++==0){sink.write(bytes,0,7);return 7;}throw new java.net.SocketException("fixture drop");}public Timeout timeout(){return Timeout.NONE;}public void close(){}};
    body=new ResponseBody(){public MediaType contentType(){return null;}public long contentLength(){return bytes.length;}public BufferedSource source(){return Okio.buffer(source);}};
   }else{assertEquals("bytes=7-",request.header("Range"));assertEquals("\"fixture\"",request.header("If-Range"));body=ResponseBody.create(Arrays.copyOfRange(bytes,7,bytes.length),(MediaType)null);}
   Response.Builder response=new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(attempt==0?200:206).message("fixture").header("ETag","\"fixture\"").body(body);
   if(attempt>0)response.header("Content-Range","bytes 7-"+(bytes.length-1)+"/"+bytes.length);return response.build();
  }).build();
  File target=Files.createTempDirectory("host-resume-").resolve("server.jar").toFile();try(HostHttp http=new HostHttp(transport)){
   http.download("https://piston-data.mojang.com/fixture",target,"SHA-256",hash,1024,(done,total)->{});
   assertArrayEquals(bytes,Files.readAllBytes(target.toPath()));assertEquals(2,calls.get());assertFalse(new File(target+".partial").exists());assertFalse(new File(target+".resume.json").exists());
  }
 }
}
