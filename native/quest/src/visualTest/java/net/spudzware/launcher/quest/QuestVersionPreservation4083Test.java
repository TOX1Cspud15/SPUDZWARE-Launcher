package net.spudzware.launcher.quest;
import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;
/** Compare compiled4082: all runtime classes and all non-browser Activity methods. */
public class QuestVersionPreservation4083Test {
 private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
 private Map<String,byte[]> methods(Path path)throws Exception {
  ClassNode c=new ClassNode();new ClassReader(Files.readAllBytes(path)).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);Map<String,byte[]> result=new HashMap<>();
  for(MethodNode m:c.methods){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"Compared",null,"java/lang/Object",null);m.accept(w);w.visitEnd();result.put(m.name+m.desc,w.toByteArray());}return result;
 }
 @Test public void everySharedCompiledClassIsExact4082()throws Exception {
  Path b=root().resolve("Build/release4082/shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes"),a=root().resolve("Build/version4083/shared/intermediates/javac/release/compileReleaseJavaWithJavac/classes");int count=0;
  try(var files=Files.walk(b)){for(Path f:(Iterable<Path>)files.filter(x->x.toString().endsWith(".class"))::iterator){assertArrayEquals(b.relativize(f).toString(),Files.readAllBytes(f),Files.readAllBytes(a.resolve(b.relativize(f))));count++;}}assertTrue(count>200);System.out.println("Exact4082 shared/runtime classes: "+count);
 }
 @Test public void presentationLaunchAuthAndLifecycleMethodsAreExact4082()throws Exception {
  Path b=root().resolve("Build/release4082/quest/intermediates/javac/release/compileReleaseJavaWithJavac/classes"),a=root().resolve("Build/version4083/quest/intermediates/javac/release/compileReleaseJavaWithJavac/classes");
  Set<String> allowed=new HashSet<>(Arrays.asList("<init>","openVersions","filteredVersions","vrVersionsPage","searchPage","onVrAction","readyDetails","applyLoaderProfile"));int count=0;
  try(var files=Files.walk(b.resolve("net/spudzware/launcher/quest"))){for(Path f:(Iterable<Path>)files.filter(x->x.toString().endsWith(".class")&&!x.getFileName().toString().startsWith("BuildConfig"))::iterator){
   Map<String,byte[]> before=methods(f),after=methods(a.resolve(b.relativize(f)));for(String key:before.keySet()){
    String name=key.substring(0,key.indexOf('('));if(f.getFileName().toString().equals("QuestActivity.class")&&(allowed.contains(name)||name.startsWith("lambda$fetchVrChoices$")||name.startsWith("lambda$onVrAction$")))continue;
    assertArrayEquals(b.relativize(f)+" "+key,before.get(key),after.get(key));count++;
   }
  }}assertTrue(count>300);System.out.println("Exact4082 non-browser launcher methods: "+count);
 }
}
