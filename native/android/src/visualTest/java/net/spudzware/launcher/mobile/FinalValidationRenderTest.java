package net.spudzware.launcher.mobile;

import android.app.*;import android.graphics.*;import android.os.Looper;import android.view.*;import android.widget.*;
import net.spudzware.nativecore.*;import net.spudzware.nativecore.runtime.*;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.android.controller.ActivityController;import java.io.*;import java.lang.reflect.*;import java.nio.file.*;import java.util.*;import static org.junit.Assert.*;

/** Production views with a public skin and injected worker fixture. Not a device or auth test. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=28,qualifiers="w360dp-h720dp-xhdpi")
public final class FinalValidationRenderTest {

 private Object get(Object o,String key)throws Exception{Class<?> type=o instanceof Class?(Class<?>)o:o.getClass();Field f=type.getDeclaredField(key);f.setAccessible(true);return f.get(o instanceof Class?null:o);}
 private void set(Object o,String key,Object value)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);}
 private Object call(Object o,String key,Class<?>[] types,Object...args)throws Exception{Method m=o.getClass().getDeclaredMethod(key,types);m.setAccessible(true);return m.invoke(o,args);}
 @BeforeClass public static void offline(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI u){if("localhost".equals(u.getHost())||"127.0.0.1".equals(u.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline UI fixture");}public void connectFailed(java.net.URI u,java.net.SocketAddress a,IOException e){}});}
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

 private void capture(View view,String name)throws Exception {Shadows.shadowOf(Looper.getMainLooper()).idle();view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1440,View.MeasureSpec.EXACTLY));view.layout(0,0,720,1440);Bitmap bitmap=Bitmap.createBitmap(720,1480,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(PhoneUi.BACK);view.draw(canvas);Paint paint=new Paint(3);paint.setColor(0xffb9aecb);paint.setTextSize(16);canvas.drawText("API 28 HOST RENDER · FIXTURE STATE · NO DEVICE / LIVE AUTH",16,1465,paint);save(bitmap,name);}
 @Test public void renderCurrentPhoneAndLiveProgress()throws Exception {
  RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().toString();
  try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().resume().visible()){
   LauncherActivity a=controller.get();((NativeStartup)get(a,"startup")).close();NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject item=NativeInstances.create("Survival sanctuary","1.20.1",1536);instances.add(item);instances.select(item.getString("id"));InstanceArtwork.mode(instances,item.getString("id"),"builtin:survival");identity(a,(MicrosoftAuth)get(a,"auth"));
   for(String page:new String[]{"Home","Instances","Account","Downloads"}){call(a,"navigate",new Class[]{String.class},page);Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(100);Shadows.shadowOf(Looper.getMainLooper()).idle();capture(a.getWindow().getDecorView(),"android-"+page.toLowerCase(Locale.ROOT)+"-final.png");}
   call(a,"profileImage",new Class[]{JSONObject.class},item);AlertDialog image=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();capture(image.getWindow().getDecorView(),"android-customize-final.png");image.dismiss();
   RuntimeScreen screen=(RuntimeScreen)get(a,"runtimeScreen");InstallProgress journal=running(screen.runtime,item,false);
   call(screen,"operationDialog",new Class[]{JSONObject.class,String.class},item,"Installation");AlertDialog dialog=(AlertDialog)get(screen,"dialog");call(screen,"renderProgress",new Class[]{});TextView label=(TextView)get(screen,"overallLabel");assertTrue(label.getText().toString().startsWith("DOWNLOADING"));assertTrue(label.getText().toString().contains("1 / 9"));capture(dialog.getWindow().getDecorView(),"android-live-download-final.png");dialog.dismiss();assertEquals("DOWNLOADING",screen.runtime.progressSnapshot(item).getString("status"));live().remove(item.getString("id"));
  }finally{live().clear();}
 }
}
