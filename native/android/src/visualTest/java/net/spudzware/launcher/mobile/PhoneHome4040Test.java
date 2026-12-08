package net.spudzware.launcher.mobile;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowAlertDialog;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

/** Production phone Activity and click paths. Controlled data, no phone/game/server. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29,qualifiers="w360dp-h780dp-xhdpi")
public class PhoneHome4040Test {
    private ActivityController<LauncherActivity> controller;private LauncherActivity activity;
    private NativeInstances instances;private JSONObject instance;private UiRuntime runtime;
    static class UiRuntime extends SpudzwareMinecraftRuntime {
        InstanceInstallState fixtureState=InstanceInstallState.INSTALLED;int validations,preparations;
        UiRuntime(Activity a,NativeInstances i)throws Exception{super(a,i,false,new RuntimeDevice("arm64-v8a",34,0x30002,8192),RuntimeManifest.load(a),new File(a.getCacheDir(),"native-ui-fixture"));}
        @Override public InstanceInstallState state(JSONObject i){return fixtureState;}
        @Override public JSONObject savedReceipt(JSONObject i){try{return fixtureState==InstanceInstallState.INSTALLED?new JSONObject().put("coreFingerprint",coreFingerprint(i)):null;}catch(Exception e){throw new AssertionError(e);}}
        @Override public boolean resumable(JSONObject i){return false;}
        @Override public JSONObject verifyLocal(JSONObject i,RuntimeFiles.Progress progress){validations++;throw new AssertionError("Presentation may not validate a runtime");}
        @Override public JSONObject prepareForLaunch(JSONObject i,boolean owned,LaunchMetadata m,RuntimeFiles.Progress p){preparations++;throw new AssertionError("Presentation may not prepare a runtime");}
    }
    @BeforeClass public static void offline(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI uri){if(Arrays.asList("localhost","127.0.0.1","::1").contains(uri.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline UI fixture");}public void connectFailed(java.net.URI u,java.net.SocketAddress a,IOException e){}});}
    @Before public void setup()throws Exception{
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath();
        controller=Robolectric.buildActivity(LauncherActivity.class).create().start().visible();activity=controller.get();pump();
        NativeStartup startup=(NativeStartup)get(activity,"startup");startup.close();set(startup.connection,"state",ServiceConnection.State.CONNECTED);
        MicrosoftAuth auth=(MicrosoftAuth)get(activity,"auth");auth.close();Constructor<?> ctor=MicrosoftAuth.Snapshot.class.getDeclaredConstructors()[0];ctor.setAccessible(true);
        set(auth,"state",ctor.newInstance("connected","Verified",null,0L,"FixturePlayer","12345678123412341234123456789abc","complete","",true,true,true,System.currentTimeMillis()+600000L));
        instances=(NativeInstances)get(activity,"instances");instance=NativeInstances.create("My Minecraft","26.3",1536).put("loader","fabric").put("loaderVersion","0.19.5");instances.add(instance);instances.select(instance.getString("id"));
        RuntimeScreen screen=(RuntimeScreen)get(activity,"runtimeScreen");assertNotNull(screen);screen.runtime.close();runtime=new UiRuntime(activity,instances);set(screen,"runtime",runtime);render();
    }
    @After public void close(){if(controller!=null)controller.close();}
    private static Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private static void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    private void pump(){Shadows.shadowOf(Looper.getMainLooper()).idle();}
    private void render()throws Exception{Method m=LauncherActivity.class.getDeclaredMethod("render");m.setAccessible(true);m.invoke(activity);pump();}
    private View decor(){return activity.getWindow().getDecorView();}
    private static View description(View v,String text){if(v.getContentDescription()!=null&&text.contentEquals(v.getContentDescription()))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=description(((ViewGroup)v).getChildAt(i),text);if(f!=null)return f;}return null;}
    private static TextView text(View v,String text){if(v instanceof TextView&&text.contentEquals(((TextView)v).getText()))return (TextView)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView f=text(((ViewGroup)v).getChildAt(i),text);if(f!=null)return f;}return null;}
    private static TextView navText(View v,String name){if(v instanceof TextView&&name.contentEquals(((TextView)v).getText())&&v.getParent() instanceof ViewGroup){ViewGroup p=(ViewGroup)v.getParent();if(p.getChildCount()>0&&p.getChildAt(0) instanceof PhoneUi.NavIcon)return (TextView)v;}if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){TextView f=navText(((ViewGroup)v).getChildAt(i),name);if(f!=null)return f;}return null;}
    private static void scrollTop(View v){if(v instanceof ScrollView)((ScrollView)v).scrollTo(0,0);if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)scrollTop(((ViewGroup)v).getChildAt(i));}
    private void capture(String name,int width,int height)throws Exception{capture(name,width,height,true);}
    private void capture(String name,int width,int height,boolean top)throws Exception{
        View v=decor();v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));v.layout(0,0,width,height);pump();if(top)scrollTop(v);
        for(String label:new String[]{"Home","Instances","Content","Host","Account"}){
            TextView tab=navText(v,label);assertNotNull(label,tab);int[] at=new int[2];tab.getLocationOnScreen(at);assertTrue(label+" clipped",at[0]>=0&&at[0]+tab.getWidth()<=width&&at[1]>=0&&at[1]+tab.getHeight()<=height);
            assertTrue(label+" touch target too small",((View)tab.getParent()).getHeight()>=PhoneUi.dp(activity,48));
        }
        Bitmap image=Bitmap.createBitmap(width,height+40,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(image);v.draw(c);Paint p=new Paint(3);p.setColor(PhoneHomeStyle.MUTED);p.setTextSize(18);c.drawText("NATIVE UI PREVIEW - CONTROLLED DATA - NO PHONE",12,height+27,p);
        File file=new File(System.getProperty("spudzware.evidence.dir"),name);file.getParentFile().mkdirs();try(FileOutputStream out=new FileOutputStream(file)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}image.recycle();
    }
    private void revealPlay()throws Exception{
        LinearLayout body=(LinearLayout)get(activity,"content");ScrollView scroll=(ScrollView)body.getParent();View play=text(decor(),"PLAY");assertNotNull(play);Rect rect=new Rect();play.getDrawingRect(rect);body.offsetDescendantRectToMyCoords(play,rect);scroll.scrollTo(0,Math.max(0,rect.bottom-scroll.getHeight()+PhoneUi.dp(activity,12)));pump();
        int[] buttonAt=new int[2],scrollAt=new int[2];play.getLocationOnScreen(buttonAt);scroll.getLocationOnScreen(scrollAt);
        assertTrue("Play hidden above the scroll area",buttonAt[1]>=scrollAt[1]);assertTrue("Play hidden behind bottom navigation",buttonAt[1]+play.getHeight()<=scrollAt[1]+scroll.getHeight());
    }
    @Test @Config(sdk=34,qualifiers="w360dp-h780dp-xhdpi") public void portraitHasRealSelectionOfficialLogoAndMainControls()throws Exception{
        assertNotNull(description(decor(),"SPUDZWARE logo"));assertTrue(((ImageView)description(decor(),"SPUDZWARE logo")).getDrawable() instanceof android.graphics.drawable.VectorDrawable);
        for(String label:new String[]{"MY MINECRAFT INSTANCE","INSTANCE CONFIGURATION","Version","Loader","Settings","PLAY"})assertNotNull(label,text(decor(),label));
        assertNotNull(description(decor(),"Choose Minecraft instance"));assertNotNull(text(decor(),"Minecraft 26.3 · FABRIC 0.19.5"));
        capture("HOME-READY-360.png",720,1560);assertEquals(0,runtime.validations);assertEquals(0,runtime.preparations);
    }
    @Test public void playUsesExistingIsolatedGameActivityAndSelectedInstance()throws Exception{
        text(decor(),"PLAY").performClick();pump();Intent next=Shadows.shadowOf(activity).getNextStartedActivity();assertNotNull(next);assertEquals(RuntimeGameActivity.class.getName(),next.getComponent().getClassName());assertEquals(instance.getString("id"),next.getStringExtra("instanceId"));assertFalse(next.getBooleanExtra("quest",true));assertNull(Shadows.shadowOf(activity).getNextStartedActivity());assertEquals(0,runtime.validations);assertEquals(0,runtime.preparations);
    }
    @Test public void selectorSwitchesPersistentlyAndPreservesOriginalInstance()throws Exception{
        JSONObject other=NativeInstances.create("Survival with friends","26.2",1024).put("loader","fabric").put("loaderVersion","0.19.5");instances.add(other);render();description(decor(),"Choose Minecraft instance").performClick();pump();AlertDialog picker=ShadowAlertDialog.getLatestAlertDialog();assertNotNull(picker);
        Button choice=findButtonContaining(picker.getWindow().getDecorView(),"Survival with friends");assertNotNull(choice);choice.performClick();pump();assertEquals(other.getString("id"),instances.selected("").getString("id"));assertNotNull(instances.get(instance.getString("id")));assertNotNull(text(decor(),"Survival with friends"));assertEquals(0,runtime.validations);
    }
    private static Button findButtonContaining(View v,String value){if(v instanceof Button&&((Button)v).getText().toString().contains(value))return (Button)v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){Button f=findButtonContaining(((ViewGroup)v).getChildAt(i),value);if(f!=null)return f;}return null;}
    @Test public void savedRepairAndUnsupportedStatesCannotClaimInstalledOrEnablePlay()throws Exception{
        runtime.fixtureState=InstanceInstallState.REPAIR_REQUIRED;render();assertNull(text(decor(),"PLAY"));assertNotNull(text(decor(),"REPAIR"));assertNotNull(text(decor(),"REPAIR REQUIRED"));
        runtime.fixtureState=InstanceInstallState.UNSUPPORTED;render();assertFalse(text(decor(),"SUPPORT PENDING").isEnabled());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());assertEquals(0,runtime.preparations);
    }
    @Test public void connectionBadgeReflectsTheActualServiceState()throws Exception{
        NativeStartup startup=(NativeStartup)get(activity,"startup");set(startup.connection,"state",ServiceConnection.State.OFFLINE);Method changed=LauncherActivity.class.getDeclaredMethod("startupChanged");changed.setAccessible(true);changed.invoke(activity);
        assertNotNull(text(decor(),"SPUDZWARE services · Offline · retrying"));assertNull(text(decor(),"SPUDZWARE services · Connected ✓"));
    }
    @Test @Config(sdk=34,qualifiers="w320dp-h640dp-xhdpi") public void smallScreenKeepsNavigationAndScrollablePlayReachable()throws Exception{capture("HOME-SMALL-320.png",640,1280);revealPlay();capture("HOME-SMALL-SCROLLED.png",640,1280,false);text(decor(),"PLAY").performClick();assertNotNull(Shadows.shadowOf(activity).getNextStartedActivity());}
    @Test @Config(sdk=34,qualifiers="w720dp-h360dp-xhdpi") public void landscapeKeepsTheBottomBarAndControlsReachable()throws Exception{capture("HOME-LANDSCAPE.png",1440,720);revealPlay();capture("HOME-LANDSCAPE-SCROLLED.png",1440,720,false);assertNotNull(text(decor(),"Version"));}
    @Test public void largerTextAndLongInstanceNameWrapWithoutLosingActions()throws Exception{
        android.content.res.Configuration config=new android.content.res.Configuration(activity.getResources().getConfiguration());config.fontScale=1.3f;activity.getResources().updateConfiguration(config,activity.getResources().getDisplayMetrics());
        instances.replace(instance.getString("id"),new JSONObject(instance.toString()).put("name","A long Minecraft adventure with all my friends"));render();capture("HOME-LARGER-TEXT.png",720,1560);for(String label:new String[]{"Version","Loader","Settings","PLAY"})assertNotNull(label,text(decor(),label));
    }
}
