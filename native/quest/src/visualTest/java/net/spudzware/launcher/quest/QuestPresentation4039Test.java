package net.spudzware.launcher.quest;
import android.os.*;import net.spudzware.nativecore.runtime.*;
import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;
import java.lang.reflect.*;import java.util.concurrent.*;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=29,instrumentedPackages={"net.spudzware.nativecore.runtime"},shadows=QuestPresentation4039Test.SdlCalls.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class QuestPresentation4039Test {
 @Implements(value=QuestSdlRuntime.class,isInAndroidSdk=false)
 public static class SdlCalls {
  static volatile int pauses;
  @Implementation public static void pause(){pauses++;}
 }
 private static void set(Object o,String n,Object v)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v);}
 private static void pause(RuntimeGameActivity a)throws Exception{
  Method m=RuntimeGameActivity.class.getDeclaredMethod("onPause");m.setAccessible(true);m.invoke(a);
  Field f=RuntimeGameActivity.class.getDeclaredField("NATIVE_LIFECYCLE");f.setAccessible(true);
  ((ExecutorService)f.get(null)).submit(()->{}).get(3,TimeUnit.SECONDS);
 }
 @Before public void setup(){SdlCalls.pauses=0;}
 @Test public void xrOwnedPauseKeepsFramePumpAndDoesNotCallNativeSuspend()throws Exception{
  RuntimeGameActivity a=Robolectric.buildActivity(RuntimeGameActivity.class).get();set(a,"quest",true);set(a,"questTakeover",true);set(a,"firstFrame",true);
  // An accidental suspendQuest call would require unavailable native JNI here.
  pause(a);assertEquals(0,SdlCalls.pauses);assertFalse(a.isFinishing());
 }
 @Test public void phonePauseStillPausesSdl()throws Exception{
  RuntimeGameActivity a=Robolectric.buildActivity(RuntimeGameActivity.class).get();set(a,"quest",false);pause(a);assertEquals(org.robolectric.shadows.ShadowLog.getLogs().toString(),1,SdlCalls.pauses);
 }
 @Test public void beforeQuestHandoffPauseStillPausesSdl()throws Exception{
  RuntimeGameActivity a=Robolectric.buildActivity(RuntimeGameActivity.class).get();set(a,"quest",true);set(a,"questTakeover",false);pause(a);assertEquals(org.robolectric.shadows.ShadowLog.getLogs().toString(),1,SdlCalls.pauses);
 }
}
