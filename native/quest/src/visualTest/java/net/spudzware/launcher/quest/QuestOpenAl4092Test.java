package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.lang.reflect.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestOpenAl4092Test {
 private RuntimeManifest manifest()throws Exception{return RuntimeManifest.load(RuntimeEnvironment.getApplication());}
 private MinecraftVersionFamily family(String mc)throws Exception{return new MinecraftVersionFamily(new JSONObject(new String(Files.readAllBytes(Paths.get(System.getProperty("spudzware.project.root"),"Reports/compatibility-release4091/upstream/mc-"+mc+".json")),java.nio.charset.StandardCharsets.UTF_8)));}
 @Test public void only26_1_2SelectsTheAlternateAudioBridge()throws Exception{
  for(String mc:new String[]{"26.3","26.2","26.1.2","1.21.11","1.20.1"}){JSONArray assets=NativeRuntimeSelection.javaAssets(manifest(),family(mc),"arm64-v8a");boolean alternate=false;for(int n=0;n<assets.length();n++){JSONObject a=assets.getJSONObject(n);if(a.has("replacesAsset")){assertEquals("26.1.2",a.getString("minecraftVersion"));alternate=true;}if(mc.equals("26.2")||mc.equals("26.3")){if(QuestSdlJavaReceipt.ASSET.equals(a.optString("asset")))assertEquals("988016b524f7f4fed3e44b75f8fa6d1e6e236ce35162d2de4cec500d58a65e79",a.getString("checksum"));}}assertEquals(mc,mc.equals("26.1.2"),alternate);}
 }
 @Test public void sharedPhoneManifestDoesNotSelectAnyOverride()throws Exception{
  Path p=Paths.get(System.getProperty("spudzware.project.root"),"native/shared/src/main/assets/spudzware-runtime.json");RuntimeManifest phone=new RuntimeManifest(new JSONObject(new String(Files.readAllBytes(p),java.nio.charset.StandardCharsets.UTF_8)));
  JSONArray assets=NativeRuntimeSelection.javaAssets(phone,family("26.1.2"),"arm64-v8a");for(int n=0;n<assets.length();n++)assertFalse(assets.getJSONObject(n).has("replacesAsset"));
 }
 @Test public void wrongVersionOrWindowOverrideCannotBeSelected()throws Exception{
  for(String key:new String[]{"minecraftVersion","windowSystem","replacesAsset"}){JSONObject data=new JSONObject(manifest().data.toString());data.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34").getJSONObject("javaAssetsByMinecraft").getJSONArray("26.1.2").getJSONObject(0).put(key,"wrong");assertThrows(IOException.class,()->NativeRuntimeSelection.javaAssets(new RuntimeManifest(data),family("26.1.2"),"arm64-v8a"));}
 }
 private static String hash(byte[] b)throws Exception{return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(b));}
 private static final class Receipt {
  final Path root,cache,before,after;final JSONObject receipt,asset;
  Receipt(String mc)throws Exception{
   root=Files.createTempDirectory("quest-audio-receipt-");cache=Files.createDirectories(root.resolve("minecraft-runtime-cache"));Path jars=Files.createDirectories(cache.resolve("java-assets"));byte[] old={1,2},next={3,4};before=jars.resolve(hash(old)+".jar");after=jars.resolve(hash(next)+".jar");Files.write(before,old);Files.write(after,next);String path="minecraft-runtime-cache/java-assets/"+before.getFileName();
   asset=new JSONObject().put("asset","runtime/lwjgl34/compat/26.1.2-openal-events.jar").put("replacesAsset",QuestSdlJavaReceipt.ASSET).put("minecraftVersion","26.1.2").put("windowSystem","GLFW").put("checksum",hash(next)).put("size",2);
   receipt=new JSONObject().put("minecraftVersion",mc).put("profile",new JSONObject().put("quest",true).put("windowSystem","GLFW")).put("nativeGeneration","ANDROID_LWJGL34").put("classpath",new JSONArray().put("first.jar").put(before.toFile().getCanonicalPath()).put("last.jar")).put("repairSources",new JSONArray().put(new JSONObject().put("path",path).put("artifact",new JSONObject().put("asset",QuestSdlJavaReceipt.ASSET).put("checksum",hash(old)).put("size",2).put("repairType","BUNDLED_ASSET")))).put("files",new JSONArray().put(new JSONObject().put("path",path).put("sha256",hash(old)).put("size",2)));
  }
  void bind(JSONObject value)throws Exception{QuestSdlJavaReceipt.rebind(value,asset,after.toFile(),root.toFile(),cache.toFile(),System.nanoTime()+TimeUnit.SECONDS.toNanos(10));}
 }
 @Test public void existingReceiptReplacesOnlyTheOwnedClasspathSlotAndKeepsOldFiles()throws Exception{
  Receipt f=new Receipt("26.1.2");String old=f.receipt.toString();JSONObject next=new JSONObject(old);f.bind(next);assertEquals(old,f.receipt.toString());assertEquals("first.jar",next.getJSONArray("classpath").getString(0));assertEquals("last.jar",next.getJSONArray("classpath").getString(2));assertEquals(f.after.toFile().getCanonicalPath(),next.getJSONArray("classpath").getString(1));assertTrue(Files.exists(f.before));assertEquals(1,next.getJSONArray("files").length());assertEquals(f.asset.getString("asset"),next.getJSONArray("repairSources").getJSONObject(0).getJSONObject("artifact").getString("asset"));
 }
 @Test public void otherVersionsAndCorruptReplacementLeaveReceiptUntouched()throws Exception{
  for(String mc:new String[]{"26.2","26.3","1.21.11"}){Receipt f=new Receipt(mc);String old=f.receipt.toString();assertThrows(IOException.class,()->f.bind(f.receipt));assertEquals(old,f.receipt.toString());}
  Receipt f=new Receipt("26.1.2");Files.write(f.after,new byte[]{0});String old=f.receipt.toString();assertThrows(IOException.class,()->f.bind(f.receipt));assertEquals(old,f.receipt.toString());
 }
 private static Object call(Object a,String name,Class<?>[] types,Object...args)throws Exception{Method m=a.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(a,args);}
 private static void set(Object a,String name,Object value)throws Exception{Field f=a.getClass().getDeclaredField(name);f.setAccessible(true);f.set(a,value);}
 private static Object get(Object a,String name)throws Exception{Field f=a.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(a);}
 private static void close(QuestActivity a)throws Exception{((ExecutorService)get(a,"worker")).shutdownNow();}
 private static final class TestRuntime extends SpudzwareMinecraftRuntime {
  int checks;
  TestRuntime(android.content.Context c,NativeInstances i)throws Exception{super(c,i,true,new RuntimeDevice("arm64-v8a",29,0x30002,8192),RuntimeManifest.load(c),c.getFilesDir());}
  @Override public JSONObject verifyLocal(JSONObject i,RuntimeFiles.Progress p)throws Exception{checks++;return new JSONObject();}
  @Override public JSONObject retryValidation(JSONObject i,RuntimeFiles.Progress p)throws Exception{checks++;return new JSONObject();}
  @Override public boolean interruptedValidation(JSONObject i){return true;}
 }
 @Test public void openingHomeDoesNotQueueAValidationOrNavigateToInstallation()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();NativeInstances instances=new NativeInstances(a);TestRuntime runtime=new TestRuntime(a,instances);
  try{set(a,"instances",instances);set(a,"gameRuntime",runtime);assertEquals("Home",get(a,"page"));call(a,"refreshIntegrity",new Class[]{boolean.class},false);assertEquals("Home",get(a,"page"));assertFalse((Boolean)get(a,"busy"));assertEquals("",get(a,"integrityKey"));assertEquals(0,runtime.checks);}finally{close(a);}
 }
 @Test public void recoveringAnEndedFailedLaunchDoesNotOpenItsLogsAutomatically()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();NativeInstances instances=new NativeInstances(RuntimeEnvironment.getApplication());JSONObject profile=NativeInstances.create("Saved instance","26.1.2",2048);File dir=instances.directory(profile.getString("id"));dir.mkdirs();LaunchSession session=LaunchSession.create(dir,profile,Collections.emptyList());session.fact("PREPARATION_FAILED","Recorded failure remains inspectable");
  try{set(a,"instances",instances);set(a,"comfort",RuntimeEnvironment.getApplication().getSharedPreferences("test-4092",0));set(a,"gameRuntime",new TestRuntime(a,instances));((QuestRuntimeOwnership)get(a,"gameOwner")).reconcile(false,true);assertEquals(true,call(a,"recoverLaunchSession",new Class[]{JSONObject.class},profile));Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals("Home",get(a,"page"));assertNotNull(get(a,"launchHistory"));}finally{close(a);}
 }
 @Test public void historicalRecoveryCannotReplaceAnActiveNewLaunch()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();NativeInstances instances=new NativeInstances(RuntimeEnvironment.getApplication());JSONObject profile=NativeInstances.create("Historical","26.1.2",2048);File dir=instances.directory(profile.getString("id"));dir.mkdirs();LaunchSession.create(dir,profile,Collections.emptyList()).fact("PREPARATION_FAILED","old");
  try{set(a,"instances",instances);set(a,"comfort",RuntimeEnvironment.getApplication().getSharedPreferences("test-active-4092",0));set(a,"gameRuntime",new TestRuntime(a,instances));set(a,"gameLaunching",true);set(a,"page","Minecraft Launch");call(a,"recoverLaunchSession",new Class[]{JSONObject.class},profile);Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();assertEquals("Minecraft Launch",get(a,"page"));assertNull(get(a,"launchHistory"));}finally{close(a);}
 }
}
