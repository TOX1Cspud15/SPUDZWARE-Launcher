package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.*;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import org.objectweb.asm.*;
import static org.junit.Assert.*;

public class QuestArchiveBuffer4096Test {
    @After public void resetProbe(){StorageGuard.testProbe(null);}
    private long deadline(){return System.nanoTime()+TimeUnit.MINUTES.toNanos(1);}
    private byte[] clazz(String name){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V1_8,Opcodes.ACC_PUBLIC,name,null,"java/lang/Object",null);w.visitEnd();return w.toByteArray();}
    private String hash(byte[] b)throws Exception{return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(b));}
    private File source(File root)throws Exception {
        File source=new File(root,"source.jar");try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(source))){
            for(String name:new String[]{"org/vivecraft/util/VLoader","org/lwjgl/openxr/XR","org/lwjgl/openxr/XRCapabilities"}){zip.putNextEntry(new ZipEntry(name+".class"));zip.write(clazz(name));zip.closeEntry();}
            for(int i=0;i<2000;i++){zip.putNextEntry(new ZipEntry("assets/fixture/file-"+i+".bin"));zip.write(new byte[1024]);zip.closeEntry();}
        }return source;
    }
    private JSONObject contract()throws Exception{return new JSONObject().put("bindingMode","ROOT_SHADED")
        .put("classes",new JSONObject().put("org/vivecraft/util/VLoader.class",hash(clazz("org/vivecraft/util/VLoader"))))
        .put("bindingClasses",new JSONObject().put("org/lwjgl/openxr/XR.class",hash(clazz("org/lwjgl/openxr/XR")))
            .put("org/lwjgl/openxr/XRCapabilities.class",hash(clazz("org/lwjgl/openxr/XRCapabilities"))));}
    @Test public void manyEntryArchiveUsesBoundedSpaceProbesWithoutChangingEntriesOrCrcs()throws Exception {
        File root=Files.createTempDirectory("archive-buffer4096").toFile(),source=source(root);JSONObject artifact=new JSONObject().put("checksum",RuntimeFiles.sha256(source,deadline()));AtomicInteger checks=new AtomicInteger();
        StorageGuard.testProbe(f->{checks.incrementAndGet();return 8L*1024*1024*1024;});
        File adapted=VrArchivePort.installLegacy(source,new File(root,"ports"),artifact,contract(),deadline());
        assertTrue("ZIP headers must not cause thousands of filesystem probes: "+checks.get(),checks.get()<100);
        try(ZipFile before=new ZipFile(source);ZipFile after=new ZipFile(adapted)){
            assertEquals(before.size(),after.size());java.util.Enumeration<? extends ZipEntry> entries=before.entries();
            while(entries.hasMoreElements()){
                ZipEntry a=entries.nextElement(),b=after.getEntry(a.getName());assertNotNull(b);assertEquals(ZipEntry.STORED,b.getMethod());assertEquals(a.getCrc(),b.getCrc());
                try(InputStream left=before.getInputStream(a);InputStream right=after.getInputStream(b)){assertArrayEquals(left.readAllBytes(),right.readAllBytes());}
            }
        }
    }
    @Test public void lowSpaceDuringBufferedFlushStillRejectsAndKeepsPriorFiles()throws Exception {
        File root=Files.createTempDirectory("archive-space4096").toFile(),source=source(root),ports=new File(root,"ports");ports.mkdirs();
        File prior=new File(ports,"previous-known-good.jar");byte[] keep={1,2,3,4};Files.write(prior.toPath(),keep);String pin=RuntimeFiles.sha256(source,deadline());JSONObject artifact=new JSONObject().put("checksum",pin);AtomicInteger checks=new AtomicInteger();
        StorageGuard.testProbe(f->checks.incrementAndGet()<4?8L*1024*1024*1024:0);
        assertThrows(StorageGuard.InsufficientStorage.class,()->VrArchivePort.installLegacy(source,ports,artifact,contract(),deadline()));
        assertTrue(checks.get()>=4);assertArrayEquals(keep,Files.readAllBytes(prior.toPath()));
        assertFalse(new File(ports,pin+"-mobile-v1.jar").exists());assertFalse(new File(ports,pin+"-mobile-v1.jar.partial").exists());
        assertEquals(pin,RuntimeFiles.sha256(source,deadline()));
    }
}
