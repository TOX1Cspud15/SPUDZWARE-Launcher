package net.spudzware.launcher.mobile;

import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.lang.reflect.Field;
import net.spudzware.nativecore.*;
import org.json.JSONObject;
import static org.junit.Assert.*;

/** Actual production Activity/View drawing in Robolectric native graphics.
 * No device, live account, game runtime or network acceptance is implied. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk=34, qualifiers="w360dp-h720dp-xhdpi")
public final class PhoneQualityRenderTest {
    @org.junit.BeforeClass public static void offlineChecks(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public java.util.List<java.net.Proxy> select(java.net.URI uri){String h=uri.getHost();if(h!=null&&(h.equals("localhost")||h.equals("127.0.0.1")||h.equals("::1")))return java.util.Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline fixture prohibits external network requests.");}public void connectFailed(java.net.URI uri,java.net.SocketAddress address,java.io.IOException problem){}});}

    @org.junit.Before public void runtimeFixtureDirectory(){org.robolectric.RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir",org.robolectric.RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath());}

    private TextView find(View root,String label){
        if(root instanceof TextView && ((TextView)root).getText().toString().equals(label)){if(Arrays.asList("Home","Instances","Content","Host","Account").contains(label)){View parent=(View)root.getParent();if(parent instanceof ViewGroup&&((ViewGroup)parent).getChildCount()>0&&((ViewGroup)parent).getChildAt(0) instanceof PhoneUi.NavIcon)return (TextView)root;}else return (TextView)root;}
        if(root instanceof ViewGroup){ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){TextView result=find(group.getChildAt(i),label);if(result!=null)return result;}}
        return null;
    }
    private void tab(LauncherActivity activity,String label){TextView view=find(activity.getWindow().getDecorView(),label);assertNotNull(label,view);assertTrue(((View)view.getParent()).performClick());Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private void capture(LauncherActivity activity,String name,int width,int height)throws Exception{
        View view=activity.getWindow().getDecorView();view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);
        for(String label:new String[]{"Home","Instances","Content","Host","Account"}){TextView item=find(view,label);assertNotNull(label,item);assertTrue(label,item.isShown());int[] point=new int[2];item.getLocationOnScreen(point);assertTrue(label+" clipped",point[0]>=0&&point[0]+item.getWidth()<=width&&point[1]>=0&&point[1]+item.getHeight()<=height);}
        Bitmap image=Bitmap.createBitmap(width,height+36,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);canvas.drawColor(PhoneUi.BACK);view.draw(canvas);
        Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);paint.setColor(0xffafa8c1);paint.setTextSize(14);canvas.drawText("NATIVE LOCAL RENDER · NO DEVICE OR LIVE ACCOUNT",14,height+24,paint);
        File output=new File(System.getProperty("spudzware.evidence.dir"),name);output.getParentFile().mkdirs();try(FileOutputStream stream=new FileOutputStream(output)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,stream));}image.recycle();
    }
    @Test public void phoneHomeAccountHostAndBack()throws Exception{
        try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().resume().visible()){
            LauncherActivity activity=controller.get();Shadows.shadowOf(Looper.getMainLooper()).idle();capture(activity,"android-home-native-render.png",720,1440);
            tab(activity,"Account");assertNotNull(find(activity.getWindow().getDecorView(),"Accounts"));assertNull(find(activity.getWindow().getDecorView(),"Developer Microsoft setup"));capture(activity,"android-account-native-render.png",720,1440);
            activity.onBackPressed();Shadows.shadowOf(Looper.getMainLooper()).idle();assertNull(find(activity.getWindow().getDecorView(),"Accounts"));
            tab(activity,"Host");assertNotNull(find(activity.getWindow().getDecorView(),"Local Hosting"));capture(activity,"android-host-native-render.png",720,1440);
            activity.onBackPressed();Shadows.shadowOf(Looper.getMainLooper()).idle();assertNotNull(find(activity.getWindow().getDecorView(),"MY MINECRAFT INSTANCE"));
        }
    }
    @Test @Config(sdk=34,qualifiers="w720dp-h360dp-xhdpi") public void landscapeKeepsFiveTabsVisible()throws Exception{
        try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().resume().visible()){
            LauncherActivity activity=controller.get();Shadows.shadowOf(Looper.getMainLooper()).idle();capture(activity,"android-home-landscape-native-render.png",1440,720);
        }
    }
    @Test public void firstDeviceCodeAppearsAndCannotClaimOwnership()throws Exception{
        try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().resume().visible()){
            LauncherActivity activity=controller.get();Shadows.shadowOf(Looper.getMainLooper()).idle();
            Field field=LauncherActivity.class.getDeclaredField("auth");field.setAccessible(true);MicrosoftAuth old=(MicrosoftAuth)field.get(activity);
            Field callback=MicrosoftAuth.class.getDeclaredField("listener");callback.setAccessible(true);MicrosoftAuth.Listener listener=(MicrosoftAuth.Listener)callback.get(old);old.close();
            CountDownLatch waiting=new CountDownLatch(1);
            MicrosoftAuth.Transport fixture=new MicrosoftAuth.Transport(){
                public MicrosoftAuth.Response request(String url,String method,String body,String type,String bearer)throws Exception{
                    if(url.endsWith("devicecode"))return new MicrosoftAuth.Response(200,new JSONObject().put("device_code","LOCAL-RENDER-FIXTURE").put("user_code","UI-NATIVE").put("verification_uri","https://microsoft.com/devicelogin").put("expires_in",600).put("interval",60));
                    return new MicrosoftAuth.Response(400,new JSONObject().put("error","authorization_pending"));
                }
                public void cancel(){}
            };
            MicrosoftAuth auth=new MicrosoftAuth(new MicrosoftAuth.Vault(){public JSONObject read(){return null;}public void save(JSONObject v){}public void clear(){}},s->{listener.changed(s);if(s.status.equals("waiting"))waiting.countDown();},()->fixture,System::currentTimeMillis);
            field.set(activity,auth);tab(activity,"Account");TextView connect=find(activity.getWindow().getDecorView(),"Connect Microsoft");assertNotNull(connect);connect.performClick();assertTrue(waiting.await(5,TimeUnit.SECONDS));Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(find(activity.getWindow().getDecorView(),"UI-NATIVE"));assertFalse(auth.snapshot().ready());assertNull(find(activity.getWindow().getDecorView(),"ACCOUNT READY TO PLAY ✓"));capture(activity,"android-device-code-native-render.png",720,1440);
            TextView cancel=find(activity.getWindow().getDecorView(),"Cancel");assertNotNull(cancel);cancel.performClick();Shadows.shadowOf(Looper.getMainLooper()).idle();assertNull(find(activity.getWindow().getDecorView(),"UI-NATIVE"));
        }
    }
}
