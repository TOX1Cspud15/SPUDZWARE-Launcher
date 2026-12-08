package net.spudzware.launcher.quest;
import org.junit.*;
import org.json.*;
import java.nio.file.*;
import java.net.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import static org.junit.Assert.*;

public class QuestAndroidXrAbi4090Test {
 private Path root(){return Path.of(System.getProperty("spudzware.project.root"));}
 private Path assets(){return root().resolve("Build/quest-xr-abi4090/quest/generated/quest-sdl-context/assets");}
 private String sha(byte[] bytes)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
 private Field inherited(Class<?> c,String field)throws Exception{for(;c!=null;c=c.getSuperclass())try{return c.getDeclaredField(field);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(field);}
 @Test public void fullUnmodifiedAndroidBindingClassesResolveInheritedFieldOnlyAfterCorrection()throws Exception{
  Path evidence=root().resolve("Build/quest-xr-abi4090/evidence");
  URL extras=evidence.resolve("questcraft-android-openxr-extras.jar").toUri().toURL(),xr=evidence.resolve("lwjgl-openxr-3.4.1-patched.jar").toUri().toURL();
  try(URLClassLoader old=new URLClassLoader(new URL[]{evidence.resolve("quest4089-bridge.jar").toUri().toURL(),extras,xr},ClassLoader.getSystemClassLoader().getParent());
      URLClassLoader next=new URLClassLoader(new URL[]{assets().resolve("runtime/lwjgl34/android-lwjgl34.jar").toUri().toURL(),extras,xr},ClassLoader.getSystemClassLoader().getParent())){
   for(String name:new String[]{"XrLoaderInitInfoAndroidKHR","XrInstanceCreateInfoAndroidKHR","XrGraphicsBindingOpenGLESAndroidKHR","XrGraphicsRequirementsOpenGLESKHR","XrSwapchainImageOpenGLESKHR"}){
    Class<?> a=Class.forName("org.lwjgl.openxr."+name,false,old),b=Class.forName("org.lwjgl.openxr."+name,false,next);
    try{inherited(a,"UNSAFE");fail("Original missing ABI unexpectedly present");}catch(NoSuchFieldException expected){}
    Field f=inherited(b,"UNSAFE");assertEquals("org.lwjgl.system.Pointer$Default",f.getDeclaringClass().getName());assertEquals("sun.misc.Unsafe",f.getType().getName());
    assertTrue(Modifier.isProtected(f.getModifiers()));assertTrue(Modifier.isStatic(f.getModifiers()));assertTrue(Modifier.isFinal(f.getModifiers()));
   }
  }
 }
 @Test public void onlyModernPointerAndMemoryUtilClassesChangeInsideTheExistingQuestBridge()throws Exception{
  Path old=root().resolve("Build/quest-xr-abi4090/evidence/quest4089-bridge.jar"),next=assets().resolve("runtime/lwjgl34/android-lwjgl34.jar");int changed=0;
  try(ZipFile a=new ZipFile(old.toFile());ZipFile b=new ZipFile(next.toFile())){
   assertEquals(a.size(),b.size());for(ZipEntry e:Collections.list(a.entries())){
    byte[] x=a.getInputStream(e).readAllBytes(),y=b.getInputStream(b.getEntry(e.getName())).readAllBytes();
    if(!Arrays.equals(x,y)){assertTrue(Arrays.asList("org/lwjgl/system/Pointer$Default.class","org/lwjgl/system/MemoryUtil.class").contains(e.getName()));changed++;}
   }
  }assertEquals(2,changed);
 }
 private void normalize(Object before,Object after,String pin,long size)throws Exception{
  if(before instanceof JSONObject a){JSONObject b=(JSONObject)after;
   if(a.optString("asset").equals("runtime/lwjgl34/android-lwjgl34.jar")){assertEquals(pin,b.getString("checksum"));assertEquals(size,b.getLong("size"));b.put("checksum",a.get("checksum")).put("size",a.get("size"));}
   assertEquals(a.length(),b.length());for(Iterator<String> keys=a.keys();keys.hasNext();){String key=keys.next();normalize(a.get(key),b.get(key),pin,size);}
  }else if(before instanceof JSONArray a){JSONArray b=(JSONArray)after;assertEquals(a.length(),b.length());for(int i=0;i<a.length();i++)normalize(a.get(i),b.get(i),pin,size);}
  else assertEquals(before,after);
 }
 @Test public void runtimeManifestChangesOnlyTheManagedModernJavaChecksumAndSize()throws Exception{
  Path previous=root().resolve("Build/shader-token4089/quest/generated/quest-sdl-context/assets/spudzware-runtime.json");
  JSONObject a=new JSONObject(new String(Files.readAllBytes(previous),java.nio.charset.StandardCharsets.UTF_8)),b=new JSONObject(new String(Files.readAllBytes(assets().resolve("spudzware-runtime.json")),java.nio.charset.StandardCharsets.UTF_8));
  byte[] jar=Files.readAllBytes(assets().resolve("runtime/lwjgl34/android-lwjgl34.jar"));normalize(a,b,sha(jar),jar.length);
 }
 @Test public void compiledLauncherLifecycleAndRuntimeCodeRemainExact4089()throws Exception{
  int count=0;for(String module:new String[]{"quest","shared"}){
   Path old=root().resolve("Build/shader-token4089/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes"),next=root().resolve("Build/quest-xr-abi4090/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes");
   try(var paths=Files.walk(old)){for(Path p:(Iterable<Path>)paths.filter(f->f.toString().endsWith(".class")&&!f.getFileName().toString().equals("BuildConfig.class"))::iterator){assertArrayEquals(old.relativize(p).toString(),Files.readAllBytes(p),Files.readAllBytes(next.resolve(old.relativize(p))));count++;}}
  }assertTrue(count>300);
 }
}
