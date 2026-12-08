package net.spudzware.launcher.quest;
import net.spudzware.nativecore.runtime.*;
import org.junit.*;
import org.json.*;
import java.nio.file.*;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
public class QuestShader4089Test {
 private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
 private String sha(byte[] b)throws Exception{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b));}
 private JSONObject artifact(byte[] bytes)throws Exception{return new JSONObject().put("asset","runtime/quest-sdl-mobileglues/libmobileglues.so").put("checksum",sha(bytes)).put("size",bytes.length).put("abi","arm64-v8a");}
 private RuntimeManifest manifest(JSONObject a)throws Exception{return new RuntimeManifest(new JSONObject().put("schemaVersion",1).put("verifiedProfiles",new JSONArray()).put("javaRuntimes",new JSONArray()).put("quest",new JSONObject().put("sdlShaderCompilerFix",a)));}
 private byte[] elf(){byte[] b=new byte[64];b[0]=127;b[1]='E';b[2]='L';b[3]='F';b[4]=2;b[5]=1;b[18]=(byte)183;return b;}
 private long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(10);}
 @Test public void onlyQuestSdlSelectsThePinnedCorrection()throws Exception{
  RuntimeManifest m=manifest(artifact(elf()));assertNotNull(QuestSdlRenderer.select(m,true,"ANDROID_LWJGL34"));
  assertNull(QuestSdlRenderer.select(m,true,"ANDROID_GLFW_LWJGL33"));assertNull(QuestSdlRenderer.select(m,false,"ANDROID_LWJGL34"));assertNull(QuestSdlRenderer.select(m,true,"UNKNOWN"));
 }
 @Test public void verifiedCachedFileIsReusedAndCorruptionIsRepaired()throws Exception{
  Path cache=Files.createTempDirectory("quest-shader-cache");byte[] bytes=elf();JSONObject a=artifact(bytes);File target=QuestSdlRenderer.library(a,cache.toFile(),cache.toFile());int[] opened={0};QuestSdlRenderer.Assets assets=path->{opened[0]++;return new ByteArrayInputStream(bytes);};
  QuestSdlRenderer.prepare(a,cache.toFile(),target,assets,deadline());QuestSdlRenderer.prepare(a,cache.toFile(),target,assets,deadline());assertEquals(1,opened[0]);assertArrayEquals(bytes,Files.readAllBytes(target.toPath()));
  Files.write(target.toPath(),new byte[]{1,2});QuestSdlRenderer.prepare(a,cache.toFile(),target,assets,deadline());assertEquals(2,opened[0]);assertArrayEquals(bytes,Files.readAllBytes(target.toPath()));
 }
 @Test public void corruptPackagedPayloadCannotActivateAndLeavesOtherFiles()throws Exception{
  Path cache=Files.createTempDirectory("quest-shader-corrupt");Path keep=cache.resolve("keep.dat");Files.write(keep,new byte[]{9});JSONObject a=artifact(elf());File target=QuestSdlRenderer.library(a,cache.toFile(),cache.toFile());
  try{QuestSdlRenderer.prepare(a,cache.toFile(),target,path->new ByteArrayInputStream(new byte[]{1,2}),deadline());fail();}catch(IOException expected){}
  assertFalse(target.exists());assertFalse(new File(target.getParentFile(),"libmobileglues.so.partial").exists());assertArrayEquals(new byte[]{9},Files.readAllBytes(keep));
 }
 @Test public void invalidAssetMetadataIsRejected()throws Exception{
  for(String key:new String[]{"asset","checksum","abi","size"}){JSONObject a=artifact(elf());a.put(key,key.equals("size")?64*1024*1024:"../../invalid");try{QuestSdlRenderer.select(manifest(a),true,"ANDROID_LWJGL34");fail(key);}catch(IOException expected){}}
 }
 @Test public void destinationOutsideSelectedCacheCannotBeWritten()throws Exception{
  Path cache=Files.createTempDirectory("quest-shader-path");JSONObject a=artifact(elf());File outside=cache.resolve("unrelated.so").toFile();try{QuestSdlRenderer.prepare(a,cache.toFile(),outside,path->new ByteArrayInputStream(elf()),deadline());fail();}catch(IOException expected){}assertFalse(outside.exists());
 }
 @Test public void expiredDeadlineCannotActivateAPartialLibrary()throws Exception{
  Path cache=Files.createTempDirectory("quest-shader-deadline");JSONObject a=artifact(elf());File target=QuestSdlRenderer.library(a,cache.toFile(),cache.toFile());try{QuestSdlRenderer.prepare(a,cache.toFile(),target,path->new ByteArrayInputStream(elf()),0);fail();}catch(IOException expected){}assertFalse(target.exists());
 }
 @Test public void legacyLibraryPathRemainsPackagedWithoutCacheOrArtifact()throws Exception{
  File packaged=new File("/data/app/example/lib/arm64");assertEquals(new File(packaged,"libmobileglues.so"),QuestSdlRenderer.library(null,null,packaged));
 }
 @Test public void otherLauncherRuntimeAndLifecycleClassesAreExact4088()throws Exception{
  int exact=0;for(String module:new String[]{"shared","quest"}){Path old=root().resolve("Build/sdl4088/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes"),now=root().resolve("Build/shader-token4089/"+module+"/intermediates/javac/release/compileReleaseJavaWithJavac/classes");
   try(var paths=Files.walk(old)){for(Path p:(Iterable<Path>)paths.filter(f->f.toString().endsWith(".class")&&!Arrays.asList("BuildConfig.class","RuntimeLaunchPlan.class","RuntimeNativeBridge.class").contains(f.getFileName().toString()))::iterator){assertArrayEquals(old.relativize(p).toString(),Files.readAllBytes(p),Files.readAllBytes(now.resolve(old.relativize(p))));exact++;}}
  }assertTrue(exact>300);
 }
 @Test public void onlyTheScopedRendererMetadataIsAddedAndJavaBridgeIsExact4088()throws Exception{
  Path old=root().resolve("Build/sdl4088/quest/generated/quest-sdl-context/assets"),now=root().resolve("Build/shader-token4089/quest/generated/quest-sdl-context/assets");
  assertArrayEquals(Files.readAllBytes(old.resolve("runtime/lwjgl34/android-lwjgl34.jar")),Files.readAllBytes(now.resolve("runtime/lwjgl34/android-lwjgl34.jar")));
  JSONObject before=new JSONObject(new String(Files.readAllBytes(old.resolve("spudzware-runtime.json")),java.nio.charset.StandardCharsets.UTF_8)),after=new JSONObject(new String(Files.readAllBytes(now.resolve("spudzware-runtime.json")),java.nio.charset.StandardCharsets.UTF_8));
  JSONObject a=(JSONObject)after.getJSONObject("quest").remove("sdlShaderCompilerFix");byte[] library=Files.readAllBytes(now.resolve(a.getString("asset")));assertEquals(sha(library),a.getString("checksum"));assertEquals(library.length,a.getInt("size"));assertTrue(SpudzwareJavaRuntimeManager.elf(now.resolve(a.getString("asset")).toFile(),"arm64-v8a"));same(before,after);
 }
 private void same(Object a,Object b)throws Exception{
  if(a instanceof JSONObject){JSONObject x=(JSONObject)a,y=(JSONObject)b;assertEquals(x.length(),y.length());for(Iterator<String> keys=x.keys();keys.hasNext();){String k=keys.next();assertTrue(y.has(k));same(x.get(k),y.get(k));}}
  else if(a instanceof JSONArray){JSONArray x=(JSONArray)a,y=(JSONArray)b;assertEquals(x.length(),y.length());for(int i=0;i<x.length();i++)same(x.get(i),y.get(i));}
  else assertEquals(a,b);
 }
}
