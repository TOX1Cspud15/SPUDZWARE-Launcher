package net.spudzware.nativecore.runtime;
import org.junit.*;import static org.junit.Assert.*;
import org.json.*;import org.objectweb.asm.*;
import java.io.*;import java.nio.file.*;import java.util.*;import java.util.zip.*;

public class PhoneModPreflightTest {
    private File root;
    @Before public void setup()throws Exception{root=Files.createTempDirectory("phone-mod-runtime").toFile();}
    @After public void cleanup()throws Exception{try(var files=Files.walk(root.toPath())){for(Path p:files.sorted(Comparator.reverseOrder()).toList())Files.delete(p);}}
    private File jar(String name,String entry,Map<String,Object> fields)throws Exception{
        ClassWriter c=new ClassWriter(0);c.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,entry.replace(".class",""),null,"java/lang/Object",null);
        for(var f:fields.entrySet())c.visitField(Opcodes.ACC_PUBLIC|Opcodes.ACC_STATIC|Opcodes.ACC_FINAL,f.getKey(),f.getValue() instanceof Integer?"I":"Ljava/lang/String;",null,f.getValue()).visitEnd();c.visitEnd();File out=new File(root,name);
        try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(out))){zip.putNextEntry(new ZipEntry(entry));zip.write(c.toByteArray());zip.closeEntry();}return out;
    }
    private File sodium()throws Exception{return jar("sodium-0.9.2.jar","net/caffeinemc/mods/sodium/client/compatibility/checks/PreLaunchChecks.class",Map.of("REQUIRED_LWJGL_VERSION","3.4.3"));}
    private JSONArray runtime(int revision)throws Exception{return new JSONArray().put(jar("bridge.jar","org/lwjgl/Version.class",Map.of("VERSION_MAJOR",3,"VERSION_MINOR",4,"VERSION_REVISION",revision)).getAbsolutePath());}
    @Test public void mismatchExplainsActualCauseWithoutChangingMod()throws Exception{File mod=sodium();byte[] before=Files.readAllBytes(mod.toPath());IOException e=assertThrows(IOException.class,()->PhoneModPreflight.check(List.of(mod),runtime(1)));assertTrue(e.getMessage().contains("requires LWJGL 3.4.3"));assertTrue(e.getMessage().contains("Android bridge is 3.4.1"));assertTrue(e.getMessage().contains("Iris"));assertArrayEquals(before,Files.readAllBytes(mod.toPath()));}
    @Test public void matchingRuntimeDoesNotRejectMod()throws Exception{PhoneModPreflight.check(List.of(sodium()),runtime(3));}
    @Test public void ordinaryModIsNotBlockedBySodiumRule()throws Exception{File mod=jar("normal.jar","example/Mod.class",Map.of("VERSION","1"));PhoneModPreflight.check(List.of(mod),new JSONArray());}
    @Test public void missingRuntimeProofDoesNotInventCompatibility()throws Exception{assertThrows(IOException.class,()->PhoneModPreflight.check(List.of(sodium()),new JSONArray()));}
    @Test public void xmlSodiumMessageIsShownInsteadOfGenericExitOne(){String excerpt=RuntimeDiagnostics.excerpt("<log4j:Message><![CDATA[The game failed to start because the currently active LWJGL version is not compatible.\nInstalled version: 3.4.1-snapshot\nRequired version: 3.4.3]]></log4j:Message>\nJVM_EXIT_HOOK: 1",1);assertTrue(excerpt.contains("Required version: 3.4.3"));assertFalse(excerpt.contains("<![CDATA["));}
}
