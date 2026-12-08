package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import net.spudzware.nativecore.runtime.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;

/** Real Android views and the existing first-frame callback. No JVM, JNI, network or device. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34, qualifiers="w780dp-h360dp-xhdpi")
public class PhoneLoading4041Test {
    private ActivityController<Activity> controller;
    private Activity activity;
    private FrameLayout root;
    private SurfaceView surface;
    private TextView status;
    private View hud;
    private RuntimeLoadingPresentation presentation;
    @Before public void setup() throws Exception {
        controller = Robolectric.buildActivity(Activity.class).setup().visible();
        activity = controller.get();
        root = new FrameLayout(activity);
        surface = new SurfaceView(activity);
        root.addView(surface, new FrameLayout.LayoutParams(-1,-1));
        status = new TextView(activity);
        status.setText("Checking the selected runtime…\nExperimental Minecraft launch");
        root.addView(status, new FrameLayout.LayoutParams(-1,-1));
        hud = new View(activity); hud.setTag("hud"); hud.setVisibility(View.GONE);
        root.addView(hud, new FrameLayout.LayoutParams(-1,-1));
        activity.setContentView(root);
    }
    private void attach() throws Exception {
        presentation = RuntimeLoadingPresentation.phone(activity,root,status,
            new JSONObject().put("minecraftVersion","26.3").put("loader","fabric"),false);
        assertNotNull("Production phone factory must attach",presentation);
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }
    @After public void close() { if(presentation!=null)presentation.close(); if(controller!=null)controller.close(); }
    private View overlay(){return root.findViewWithTag("phone-loading");}
    private TextView text(View view,String value){
        if(view instanceof TextView&&value.contentEquals(((TextView)view).getText()))return (TextView)view;
        if(view instanceof ViewGroup)for(int n=0;n<((ViewGroup)view).getChildCount();n++){
            TextView result=text(((ViewGroup)view).getChildAt(n),value);if(result!=null)return result;
        }
        return null;
    }
    private View description(View view,String value){
        if(value.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;
        if(view instanceof ViewGroup)for(int n=0;n<((ViewGroup)view).getChildCount();n++){
            View result=description(((ViewGroup)view).getChildAt(n),value);if(result!=null)return result;
        }
        return null;
    }
    private ProgressBar progress(View view){
        if(view instanceof ProgressBar)return (ProgressBar)view;
        if(view instanceof ViewGroup)for(int n=0;n<((ViewGroup)view).getChildCount();n++){
            ProgressBar result=progress(((ViewGroup)view).getChildAt(n));if(result!=null)return result;
        }
        return null;
    }
    private void capture(String name,int width,int height)throws Exception{
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));
        root.layout(0,0,width,height);Shadows.shadowOf(Looper.getMainLooper()).idle();
        root.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));root.layout(0,0,width,height);
        Bitmap image=Bitmap.createBitmap(width,height+36,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(image);root.draw(canvas);
        Paint paint=new Paint(3);paint.setTextSize(17);paint.setColor(0xffd1afff);canvas.drawText("NATIVE UI FIXTURE — NO PHONE OR GAME",12,height+24,paint);
        File file=new File(System.getProperty("spudzware.evidence.dir"),name);file.getParentFile().mkdirs();
        try(FileOutputStream out=new FileOutputStream(file)){assertTrue(image.compress(Bitmap.CompressFormat.PNG,100,out));}image.recycle();
    }
    @Test public void landscapeUsesOfficialLogoAndCoversOnlyPresentation()throws Exception{
        attach();assertTrue(overlay() instanceof PhoneLoadingOverlay);assertNotNull(text(overlay(),"Minecraft 26.3 · FABRIC"));
        ImageView logo=(ImageView)description(overlay(),"SPUDZWARE logo");assertNotNull(logo);assertTrue(logo.getDrawable() instanceof android.graphics.drawable.VectorDrawable);
        assertSame(surface,root.getChildAt(0));assertEquals(1f,surface.getAlpha(),0);assertEquals(View.VISIBLE,surface.getVisibility());assertEquals(View.GONE,status.getVisibility());assertEquals(View.GONE,hud.getVisibility());
        assertTrue(progress(overlay()).isIndeterminate());assertTrue(overlay().isClickable());capture("LOADING-LANDSCAPE.png",1560,720);
    }
    @Test public void liveStatusUpdatesWithoutTimerClaimingGameReady()throws Exception{
        attach();status.setText("Checking managed files");assertNotNull(text(overlay(),"Checking game files"));
        status.setText("Starting Minecraft…");assertNotNull(text(overlay(),"Opening Minecraft"));assertNotNull(text(overlay(),"✓  Files ready"));
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));assertNotNull("Elapsed time cannot prove a game frame",overlay());
        assertNull(text(overlay(),"Minecraft started"));assertEquals(View.GONE,hud.getVisibility());capture("LOADING-STARTING.png",1560,720);
    }
    @Test public void existingGameFrameRemovesOverlayAndEnablesExistingHud()throws Exception{
        attach();RuntimeGameActivity game=Robolectric.buildActivity(RuntimeGameActivity.class).get();
        // Do not call onCreate: native/account startup is outside this presentation fixture.
        field(game,"surface",surface);field(game,"status",status);field(game,"phoneLoading",presentation);
        try{
            game.onGameFrame();Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertNull(overlay());assertEquals(View.VISIBLE,hud.getVisibility());assertSame(surface,root.getChildAt(0));
            assertEquals(1f,surface.getAlpha(),0);assertEquals(View.VISIBLE,surface.getVisibility());assertEquals(3,root.getChildCount());
            game.onGameFrame();Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(3,root.getChildCount());
            status.setText("Late queued status");assertNull(overlay());
        }finally{shutdown(game);}
    }
    @Test public void failureStopsProgressAndCannotBeHiddenByLateFrame()throws Exception{
        attach();presentation.failed();assertEquals(View.GONE,progress(overlay()).getVisibility());
        assertNotNull(text(overlay(),"Minecraft could not start"));status.setText("Starting Minecraft…");presentation.gameFrame();
        assertNotNull(overlay());assertNotNull(text(overlay(),"Minecraft could not start"));assertEquals(View.GONE,hud.getVisibility());capture("LOADING-ERROR.png",1560,720);
    }
    @Test public void closeIsIdempotentAndLateStatusCannotReattach()throws Exception{
        attach();presentation.close();presentation.close();status.setText("Checking managed files");presentation.gameFrame();presentation.failed();
        assertNull(overlay());assertEquals(3,root.getChildCount());assertSame(surface,root.getChildAt(0));assertEquals(View.GONE,hud.getVisibility());
    }
    @Test public void accountProgressAndRepairMessagesStayVisible()throws Exception{
        attach();String message="Connecting Microsoft\nMinecraft Services\nRestoring your saved session";status.setText(message);assertNotNull(text(overlay(),message));
        message="Repairing 2 required managed components";status.setText(message);assertNotNull(text(overlay(),message));assertNull(text(overlay(),"✓  Files ready"));
    }
    @Test public void questDoesNotCreateAPhoneOverlay()throws Exception{
        assertNull(RuntimeLoadingPresentation.phone(activity,root,status,new JSONObject(),true));assertNull(overlay());assertEquals(3,root.getChildCount());assertEquals(View.VISIBLE,status.getVisibility());
    }
    @Test @Config(qualifiers="w320dp-h640dp-xhdpi") public void portraitFallbackRemainsReadable()throws Exception{
        attach();capture("LOADING-PORTRAIT.png",640,1280);assertNotNull(text(overlay(),"Checking game files"));
    }
    @Test @Config(qualifiers="w640dp-h320dp-xhdpi") public void smallerLandscapeAndLargerTextRemainScrollable()throws Exception{
        android.content.res.Configuration config=new android.content.res.Configuration(activity.getResources().getConfiguration());config.fontScale=1.3f;
        activity.getResources().updateConfiguration(config,activity.getResources().getDisplayMetrics());attach();status.setText("Starting Minecraft…");capture("LOADING-LARGE-TEXT.png",1280,640);
        ScrollView scroll=(ScrollView)((ViewGroup)overlay()).getChildAt(0);assertTrue(scroll.isFillViewport());assertNotNull(text(overlay(),"Opening Minecraft"));
    }
    private static void field(Object target,String name,Object value)throws Exception{Field f=RuntimeGameActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
    private static void shutdown(Object target)throws Exception{for(String name:new String[]{"worker","evidenceWorker"}){Field f=RuntimeGameActivity.class.getDeclaredField(name);f.setAccessible(true);((ExecutorService)f.get(target)).shutdownNow();}}
}
