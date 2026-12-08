package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import okhttp3.*;
import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public class PosttestWorkerTransportTest {
 @Test public void pauseClosesRealNetworkWorkerAndKeepsVerifiedCache()throws Exception {
  File root=Files.createTempDirectory("worker-transport").toFile(),cache=new File(root,"cache");cache.mkdirs();byte[] valid="verified cached content".getBytes("UTF-8");String cachedHash=RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(valid));File cached=new File(cache,cachedHash);Files.write(cached.toPath(),valid);
  CountDownLatch received=new CountDownLatch(1),disconnected=new CountDownLatch(1);AtomicReference<Throwable> problem=new AtomicReference<>();
  try(ServerSocket server=new ServerSocket(0,1,InetAddress.getLoopbackAddress())) {
   Thread peer=new Thread(()->{try(Socket socket=server.accept()){socket.setSoTimeout(10000);InputStream input=socket.getInputStream();int state=0;while(state<4){int b=input.read();if(b<0)throw new EOFException();state=b==(state%2==0?'\r':'\n')?state+1:b=='\r'?1:0;}OutputStream output=socket.getOutputStream();output.write("HTTP/1.1 200 OK\r\nContent-Length: 1048576\r\nConnection: close\r\n\r\nstalled-download".getBytes("US-ASCII"));output.flush();received.countDown();while(input.read()!=-1){}disconnected.countDown();}catch(Exception e){problem.set(e);}});peer.start();
   OkHttpClient client=new OkHttpClient.Builder().proxy(Proxy.NO_PROXY).addInterceptor(chain->chain.proceed(chain.request().newBuilder().url("http://127.0.0.1:"+server.getLocalPort()+"/fixture").build())).build();
   RuntimeFiles files=new RuntimeFiles(cache,null,client);JSONObject plan=new JSONObject().put("pack",true).put("files",new JSONArray());
   Thread worker=new Thread(()->{try{NativeOperations.run(root,plan,null,files::cancel,progress->{JSONObject reused=new JSONObject().put("url","https://cdn.modrinth.com/data/fixture/cached.jar").put("sha256",cachedHash).put("size",valid.length);assertEquals(cached,files.fetch(reused,System.nanoTime()+TimeUnit.SECONDS.toNanos(20)));files.fetch(new JSONObject().put("url","https://cdn.modrinth.com/data/fixture/stalled.jar").put("sha256",String.join("",java.util.Collections.nCopies(64,"a"))).put("size",1048576),System.nanoTime()+TimeUnit.SECONDS.toNanos(20));return null;});}catch(Exception expected){}});worker.start();assertTrue(received.await(8,TimeUnit.SECONDS));JSONObject job=NativeOperations.list(root).getJSONObject(0);NativeOperations.control(root,job.getString("id"),"pause");worker.join(8000);assertFalse("Worker must acknowledge cancellation",worker.isAlive());assertTrue("Socket must close",disconnected.await(3,TimeUnit.SECONDS));peer.join(2000);assertNull(problem.get());assertEquals("PAUSED",NativeOperations.list(root).getJSONObject(0).getString("status"));assertArrayEquals(valid,Files.readAllBytes(cached.toPath()));files.close();
  }
 }
}
