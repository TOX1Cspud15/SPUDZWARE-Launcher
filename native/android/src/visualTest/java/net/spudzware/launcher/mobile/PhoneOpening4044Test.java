package net.spudzware.launcher.mobile;

import android.app.*;
import android.graphics.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.io.*;
import java.lang.reflect.*;
import java.time.Duration;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29,qualifiers="w360dp-h780dp-xhdpi")
public class PhoneOpening4044Test {
    private ActivityController<LauncherActivity> controller;private LauncherActivity a;private MicrosoftAuth auth;
    private static Field field(Class<?> c,String n)throws Exception{Field f=c.getDeclaredField(n);f.setAccessible(true);return f;}
    private static Object get(Object o,String n)throws Exception{return field(o.getClass(),n).get(o);}
    private static void set(Object o,String n,Object v)throws Exception{field(o.getClass(),n).set(o,v);}
    private void render()throws Exception{Method m=LauncherActivity.class.getDeclaredMethod("render");m.setAccessible(true);m.invoke(a);}
    private void state(String status)throws Exception{
        Constructor<?> c=MicrosoftAuth.Snapshot.class.getDeclaredConstructors()[0];c.setAccessible(true);
        boolean ready="connected".equals(status);Object s=c.newInstance(status,"Fixture",null,0L,ready?"Player":null,ready?"12345678123412341234123456789abc":null,ready?"complete":"restore","",ready,ready,ready,ready?System.currentTimeMillis()+600000:0L);
        set(auth,"state",s);Method m=LauncherActivity.class.getDeclaredMethod("accountChanged",MicrosoftAuth.Snapshot.class);m.setAccessible(true);m.invoke(a,s);
    }
    private View root(){return a.getWindow().getDecorView();}
    private View tag(String tag){return root().findViewWithTag(tag);}
    private static TextView text(View v,String target){if(v instanceof TextView&&((TextView)v).getText().toString().equals(target))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView t=text(((ViewGroup)v).getChildAt(i),target);if(t!=null)return t;}return null;}
    @BeforeClass public static void offline(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI uri){if(Arrays.asList("localhost","127.0.0.1","::1").contains(uri.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline UI fixture");}public void connectFailed(java.net.URI u,java.net.SocketAddress s,IOException e){}});}
    @Before public void setup()throws Exception{
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath();
        controller=Robolectric.buildActivity(LauncherActivity.class).create().start().visible();a=controller.get();
        auth=(MicrosoftAuth)get(a,"auth");auth.close();((NativeStartup)get(a,"startup")).close();((net.spudzware.nativecore.update.LauncherUpdateClient)get(a,"updater")).close();
        Shadows.shadowOf(Looper.getMainLooper()).idle();set(a,"opening",new PhoneStartupPolicy());state("restoring");render();
    }
    @After public void close(){if(controller!=null)controller.close();}
    @Test public void actualActivityShowsOpeningUntilAccountRestoreFinishesWithoutMinimumDelay()throws Exception{
        assertNotNull(tag("phone-account-startup"));assertNotNull(tag("startup-logo"));assertNull(text(root(),"MY MINECRAFT INSTANCE"));
        PhoneStartupScreen same=(PhoneStartupScreen)tag("phone-account-startup");state("authorizing");assertSame(same,tag("phone-account-startup"));
        capture("MOBILE-STARTUP.png",720,1560);state("connected");assertNull(tag("phone-account-startup"));assertNotNull(text(root(),"MY MINECRAFT INSTANCE"));assertTrue(auth.snapshot().ready());
        state("authorizing");assertNull(tag("phone-account-startup"));assertFalse(auth.snapshot().ready());
    }
    @Test public void offlineDoesNotTrapHomeOrPretendAccountIsReady()throws Exception{
        state("error");assertNull(tag("phone-account-startup"));assertNotNull(text(root(),"MY MINECRAFT INSTANCE"));assertFalse(auth.snapshot().ready());
    }
    @Test public void longRestoreOffersAccountWithoutGrantingPlay()throws Exception{
        View escape=tag("startup-open-account");assertEquals(View.GONE,escape.getVisibility());
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15));assertEquals(View.VISIBLE,escape.getVisibility());escape.performClick();
        assertNull(tag("phone-account-startup"));assertNotNull(text(root(),"Accounts"));assertFalse(auth.snapshot().ready());assertNull(Shadows.shadowOf(a).getNextStartedActivity());
    }
    @Test @Config(sdk=26) public void olderAndroidRetainsStaticOfficialLogo()throws Exception{assertNotNull(((ImageView)tag("startup-logo")).getDrawable());state("disconnected");assertNull(tag("phone-account-startup"));}
    @Test @Config(qualifiers="w720dp-h360dp-xhdpi") public void landscapeAndLargerTextRemainScrollable()throws Exception{
        android.content.res.Configuration c=new android.content.res.Configuration(a.getResources().getConfiguration());c.fontScale=1.3f;a.getResources().updateConfiguration(c,a.getResources().getDisplayMetrics());
        capture("MOBILE-STARTUP-LANDSCAPE.png",1440,720);assertNotNull(tag("startup-open-account"));state("cancelled");assertFalse(auth.snapshot().ready());assertNull(tag("phone-account-startup"));
    }
    @Test public void missingDiscordCannotRequireSignInOrLeaveNativePresenceActive()throws Exception{
        assertTrue(PhoneDiscordPresence.enabled(a));PhoneDiscordPresence.enabled(a,false);assertFalse(PhoneDiscordPresence.enabled(a));PhoneDiscordPresence.enabled(a,true);
        controller.resume();state("connected");controller.pause();Shadows.shadowOf(Looper.getMainLooper()).idle();assertNotNull(text(root(),"MY MINECRAFT INSTANCE"));
    }
    @Test public void packagedAnimationDecodesAsAnimatedWebpAndStopsWhenClosed()throws Exception{
        android.graphics.drawable.Drawable d=android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(a.getAssets(),"launcher/startup-logo.webp"));
        assertTrue(d instanceof android.graphics.drawable.AnimatedImageDrawable);assertEquals(384,d.getIntrinsicWidth());assertEquals(384,d.getIntrinsicHeight());
        PhoneStartupScreen screen=(PhoneStartupScreen)tag("phone-account-startup");set(screen,"animation",d);screen.foreground(true);assertTrue(((android.graphics.drawable.AnimatedImageDrawable)d).isRunning());screen.foreground(false);assertFalse(((android.graphics.drawable.AnimatedImageDrawable)d).isRunning());screen.close();assertFalse(((android.graphics.drawable.AnimatedImageDrawable)d).isRunning());
    }
    private void capture(String name,int w,int h)throws Exception{
        View v=root();v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));v.layout(0,0,w,h);
        Bitmap b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);v.draw(new Canvas(b));File dir=new File(System.getProperty("spudzware.current.evidence.dir"));dir.mkdirs();try(FileOutputStream out=new FileOutputStream(new File(dir,name))){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
    }
}
