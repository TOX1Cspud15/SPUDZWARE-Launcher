package net.spudzware.launcher.quest;

import org.junit.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

/** Independently compiled4081 is the accepted display baseline. */
public class QuestReleasePreservation4082Test {
 private Map<String,byte[]> methods(Path path)throws Exception {
  ClassNode n=new ClassNode();new ClassReader(Files.readAllBytes(path)).accept(n,ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
  Map<String,byte[]> out=new TreeMap<>();for(MethodNode m:n.methods){ClassWriter w=new ClassWriter(0);w.visit(Opcodes.V17,Opcodes.ACC_PUBLIC,"Compared",null,"java/lang/Object",null);m.accept(w);w.visitEnd();out.put(m.name+m.desc,w.toByteArray());}return out;
 }
 private Path root(String key){return Paths.get(System.getProperty(key));}
 @Test public void everySharedRuntimeClassRemainsByteForByte4081()throws Exception {
  Path before=root("spudzware.release.baseline.shared"),after=root("spudzware.visual.shared.classes");int checked=0;
  try(java.util.stream.Stream<Path> files=Files.walk(before)){for(Path f:(Iterable<Path>)files.filter(p->p.toString().endsWith(".class"))::iterator){assertArrayEquals(before.relativize(f).toString(),Files.readAllBytes(f),Files.readAllBytes(after.resolve(before.relativize(f))));checked++;}}
  assertTrue(checked>100);System.out.println("Unchanged4081 shared/runtime classes: "+checked);
 }
 @Test public void launchPreparationAndAllWindowLifecycleMethodsRemainExact4081()throws Exception {
  Path b=root("spudzware.release.baseline.quest"),a=root("spudzware.visual.current.classes");
  Set<String> allowed=new HashSet<>(Arrays.asList("publicPlayAllowed","glass","button","readyDetails","offerNewestExperimental","vrVersionsPage"));int checked=0;
  try(java.util.stream.Stream<Path> files=Files.walk(b.resolve("net/spudzware/launcher/quest"))){for(Path f:(Iterable<Path>)files.filter(p->p.getFileName().toString().startsWith("QuestActivity")&&p.toString().endsWith(".class"))::iterator){
   Path relative=b.relativize(f);Map<String,byte[]> old=methods(f),now=methods(a.resolve(relative));
   for(String key:old.keySet()){String name=key.substring(0,key.indexOf('('));if(f.getFileName().toString().equals("QuestActivity.class")&&(allowed.contains(name)||name.startsWith("lambda$onVrAction$")))continue;assertArrayEquals(relative+" "+key,old.get(key),now.get(key));checked++;}
   Set<String> added=new HashSet<>(now.keySet());added.removeAll(old.keySet());if(f.getFileName().toString().equals("QuestActivity.class"))assertEquals(Collections.singleton("releasePlayAllowed(Lorg/json/JSONObject;)Z"),added);else assertTrue(added.isEmpty());
  }}assertTrue(checked>100);System.out.println("Unchanged4081 launcher methods: "+checked);
 }
 @Test public void releaseUiHasNoManualTestEntryCallsOrButtons()throws Exception {
  ClassNode n=new ClassNode();new ClassReader(Files.readAllBytes(root("spudzware.visual.current.classes").resolve("net/spudzware/launcher/quest/QuestActivity.class"))).accept(n,0);
  for(MethodNode m:n.methods)if(m.name.equals("readyDetails")||m.name.startsWith("lambda$onVrAction$"))for(AbstractInsnNode i:m.instructions){
   if(i instanceof MethodInsnNode){String call=((MethodInsnNode)i).name;assertFalse(m.name+" exposes "+call,call.equals("requestExperimentalReview")||call.equals("confirmExperimentalReview"));}
   if(i instanceof LdcInsnNode){Object v=((LdcInsnNode)i).cst;assertNotEquals("TEST UNVERIFIED VR",v);assertNotEquals("REVIEW TEST PREREQUISITES",v);}
  }
 }
}
