package net.spudzware.launcher.mobile;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.lang.reflect.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34,qualifiers="w360dp-h720dp-xhdpi")
public final class InstanceSelectionRenderTest {
    @org.junit.BeforeClass public static void offlineChecks(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public java.util.List<java.net.Proxy> select(java.net.URI uri){String h=uri.getHost();if(h!=null&&(h.equals("localhost")||h.equals("127.0.0.1")||h.equals("::1")))return java.util.Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline fixture prohibits external network requests.");}public void connectFailed(java.net.URI uri,java.net.SocketAddress address,java.io.IOException problem){}});}

    @org.junit.Before public void runtimeFixtureDirectory(){org.robolectric.RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir",org.robolectric.RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath());}

    private void set(Object a,String name,Object value)throws Exception{Field f=a.getClass().getDeclaredField(name);f.setAccessible(true);f.set(a,value);}
    private Object get(Object a,String name)throws Exception{Field f=a.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(a);}
    private Button button(View root,String label){if(root instanceof Button&&((Button)root).getText().toString().equals(label))return (Button)root;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){Button found=button(((ViewGroup)root).getChildAt(i),label);if(found!=null)return found;}return null;}
    @Test public void phoneHomeAndInstancesShowPersistentSelectionWithPlayAndChangeInstance()throws Exception{try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().visible()){
        LauncherActivity a=controller.get();((NativeStartup)get(a,"startup")).close();set(a,"startupDismissed",true);NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject first=NativeInstances.create("Phone One","1.21.10",768),second=NativeInstances.create("Phone Two","1.21.8",768);instances.add(first);instances.add(second);instances.select(second.getString("id"));Method render=LauncherActivity.class.getDeclaredMethod("render");render.setAccessible(true);render.invoke(a);View root=a.getWindow().getDecorView();assertNotNull(button(root,"Connect Microsoft"));Button change=button(root,"Change instance");assertNotNull(change);assertEquals(second.getString("id"),new NativeInstances(a).selected("").getString("id"));root.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1440,View.MeasureSpec.EXACTLY));root.layout(0,0,720,1440);Bitmap b=Bitmap.createBitmap(720,1480,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(b);root.draw(canvas);Paint p=new Paint(3);p.setColor(PhoneUi.MUTED);p.setTextSize(14);canvas.drawText("ACTUAL ANDROID UI · LOCAL FIXTURE · NO PHONE",12,1462,p);File file=new File(System.getProperty("spudzware.current.evidence.dir"),"android-selected-instance-current.png");file.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(file)){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));}b.recycle();change.performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("Instances",get(a,"page"));assertNotNull(button(a.getWindow().getDecorView(),"Selected ✓"));}}
}
