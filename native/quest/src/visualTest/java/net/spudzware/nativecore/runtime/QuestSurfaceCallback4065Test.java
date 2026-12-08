package net.spudzware.nativecore.runtime;

import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29,shadows={QuestSurfaceCallback4065Test.Bridge.class,QuestSurfaceCallback4065Test.Jre.class}) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestSurfaceCallback4065Test {
 @Implements(RuntimeNativeBridge.class) public static class Bridge {
  static AtomicInteger bindings=new AtomicInteger(),resizes=new AtomicInteger();
  @Implementation public static void surface(Surface surface){bindings.incrementAndGet();}
  @Implementation public static void resize(int w,int h){resizes.incrementAndGet();}
 }
 @Implements(net.kdt.pojavlaunch.utils.JREUtils.class) public static class Jre {
  static AtomicInteger releases=new AtomicInteger();
  @Implementation public static void releaseBridgeWindow(){releases.incrementAndGet();}
 }
 RuntimeGameActivity game;
 void set(String key,Object value)throws Exception{Field f=RuntimeGameActivity.class.getDeclaredField(key);f.setAccessible(true);f.set(game,value);}
 Object get(String key)throws Exception{Field f=RuntimeGameActivity.class.getDeclaredField(key);f.setAccessible(true);return f.get(game);}
 @Before public void setup()throws Exception{
  QuestSurfaceLifetimeTest.configure(new JSONObject());QuestSdlRuntime.enabled=false;Bridge.bindings.set(0);Bridge.resizes.set(0);Jre.releases.set(0);
  game=Robolectric.buildActivity(RuntimeGameActivity.class).get();FrameLayout root=new FrameLayout(game);SurfaceView surface=new SurfaceView(game);root.addView(surface);set("runtimeRoot",root);set("surface",surface);set("status",new TextView(game));set("quest",true);set("nativeReady",true);set("firstFrame",true);set("input",new GameInput());
  ((AtomicBoolean)get("started")).set(true);
 }
 @After public void cleanup()throws Exception{QuestSurfaceLifetimeTest.configure(new JSONObject());for(String n:new String[]{"worker","evidenceWorker"})((ExecutorService)get(n)).shutdownNow();}
 void drain()throws Exception{
  Field f=RuntimeGameActivity.class.getDeclaredField("NATIVE_LIFECYCLE");f.setAccessible(true);((ExecutorService)f.get(null)).submit(()->{}).get(3,TimeUnit.SECONDS);Shadows.shadowOf(Looper.getMainLooper()).idle();
 }
 @Test public void repeatedRealSurfaceCallbacksDoNotQueueAnotherJvmOrFinishActivity()throws Exception{
  SurfaceView surface=(SurfaceView)get("surface");ExecutorService original=(ExecutorService)get("worker");
  for(int i=0;i<2;i++){game.surfaceDestroyed(surface.getHolder());game.surfaceCreated(surface.getHolder());game.surfaceChanged(surface.getHolder(),0,1680,1760);}
  drain();assertEquals(2,Jre.releases.get());assertEquals(2,Bridge.bindings.get());assertEquals(2,Bridge.resizes.get());assertSame(original,get("worker"));assertTrue(((AtomicBoolean)get("started")).get());
  assertEquals("NOT_STARTED",get("jliState"));assertFalse((Boolean)get("closed"));assertFalse(game.isFinishing());assertNull(Shadows.shadowOf(game).getNextStartedActivity());assertNull(get("surfaceLifetimeTest"));
 }
 @Test public void refusalRejectsSdlClosingOrNonGameOwnerBeforeAnyVisibilityChange()throws Exception{
  Method m=RuntimeGameActivity.class.getDeclaredMethod("surfaceLifetimeRefusal");m.setAccessible(true);
  assertEquals("NOT_QUEST_GLFW_RUNTIME",m.invoke(game));set("runtimeWindowSystem","GLFW");QuestSdlRuntime.enabled=true;assertEquals("NOT_QUEST_GLFW_RUNTIME",m.invoke(game));QuestSdlRuntime.enabled=false;
  set("closed",true);assertEquals("RUNTIME_CLOSING_OR_FAILED",m.invoke(game));set("closed",false);assertEquals("RUNTIME_NOT_LIVE_GAME_OWNER",m.invoke(game));assertFalse(game.isFinishing());
 }
 @Test public void compiledTestControllerHasNoNativeOrShutdownOrActivityLaunchOperations()throws Exception{
  ClassNode node=new ClassNode();new ClassReader(QuestSurfaceLifetimeTest.class.getName()).accept(node,0);
  for(MethodNode method:node.methods){assertEquals(0,method.access&Opcodes.ACC_NATIVE);
   for(AbstractInsnNode insn:method.instructions)if(insn instanceof MethodInsnNode){MethodInsnNode c=(MethodInsnNode)insn;
    assertFalse(c.owner,c.owner.contains("RuntimeNativeBridge")||c.owner.contains("SDL")||c.owner.contains("GLFW")||c.owner.startsWith("org/lwjgl"));
    assertFalse(c.name,Arrays.asList("finish","finishAffinity","finishAndRemoveTask","moveTaskToBack","killProcess","exit","halt","startActivity","requestSessionQuit","beginShutdown","launchJVM","loadLibrary").contains(c.name));
   }
  }
 }
}
