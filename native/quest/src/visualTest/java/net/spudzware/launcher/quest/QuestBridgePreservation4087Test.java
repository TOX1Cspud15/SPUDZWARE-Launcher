package net.spudzware.launcher.quest;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;
public class QuestBridgePreservation4087Test {
 private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
 private Path classes(String build,String module){return root().resolve("Build/"+build+"/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes");}
 @Test public void sharedRuntimeAndLauncherAreExact4086ExceptVersionMetadata()throws Exception {
  int exact=0;
  for(String module:new String[]{"shared","quest"}){Path b=classes("jli4086",module),a=classes("bridge4087",module);try(var paths=Files.walk(b)){for(Path f:(Iterable<Path>)paths.filter(p->p.toString().endsWith(".class")&&!p.getFileName().toString().equals("BuildConfig.class"))::iterator){assertArrayEquals(b.relativize(f).toString(),Files.readAllBytes(f),Files.readAllBytes(a.resolve(b.relativize(f))));exact++;}}}
  assertTrue(exact>300);System.out.println("Exact4086 Java classes excluding version metadata: "+exact);
 }
 private ClassNode type(ZipFile z,String name)throws Exception {ClassNode n=new ClassNode();new ClassReader(z.getInputStream(z.getEntry(name+".class"))).accept(n,0);return n;}
 @Test public void packagedModernGlfwAndItsCallbackCallsMatchNativeExportsAndMemberBindings()throws Exception {
  String symbols=new String(Files.readAllBytes(root().resolve("Build/bridge4087/native-exports.txt")),java.nio.charset.StandardCharsets.UTF_8);int nativeMethods=0,calls=0;
  try(ZipFile z=new ZipFile(root().resolve("native/shared/src/main/assets/runtime/lwjgl34/android-lwjgl34.jar").toFile())){
   ClassNode glfw=type(z,"org/lwjgl/glfw/GLFW"),callback=type(z,"org/lwjgl/glfw/CallbackBridge");Set<String> callbackMethods=new HashSet<>();for(MethodNode m:callback.methods)callbackMethods.add(m.name+m.desc);
   for(ClassNode c:new ClassNode[]{glfw,callback})for(MethodNode m:c.methods){
    if((m.access&Opcodes.ACC_NATIVE)!=0){
     if(c==callback&&m.name.equals("nativeSendData")){assertEquals("(ZILjava/lang/String;)V",m.desc);continue;} // Not called by this GLFW/Minecraft route; ART registers its different event-input API.
     String symbol="Java_"+c.name.replace('/','_')+"_"+m.name.replace("_","_1");assertTrue("Missing required JNI entry: "+symbol,symbols.contains(" T "+symbol+"\n")||symbols.contains(" T "+symbol+"\r\n"));nativeMethods++;
    }
    if(c==glfw)for(AbstractInsnNode i:m.instructions)if(i instanceof MethodInsnNode){MethodInsnNode call=(MethodInsnNode)i;if(call.owner.equals(callback.name)){assertTrue(call.name+call.desc,callbackMethods.contains(call.name+call.desc));assertFalse("Unsupported string event helper must not be called",call.name.equals("sendData")||call.name.equals("nativeSendData"));calls++;}}
   }
   for(String member:new String[]{"glfwSetWindowAttrib(JII)V","internalWindowSizeChanged(J)V","internalChangeMonitorSize(II)V"})assertTrue(member,glfw.methods.stream().anyMatch(m->(m.name+m.desc).equals(member)));
   for(String member:new String[]{"keyDownBuffer","mouseDownBuffer"})assertTrue(member,glfw.fields.stream().anyMatch(f->f.name.equals(member)&&f.desc.equals("Ljava/nio/ByteBuffer;")));
  }
  assertTrue(nativeMethods>15&&calls>5);System.out.println("Required modern bridge JNI entries: "+nativeMethods+"; verified GLFW-to-CallbackBridge calls: "+calls+"; unused string event helper is not a supported game route");
 }
}
