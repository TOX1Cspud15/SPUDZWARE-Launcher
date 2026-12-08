package net.spudzware.launcher.quest;
import android.graphics.*;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import java.lang.reflect.*;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk=29)
public class QuestVersionUi4083Test {
 private void set(Object a,String name,Object value)throws Exception{Field f=QuestActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(a,value);}
 private Object call(Object a,String name,Class<?>[] types,Object...args)throws Exception{Method m=QuestActivity.class.getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(a,args);}
 @Test public void catalogueAndNumericSearchRenderWithoutStartingAnyRuntime()throws Exception {
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();NativeCatalog catalog=new NativeCatalog(RuntimeEnvironment.getApplication(),new NativeInstances(RuntimeEnvironment.getApplication()));
  try {
   set(a,"page","VR Versions");set(a,"settings",new NativeSettings(RuntimeEnvironment.getApplication(),true));set(a,"instances",new NativeInstances(RuntimeEnvironment.getApplication()));set(a,"catalog",catalog);
   set(a,"questManifest",QuestVersionManifest.load(RuntimeEnvironment.getApplication()));
   File root=new File(System.getProperty("spudzware.project.root"));JSONObject index=new JSONObject(new String(Files.readAllBytes(new File(root,"Reports/version-support4083/upstream/mojang.json").toPath()),java.nio.charset.StandardCharsets.UTF_8));
   set(a,"versions",new MinecraftVersions(index).all);JSONArray rows=(JSONArray)call(a,"filteredVersions",new Class[]{});assertTrue(rows.length()>100);assertEquals(index.getJSONObject("latest").getString("release"),rows.getJSONObject(0).getString("minecraftVersion"));set(a,"vrChoices",rows);
   File output=new File(System.getProperty("spudzware.evidence.dir"));output.mkdirs();
   Bitmap b=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(b);c.drawColor(Color.rgb(12,10,20));call(a,"vrVersionsPage",new Class[]{Canvas.class},c);
   java.util.Set<Integer> colors=new java.util.HashSet<>();for(int x=60;x<1220;x+=13)for(int y=180;y<670;y+=11)colors.add(b.getPixel(x,y));assertTrue("Native canvas must paint actual browser content",colors.size()>20);
   try(FileOutputStream f=new FileOutputStream(new File(output,"quest4083-version-picker.png"))){b.compress(Bitmap.CompressFormat.PNG,100,f);}b.recycle();
   set(a,"searchOrigin","VR Versions");set(a,"search","26.3");set(a,"versionNumberKeys",true);
   b=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);c=new Canvas(b);c.drawColor(Color.rgb(12,10,20));call(a,"searchPage",new Class[]{Canvas.class},c);
   try(FileOutputStream f=new FileOutputStream(new File(output,"quest4083-version-search.png"))){b.compress(Bitmap.CompressFormat.PNG,100,f);}b.recycle();
  }finally{Field f=QuestActivity.class.getDeclaredField("worker");f.setAccessible(true);((ExecutorService)f.get(a)).shutdownNow();catalog.close();}
 }
}
