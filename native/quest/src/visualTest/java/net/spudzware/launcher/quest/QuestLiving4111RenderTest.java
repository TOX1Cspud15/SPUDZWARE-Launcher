package net.spudzware.launcher.quest;
import android.graphics.*;import android.os.Looper;import android.content.*;
import net.spudzware.nativecore.*;import net.spudzware.nativecore.runtime.*;
import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.android.controller.ActivityController;
import java.io.*;import java.lang.reflect.*;import java.net.*;import java.util.*;import static org.junit.Assert.*;
/** Actual production panel drawing in synthetic host state; never live account or headset evidence. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29)
public class QuestLiving4111RenderTest {
 static ProxySelector proxy;
 @BeforeClass public static void offline(){proxy=ProxySelector.getDefault();ProxySelector.setDefault(new ProxySelector(){public List<java.net.Proxy> select(URI u){throw new IllegalStateException("Offline visual fixture");}public void connectFailed(URI u,SocketAddress a,IOException e){}});}
 @AfterClass public static void restore(){ProxySelector.setDefault(proxy);}
 static Object get(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 static void set(Object o,String n,Object v)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v);}
 static Object call(Object o,String n)throws Exception{Method m=o.getClass().getDeclaredMethod(n);m.setAccessible(true);return m.invoke(o);}
 static class Installed extends SpudzwareMinecraftRuntime {
  Installed(Context c,NativeInstances i)throws Exception{super(c,i,true,new RuntimeDevice("arm64-v8a",29,0x30002,8192),RuntimeManifest.load(c),c.getFilesDir());}
  @Override public InstanceInstallState state(JSONObject i){return InstanceInstallState.INSTALLED;}
  @Override public JSONObject installed(JSONObject i){return new JSONObject();}
  @Override public JSONObject savedReceipt(JSONObject i){return new JSONObject();}
  @Override public boolean resumable(JSONObject i){return false;}
 }
 void capture(QuestActivity a,String name)throws Exception{call(a,"draw");File d=new File(System.getProperty("spudzware.project.root"),"Reports/quest-living4111");try(OutputStream out=new FileOutputStream(new File(d,name))){assertTrue(((Bitmap)get(a,"panelBitmap")).compress(Bitmap.CompressFormat.PNG,100,out));}}
 @SuppressWarnings("unchecked") boolean button(QuestActivity a,int action)throws Exception{ArrayList<Integer>b=(ArrayList<Integer>)get(a,"buttons");for(int i=0;i<b.size();i+=5)if(b.get(i)==action)return true;return false;}
 @Test public void installedUnverifiedHomeHasPlayAndAppearanceControlsUseOriginalTargetMap()throws Exception {
  RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().toString();
  try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
   QuestActivity a=controller.get();((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);set(a,"notice","");
   MicrosoftAuth auth=(MicrosoftAuth)get(a,"auth");auth.close();Constructor<?> ctor=MicrosoftAuth.Snapshot.class.getDeclaredConstructors()[0];ctor.setAccessible(true);
   set(auth,"state",ctor.newInstance("connected","Synthetic visual fixture",null,0L,"SpudPlayer","00000000000000000000000000000000","complete","",true,true,true,System.currentTimeMillis()+3600000));
   NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject recipe=QuestVersionManifest.load(a).profile("26.3","fabric");recipe.put("status","EXPERIMENTAL");recipe.getJSONObject("validation").put("headsetPassed",false);
   JSONObject item=QuestVRCompatibilityResolver.select(NativeInstances.create("My VR World","26.3",2048),recipe,"MANUAL");instances.add(item);instances.select(item.getString("id"));
   ((SharedPreferences)get(a,"comfort")).edit().putString("instance",item.getString("id")).apply();set(a,"gameRuntime",new Installed(a,instances));
   ((QuestRuntimeOwnership)get(a,"gameOwner")).rejected();
   set(a,"page","Home");set(a,"busy",false);set(a,"resumed",true);set(a,"closed",false);set(a,"availableStorage",20L*1024*1024*1024);
   assertFalse("Host must not own a JVM in a menu fixture",QuestRuntimeHost.blocksHome());
   try(OutputStream out=new FileOutputStream(new File(System.getProperty("spudzware.project.root"),"Reports/quest-living4111/FALLBACK_SKIN.png"))){assertTrue(QuestPlayerSkin.fallback().compress(Bitmap.CompressFormat.PNG,100,out));}
   capture(a,"HOME_PANEL.png");for(int retry=0;retry<3&&!button(a,1);retry++){((java.util.concurrent.ExecutorService)get(a,"worker")).submit(()->{}).get(30,java.util.concurrent.TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();capture(a,"HOME_PANEL.png");}assertTrue("Home actions="+get(a,"buttons")+" gameOwner="+get(a,"gameOwner"),button(a,1));assertFalse(button(a,5712));
   set(a,"page","Launcher Appearance");capture(a,"APPEARANCE_PANEL.png");for(int id=5901;id<=5908;id++)assertTrue(button(a,id));
   SharedPreferences timePreferences=(SharedPreferences)get(a,"comfort");Map<String,?> beforeTime=new HashMap<>(timePreferences.getAll());
   for(int preset=0;preset<3;preset++){
    a.onVrAction(5906+preset);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(preset,QuestEnvironmentTime.preset(timePreferences));
    assertEquals(preset,QuestEnvironmentTime.preset(a.getApplicationContext().getSharedPreferences("vr-comfort",0)));
    capture(a,"APPEARANCE_"+QuestEnvironmentTime.label(preset).toUpperCase(Locale.ROOT)+".png");
    Map<String,Object> afterTime=new HashMap<>(timePreferences.getAll());afterTime.remove(QuestEnvironmentTime.KEY);assertEquals(beforeTime,afterTime);
    for(int id=5901;id<=5908;id++)assertTrue(button(a,id));assertTrue(button(a,318));assertTrue(button(a,0));
    ArrayList<Integer> hit=(ArrayList<Integer>)get(a,"buttons");
    for(int i=0;i<hit.size();i+=5){int id=hit.get(i);if(id<5901||id>5908)continue;assertTrue(hit.get(i+3)>=48&&hit.get(i+4)>=48);
     for(int j=i+5;j<hit.size();j+=5){int other=hit.get(j);if(other<5901||other>5908)continue;assertFalse(new Rect(hit.get(i+1),hit.get(i+2),hit.get(i+1)+hit.get(i+3),hit.get(i+2)+hit.get(i+4)).intersect(new Rect(hit.get(j+1),hit.get(j+2),hit.get(j+1)+hit.get(j+3),hit.get(j+2)+hit.get(j+4))));}
    }
   }
   a.onVrAction(5907);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(1,QuestEnvironmentTime.preset(timePreferences));
   a.onVrAction(5901);Shadows.shadowOf(Looper.getMainLooper()).idle();a.onVrAction(5904);Shadows.shadowOf(Looper.getMainLooper()).idle();SharedPreferences prefs=(SharedPreferences)get(a,"comfort");assertEquals(0,QuestHomeAppearance.side(prefs));assertEquals(1,QuestHomeAppearance.pose(prefs));capture(a,"APPEARANCE_LEFT_SEATED.png");
   set(a,"playReviewProfile",recipe);set(a,"page","Play Review");capture(a,"PLAY_REVIEW_PANEL.png");assertTrue(button(a,5713));
  }
 }
}
