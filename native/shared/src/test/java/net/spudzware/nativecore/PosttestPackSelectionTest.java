package net.spudzware.nativecore;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class PosttestPackSelectionTest {
 @Test public void sameReviewedQuestForgeRetryKeepsCommittedContent()throws Exception {
  File root=Files.createTempDirectory("quest-pack-retry").toFile();NativeInstances store=new NativeInstances(root);
  JSONObject item=new JSONObject().put("pack",true).put("name","Pack").put("projectId","pack").put("versionId","release")
   .put("sha512",String.join("",Collections.nCopies(128,"a")));
  JSONObject plan=new JSONObject().put("pack",true).put("quest",true).put("enableVr",true)
   .put("packRequirements",new JSONObject().put("minecraftVersion","1.20.1").put("loader","forge").put("loaderVersion","47.4.10"))
   .put("files",new JSONArray().put(item));
  JSONObject instance=PackInstanceRegistration.register(store,plan,2048);
  instance.put("mods",new JSONArray().put(new JSONObject(item.toString()).put("imported",true).put("enabled",true).put("packFiles",new JSONObject())))
   .put("modpackContentReady",true).put("contentRevision",UUID.randomUUID().toString()).put("modpackInstallState","FAILED");
  store.replace(instance.getString("id"),instance);
  assertTrue(PackInstanceRegistration.register(store,plan,2048).getBoolean("modpackContentReady"));
  assertTrue(PackInstanceRegistration.register(store,plan,2048).getBoolean("modpackContentReady"));
  assertNull(PackInstanceRegistration.committedPack(store.get(instance.getString("id")),new JSONObject(plan.toString()).put("includeOptionalFiles",true)));
  item.put("versionId","another-release");
  assertFalse(PackInstanceRegistration.register(store,plan,2048).getBoolean("modpackContentReady"));
 }
 @Test public void backgroundRegistrationDoesNotStealSelectionFromAnotherInstance()throws Exception {
  File root=Files.createTempDirectory("pack-selection").toFile();NativeInstances store=new NativeInstances(root);JSONObject plan=new JSONObject().put("pack",true).put("autoInstance",true).put("packRequirements",new JSONObject().put("minecraftVersion","1.20.1").put("loader","forge").put("loaderVersion","47.4.10")).put("files",new JSONArray().put(new JSONObject().put("pack",true).put("name","Pack").put("projectId","pack").put("versionId","release").put("sha512",String.join("",Collections.nCopies(128,"a")))));JSONObject pack=PackInstanceRegistration.register(store,plan,1536),other=NativeInstances.create("Other world","1.20.1",1536);store.add(other);store.select(other.getString("id"));CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
  Thread thread=new Thread(()->{try{NativeOperations.run(root,plan,null,()->{},progress->{assertEquals(pack.getString("id"),PackInstanceRegistration.register(store,plan,1536).getString("id"));entered.countDown();release.await();throw new InterruptedIOException("fixture worker stopped");});}catch(Exception ignored){}});thread.start();assertTrue(entered.await(5,TimeUnit.SECONDS));assertEquals(other.getString("id"),store.selected("").getString("id"));release.countDown();thread.join(5000);assertFalse(thread.isAlive());assertEquals(other.getString("id"),new NativeInstances(root).selected("").getString("id"));assertEquals(2,store.read().length());
 }
}
