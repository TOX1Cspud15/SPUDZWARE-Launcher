package net.spudzware.nativecore.runtime;

import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

public final class MinecraftAssetInstallerTest {
    @Test public void sharedObjectsHaveOneWriterAndWorkersStayBounded() throws Exception {
        File root=Files.createTempDirectory("quest-assets").toFile(),source=new File(root,"source");
        JSONObject objects=new JSONObject();
        for(int i=0;i<12;i++){File f=new File(source,"file"+i);f.getParentFile().mkdirs();Files.write(f.toPath(),new byte[]{(byte)i});String hash=RuntimeFiles.hash(f,String.join("",java.util.Collections.nCopies(40,"0")),System.nanoTime()+TimeUnit.SECONDS.toNanos(10));Files.move(f.toPath(),new File(source,hash).toPath());JSONObject row=new JSONObject().put("hash",hash).put("size",1);objects.put("a"+i,row).put("alias"+i,row);}
        AtomicInteger active=new AtomicInteger(),maximum=new AtomicInteger(),fetched=new AtomicInteger();
        class Fixture extends RuntimeFiles {
            Fixture(){super(new File(root,"downloads"),null);}
            @Override protected RuntimeFiles newWorker(){return new Fixture();}
            @Override public File fetch(JSONObject artifact,long deadline) throws Exception {
                check(deadline);int running=active.incrementAndGet();maximum.accumulateAndGet(running,Math::max);
                try{Thread.sleep(25);fetched.incrementAndGet();return new File(source,artifact.getString("checksum"));}finally{active.decrementAndGet();}
            }
        }
        try(RuntimeFiles files=new Fixture()){MinecraftAssetInstaller.download(new JSONObject().put("objects",objects),new File(root,"assets"),files,System.nanoTime()+TimeUnit.SECONDS.toNanos(10));}
        assertEquals(12,fetched.get());assertTrue(maximum.get()>1);assertTrue(maximum.get()<=6);assertEquals(0,active.get());
    }
    @Test public void cancelledParentPreventsWorkerDownloads() throws Exception {
        File root=Files.createTempDirectory("cancelled-assets").toFile();
        JSONObject object=new JSONObject().put("hash",String.join("",java.util.Collections.nCopies(40,"a"))).put("size",1);
        try(RuntimeFiles files=new RuntimeFiles(root,null)){files.cancel();assertThrows(InterruptedIOException.class,()->MinecraftAssetInstaller.download(new JSONObject().put("objects",new JSONObject().put("test",object)),root,files,System.nanoTime()+TimeUnit.SECONDS.toNanos(10)));}
    }
}
