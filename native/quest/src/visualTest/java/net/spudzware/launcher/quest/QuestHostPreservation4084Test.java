package net.spudzware.launcher.quest;
import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class QuestHostPreservation4084Test {
 private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
 private Map<String,byte[]> methods(Path path)throws Exception{
  ClassNode c=new ClassNode();new ClassReader(Files.readAllBytes(path)).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);Map<String,byte[]> m=new HashMap<>();
  for(MethodNode n:c.methods){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"Compared",null,"java/lang/Object",null);n.accept(w);w.visitEnd();m.put(n.name+n.desc,w.toByteArray());}return m;
 }
 private Path classes(String build,String module){return root().resolve("Build/"+build+"/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes");}
 private byte[] withoutDebug(Path p)throws Exception{ClassWriter w=new ClassWriter(0);new ClassReader(Files.readAllBytes(p)).accept(w,ClassReader.SKIP_DEBUG);return w.toByteArray();}
 @Test public void onlyHostValidationDispatchChangesAndStrictBaselineValidatorIsExact4083()throws Exception {
  Path b=classes("version4083","shared"),a=classes("host4084","shared");int exact=0,hostMethods=0;
  try(var paths=Files.walk(b)){for(Path f:(Iterable<Path>)paths.filter(p->p.toString().endsWith(".class"))::iterator){String relative=b.relativize(f).toString().replace('\\','/');Path candidate=a.resolve(b.relativize(f));
   if(relative.equals("net/spudzware/nativecore/runtime/QuestRuntimeHost$Home.class")){assertArrayEquals("Only source line numbers may move in Home",withoutDebug(f),withoutDebug(candidate));continue;}
   if(!relative.equals("net/spudzware/nativecore/runtime/QuestRuntimeHost.class")){assertArrayEquals(relative,Files.readAllBytes(f),Files.readAllBytes(candidate));exact++;continue;}
   Map<String,byte[]> before=methods(f),after=methods(candidate);assertEquals(before.keySet(),after.keySet());
   for(String key:before.keySet())if(!key.startsWith("verifyStack(")){assertArrayEquals(key,before.get(key),after.get(key));hostMethods++;}
   assertArrayEquals(before.get("validateStack(Lorg/json/JSONObject;Lorg/json/JSONObject;Lorg/json/JSONObject;)V"),after.get("validateStack(Lorg/json/JSONObject;Lorg/json/JSONObject;Lorg/json/JSONObject;)V"));
  }}assertEquals(287,exact);assertTrue(hostMethods>20);System.out.println("Exact4083 shared/runtime classes: "+exact+"; Home identical except debug line numbers; exact host methods: "+hostMethods);
 }
 @Test public void launcherHasOneConsentRecordingCallAndOtherwiseExact4083Methods()throws Exception {
  Path b=classes("version4083","quest"),a=classes("host4084","quest");int exact=0,changed=0;
  try(var paths=Files.walk(b.resolve("net/spudzware/launcher/quest"))){for(Path f:(Iterable<Path>)paths.filter(p->p.toString().endsWith(".class")&&!p.getFileName().toString().equals("BuildConfig.class"))::iterator){
   Map<String,byte[]> before=methods(f),after=methods(a.resolve(b.relativize(f)));assertEquals(before.keySet(),after.keySet());
   for(String key:before.keySet()){
    if(Arrays.equals(before.get(key),after.get(key))){exact++;continue;}
    assertEquals("QuestActivity.class",f.getFileName().toString());assertTrue(key,key.startsWith("lambda$launchGame$"));changed++;
   }
  }}assertEquals(1,changed);assertTrue(exact>450);System.out.println("Exact4083 launcher methods: "+exact+"; changed consent-recording method: "+changed);
 }
}
