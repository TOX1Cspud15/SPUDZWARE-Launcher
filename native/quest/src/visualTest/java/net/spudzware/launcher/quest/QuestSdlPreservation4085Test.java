package net.spudzware.launcher.quest;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class QuestSdlPreservation4085Test {
 private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
 private Path classes(String build,String module){return root().resolve("Build/"+build+"/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes");}
 private byte[] withoutDebug(Path p)throws Exception{ClassWriter w=new ClassWriter(0);new ClassReader(Files.readAllBytes(p)).accept(w,ClassReader.SKIP_DEBUG);return w.toByteArray();}
 private Map<String,byte[]> methods(Path path)throws Exception{ClassNode c=new ClassNode();new ClassReader(Files.readAllBytes(path)).accept(c,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);Map<String,byte[]> m=new HashMap<>();for(MethodNode n:c.methods){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"Compared",null,"java/lang/Object",null);n.accept(w);w.visitEnd();m.put(n.name+n.desc,w.toByteArray());}return m;}
 @Test public void onlySdlCommandHandlerConstructorChangesInSharedRuntime()throws Exception {
  Path b=classes("host4084","shared"),a=classes("sdl4085","shared");int exact=0,changed=0;
  try(var paths=Files.walk(b)){for(Path f:(Iterable<Path>)paths.filter(p->p.toString().endsWith(".class"))::iterator){String name=b.relativize(f).toString().replace('\\','/');Path candidate=a.resolve(b.relativize(f));
   if(name.equals("org/libsdl/app/SDLActivity$SDLCommandHandler.class")){Map<String,byte[]> before=methods(f),after=methods(candidate);assertEquals(before.keySet(),after.keySet());for(String key:before.keySet())if(!Arrays.equals(before.get(key),after.get(key))){assertEquals("<init>()V",key);changed++;}continue;}
   assertArrayEquals(name,withoutDebug(f),withoutDebug(candidate));exact++;
  }}assertEquals(1,changed);assertTrue(exact>280);System.out.println("Unchanged4084 shared classes ignoring debug: "+exact+"; changed methods: SDLCommandHandler.<init>() only");
 }
 @Test public void allQuestLauncherClassesExceptVersionMetadataAreIdentical4084()throws Exception {
  Path b=classes("host4084","quest"),a=classes("sdl4085","quest");int exact=0;
  try(var paths=Files.walk(b)){for(Path f:(Iterable<Path>)paths.filter(p->p.toString().endsWith(".class")&&!p.getFileName().toString().equals("BuildConfig.class"))::iterator){assertArrayEquals(b.relativize(f).toString(),Files.readAllBytes(f),Files.readAllBytes(a.resolve(b.relativize(f))));exact++;}}
  assertTrue(exact>20);System.out.println("Exact4084 Quest launcher classes excluding version metadata: "+exact);
 }
}
