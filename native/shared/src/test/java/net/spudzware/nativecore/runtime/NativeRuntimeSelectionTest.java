package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.file.*;import java.util.concurrent.TimeUnit;import org.json.*;import org.junit.Test;import static org.junit.Assert.*;
/** Stage and repair actual pinned Android ELF files. No native/hardware execution. */
public final class NativeRuntimeSelectionTest {
    @Test public void modernArm64NativesInstallAndRepairWithoutCopyingTheTwoVmBridge()throws Exception {
        File root=new File(System.getProperty("spudzware.project.root")),assets=new File(root,"native/shared/src/main/assets");RuntimeManifest manifest=new RuntimeManifest(RuntimeFiles.object(new File(assets,"spudzware-runtime.json")));
        MinecraftVersionFamily family=new MinecraftVersionFamily(RuntimeFiles.object(new File(root,"docs/evidence/4011/26.3-official.json")));assertTrue(family.implemented);assertEquals("SDL3",family.windowSystem);
        File temp=Files.createTempDirectory("quest-modern-arm64").toFile(),packaged=new File(temp,"apk");packaged.mkdirs();Files.write(new File(packaged,"libpojavexec.so").toPath(),new byte[]{1});File cache=new File(temp,"cache");long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
        byte[] apkExtension=new byte[32];apkExtension[0]=127;apkExtension[1]='E';apkExtension[2]='L';apkExtension[3]='F';apkExtension[4]=2;apkExtension[5]=1;apkExtension[18]=(byte)183;Files.write(new File(packaged,"libspudzware_lwjgl34.so").toPath(),apkExtension);
        try(RuntimeFiles files=new RuntimeFiles(new File(cache,"artifacts"),null)){
            File selected=NativeRuntimeSelection.install(manifest,family,"arm64-v8a",packaged,cache,files,path->new FileInputStream(RuntimeFiles.safe(assets,path)),deadline);assertFalse(new File(selected,"libpojavexec.so").exists());
            for(String name:new String[]{"liblwjgl.so","libshaderc.so","libspirv-cross-c-shared.so","libSDL3.so","liblwjgl_vma.so"})assertTrue(SpudzwareJavaRuntimeManager.elf(new File(selected,name),"arm64-v8a"));
            File good=new File(selected,"liblwjgl_stb.so");long unchanged=good.lastModified();Files.write(new File(selected,"liblwjgl.so").toPath(),new byte[]{2});Files.delete(new File(selected,"libshaderc.so").toPath());
            assertThrows(IOException.class,()->NativeRuntimeSelection.verify(manifest,family,"arm64-v8a",selected,packaged,deadline));NativeRuntimeSelection.install(manifest,family,"arm64-v8a",packaged,cache,files,path->new FileInputStream(RuntimeFiles.safe(assets,path)),deadline);NativeRuntimeSelection.verify(manifest,family,"arm64-v8a",selected,packaged,deadline);assertEquals(unchanged,good.lastModified());
            assertThrows(IOException.class,()->NativeRuntimeSelection.generation(manifest,family,"x86_64"));JSONArray java=NativeRuntimeSelection.javaAssets(manifest,family,"arm64-v8a");assertEquals(2,java.length());assertFalse(java.toString().contains("lwjgl-glfw-classes.jar"));
        }
    }
}
