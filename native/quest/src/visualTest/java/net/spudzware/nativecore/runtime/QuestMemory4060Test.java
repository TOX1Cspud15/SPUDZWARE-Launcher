package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.*;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.Config;import java.io.*;import java.nio.file.Files;import java.lang.reflect.Constructor;import java.util.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestMemory4060Test {
 @Test public void defaultAndExistingCustomLimits(){assertEquals(2048,QuestMemoryLimit.DEFAULT_MB);}
 @Test public void savingChangesOnlySelectedLaunchPreferenceAndKeepsReceiptFingerprint()throws Exception{
  File root=Files.createTempDirectory("quest-memory").toFile();NativeInstances all=new NativeInstances(root);JSONObject a=NativeInstances.create("A","1.21.11",1536),b=NativeInstances.create("B","26.2",3072);all.add(a);all.add(b);all.select(a.getString("id"));String before=SpudzwareMinecraftRuntime.selectionFingerprint(a),other=all.get(b.getString("id")).toString();
  JSONObject saved=QuestMemoryLimit.save(all,a.getString("id"),2560,true);assertEquals("-Xmx2560m",QuestMemoryLimit.argument(new NativeInstances(root).get(a.getString("id"))));assertEquals(before,SpudzwareMinecraftRuntime.selectionFingerprint(saved));assertEquals(other,all.get(b.getString("id")).toString());assertEquals(1536,saved.getInt("ramMb"));saved.remove("questLaunchOptions");assertEquals(a.toString(),saved.toString());assertEquals(a.getString("id"),all.selected("").getString("id"));
 }
 @Test public void leaseAndDeveloperGateRejectActiveOrUnauthorizedEdits()throws Exception{
  NativeInstances all=new NativeInstances(Files.createTempDirectory("quest-memory-busy").toFile());JSONObject a=NativeInstances.create("A","1.21.11",2048);all.add(a);String id=a.getString("id");assertThrows(IOException.class,()->QuestMemoryLimit.save(all,id,3072,false));
  try(RuntimeLease lease=RuntimeLease.acquire(all.directory(id))){assertThrows(IOException.class,()->QuestMemoryLimit.save(all,id,3072,true));}assertEquals(2048,QuestMemoryLimit.megabytes(all.get(id)));
  for(int value:new int[]{0,256,513,4352})assertThrows(IOException.class,()->QuestMemoryLimit.save(all,id,value,true));
 }
 @Test public void actualLaunchArgumentsRespectQuestOverrideAndPreservePhoneHeap()throws Exception{
  NativeInstances all=new NativeInstances(Files.createTempDirectory("quest-memory-plan").toFile());JSONObject a=NativeInstances.create("A","1.21.11",1536).put("questLaunchOptions",new JSONObject().put("heapLimitMb",3072));File dir=all.directory(a.getString("id")),metadata=new File(dir,"version.json");RuntimeFiles.write(metadata,new JSONObject().put("arguments",new JSONObject().put("game",new JSONArray())));
  Constructor<MinecraftSession> ctor=MinecraftSession.class.getDeclaredConstructor(JSONObject.class);ctor.setAccessible(true);MinecraftSession session=ctor.newInstance(new JSONObject().put("username","Fixture").put("uuid","0".repeat(32)).put("minecraft","fixture").put("expiresAt",System.currentTimeMillis()+60000));
  JSONObject profile=new JSONObject().put("quest",true).put("abi","arm64-v8a").put("javaMajor",21);JSONObject receipt=new JSONObject().put("javaHome",new File(dir,"java").getAbsolutePath()).put("metadataPath",metadata.getAbsolutePath()).put("profile",profile).put("classpath",new JSONArray()).put("mainClass","net.minecraft.client.main.Main").put("assetRoot",new File(dir,"assets").getAbsolutePath()).put("assetIndex","fixture");
  List<String> args=Arrays.asList(new RuntimeLaunchPlan(a,receipt,all,dir,session,1680,1760).arguments);assertTrue(args.contains("-Xmx3072m"));assertFalse(args.contains("-Xmx1536m"));
  profile.put("quest",false);args=Arrays.asList(new RuntimeLaunchPlan(a,receipt,all,dir,session,1280,720).arguments);assertTrue(args.contains("-Xmx1536m"));assertFalse(args.contains("-Xmx3072m"));
 }
 @Test public void newQuestSelectionsDefaultToTwoGbAndRetargetsRetainCustomPreference()throws Exception{
  JSONObject recipe=new JSONObject().put("status","EXPERIMENTAL").put("minecraftVersion","99.7").put("loaderType","fabric").put("loaderVersion","fixture").put("javaRuntime",new JSONObject()).put("questRenderer",new JSONObject());
  assertEquals(2048,InstanceProfileSelection.quest(null,recipe,"MANUAL","MANUAL").getInt("ramMb"));assertEquals(1536,InstanceProfileSelection.target(null,"99.7","fabric").getInt("ramMb"));
  JSONObject old=NativeInstances.create("Existing custom","99.6",1792).put("loader","fabric").put("questLaunchOptions",new JSONObject().put("heapLimitMb",2560));
  JSONObject next=InstanceProfileSelection.quest(old,recipe,"MANUAL","MANUAL");assertEquals(1792,next.getInt("ramMb"));assertEquals(2560,QuestMemoryLimit.megabytes(next));assertNotEquals(old.getString("id"),next.getString("id"));assertEquals("99.6",old.getString("minecraftVersion"));
 }
 @Test public void missingAndLegacyHeapDefaultsArePreserved()throws Exception{assertEquals(2048,QuestMemoryLimit.megabytes(new JSONObject()));assertEquals(1536,QuestMemoryLimit.megabytes(new JSONObject().put("ramMb",1536)));assertThrows(IOException.class,()->QuestMemoryLimit.argument(new JSONObject().put("questLaunchOptions",new JSONObject().put("heapLimitMb",-1))));}
}
