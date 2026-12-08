package net.spudzware.launcher.quest;
import org.junit.Test;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import org.json.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import static org.junit.Assert.*;
public class QuestSdlContext4088Test {
 private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
 private Path overlay(){return root().resolve("Build/sdl4088/quest/generated/quest-sdl-context/assets");}
 private byte[] file(Path p)throws Exception{return Files.readAllBytes(p);}
 private ClassNode type(byte[] b){ClassNode c=new ClassNode();new ClassReader(b).accept(c,0);return c;}
 private byte[] withoutFix(byte[] b){ClassNode c=type(b);assertTrue(c.methods.removeIf(m->m.name.equals("fixPojavGLContext")));ClassWriter w=new ClassWriter(0);c.accept(w);return w.toByteArray();}
 @Test public void runtimeJarChangesOnlyTheSingleWorkaroundMethod()throws Exception{
  Path original=root().resolve("native/shared/src/main/assets/runtime/lwjgl34/android-lwjgl34.jar");
  assertEquals("7173e4a5f9ae808c5f53819b2f4733a17539898d5202dbd34d8b4ccd8b6db91a",HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file(original))));
  int changed=0;
  try(ZipFile before=new ZipFile(original.toFile());ZipFile after=new ZipFile(overlay().resolve("runtime/lwjgl34/android-lwjgl34.jar").toFile())){
   assertEquals(before.size(),after.size());for(ZipEntry e:Collections.list(before.entries())){assertNotNull(after.getEntry(e.getName()));byte[] a=before.getInputStream(e).readAllBytes(),b=after.getInputStream(after.getEntry(e.getName())).readAllBytes();
    if(!Arrays.equals(a,b)){assertEquals("org/lwjgl/opengl/GL.class",e.getName());assertArrayEquals(withoutFix(a),withoutFix(b));changed++;}
   }
  }assertEquals(1,changed);
 }
 @Test public void metadataChangesOnlyChecksumAndSizeForOverlaidJavaAsset()throws Exception{
  JSONObject before=new JSONObject(new String(file(root().resolve("native/shared/src/main/assets/spudzware-runtime.json")),java.nio.charset.StandardCharsets.UTF_8));
  JSONObject after=new JSONObject(new String(file(overlay().resolve("spudzware-runtime.json")),java.nio.charset.StandardCharsets.UTF_8));
  String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file(overlay().resolve("runtime/lwjgl34/android-lwjgl34.jar"))));
  normalize(before,after,sha);same(before,after);
 }
 private void normalize(Object a,Object b,String sha)throws Exception{
  if(a instanceof JSONObject){JSONObject old=(JSONObject)a,now=(JSONObject)b;
   if("runtime/lwjgl34/android-lwjgl34.jar".equals(old.optString("asset"))){assertEquals(sha,now.getString("checksum"));assertEquals(Files.size(overlay().resolve("runtime/lwjgl34/android-lwjgl34.jar")),now.getLong("size"));now.put("checksum",old.get("checksum"));now.put("size",old.get("size"));}
   for(Iterator<String> keys=old.keys();keys.hasNext();){String k=keys.next();if(old.get(k) instanceof JSONObject||old.get(k) instanceof JSONArray)normalize(old.get(k),now.get(k),sha);}
  }else if(a instanceof JSONArray){JSONArray old=(JSONArray)a,now=(JSONArray)b;assertEquals(old.length(),now.length());for(int i=0;i<old.length();i++)if(old.get(i) instanceof JSONObject||old.get(i) instanceof JSONArray)normalize(old.get(i),now.get(i),sha);}
 }
 private void same(Object a,Object b)throws Exception{
  if(a instanceof JSONObject){JSONObject x=(JSONObject)a,y=(JSONObject)b;assertEquals(x.length(),y.length());for(Iterator<String> keys=x.keys();keys.hasNext();){String k=keys.next();assertTrue(y.has(k));same(x.get(k),y.get(k));}}
  else if(a instanceof JSONArray){JSONArray x=(JSONArray)a,y=(JSONArray)b;assertEquals(x.length(),y.length());for(int i=0;i<x.length();i++)same(x.get(i),y.get(i));}
  else assertEquals(a,b);
 }
 @Test public void launcherAndSharedJavaClassesStayIdenticalTo4087()throws Exception{
  int count=0;for(String module:new String[]{"shared","quest"}){Path base=root().resolve("Build/bridge4087/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes"),current=root().resolve("Build/sdl4088/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes");
   try(var paths=Files.walk(base)){for(Path p:(Iterable<Path>)paths.filter(f->f.toString().endsWith(".class")&&!f.getFileName().toString().equals("BuildConfig.class")&&!f.getFileName().toString().equals("SpudzwareMinecraftRuntime.class"))::iterator){assertArrayEquals(base.relativize(p).toString(),file(p),file(current.resolve(base.relativize(p))));count++;}}
  }assertTrue(count>300);
 }
}
