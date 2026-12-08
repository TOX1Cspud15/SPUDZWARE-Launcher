package net.spudzware.nativecore.runtime;

import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.kdt.pojavlaunch.utils.JREUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.lwjgl.glfw.CallbackBridge;
import org.libsdl.app.SDLActivity;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import static org.junit.Assert.*;

/** Exercises the real Activity callbacks and queued worker, without starting a JVM or OpenXR. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=29, shadows={QuestSurfaceHandoff4137Test.BridgeShadow.class,
    QuestSurfaceHandoff4137Test.SizeShadow.class, QuestSurfaceHandoff4137Test.SdlShadow.class})
public class QuestSurfaceHandoff4137Test {
    private RuntimeGameActivity activity;
    private SurfaceView view;
    private static final AtomicInteger released=new AtomicInteger(), rebound=new AtomicInteger(),
        resized=new AtomicInteger(), sdlDestroyed=new AtomicInteger();
    @Implements(value=JREUtils.class, isInAndroidSdk=false)
    public static class BridgeShadow {
        @Implementation protected static void releaseBridgeWindow(){released.incrementAndGet();}
        @Implementation protected static void setupBridgeWindow(Object surface){rebound.incrementAndGet();}
    }
    @Implements(value=CallbackBridge.class, isInAndroidSdk=false)
    public static class SizeShadow {
        @Implementation protected static void nativeSendScreenSize(int width,int height){resized.incrementAndGet();}
    }
    @Implements(value=SDLActivity.class, isInAndroidSdk=false)
    public static class SdlShadow {
        @Implementation protected static void onNativeSurfaceDestroyed(){sdlDestroyed.incrementAndGet();}
    }
    private static Field field(Class<?> type,String name)throws Exception {
        Field f=type.getDeclaredField(name);f.setAccessible(true);return f;
    }
    private void set(String name,Object value)throws Exception {field(RuntimeGameActivity.class,name).set(activity,value);}
    private ExecutorService queue()throws Exception {
        return (ExecutorService)field(RuntimeGameActivity.class,"NATIVE_LIFECYCLE").get(null);
    }
    private void drain()throws Exception {queue().submit(()->{}).get(5,TimeUnit.SECONDS);}
    private void assertUntouched(){
        assertEquals("Released the live game bridge",0,released.get());
        assertEquals("Rebound the live game window",0,rebound.get());
        assertEquals("Resized the live game framebuffer",0,resized.get());
        assertEquals("Destroyed the live SDL window",0,sdlDestroyed.get());
    }
    @Before public void setup()throws Exception {
        released.set(0);rebound.set(0);resized.set(0);sdlDestroyed.set(0);
        activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();
        final Surface testSurface=new Surface(new android.graphics.SurfaceTexture(0));
        final SurfaceHolder holder=(SurfaceHolder)Proxy.newProxyInstance(SurfaceHolder.class.getClassLoader(),new Class<?>[]{SurfaceHolder.class},(proxy,method,args)->{
            if(method.getName().equals("getSurface"))return testSurface;
            if(method.getReturnType()==boolean.class)return false;
            if(method.getReturnType()==int.class)return 0;
            return null;
        });
        view=new SurfaceView(activity){@Override public SurfaceHolder getHolder(){return holder;}};
        set("surface",view);set("input",new GameInput());set("nativeReady",true);
        set("quest",true);set("questTakeover",false);set("width",960);set("height",540);
        QuestSdlRuntime.enabled=true;field(QuestSdlRuntime.class,"mainRegistered").set(null,true);
    }
    @After public void cleanup()throws Exception {
        if(activity!=null){drain();set("closed",true);
            ((ExecutorService)field(RuntimeGameActivity.class,"worker").get(activity)).shutdownNow();
            ((ExecutorService)field(RuntimeGameActivity.class,"evidenceWorker").get(activity)).shutdownNow();}
        QuestSdlRuntime.enabled=false;field(QuestSdlRuntime.class,"mainRegistered").set(null,false);
    }
    @Test public void questWindowLossAfterXrHandoffRetainsGameResources()throws Exception {
        set("questTakeover",true);activity.surfaceDestroyed(view.getHolder());drain();assertUntouched();
    }
    @Test public void questWindowResizeAfterXrHandoffRetainsFramebufferAndDimensions()throws Exception {
        set("questTakeover",true);activity.surfaceChanged(view.getHolder(),0,2000,1200);drain();assertUntouched();
        assertEquals(960,field(RuntimeGameActivity.class,"width").getInt(activity));
        assertEquals(540,field(RuntimeGameActivity.class,"height").getInt(activity));
    }
    @Test public void phoneWindowLossStillDetachesNormally()throws Exception {
        set("quest",false);set("questTakeover",true);activity.surfaceDestroyed(view.getHolder());drain();
        assertEquals(1,released.get());assertEquals(1,sdlDestroyed.get());
    }
    @Test public void questWindowLossBeforeHandoffStillDetachesNormally()throws Exception {
        activity.surfaceDestroyed(view.getHolder());drain();assertEquals(1,released.get());assertEquals(1,sdlDestroyed.get());
    }
    @Test public void phoneResizeStillUpdatesWindowNormally()throws Exception {
        set("quest",false);set("questTakeover",true);activity.surfaceChanged(view.getHolder(),0,2000,1200);drain();
        assertEquals(1,rebound.get());assertEquals(1,resized.get());
        assertEquals(2000,field(RuntimeGameActivity.class,"width").getInt(activity));
    }
    @Test public void questResizeBeforeHandoffStillUpdatesWindowNormally()throws Exception {
        activity.surfaceChanged(view.getHolder(),0,2000,1200);drain();assertEquals(1,rebound.get());assertEquals(1,resized.get());
    }
    private void delayed(boolean destroy)throws Exception {
        CountDownLatch ready=new CountDownLatch(1),release=new CountDownLatch(1);
        queue().submit(()->{ready.countDown();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}});
        assertTrue(ready.await(5,TimeUnit.SECONDS));
        try {
            if(destroy)activity.surfaceDestroyed(view.getHolder());else activity.surfaceChanged(view.getHolder(),0,2000,1200);
            set("questTakeover",true);
        } finally {release.countDown();}
        drain();assertUntouched();
    }
    @Test public void queuedDetachRechecksOwnershipWhenItExecutes()throws Exception {delayed(true);}
    @Test public void queuedResizeRechecksOwnershipWhenItExecutes()throws Exception {delayed(false);}
    @Test public void closedRuntimeNeverRebindsOrDetachesThroughCallbacks()throws Exception {
        set("closed",true);activity.surfaceDestroyed(view.getHolder());activity.surfaceChanged(view.getHolder(),0,2000,1200);drain();assertUntouched();
    }
}
