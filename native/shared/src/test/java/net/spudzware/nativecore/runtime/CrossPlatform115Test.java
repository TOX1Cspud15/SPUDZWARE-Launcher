package net.spudzware.nativecore.runtime;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.*;
import okio.*;
import org.json.*;
import org.junit.*;
import static org.junit.Assert.*;

public class CrossPlatform115Test {
    @Test public void packEstimateExcludesServerAndOptionalFilesAndFlagsRenderer()throws Exception {
        JSONArray files=new JSONArray().put(new JSONObject().put("path","mods/iris-1.jar").put("fileSize",123))
            .put(new JSONObject().put("path","mods/server.jar").put("fileSize",999).put("env",new JSONObject().put("client","unsupported")))
            .put(new JSONObject().put("path","mods/optional.jar").put("fileSize",50).put("env",new JSONObject().put("client","optional")));
        JSONObject pack=new JSONObject().put("files",files).put("loader","fabric");
        JSONObject review=PackPerformanceReview.inspect(pack,false);
        assertEquals(123,review.getLong("downloadBytes"));assertEquals(1,review.getInt("modCount"));assertEquals(1,review.getJSONArray("warnings").length());
        assertEquals(173,PackPerformanceReview.inspect(pack,true).getLong("downloadBytes"));
    }
    @Test public void elapsedFreezesOnCompletionAndNeverGoesNegative()throws Exception {
        JSONObject job=new JSONObject().put("started",1000).put("ended",62000);
        assertEquals("1m 01s",TransferPresentation.elapsed(job,900000));
        assertEquals("0m 00s",TransferPresentation.elapsed(new JSONObject().put("started",9000),1000));
    }
    @Test public void brokenStreamResumesAndWorkerCloseDoesNotCancelSibling()throws Exception {
        byte[] bytes="the verified complete artifact".getBytes(StandardCharsets.UTF_8);
        String pin=RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));AtomicInteger calls=new AtomicInteger();
        OkHttpClient http=new OkHttpClient.Builder().addInterceptor(chain->{
            int call=calls.getAndIncrement();Request request=chain.request();
            if(call==0){assertNull(request.header("Range"));Source broken=new Source(){int count;public long read(Buffer sink,long wanted)throws IOException{if(count++==0){sink.write(bytes,0,8);return 8;}throw new java.net.SocketException("fixture connection dropped");}public Timeout timeout(){return Timeout.NONE;}public void close(){}};
                return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").header("ETag","\"fixture\"").body(new ResponseBody(){public MediaType contentType(){return null;}public long contentLength(){return bytes.length;}public BufferedSource source(){return Okio.buffer(broken);}}).build();}
            assertEquals("bytes=8-",request.header("Range"));assertEquals("\"fixture\"",request.header("If-Range"));
            return new Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(206).message("Partial").header("ETag","\"fixture\"").header("Content-Range","bytes 8-"+(bytes.length-1)+"/"+bytes.length).body(ResponseBody.create(java.util.Arrays.copyOfRange(bytes,8,bytes.length),(MediaType)null)).build();
        }).build();
        File root=Files.createTempDirectory("spudzware-resume-").toFile();
        try(RuntimeFiles parent=new RuntimeFiles(root,null,http)){
            RuntimeFiles a=parent.worker(),b=parent.worker();a.close();
            File file=parent.fetch(new JSONObject().put("url","https://libraries.minecraft.net/fixture.jar").put("checksum",pin).put("size",bytes.length),System.nanoTime()+TimeUnit.SECONDS.toNanos(10));
            assertArrayEquals(bytes,Files.readAllBytes(file.toPath()));assertEquals(2,calls.get());
            b.check(System.nanoTime()+TimeUnit.SECONDS.toNanos(1));
            parent.releaseWorker(a);parent.releaseWorker(b);
        }
    }
}
