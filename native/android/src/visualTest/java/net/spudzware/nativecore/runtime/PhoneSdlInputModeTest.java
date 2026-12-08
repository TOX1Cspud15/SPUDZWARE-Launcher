package net.spudzware.nativecore.runtime;

import android.app.Activity;import android.content.Intent;import android.widget.FrameLayout;
import org.junit.*;import org.junit.runner.RunWith;import static org.junit.Assert.*;
import org.robolectric.*;import org.robolectric.annotation.*;
import java.lang.reflect.Field;import java.util.concurrent.atomic.AtomicInteger;
import org.libsdl.app.SDLActivity;import org.lwjgl.glfw.CallbackBridge;

/** Invoke the actual ART-facing SDL mode command without a native JVM or graphics context. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=34) @LooperMode(LooperMode.Mode.PAUSED)
public class PhoneSdlInputModeTest {
    private Object singleton,layout,motion;private CallbackBridge.GrabListener listener;
    private Field field(String name)throws Exception{Field f=SDLActivity.class.getDeclaredField(name);f.setAccessible(true);return f;}
    @Before public void setup()throws Exception{singleton=field("mSingleton").get(null);layout=field("mLayout").get(null);motion=field("mMotionListener").get(null);listener=CallbackBridge.grabListener;CallbackBridge.grabListener=null;CallbackBridge.grabbing=false;field("mMotionListener").set(null,null);}
    @After public void cleanup()throws Exception{field("mSingleton").set(null,singleton);field("mLayout").set(null,layout);field("mMotionListener").set(null,motion);CallbackBridge.grabbing=false;CallbackBridge.grabListener=listener;}
    private void context(Activity activity)throws Exception{field("mSingleton").set(null,activity);field("mLayout").set(null,new FrameLayout(activity));}
    @Test public void phoneInputTracksActualSdlModeWithoutDuplicatingPointerCapture()throws Exception {
        RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();activity.setIntent(new Intent().putExtra("quest",false));context(activity);AtomicInteger captures=new AtomicInteger();CallbackBridge.grabListener=value->captures.incrementAndGet();
        assertTrue(SDLActivity.setRelativeMouseEnabled(true));assertTrue("Successful SDL world mode must reach existing phone input",CallbackBridge.grabbing);
        assertTrue(SDLActivity.setRelativeMouseEnabled(false));assertFalse("Menu mode must release world controls",CallbackBridge.grabbing);assertEquals("SDL already owns pointer capture",0,captures.get());
    }
    @Test public void questSdlModeLeavesExistingQuestGrabBridgeUnchanged()throws Exception {
        RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();activity.setIntent(new Intent().putExtra("quest",true));Field quest=RuntimeGameActivity.class.getDeclaredField("quest");quest.setAccessible(true);quest.set(activity,true);context(activity);
        assertTrue(SDLActivity.setRelativeMouseEnabled(true));assertFalse(CallbackBridge.grabbing);assertTrue(SDLActivity.setRelativeMouseEnabled(false));assertFalse(CallbackBridge.grabbing);
    }
    @Test public void nonGameActivityKeepsOriginalSdlBehavior()throws Exception {
        Activity activity=Robolectric.buildActivity(Activity.class).get();context(activity);assertTrue(SDLActivity.setRelativeMouseEnabled(true));assertFalse(CallbackBridge.grabbing);assertTrue(SDLActivity.setRelativeMouseEnabled(false));
    }
}
