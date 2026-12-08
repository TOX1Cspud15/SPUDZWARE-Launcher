package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Focused file/selection invariants. These tests do not represent headset or Minecraft acceptance. */
public final class QuestVrIntegrationTest {
    private static long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(15);}
    private static byte[] bytes(String value){return value.getBytes(StandardCharsets.UTF_8);}
    private static void raw(File file,byte[] value)throws Exception{file.getParentFile().mkdirs();Files.write(file.toPath(),value);}
    private static String hash(byte[] value)throws Exception{return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(value));}
    private static void jar(File file,Map<String,byte[]> entries)throws Exception {
        file.getParentFile().mkdirs();try(ZipOutputStream zip=new ZipOutputStream(new FileOutputStream(file))){for(Map.Entry<String,byte[]> row:entries.entrySet()){zip.putNextEntry(new ZipEntry(row.getKey()));zip.write(row.getValue());zip.closeEntry();}}
    }
    private static JSONObject row(File root,File file)throws Exception{return new JSONObject().put("path",root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar,'/')).put("size",file.length()).put("sha256",RuntimeFiles.sha256(file,deadline()));}

    /** Real class-file structure: the production archive adapter now parses this provider. */
    private static byte[] providerFixture() {
        org.objectweb.asm.ClassWriter w=new org.objectweb.asm.ClassWriter(org.objectweb.asm.ClassWriter.COMPUTE_FRAMES|org.objectweb.asm.ClassWriter.COMPUTE_MAXS);
        String name="org/vivecraft/client_vr/provider/openxr/MCOpenXR";
        w.visit(org.objectweb.asm.Opcodes.V1_8,org.objectweb.asm.Opcodes.ACC_PUBLIC,name,null,"java/lang/Object",null);
        org.objectweb.asm.MethodVisitor m=w.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC,"sessionChanged","(Lorg/lwjgl/openxr/XrEventDataSessionStateChanged;)V",null,null);
        m.visitCode();org.objectweb.asm.Label stopping=new org.objectweb.asm.Label(),done=new org.objectweb.asm.Label();
        m.visitIntInsn(org.objectweb.asm.Opcodes.BIPUSH,6);m.visitTableSwitchInsn(6,6,done,stopping);m.visitLabel(stopping);
        m.visitInsn(org.objectweb.asm.Opcodes.ACONST_NULL);
        m.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESTATIC,"org/lwjgl/openxr/XR10","xrEndSession","(Lorg/lwjgl/openxr/XrSession;)I",false);m.visitInsn(org.objectweb.asm.Opcodes.POP);
        m.visitLdcInsn("XR_SESSION_STATE_STOPPING");m.visitMethodInsn(org.objectweb.asm.Opcodes.INVOKESTATIC,name,"logError","(Ljava/lang/String;)V",false);
        m.visitInsn(org.objectweb.asm.Opcodes.NOP);m.visitJumpInsn(org.objectweb.asm.Opcodes.GOTO,done);m.visitLabel(done);m.visitInsn(org.objectweb.asm.Opcodes.RETURN);m.visitMaxs(0,0);m.visitEnd();
        m=w.visitMethod(org.objectweb.asm.Opcodes.ACC_PUBLIC|org.objectweb.asm.Opcodes.ACC_STATIC,"logError","(Ljava/lang/String;)V",null,null);m.visitCode();m.visitInsn(org.objectweb.asm.Opcodes.RETURN);m.visitMaxs(0,0);m.visitEnd();w.visitEnd();return w.toByteArray();
    }

    @Test public void reviewedPortKeepsGameplayClassesAndRemovesDesktopPayloadReferences()throws Exception {
        File root=Files.createTempDirectory("quest-vr-port").toFile(),source=new File(root,"publisher.jar");
        byte[] bridge=bytes("approved Android bridge bytecode"),binding=bytes("approved Java OpenXR binding");
        String bridgeName="org/vivecraft/client_vr/provider/openxr/VLoader.class",bindingName="META-INF/jars/lwjgl-openxr-3.3.3.jar";
        Map<String,byte[]> entries=new LinkedHashMap<>();entries.put(bridgeName,bridge);entries.put(bindingName,binding);
        entries.put("org/vivecraft/client_vr/provider/openxr/MCOpenXR.class",providerFixture());
        String nativeJar="META-INF/jars/lwjgl-openxr-3.3.3-natives-windows.jar";
        JSONObject metadata=new JSONObject().put("schemaVersion",1).put("id","vivecraft").put("version","1.0").put("jars",new JSONArray().put(new JSONObject().put("file",bindingName)).put(new JSONObject().put("file",nativeJar)));
        entries.put("fabric.mod.json",bytes(metadata.toString()));entries.put(nativeJar,bytes("desktop payload"));entries.put("natives/KATVR.dll",bytes("desktop payload"));entries.put("META-INF/PUBLISHER.SF",bytes("stale signature"));jar(source,entries);
        JSONObject contract=new JSONObject().put("classes",new JSONObject().put(bridgeName,hash(bridge))).put("openxrBindingSha256",hash(binding));
        JSONObject artifact=new JSONObject().put("checksum",RuntimeFiles.sha256(source,deadline())).put("license","LGPL-3.0");
        assertThrows(IOException.class,()->MobileModPolicy.inspect(source));
        File mobile=VrArchivePort.install(source,new File(root,"ports"),artifact,contract,deadline());
        try(ZipFile zip=new ZipFile(mobile)){assertNull(zip.getEntry(nativeJar));assertNull(zip.getEntry("natives/KATVR.dll"));assertNull(zip.getEntry("META-INF/PUBLISHER.SF"));assertArrayEquals(bridge,zip.getInputStream(zip.getEntry(bridgeName)).readAllBytes());JSONObject mod=new JSONObject(new String(zip.getInputStream(zip.getEntry("fabric.mod.json")).readAllBytes(),StandardCharsets.UTF_8));assertEquals(1,mod.getJSONArray("jars").length());}
        String pin=RuntimeFiles.sha256(mobile,deadline());assertEquals(mobile,VrArchivePort.install(source,new File(root,"ports"),artifact,contract,deadline()));assertEquals(pin,RuntimeFiles.sha256(mobile,deadline()));
        artifact.put("checksum",String.join("",Collections.nCopies(64,"0")));assertThrows(VrRuntimeFailure.class,()->VrArchivePort.install(source,new File(root,"ports"),artifact,contract,deadline()));
    }
    @Test public void connectorRequiresTheActualSelectedFmlVersion()throws Exception {
        String neo="[[dependencies.connector]]\nmodId=\"neoforge\"\ntype=\"required\"\nversionRange=\"[21.1.97,)\"\nside=\"BOTH\"\n[[dependencies.connector]]\nmodId=\"minecraft\"\ntype=\"required\"\nversionRange=\"[1.21,1.22)\"\n";
        VrLoaderAdapters.validateFmlToml(neo,"1.21.1","neoforge","21.1.259",new JSONArray());
        VrRuntimeFailure old=assertThrows(VrRuntimeFailure.class,()->VrLoaderAdapters.validateFmlToml(neo,"1.21.1","neoforge","21.1.20",new JSONArray()));assertEquals("UNSUPPORTED",old.status);assertEquals(VrRuntimeFailure.Stage.COMPATIBILITY,old.stage);
        assertThrows(VrRuntimeFailure.class,()->VrLoaderAdapters.validateFmlToml(neo,"1.21.1","forge","47.4.26",new JSONArray()));
        assertTrue(VrLoaderAdapters.mavenRange("47.4.26","[47,)"));assertFalse(VrLoaderAdapters.mavenRange("1.22","[1.21,1.22)"));assertTrue(VrLoaderAdapters.mavenRange("1.2","(,1.0],[1.2,)"));assertFalse(VrLoaderAdapters.mavenRange("1.1","(,1.0],[1.2,)"));
        assertEquals(new HashSet<>(Arrays.asList("vanilla","fabric","quilt","forge","neoforge")),VrLoaderAdapters.types());
    }
    @Test public void legacyNeoForgeKeepsItsSelectedVersionWhileCheckingForgeNamespaceRanges()throws Exception {
        String toml="[[dependencies.connector]]\nmodId=\"forge\"\nmandatory=true\nversionRange=\"[47.1.3,)\"\nside=\"BOTH\"\n";
        JSONArray requirements=new JSONArray();VrLoaderAdapters.validateFmlToml(toml,"1.20.1","neoforge","47.1.106",requirements);
        assertEquals("47.1.106",requirements.getJSONObject(0).getString("selected"));
        assertThrows(VrRuntimeFailure.class,()->VrLoaderAdapters.validateFmlToml(toml,"1.20.1","neoforge","47.1.1",new JSONArray()));
        assertThrows(VrRuntimeFailure.class,()->VrLoaderAdapters.validateFmlToml(toml,"1.21.1","neoforge","21.1.259",new JSONArray()));
        assertThrows(VrRuntimeFailure.class,()->VrLoaderAdapters.validateFmlToml(toml,"26.3","neoforge","26.3.0.76",new JSONArray()));
    }
    @Test public void configurationRepairPreservesUserOptionsAndUsesTheRealProvider()throws Exception {
        File root=Files.createTempDirectory("quest-vr-config").toFile(),game=new File(root,"game");JSONObject user=new JSONObject().put("vrEnabled","false").put("stereoProviderPluginID","OPENVR").put("seated",true).put("worldScale",1.5).put("unrelated",new JSONObject().put("keep",true));RuntimeFiles.write(new File(game,"config/vivecraft-client-config.json"),user);
        JSONObject config=RuntimeFiles.object(QuestVrValidator.stageConfig(game,new File(root,"stage")));assertEquals("true",config.getString("vrEnabled"));assertEquals("OPENXR",config.getString("stereoProviderPluginID"));assertTrue(config.getBoolean("seated"));assertEquals(1.5,config.getDouble("worldScale"),0);assertTrue(config.getJSONObject("unrelated").getBoolean("keep"));assertEquals("OPENVR",RuntimeFiles.object(new File(game,"config/vivecraft-client-config.json")).getString("stereoProviderPluginID"));
    }
    @Test public void repairPlansOnlyCorruptOwnedFilesAndProtectsUserContent()throws Exception {
        File root=Files.createTempDirectory("quest-vr-repair").toFile(),cache=new File(root,"cache"),instance=new File(root,"instance"),good=new File(cache,"libraries/good.jar"),bad=new File(instance,"runtime4010/generations/g/client.jar"),world=new File(instance,"game/saves/world/level.dat");raw(good,bytes("good"));raw(bad,bytes("original"));raw(world,bytes("user world"));
        JSONObject goodRow=row(root,good),badRow=row(root,bad),worldRow=row(root,world);long mtime=good.lastModified();JSONObject receipt=new JSONObject().put("files",new JSONArray().put(goodRow).put(badRow)).put("repairSources",new JSONArray().put(new JSONObject().put("path",badRow.getString("path")).put("artifact",new JSONObject().put("repairType","INLINE_BYTES").put("bytes",Base64.getEncoder().encodeToString(bytes("original"))).put("checksum",hash(bytes("original"))))));
        raw(bad,bytes("corrupt"));JSONArray plan=VrRepairPlanner.missing(receipt,root,cache,instance,deadline());assertEquals(1,plan.length());assertEquals(badRow.getString("path"),plan.getJSONObject(0).getString("path"));try(RuntimeFiles files=new RuntimeFiles(new File(root,"downloads"),null)){VrRepairPlanner.restore(plan.getJSONObject(0).getJSONObject("artifact"),bad,files,cache,deadline());}assertEquals("original",new String(Files.readAllBytes(bad.toPath()),StandardCharsets.UTF_8));assertEquals(mtime,good.lastModified());assertEquals("user world",new String(Files.readAllBytes(world.toPath()),StandardCharsets.UTF_8));
        raw(world,bytes("modified world"));receipt.getJSONArray("files").put(worldRow);VrRuntimeFailure protectedFile=assertThrows(VrRuntimeFailure.class,()->VrRepairPlanner.missing(receipt,root,cache,instance,deadline()));assertTrue(protectedFile.getMessage().contains("User file preserved"));
    }
    @Test public void immutableProfileRejectsAnotherLoaderOrLoaderVersion()throws Exception {
        JSONObject instance=new JSONObject().put("minecraftVersion","1.21.1").put("loader","neoforge").put("loaderVersion","21.1.259"),profile=new JSONObject().put("minecraftVersion","1.21.1").put("loaderType","neoforge").put("loaderVersion","21.1.259").put("complete",true).put("standalone",true).put("desktopVrRequired",false);QuestVrRuntimeProfile.requireSelection(instance,profile);instance.put("loaderVersion","21.1.20");assertThrows(VrRuntimeFailure.class,()->QuestVrRuntimeProfile.requireSelection(instance,profile));instance.put("loader","fabric");assertThrows(VrRuntimeFailure.class,()->QuestVrRuntimeProfile.requireSelection(instance,profile));
    }
}
