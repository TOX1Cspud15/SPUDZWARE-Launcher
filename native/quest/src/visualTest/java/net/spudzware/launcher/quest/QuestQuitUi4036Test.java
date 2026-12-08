package net.spudzware.launcher.quest;
import android.os.*;import net.spudzware.nativecore.runtime.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import java.lang.reflect.*;import java.util.concurrent.atomic.AtomicBoolean;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestQuitUi4036Test {
 @Test(timeout=5000) public void explicitQuitFinishesEvenIfJliAlreadyReturnedFailure()throws Exception{
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();
  Field quest=RuntimeGameActivity.class.getDeclaredField("quest");quest.setAccessible(true);quest.set(activity,true);
  Field phase=RuntimeGameActivity.class.getDeclaredField("jliState");phase.setAccessible(true);phase.set(activity,"RETURNED code=1");
  Field field=RuntimeGameActivity.class.getDeclaredField("JVM_ATTEMPTED");field.setAccessible(true);AtomicBoolean entered=(AtomicBoolean)field.get(null);boolean old=entered.getAndSet(true);
  try{
   Method quit=RuntimeGameActivity.class.getDeclaredMethod("requestSessionQuit");quit.setAccessible(true);quit.invoke(activity);
   long until=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(3);
   while(!activity.isFinishing()&&System.nanoTime()<until){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(5);}
   assertTrue("An already-returned failed JVM must not leave Quit Session stuck",activity.isFinishing());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
  }finally{entered.set(old);}
 }
}
