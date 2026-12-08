package net.spudzware.launcher.quest;

import android.app.*;import android.graphics.*;import android.os.Looper;import android.view.*;import android.widget.*;
import net.spudzware.nativecore.*;import net.spudzware.nativecore.runtime.*;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.android.controller.ActivityController;import java.io.*;import java.lang.reflect.*;import java.nio.file.*;import java.util.*;import static org.junit.Assert.*;

/** Actual production Quest Canvas and target map on host; not headset rendering. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29)
public final class FinalValidationRenderTest {
    private static java.net.ProxySelector originalProxy;
    @org.junit.AfterClass public static void restoreNetworkProxy(){java.net.ProxySelector.setDefault(originalProxy);}


 private Object get(Object o,String key)throws Exception{Class<?> type=o instanceof Class?(Class<?>)o:o.getClass();Field f=type.getDeclaredField(key);f.setAccessible(true);return f.get(o instanceof Class?null:o);}
 private void set(Object o,String key,Object value)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);}
 private Object call(Object o,String key,Class<?>[] types,Object...args)throws Exception{Method m=o.getClass().getDeclaredMethod(key,types);m.setAccessible(true);return m.invoke(o,args);}
 @BeforeClass public static void offline(){originalProxy=java.net.ProxySelector.getDefault();java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI u){if("localhost".equals(u.getHost())||"127.0.0.1".equals(u.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline UI fixture");}public void connectFailed(java.net.URI u,java.net.SocketAddress a,IOException e){}});}
 private MicrosoftAuth.Snapshot identity(Activity a,MicrosoftAuth auth)throws Exception {
  auth.close();Constructor<?> constructor=MicrosoftAuth.Snapshot.class.getDeclaredConstructors()[0];constructor.setAccessible(true);
  MicrosoftAuth.Snapshot state=(MicrosoftAuth.Snapshot)constructor.newInstance("connected","Public-profile visual fixture",null,0L,"TOXICspud15","854f224d9af848c6bd1d9ba5f1b82f19","complete","",true,true,true,System.currentTimeMillis()+3600000);
  state.skinUrl="http://textures.minecraft.net/texture/eca68ec3cd130cd7813017227d4d2692748f7b20262154dab92e6f8130c8c451";String url=ContentArtwork.skinUrl(state.skinUrl);assertTrue(url.startsWith("https://"));
  StringBuilder key=new StringBuilder();for(byte b:java.security.MessageDigest.getInstance("SHA-256").digest(url.getBytes("UTF-8")))key.append(String.format(Locale.ROOT,"%02x",b&255));File cache=new File(a.getFilesDir(),"account-artwork-v1");cache.mkdirs();Files.copy(new File(System.getProperty("spudzware.project.root"),"tests/fixtures/public-minecraft-skin.png").toPath(),new File(cache,key+".image").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);set(auth,"state",state);return state;
 }
 private void save(Bitmap bitmap,String name)throws Exception {File file=new File(System.getProperty("spudzware.evidence.dir"),name);file.getParentFile().mkdirs();try(OutputStream out=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}}
 @SuppressWarnings("unchecked") private Map<String,SpudzwareMinecraftRuntime> live()throws Exception{return (Map<String,SpudzwareMinecraftRuntime>)get(SpudzwareMinecraftRuntime.class,"INSTALLS");}
 private InstallProgress running(SpudzwareMinecraftRuntime runtime,JSONObject item,boolean quest)throws Exception {
  Method base=SpudzwareMinecraftRuntime.class.getDeclaredMethod("runtimeBase",JSONObject.class);base.setAccessible(true);File file=new File((File)base.invoke(runtime,item),"install-progress.json");InstallProgress journal=new InstallProgress(file,item,quest,"VISUAL-FIXTURE");journal.begin("prepare");journal.complete("prepare",false);journal.begin("java");journal.wire(8*1024*1024);journal.transfer("java",8*1024*1024,32*1024*1024,false,false);journal.update("Downloading Java runtime",8*1024*1024,32*1024*1024);
  Field field=SpudzwareMinecraftRuntime.class.getDeclaredField("installProgress");field.setAccessible(true);field.set(runtime,journal);live().put(item.getString("id"),runtime);
  JSONObject stale=journal.snapshot(true);stale.put("status","PAUSED");JSONArray rows=stale.getJSONArray("steps");for(int n=0;n<rows.length();n++)rows.getJSONObject(n).put("status","QUEUED");RuntimeFiles.write(file,stale);
  assertEquals("DOWNLOADING",runtime.progressSnapshot(item).getString("status"));assertEquals(1,runtime.progressSnapshot(item).getInt("completedSteps"));return journal;
 }

 private void capture(QuestActivity a,String name)throws Exception {call(a,"draw",new Class[]{});Bitmap source=(Bitmap)get(a,"panelBitmap"),bitmap=Bitmap.createBitmap(source.getWidth(),source.getHeight()+32,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(0xff14101e);canvas.drawBitmap(source,0,0,null);Paint paint=new Paint(3);paint.setColor(0xffb9aecb);paint.setTextSize(16);canvas.drawText("API 29 HOST CANVAS · FIXTURE STATE · NO HEADSET / LIVE AUTH",20,source.getHeight()+23,paint);save(bitmap,name);}
 @SuppressWarnings("unchecked") private boolean enabled(QuestActivity a,int code)throws Exception{ArrayList<Integer> rows=(ArrayList<Integer>)get(a,"buttons");for(int n=0;n<rows.size();n+=5)if(rows.get(n)==code)return true;return false;}
 @Test public void renderQuestArtworkAccountsAndAuthoritativeWorker()throws Exception {
  RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().toString();
  try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
   QuestActivity a=controller.get();((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject item=NativeInstances.create("My VR sanctuary","1.20.1",1536).put("loader","forge");instances.add(item);instances.select(item.getString("id"));InstanceArtwork.mode(instances,item.getString("id"),"builtin:vr");MicrosoftAuth auth=(MicrosoftAuth)get(a,"auth");MicrosoftAuth.Snapshot profile=identity(a,auth);ContentArtwork artwork=(ContentArtwork)get(a,"artwork");artwork.requestAvatar(profile.skinUrl,image->{});for(int n=0;n<50&&artwork.cachedAvatar(profile.skinUrl)==null;n++){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertNotNull(artwork.cachedAvatar(profile.skinUrl));
   for(String page:new String[]{"Home","Instances","Microsoft","Account","Instance Image","VR Settings"}){set(a,"page",page);capture(a,"quest-"+page.toLowerCase(Locale.ROOT).replace(' ','-')+"-final.png");}
   Constructor<?> constructor=MicrosoftAuth.Snapshot.class.getDeclaredConstructors()[0];constructor.setAccessible(true);AuthProtocol.Grant grant=new AuthProtocol.Grant(new JSONObject().put("device_code","fixture-only-no-auth").put("user_code","ABCD-EFGH").put("verification_uri","https://www.microsoft.com/link").put("expires_in",900));MicrosoftAuth.Snapshot waiting=(MicrosoftAuth.Snapshot)constructor.newInstance("waiting","Visual fixture",grant,System.currentTimeMillis()+900000,null,null,"device_code","",false,false,false,0L);set(auth,"state",waiting);set(a,"page","Microsoft");capture(a,"quest-device-code-final.png");assertTrue(enabled(a,12));assertTrue(enabled(a,328));set(auth,"state",profile);
   set(a,"page","Instance Image");a.onVrAction(330);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,get(a,"artworkPage"));a.onVrAction(324);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("builtin:vanilla",InstanceArtwork.selectedMode(instances,item));capture(a,"quest-customize-second-page-final.png");
   SpudzwareMinecraftRuntime runtime=(SpudzwareMinecraftRuntime)get(a,"gameRuntime");InstallProgress journal=running(runtime,item,true);set(a,"page","Installation");capture(a,"quest-live-download-final.png");assertTrue(enabled(a,998));assertTrue(enabled(a,999));set(a,"page","Downloads");capture(a,"quest-downloads-final.png");assertTrue(enabled(a,61300));journal.stopping(true);set(a,"page","Installation");capture(a,"quest-pausing-final.png");assertFalse(enabled(a,998));journal.failed(new java.io.InterruptedIOException("Fixture pause"),"PAUSED");live().remove(item.getString("id"));capture(a,"quest-paused-final.png");
  }finally{live().clear();}
 }
}
