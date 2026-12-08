package net.spudzware.launcher.quest;

import android.os.Handler;
import android.os.Looper;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Mirrors the real SDL.initialize first-use on RuntimeGameActivity's worker. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestSdlThread4085Test {
 @Test public void firstUseFromRuntimeWorkerKeepsSdlCommandsOnAndroidMainThread()throws Exception {
  AtomicReference<Throwable> failure=new AtomicReference<>();AtomicReference<Handler> handler=new AtomicReference<>();AtomicReference<Thread> delivered=new AtomicReference<>();
  Thread worker=new Thread(()->{try{
   assertNull("The real runtime worker has no Looper",Looper.myLooper());
   org.libsdl.app.SDL.initialize();
   Field f=org.libsdl.app.SDLActivity.class.getDeclaredField("commandHandler");f.setAccessible(true);Handler h=(Handler)f.get(null);handler.set(h);h.post(()->delivered.set(Thread.currentThread()));
  }catch(Throwable error){failure.set(error);}},"SDL-runtime-worker-no-Looper");
  worker.start();worker.join(10000);assertFalse("SDL initialization must not block waiting for UI",worker.isAlive());
  if(failure.get()!=null){Throwable root=failure.get();while(root.getCause()!=null)root=root.getCause();System.out.println("SDL worker initialization root cause: "+root);throw new AssertionError("SDL first-use failed on the runtime worker",failure.get());}
  assertSame(Looper.getMainLooper(),handler.get().getLooper());assertNull("Command must be queued, not executed on worker",delivered.get());shadowOf(Looper.getMainLooper()).idle();assertSame(Looper.getMainLooper().getThread(),delivered.get());
 }
 @Test public void existingMainThreadFirstUseStillTargetsMainLooper()throws Exception {
  assertSame(Looper.getMainLooper(),Looper.myLooper());org.libsdl.app.SDL.initialize();
  Field f=org.libsdl.app.SDLActivity.class.getDeclaredField("commandHandler");f.setAccessible(true);
  assertSame(Looper.getMainLooper(),((Handler)f.get(null)).getLooper());
 }
}
