package net.spudzware.launcher.mobile;

import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.lang.reflect.*;
import java.nio.file.Files;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34,qualifiers="w360dp-h720dp-xhdpi")
public final class LauncherFlowTest {
    @BeforeClass public static void offline(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI u){if(Arrays.asList("localhost","127.0.0.1","::1").contains(u.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Controlled UI test prohibits external requests");}public void connectFailed(java.net.URI u,java.net.SocketAddress a,IOException e){}});}
    private Object get(Object o,String key)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String key,Object value)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);}
    private void call(Object o,String name)throws Exception{Method m=o.getClass().getDeclaredMethod(name);m.setAccessible(true);m.invoke(o);}
    private View find(View v,String text){if(v instanceof TextView&&((TextView)v).getText().toString().equals(text))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View match=find(((ViewGroup)v).getChildAt(i),text);if(match!=null)return match;}return null;}
    private View description(View v,String label){if(v.getContentDescription()!=null&&v.getContentDescription().toString().equals(label))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View found=description(((ViewGroup)v).getChildAt(i),label);if(found!=null)return found;}return null;}
    private void click(View root,String text){View v=find(root,text);assertNotNull(text,v);assertTrue(text,v.isEnabled());v.performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private void waitEditor(InstanceEditor editor)throws Exception{long until=System.nanoTime()+10_000_000_000L;while((Boolean)get(editor,"busy")&&System.nanoTime()<until){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertFalse((Boolean)get(editor,"busy"));}
    private void capture(View view,String name,int width,int height)throws Exception{view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);Shadows.shadowOf(Looper.getMainLooper()).idle();Bitmap image=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(image);c.drawColor(PhoneUi.BACK);view.draw(c);File dir=new File(System.getProperty("spudzware.evidence.dir"));dir.mkdirs();try(OutputStream out=new FileOutputStream(new File(dir,name))){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}image.recycle();}
    private static final class Catalog extends NativeCatalog {
        String resolvedMinecraft;
        Catalog(LauncherActivity activity,NativeInstances instances){super(activity,instances);}
        @Override public JSONArray officialVersions(boolean force,boolean snapshots)throws Exception{return new JSONArray().put(new JSONObject().put("id","1.21.1").put("type","release")).put(new JSONObject().put("id","1.20.1").put("type","release"));}
        @Override public String latestRelease(){return "1.21.1";}
        @Override public JSONObject requirements(JSONObject entry)throws Exception{return new JSONObject().put("minecraftVersion",entry.getString("id")).put("javaMajor",entry.optString("id").equals("1.21.1")?21:17);}
        @Override public JSONArray loaderAvailability(String mc)throws Exception{
            resolvedMinecraft=mc;JSONArray out=new JSONArray();for(String type:ContentPolicy.LOADERS)out.put(new JSONObject().put("type",type).put("status","AVAILABLE · CONTROLLED TEST").put("upstreamAvailable",true).put("versions",type.equals("vanilla")?new JSONArray():new JSONArray().put(new JSONObject().put("version","TEST-ONLY-2").put("stable",true)).put(new JSONObject().put("version","TEST-ONLY-1").put("stable",true))));return out;
        }
    }
    @Test public void fiveLoaderChoicesNextApplyPersistAndKeepEveryUserFolder()throws Exception{
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir");
        try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().visible()){
            LauncherActivity a=controller.get();((NativeStartup)get(a,"startup")).close();NativeInstances model=(NativeInstances)get(a,"instances");JSONObject p=NativeInstances.create("SPUDZ SMP","1.20.1",2048);model.add(p);model.select(p.getString("id"));
            File world=new File(model.gameDirectory(p.getString("id")),"saves/keep/level.dat");world.getParentFile().mkdirs();Files.write(world.toPath(),"USER WORLD".getBytes());
            Catalog catalog=new Catalog(a,model);((InstanceEditor)get(a,"instanceEditor")).close();InstanceEditor editor=new InstanceEditor(a,model,catalog,new NativeSettings(a,true),()->{try{return model.selected("");}catch(Exception e){throw new RuntimeException(e);}},()->{try{call(a,"render");}catch(Exception e){throw new RuntimeException(e);}});set(a,"instanceEditor",editor);
            for(String type:ContentPolicy.LOADERS){editor.open(false,false);waitEditor(editor);LinearLayout body=(LinearLayout)get(editor,"body");View choice=description(body,"Choose "+type+(model.selected("").optString("loader").equals(type)?", selected":""));assertNotNull(type,choice);choice.performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(type,get(editor,"loader"));assertEquals("1.20.1",catalog.resolvedMinecraft);if(type.equals("quilt"))capture(((android.app.AlertDialog)get(editor,"dialog")).getWindow().getDecorView(),"android-loader-selected.png",720,1440);
                String before=model.selected("").optString("loader");click(body,"NEXT · Review changes");waitEditor(editor);assertEquals(before,model.selected("").optString("loader"));if(type.equals("quilt"))capture(((android.app.AlertDialog)get(editor,"dialog")).getWindow().getDecorView(),"android-apply-review.png",720,1440);
                click(body,"APPLY CHANGES");waitEditor(editor);JSONObject saved=new NativeInstances(a).selected("");assertEquals(type,saved.getString("loader"));assertEquals(p.getString("id"),saved.getString("id"));assertEquals(type.equals("vanilla")?"":"TEST-ONLY-2",saved.getString("loaderVersion"));assertEquals(1,model.read().length());assertEquals("USER WORLD",new String(Files.readAllBytes(world.toPath())));assertFalse(new File(model.directory(p.getString("id")),"runtime4010/install-state.json").exists());
            }
            call(a,"render");capture(a.getWindow().getDecorView(),"android-home-current.png",720,1440);
        }
    }
    @Test public void createReviewVersionSelectionAndInstanceSwitchRemainSeparateFromInstallation()throws Exception{
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir");
        try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().visible()){
            LauncherActivity a=controller.get();((NativeStartup)get(a,"startup")).close();NativeInstances model=(NativeInstances)get(a,"instances");Catalog catalog=new Catalog(a,model);InstanceEditor editor=new InstanceEditor(a,model,catalog,new NativeSettings(a,true),()->null,()->{try{call(a,"render");}catch(Exception e){throw new RuntimeException(e);}});
            editor.open(true,true);waitEditor(editor);LinearLayout body=(LinearLayout)get(editor,"body");((EditText)description(body,"Instance name")).setText("Vanilla Test");click(body,"NEXT · Choose loader");waitEditor(editor);click(body,"NEXT · Review changes");waitEditor(editor);assertEquals(0,model.read().length());click(body,"CREATE INSTANCE");waitEditor(editor);JSONObject one=model.selected("");assertEquals("Vanilla Test",one.getString("name"));assertEquals("1.21.1",one.getString("minecraftVersion"));assertEquals("vanilla",one.getString("loader"));
            JSONObject two=NativeInstances.create("Quest VR","1.20.1",2048).put("loader","fabric").put("loaderVersion","TEST-ONLY-1");model.add(two);call(a,"render");View root=a.getWindow().getDecorView();View selector=description(root,"Choose Minecraft instance");assertNotNull(selector);selector.performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();android.app.AlertDialog picker=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();capture(picker.getWindow().getDecorView(),"android-instance-selector.png",720,1440);View row=find(picker.getWindow().getDecorView(),"Quest VR\nMinecraft 1.20.1 · FABRIC TEST-ONLY-1\nNOT INSTALLED");assertNotNull(row);row.performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(two.getString("id"),new NativeInstances(a).selected("").getString("id"));capture(a.getWindow().getDecorView(),"android-home-second.png",720,1440);editor.close();
        }
    }
}
