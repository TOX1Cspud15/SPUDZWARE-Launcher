package net.spudzware.nativecore;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;

/** Real journals/files/graph with a host adapter only at Android's AtomicFile boundary. */
public class PosttestPackStateTest {
 private JSONObject plan(String loader)throws Exception{return new JSONObject().put("pack",true).put("autoInstance",true).put("acceptUnknownCompatibility",true).put("packRequirements",new JSONObject().put("minecraftVersion","1.20.1").put("loader",loader).put("loaderVersion",loader.equals("forge")?"47.4.10":"0.15.11")).put("files",new JSONArray().put(new JSONObject().put("pack",true).put("name","Actual pack").put("projectId","packProject").put("versionId","packVersion").put("sha512",String.join("",Collections.nCopies(128,"a")))));}
 @Test public void dedicatedInstanceExistsBeforeWorkAndResumeReusesItAcrossRestart()throws Exception {
  File root=Files.createTempDirectory("early-pack").toFile();NativeInstances store=new NativeInstances(root);JSONObject p=plan("forge"),first=PackInstanceRegistration.register(store,p,1536);String id=first.getString("id");
  assertEquals("SETTING UP",new NativeInstances(root).get(id).getString("modpackInstallState"));assertEquals(id,new NativeInstances(root).selected("").getString("id"));assertFalse(store.gameDirectory(id).exists());
  JSONObject second=PackInstanceRegistration.register(new NativeInstances(root),p,1536);assertEquals(id,second.getString("id"));assertEquals(1,store.read().length());
  first=store.get(id);first.put("modpackInstallState","READY").put("modpackReleaseId","packVersion");store.replace(id,first);assertEquals(id,PackInstanceRegistration.register(store,p,1536).getString("id"));assertEquals(1,store.read().length());
 }
 @Test public void pauseWaitsForTheRealWorkerAndResumeUsesOneOperation()throws Exception {
  File root=Files.createTempDirectory("pack-worker").toFile();JSONObject p=plan("forge");CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicReference<Throwable> failure=new AtomicReference<>();
  Thread thread=new Thread(()->{try{NativeOperations.run(root,p,null,()->{},progress->{progress.update("Installing pack",0,1);entered.countDown();while(release.getCount()>0)try{release.await();}catch(InterruptedException ignored){}throw new InterruptedIOException("Stopped after closing worker");});}catch(Throwable e){failure.set(e);}});thread.start();assertTrue(entered.await(5,TimeUnit.SECONDS));
  JSONObject active=NativeOperations.list(root).getJSONObject(0);String id=active.getString("id");NativeOperations.pause(id);JSONObject stopping=NativeOperations.list(root).getJSONObject(0);assertTrue(stopping.getBoolean("workerActive"));assertEquals("INSTALLING",stopping.getString("status"));assertEquals("PAUSING",stopping.getString("controlRequested"));
  release.countDown();thread.join(5000);assertFalse(thread.isAlive());assertNotNull(failure.get());assertEquals("PAUSED",NativeOperations.list(root).getJSONObject(0).getString("status"));
  NativeOperations.run(root,NativeOperations.plan(root,id),null,()->{},progress->null);JSONArray complete=NativeOperations.list(root);assertEquals(1,complete.length());assertEquals(id,complete.getJSONObject(0).getString("id"));assertEquals("READY",complete.getJSONObject(0).getString("status"));
 }
 @Test public void networkTimeoutIsFailedAndOrphanRecoveryIsPersisted()throws Exception {
  File root=Files.createTempDirectory("pack-orphan").toFile();JSONObject p=plan("forge");try{NativeOperations.run(root,p,null,()->{},progress->{throw new java.net.SocketTimeoutException("offline");});fail();}catch(java.net.SocketTimeoutException expected){}assertEquals("FAILED",NativeOperations.list(root).getJSONObject(0).getString("status"));
  NativeInstances store=new NativeInstances(root);JSONObject instance=PackInstanceRegistration.register(store,p,1536);String id=p.getString("operationId");File file=new File(root,"operations/"+id+".json");JSONObject op=RuntimeFiles.object(file);op.put("kind","modpack").put("instanceId",instance.getString("id")).put("status","INSTALLING");RuntimeFiles.write(file,op);NativeOperations.list(root);assertEquals("INTERRUPTED",RuntimeFiles.object(file).getString("status"));assertEquals("INTERRUPTED",new NativeInstances(root).get(instance.getString("id")).getString("modpackInstallState"));
 }
 private static byte[] fabric(String id,String version,JSONObject depends,JSONObject breaks,Map<String,byte[]> nested)throws Exception {
  JSONObject info=new JSONObject().put("schemaVersion",1).put("id",id).put("version",version).put("depends",depends);if(breaks!=null)info.put("breaks",breaks);JSONArray jars=new JSONArray();for(String name:nested.keySet())jars.put(new JSONObject().put("file",name));if(jars.length()>0)info.put("jars",jars);
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(ZipOutputStream out=new ZipOutputStream(bytes)){out.putNextEntry(new ZipEntry("fabric.mod.json"));out.write(info.toString().getBytes("UTF-8"));out.closeEntry();for(Map.Entry<String,byte[]> row:nested.entrySet()){out.putNextEntry(new ZipEntry(row.getKey()));out.write(row.getValue());out.closeEntry();}}return bytes.toByteArray();
 }
 private static File forge(File root,String file,String id,String mc)throws Exception {
  File dest=new File(root,file);dest.getParentFile().mkdirs();try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(dest))){out.putNextEntry(new ZipEntry("META-INF/mods.toml"));out.write(("modLoader=\"javafml\"\n[[mods]]\nmodId=\""+id+"\"\nversion=\"1.0.0\"\n[[dependencies."+id+"]]\nmodId=\"minecraft\"\nmandatory=true\nversionRange=\"["+mc+"]\"\nside=\"CLIENT\"\n[[dependencies."+id+"]]\nmodId=\"forge\"\nmandatory=true\nversionRange=\"[47.0,)\"\n").getBytes("UTF-8"));out.closeEntry();}return dest;
 }
 private static class Fixture {File root,stage,archive,world,cache;NativeInstances store;String id;JSONObject plan,instance;LinkedHashMap<String,File> prepared=new LinkedHashMap<>(),desired=new LinkedHashMap<>();}
 private Fixture fixture(String loader)throws Exception {
  Fixture f=new Fixture();f.root=Files.createTempDirectory("pack-review").toFile();f.store=new NativeInstances(f.root);f.plan=plan(loader);f.instance=PackInstanceRegistration.register(f.store,f.plan,1536);f.id=f.instance.getString("id");f.stage=new File(f.store.directory(f.id),"content-staging/"+UUID.randomUUID());f.stage.mkdirs();f.archive=new File(f.root,"input.mrpack");Files.write(f.archive.toPath(),new byte[]{9,8,7});f.world=new File(f.store.gameDirectory(f.id),"saves/existing/level.dat");f.world.getParentFile().mkdirs();Files.write(f.world.toPath(),new byte[]{6});f.cache=new File(f.root,"minecraft-runtime-cache/verified");f.cache.getParentFile().mkdirs();Files.write(f.cache.toPath(),new byte[]{5});return f;
 }
 private void add(Fixture f,String name,byte[] bytes)throws Exception{File file=new File(f.stage,"pack/mods/"+name);file.getParentFile().mkdirs();Files.write(file.toPath(),bytes);f.prepared.put("mods/"+name,file);f.desired.put(name,file);}
 private void retain(Fixture f)throws Exception{PackStaging.retain(f.store,f.id,f.stage,f.prepared,f.desired,f.plan,f.instance,17,new IOException("fixture needs review"));}
 @Test public void realForgeMinecraftMismatchGetsReadOnlyMinimumProposalThenExplicitStagedApply()throws Exception {
  Fixture f=fixture("forge");for(String id:new String[]{"keepa","keepb","keepc","chunksfadein"}){String mc=id.equals("chunksfadein")?"1.21.1":"1.20.1";File file=forge(new File(f.stage,"pack/mods"),id+".jar",id,mc);f.prepared.put("mods/"+file.getName(),file);f.desired.put(file.getName(),file);}
  try{ModDependencyGraph.validate(f.desired.values(),f.instance,17);fail();}catch(ModDependencyGraph.Conflict expected){assertTrue(expected.getMessage().contains("minecraft"));}
  retain(f);JSONObject proposal=PackStaging.resolve(f.store,f.id);assertTrue(proposal.getBoolean("recommended"));assertEquals(1,proposal.getJSONArray("removals").length());assertEquals("chunksfadein.jar",proposal.getJSONArray("removals").getJSONObject(0).getString("filename"));assertTrue(f.desired.get("chunksfadein.jar").exists());
  PackStaging.apply(f.store,f.id,proposal.getString("id"));assertFalse(f.desired.get("chunksfadein.jar").exists());assertEquals("PAUSED",f.store.get(f.id).getString("modpackInstallState"));assertEquals(1,f.store.get(f.id).getJSONArray("modpackResolutions").length());assertArrayEquals(new byte[]{9,8,7},Files.readAllBytes(f.archive.toPath()));assertArrayEquals(new byte[]{6},Files.readAllBytes(f.world.toPath()));assertTrue(f.cache.exists());
 }
 @Test public void nestedFabricModulesStayProvidedAndTrueRootDuplicatesRemainConflicts()throws Exception {
  Fixture f=fixture("fabric");byte[] module=fabric("fabric-module","1.0.0",new JSONObject(),null,Collections.emptyMap());add(f,"fabric-api.jar",fabric("fabric-api","1.0.0",new JSONObject().put("fabric-module",">=1.0.0"),null,Collections.singletonMap("META-INF/jars/module.jar",module)));add(f,"other.jar",fabric("other","1.0.0",new JSONObject().put("fabric-module",">=1.0.0"),null,Collections.singletonMap("META-INF/jars/module.jar",module)));
  ModDependencyGraph.validate(f.desired.values(),f.instance,17);JSONArray facts=ModDependencyGraph.describe(f.desired.values(),"fabric");int nested=0;for(int n=0;n<facts.length();n++)if(facts.getJSONObject(n).optBoolean("nested"))nested++;assertEquals(2,nested);
  add(f,"other-copy.jar",fabric("other","2.0.0",new JSONObject(),null,Collections.emptyMap()));try{ModDependencyGraph.validate(f.desired.values(),f.instance,17);fail();}catch(ModDependencyGraph.Conflict expected){assertEquals(2,expected.roots.size());assertTrue(expected.getMessage().contains("included twice"));}
 }
 @Test public void dependentClosureIsMinimalCoreRemovalIsManualAndStaleApplyIsRejected()throws Exception {
  Fixture f=fixture("fabric");add(f,"bad.jar",fabric("bad","1.0.0",new JSONObject().put("minecraft","1.21.1"),null,Collections.emptyMap()));add(f,"dependent.jar",fabric("dependent","1.0.0",new JSONObject().put("bad","*"),null,Collections.emptyMap()));for(int i=0;i<6;i++)add(f,"keep"+i+".jar",fabric("keep"+i,"1.0.0",new JSONObject(),null,Collections.emptyMap()));retain(f);JSONObject p=PackStaging.resolve(f.store,f.id);assertTrue(p.getBoolean("recommended"));assertEquals(2,p.getJSONArray("removals").length());Files.write(f.desired.get("keep0.jar").toPath(),new byte[]{0});try{PackStaging.apply(f.store,f.id,p.getString("id"));fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("changed"));}assertTrue(f.desired.get("bad.jar").exists());
  Fixture core=fixture("fabric");add(core,"api.jar",fabric("fabric-api","1.0.0",new JSONObject().put("minecraft","1.21.1"),null,Collections.emptyMap()));for(int i=0;i<3;i++)add(core,"keep"+i+".jar",fabric("keep"+i,"1.0.0",new JSONObject(),null,Collections.emptyMap()));retain(core);assertFalse(PackStaging.resolve(core.store,core.id).getBoolean("recommended"));
 }
 @Test public void approvedExactHashSurvivesRepairButChangedReleaseNeedsReviewAndCancelPreservesWorlds()throws Exception {
  Fixture f=fixture("fabric");add(f,"bad.jar",fabric("bad","1",new JSONObject().put("minecraft","1.21.1"),null,Collections.emptyMap()));for(int i=0;i<3;i++)add(f,"keep"+i+".jar",fabric("keep"+i,"1",new JSONObject(),null,Collections.emptyMap()));retain(f);JSONObject proposal=PackStaging.resolve(f.store,f.id);PackStaging.apply(f.store,f.id,proposal.getString("id"));JSONObject current=f.store.get(f.id);File old=new File(f.stage,"removed/bad.jar");Map<String,File> downloaded=new LinkedHashMap<>();downloaded.put("mods/bad.jar",old);PackStaging.filterApproved(current,downloaded,Long.MAX_VALUE);assertTrue(downloaded.isEmpty());File different=new File(f.stage,"new.jar");Files.write(different.toPath(),new byte[]{1,2});downloaded.put("mods/bad.jar",different);PackStaging.filterApproved(current,downloaded,Long.MAX_VALUE);assertEquals(1,downloaded.size());PackStaging.discard(f.store,f.id);assertFalse(f.stage.exists());assertTrue(f.world.exists());assertTrue(f.cache.exists());assertTrue(f.archive.exists());
 }
 @Test public void safeOverridesAndFinalValidationGateRemainStrict()throws Exception {
  for(String path:new String[]{"defaultconfigs/a.toml","resources/a.png","shaderpacks/a.zip","kubejs/client_scripts/a.js","scripts/a.zs","patchouli_books/guide/en_us/a.json","options.txt"})assertEquals(path,ModpackImport.path(path));
  for(String path:new String[]{"../saves/level.dat","kubejs/../../escape","config/setup.exe","scripts/run.ps1","resources/hidden.jar"})try{ModpackImport.path(path);fail(path);}catch(IOException expected){}
  java.lang.reflect.Method gate=SpudzwareMinecraftRuntime.class.getDeclaredMethod("requirePackStageReady",JSONObject.class);gate.setAccessible(true);JSONObject pending=new JSONObject().put("modpackProjectId","pack").put("modpackInstallState","INSTALLING");try{gate.invoke(null,pending);fail();}catch(java.lang.reflect.InvocationTargetException expected){assertTrue(expected.getCause() instanceof IOException);}pending.put("modpackContentReady",true);gate.invoke(null,pending);
 }
}
