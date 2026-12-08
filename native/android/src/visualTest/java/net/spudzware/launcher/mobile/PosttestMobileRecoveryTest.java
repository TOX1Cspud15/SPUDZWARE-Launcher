package net.spudzware.launcher.mobile;
import android.app.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.zip.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=28) @LooperMode(LooperMode.Mode.PAUSED)
public class PosttestMobileRecoveryTest {
 private Activity activity;private NativeInstances store;private ContentScreen screen;private JSONObject instance;
 @Before public void setup()throws Exception {activity=Robolectric.buildActivity(Activity.class).setup().get();store=new NativeInstances(activity);instance=NativeInstances.create("Recovery pack","1.20.1",1536).put("loader","forge").put("loaderVersion","47.4.10").put("modpackProjectId","test-pack").put("modpackInstallState","NEEDS ATTENTION");store.add(instance);screen=new ContentScreen(activity,store,()->instance,s->{},s->{},()->true,()->{});}
 @After public void close(){if(screen!=null)screen.close();if(activity!=null)activity.finish();}
 private Button button(View view,String text){if(view instanceof Button&&((Button)view).getText().toString().equals(text))return (Button)view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int n=0;n<group.getChildCount();n++){Button found=button(group.getChildAt(n),text);if(found!=null)return found;}}return null;}
 @Test public void activeAndPausedCardsUseRealWorkerControlsAndCancelKeepsWorld()throws Exception {
  JSONObject plan=new JSONObject().put("pack",true).put("instanceId",instance.getString("id")).put("files",new JSONArray());CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);Thread worker=new Thread(()->{try{NativeOperations.run(activity.getFilesDir(),plan,null,()->{},progress->{entered.countDown();while(release.getCount()>0)try{release.await();}catch(InterruptedException ignored){}throw new InterruptedIOException("stopped");});}catch(Exception ignored){}});worker.start();assertTrue(entered.await(5,TimeUnit.SECONDS));
  LinearLayout parent=new LinearLayout(activity);JSONObject active=NativeOperations.list(activity.getFilesDir()).getJSONObject(0);screen.operationCard(parent,active);assertNotNull(button(parent,"PAUSE"));assertNotNull(button(parent,"CANCEL"));assertNull(button(parent,"RESUME"));button(parent,"PAUSE").performClick();assertTrue(NativeOperations.list(activity.getFilesDir()).getJSONObject(0).getBoolean("workerActive"));release.countDown();worker.join(5000);assertFalse(worker.isAlive());
  JSONObject stopped=NativeOperations.list(activity.getFilesDir()).getJSONObject(0);assertEquals("PAUSED",stopped.getString("status"));parent.removeAllViews();screen.operationCard(parent,stopped);assertNotNull(button(parent,"RESUME"));assertNull(button(parent,"PAUSE"));File world=new File(store.gameDirectory(instance.getString("id")),"saves/kept/level.dat");world.getParentFile().mkdirs();Files.write(world.toPath(),new byte[]{7});button(parent,"CANCEL").performClick();assertTrue(world.isFile());assertEquals("CANCELLED",NativeOperations.list(activity.getFilesDir()).getJSONObject(0).getString("status"));
 }
 private File forge(File folder,String id,String mc)throws Exception {File file=new File(folder,id+".jar");folder.mkdirs();try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(file))){out.putNextEntry(new ZipEntry("META-INF/mods.toml"));out.write(("[[mods]]\nmodId=\""+id+"\"\nversion=\"1.0.0\"\n[[dependencies."+id+"]]\nmodId=\"minecraft\"\nmandatory=true\nversionRange=\"["+mc+"]\"\nside=\"CLIENT\"\n").getBytes("UTF-8"));out.closeEntry();}return file;}
 @Test public void readonlyResolveAndExplicitApplyWorkWithAndroidJsonProof()throws Exception {
  String id=instance.getString("id");File stage=new File(store.directory(id),"content-staging/"+UUID.randomUUID());stage.mkdirs();LinkedHashMap<String,File> prepared=new LinkedHashMap<>(),desired=new LinkedHashMap<>();
  for(String mod:new String[]{"keepa","keepb","keepc","chunksfadein"}){File file=forge(new File(stage,"pack/mods"),mod,mod.equals("chunksfadein")?"1.21.1":"1.20.1");prepared.put("mods/"+file.getName(),file);desired.put(file.getName(),file);}
  PackStaging.retain(store,id,stage,prepared,desired,new JSONObject(),instance,17,new IOException("Minecraft dependency version conflict"));String jobId=UUID.randomUUID().toString();JSONObject job=new JSONObject().put("id",jobId).put("kind","modpack").put("name","Recovery pack").put("instanceId",id).put("minecraftVersion","1.20.1").put("loader","forge").put("status","NEEDS ATTENTION").put("error","Minecraft dependency version conflict");RuntimeFiles.write(new File(activity.getFilesDir(),"operations/"+jobId+".json"),job);
  LinearLayout parent=new LinearLayout(activity);screen.operationCard(parent,job);Button resolve=button(parent,"RESOLVE");assertNotNull(resolve);resolve.performClick();AlertDialog dialog=null;long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);while(System.nanoTime()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();dialog=ShadowAlertDialog.getLatestAlertDialog();if(dialog!=null&&dialog.isShowing())break;Thread.sleep(20);}assertNotNull(dialog);assertTrue(dialog.isShowing());assertTrue(desired.get("chunksfadein.jar").isFile());String text=((TextView)dialog.findViewById(android.R.id.message)).getText().toString();assertTrue(text.contains("chunksfadein"));assertFalse(text.contains("_parents"));assertFalse(text.contains("\"facts\""));Button apply=dialog.getButton(AlertDialog.BUTTON_POSITIVE);assertTrue(apply.isEnabled());apply.performClick();
  end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);while(desired.get("chunksfadein.jar").exists()&&System.nanoTime()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(20);}Shadows.shadowOf(Looper.getMainLooper()).idle();assertFalse(desired.get("chunksfadein.jar").exists());assertEquals("PAUSED",store.get(id).getString("modpackInstallState"));assertEquals(1,store.get(id).getJSONArray("modpackResolutions").length());assertEquals("PAUSED",NativeOperations.list(activity.getFilesDir()).getJSONObject(0).getString("status"));
 }
}
