package net.spudzware.nativecore;
import net.spudzware.nativecore.runtime.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.Assert.*;
public final class AsyncLifecycleTest {
 @Rule public TemporaryFolder temp=new TemporaryFolder();
 @Test public void connectionCloseDoesNotWaitForBlockingSocketCleanupAndClosesOnlyOnce()throws Exception {
  Thread owner=Thread.currentThread();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),finished=new CountDownLatch(1);AtomicInteger closes=new AtomicInteger();
  ServiceConnection.Transport transport=new ServiceConnection.Transport(){public ServiceConnection.Result probe(String token){return new ServiceConnection.Result(200,true,false);}public void cancel(){}public void close(){assertNotSame(owner,Thread.currentThread());closes.incrementAndGet();entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}finished.countDown();}};
  ServiceConnection c=new ServiceConnection(()->"",(s,h,r)->fail("closed listener called"),transport);long start=System.nanoTime();c.close();c.close();c.resume();assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<250);assertTrue(entered.await(2,TimeUnit.SECONDS));assertEquals(1,closes.get());release.countDown();assertTrue(finished.await(2,TimeUnit.SECONDS));
 }
 @Test public void lateProbeCannotCallListenerAfterClose()throws Exception {
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),ended=new CountDownLatch(1);AtomicInteger events=new AtomicInteger();
  ServiceConnection.Transport t=new ServiceConnection.Transport(){public ServiceConnection.Result probe(String token)throws Exception{entered.countDown();try{release.await();}catch(InterruptedException e){}ended.countDown();return new ServiceConnection.Result(200,true,false);}public void cancel(){release.countDown();}};
  ServiceConnection c=new ServiceConnection(()->"",(s,h,r)->events.incrementAndGet(),t);c.resume();assertTrue(entered.await(2,TimeUnit.SECONDS));int before=events.get();c.close();release.countDown();assertTrue(ended.await(2,TimeUnit.SECONDS));assertEquals(before,events.get());
 }
 @Test public void runtimeCloseIsIndependentOfBusyJvmWorkerAndHasBoundedTimeout()throws Exception {
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1),done=new CountDownLatch(1);AtomicBoolean timeout=new AtomicBoolean();
  long start=System.nanoTime();Future<?> job=RuntimeShutdown.begin(()->{entered.countDown();while(release.getCount()>0)try{release.await();}catch(InterruptedException ignored){}},t->{timeout.set(t);done.countDown();},50);
  assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)<250);assertTrue(entered.await(1,TimeUnit.SECONDS));assertTrue(done.await(2,TimeUnit.SECONDS));assertTrue(timeout.get());release.countDown();job.get(2,TimeUnit.SECONDS);
 }
 @Test public void successfulCleanupCompletesWithoutTimeout()throws Exception {
  AtomicInteger order=new AtomicInteger();RuntimeShutdown.begin(()->assertEquals(0,order.getAndIncrement()),t->{assertFalse(t);assertEquals(1,order.getAndIncrement());},2000).get(3,TimeUnit.SECONDS);assertEquals(2,order.get());
 }
 @Test public void failedCleanupStillFinishesCoordinator()throws Exception {
  AtomicBoolean finished=new AtomicBoolean();RuntimeShutdown.begin(()->{throw new IllegalStateException("cleanup fixture");},t->finished.set(true),1000).get(2,TimeUnit.SECONDS);assertTrue(finished.get());
 }
 @Test public void signalAndActualJavaExitCannotBeOverwrittenByGenericFailure()throws Exception {
  File root=temp.newFolder();GameRunState state=new GameRunState(root);state.exited(6,true);state.failed("LAUNCH_EXCEPTION","generic failure");state.frame();state.openxr(31,100);state.shutdown("RUNTIME_SHUTDOWN_TIMEOUT");JSONObject value=RuntimeFiles.object(new File(root,"last-run.json"));assertEquals("CRASHED",value.getString("stage"));assertEquals("NATIVE_SIGNAL",value.getString("exitKind"));assertEquals(6,value.getInt("signalNumber"));assertFalse(value.has("javaExitCode"));assertEquals("RUNTIME_SHUTDOWN_TIMEOUT",value.getString("shutdownKind"));
  File second=temp.newFolder();GameRunState java=new GameRunState(second);java.exited(1,false,"JLI_RETURN");java.failed("LAUNCH_EXCEPTION","generic");value=RuntimeFiles.object(new File(second,"last-run.json"));assertEquals("JAVA_EXIT",value.getString("exitKind"));assertEquals(1,value.getInt("javaExitCode"));assertEquals("JLI_RETURN",value.getString("exitSource"));
 }
 @Test public void stallAndActivityClosureDoNotInventJavaCodeOne()throws Exception {
  File root=temp.newFolder();GameRunState state=new GameRunState(root);state.failed("JVM_LAUNCH_STALL","deadline");JSONObject value=RuntimeFiles.object(new File(root,"last-run.json"));assertEquals("JVM_LAUNCH_STALL",value.getString("exitKind"));assertFalse(value.has("javaExitCode"));assertFalse(value.has("exitCode"));
  root=temp.newFolder();state=new GameRunState(root);state.shutdown("ACTIVITY_CLOSED");value=RuntimeFiles.object(new File(root,"last-run.json"));assertEquals("ACTIVITY_CLOSED",value.getString("exitKind"));assertFalse(value.has("exitCode"));
 }
 @Test public void diagnosticsRetainFirstExceptionEvenWithLongLogTail() {
  String text="startup\nException in thread main java.lang.NoClassDefFoundError: loader/Test\nCaused by: java.lang.ClassNotFoundException: loader.Test\n"+"later output\n".repeat(4000);String excerpt=RuntimeDiagnostics.excerpt(text);assertTrue(excerpt.contains("NoClassDefFoundError"));assertTrue(excerpt.contains("Caused by:"));assertFalse(excerpt.contains("No Java exception was captured"));
 }
 @Test public void noExceptionCaptureDoesNotBlameModOrInventCause(){String text=RuntimeDiagnostics.excerpt("Found JLI lib\nCalling JLI_Launch\n");assertTrue(text.contains("No Java exception was captured"));assertFalse(text.contains("Mod conflict"));}
 @Test public void logCloseIsIdempotentAndLateOutputIsIgnored()throws Exception {
  File file=temp.newFile();RuntimeLog log=new RuntimeLog(file,Arrays.asList("fixture-secret"));log.chunk("first fixture-secret\nlast");log.close();log.close();long length=file.length();log.chunk("late\n");assertEquals(length,file.length());String text=new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8);assertTrue(text.contains("[REDACTED]"));assertFalse(text.contains("fixture-secret"));assertTrue(text.endsWith("last\n"));
 }
 @Test public void cleanupSequenceClosesRemainingResourcesAfterOneFails()throws Exception {
  AtomicInteger completed=new AtomicInteger();Future<?> task=AsyncCleanup.sequence("fixture",()->{throw new IllegalStateException("first");},completed::incrementAndGet);assertThrows(ExecutionException.class,()->task.get(2,TimeUnit.SECONDS));assertEquals(1,completed.get());
 }
}
