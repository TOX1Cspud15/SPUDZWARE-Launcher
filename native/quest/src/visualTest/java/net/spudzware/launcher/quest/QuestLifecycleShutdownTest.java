package net.spudzware.launcher.quest;
import android.os.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;
/** Host lifecycle/thread checks; no headset, native VM, SDL or gameplay acceptance. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestLifecycleShutdownTest {
 @Test public void partiallyInitializedQuestDestroyReturnsPromptlyAndCanRepeat()throws Exception {
  QuestActivity activity=Robolectric.buildActivity(QuestActivity.class).get();Method destroy=QuestActivity.class.getDeclaredMethod("onDestroy");destroy.setAccessible(true);
  long start=System.nanoTime();destroy.invoke(activity);destroy.invoke(activity);assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<1000);
 }
 @Test public void partiallyInitializedRuntimeDestroyReturnsWithoutNativeOrProcessKill()throws Exception {
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();Method destroy=RuntimeGameActivity.class.getDeclaredMethod("onDestroy");destroy.setAccessible(true);
  long start=System.nanoTime();destroy.invoke(activity);destroy.invoke(activity);assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<1000);
 }
 @Test public void runtimeDestroyDoesNotInterruptOrWaitForJvmExecutor()throws Exception {
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),completed=new CountDownLatch(1);AtomicInteger shutdowns=new AtomicInteger(),interrupts=new AtomicInteger();AtomicBoolean calledOnMain=new AtomicBoolean(true);
  ExecutorService blocking=new AbstractExecutorService(){public void shutdown(){shutdowns.incrementAndGet();calledOnMain.set(Looper.myLooper()==Looper.getMainLooper());entered.countDown();try{release.await(3,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}completed.countDown();}public java.util.List<Runnable> shutdownNow(){interrupts.incrementAndGet();throw new AssertionError("JLI must not be interrupted by teardown");}public boolean isShutdown(){return shutdowns.get()>0;}public boolean isTerminated(){return false;}public boolean awaitTermination(long timeout,TimeUnit unit){throw new AssertionError("JLI must not be joined");}public void execute(Runnable job){throw new AssertionError("unexpected JLI task");}};
  Field worker=RuntimeGameActivity.class.getDeclaredField("worker");worker.setAccessible(true);worker.set(activity,blocking);Method destroy=RuntimeGameActivity.class.getDeclaredMethod("onDestroy");destroy.setAccessible(true);
  long start=System.nanoTime();destroy.invoke(activity);destroy.invoke(activity);assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<500);assertFalse(activity.isFinishing());assertTrue(entered.await(2,TimeUnit.SECONDS));assertFalse(calledOnMain.get());assertEquals(1,shutdowns.get());assertEquals(0,interrupts.get());release.countDown();assertTrue(completed.await(2,TimeUnit.SECONDS));
  assertTrue(org.robolectric.shadows.ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(item->item.msg.contains("onDestroy RETURN ms=")));
 }
 @Test public void mainLooperTransportCloseRunsOnCleanupThreadAndDoesNotWait()throws Exception {
  assertSame(Looper.getMainLooper(),Looper.myLooper());CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),closed=new CountDownLatch(1);AtomicBoolean main=new AtomicBoolean(true);AtomicInteger count=new AtomicInteger();
  ServiceConnection.Transport transport=new ServiceConnection.Transport(){public ServiceConnection.Result probe(String token){return new ServiceConnection.Result(200,true,false);}public void cancel(){}public void close(){main.set(Looper.myLooper()==Looper.getMainLooper());count.incrementAndGet();entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}closed.countDown();}};
  ServiceConnection connection=new ServiceConnection(()->"",(s,h,r)->fail("dead Activity callback"),transport);long start=System.nanoTime();connection.close();connection.close();assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<250);assertTrue(entered.await(2,TimeUnit.SECONDS));assertFalse(main.get());release.countDown();assertTrue(closed.await(2,TimeUnit.SECONDS));assertEquals(1,count.get());
 }
 @Test public void jvmOutputAndCausedByReachDiskAndTaggedLogcatWithSecretsRedacted()throws Exception {
  java.io.File file=java.io.File.createTempFile("quest-jvm-output",".log");org.robolectric.shadows.ShadowLog.clear();
  try(RuntimeLog log=new RuntimeLog(file,java.util.Arrays.asList("private-fixture"))){log.chunk("Exception in thread main: loader fixture private-");log.chunk("fixture\nCaused by: java.lang.ClassNotFoundException: fixture.Main\n");}
  String disk=new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8);
  assertTrue(disk.contains("Caused by:"));assertFalse(disk.contains("private-fixture"));
  java.util.List<org.robolectric.shadows.ShadowLog.LogItem> logs=org.robolectric.shadows.ShadowLog.getLogsForTag("SPUDZWARE-JVM");assertEquals(2,logs.size());assertTrue(logs.get(0).msg.contains("[REDACTED]"));assertTrue(logs.get(1).msg.contains("ClassNotFoundException"));
 }
}
