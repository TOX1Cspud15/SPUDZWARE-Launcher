package net.spudzware.nativecore.runtime;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public final class BundledRuntimeFilesTest {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(10);}
    private JSONObject artifact(byte[] data)throws Exception{return new JSONObject().put("asset","runtime/vivecraft/26.3/mobile.jar").put("size",data.length).put("checksum",RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(data)));}
    @Test public void bundledComponentRepairsCorruptFilesAndReusesValidCache()throws Exception{
        byte[] data="pinned APK component".getBytes("UTF-8");AtomicInteger opens=new AtomicInteger();
        try(RuntimeFiles files=new RuntimeFiles(temp.newFolder(),null,path->{opens.incrementAndGet();return new ByteArrayInputStream(data);})){
            JSONObject a=artifact(data);File target=temp.newFile();files.install(a,target,deadline());assertEquals(1,opens.get());
            files.install(a,target,deadline());assertEquals(1,opens.get());
            Files.write(target.toPath(),new byte[]{1});files.install(a,target,deadline());assertArrayEquals(data,Files.readAllBytes(target.toPath()));assertEquals(1,opens.get());
            Files.write(new File(files.directory(),a.getString("checksum")).toPath(),new byte[]{2});Files.write(target.toPath(),new byte[]{3});
            files.install(a,target,deadline());assertEquals(2,opens.get());assertArrayEquals(data,Files.readAllBytes(target.toPath()));
        }
    }
    @Test public void corruptBundledBytesNeverPromoteAndCancellationStopsCachedReads()throws Exception{
        byte[] data=new byte[]{1,2,3};JSONObject a=artifact(data);
        try(RuntimeFiles files=new RuntimeFiles(temp.newFolder(),null,path->new ByteArrayInputStream(new byte[]{9}))){
            assertThrows(IOException.class,()->files.fetch(a,deadline()));assertFalse(new File(files.directory(),a.getString("checksum")).exists());
        }
        try(RuntimeFiles files=new RuntimeFiles(temp.newFolder(),null,path->new ByteArrayInputStream(data))){files.fetch(a,deadline());files.cancel();assertThrows(InterruptedIOException.class,()->files.fetch(a,deadline()));}
    }
    @Test public void assetPathsCannotEscapeOrShadowNetworkSources()throws Exception{
        for(String path:new String[]{"../mobile.jar","runtime/vivecraft/26.3/../mobile.jar","runtime/java/mobile.jar","runtime/vivecraft/26.3/mobile.so"})assertThrows(IOException.class,()->RuntimeFiles.artifactSource(new JSONObject().put("asset",path)));
        assertThrows(IOException.class,()->RuntimeFiles.artifactSource(new JSONObject().put("asset","runtime/vivecraft/26.3/mobile.jar").put("url","https://libraries.minecraft.net/x")));
    }
}
