package net.spudzware.nativecore.runtime;
import org.junit.Test;import static org.junit.Assert.*;import org.json.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.Files;
public class QuestNativePointerDiagnosticsTest {
 @Test public void androidSigabrtIsNotAJavaExit()throws Exception{
  JSONObject record=new JSONObject().put("reason",2).put("status",6);JSONObject fact=RuntimeProcessEvidence.nativeSignalEvidence(record);assertNotNull(fact);assertEquals(6,fact.getInt("code"));
  LaunchStateMachine state=new LaunchStateMachine();state.apply(new JSONObject().put("type","JLI_LAUNCH_ENTER"));state.apply(fact);state.apply(new JSONObject().put("type","PROCESS_ENDED"));JSONObject result=state.snapshot();assertEquals("NATIVE_SIGNAL",result.getString("classification"));assertTrue(result.isNull("exitCode"));assertFalse(result.getJSONObject("facets").has("NativeCrashingTid"));assertEquals(6,result.getJSONObject("facets").getInt("NativeSignal"));
 }
 @Test public void exitSelfSixAndSigkillDoNotBecomeNativeAbort()throws Exception{
  assertNull(RuntimeProcessEvidence.nativeSignalEvidence(new JSONObject().put("reason",1).put("status",6)));
  assertNull(RuntimeProcessEvidence.nativeSignalEvidence(new JSONObject().put("reason",2).put("status",9)));
  assertNull(RuntimeProcessEvidence.nativeSignalEvidence(new JSONObject().put("reason",6).put("status",6)));
 }
 @Test public void laterTombstoneAddsRealThreadAndAbort()throws Exception{
  LaunchStateMachine state=new LaunchStateMachine();state.apply(new JSONObject().put("type","PROCESS_ENDED"));state.apply(RuntimeProcessEvidence.nativeSignalEvidence(new JSONObject().put("reason",2).put("status",6)));
  state.apply(new JSONObject().put("type","ANDROID_NATIVE_CRASH").put("code",6).put("tid",123).put("abortMessage","fixture abort").put("origin","Android debuggerd original-thread tombstone"));JSONObject result=state.snapshot();assertEquals("NATIVE_SIGNAL",result.getString("classification"));assertEquals(123,result.getJSONObject("facets").getInt("NativeCrashingTid"));assertEquals("fixture abort",result.getJSONObject("facets").getString("NativeAbortMessage"));
 }
 @Test public void ringKeepsIncompleteFirstAndPreservesPointerBits()throws Exception{
  File file=Files.createTempFile("allocator-fixture",".ring").toFile();try(RandomAccessFile out=new RandomAccessFile(file,"rw")){out.setLength(4096+64*16384);out.write("SPUDZWARE_STARTUP_ALLOCATOR_TRACE_V1\npid=234\n".getBytes(StandardCharsets.UTF_8));out.seek(4096);out.write("STATE=ENTERED  \nsequence=1\ninput=0x78adb380e0\nallocation=0xb4000078adb380e0\ntagChanged=true\n".getBytes(StandardCharsets.UTF_8));out.seek(4096+16384);out.write("STATE=COMPLETED\nsequence=2\n".getBytes(StandardCharsets.UTF_8));}
  try{String text=NativeAllocatorEvidence.read(file,234);assertTrue(text.indexOf("STATE=ENTERED")<text.indexOf("STATE=COMPLETED"));assertTrue(text.contains("0xb4000078adb380e0"));assertTrue(text.contains("not a signal-context unwind"));try{NativeAllocatorEvidence.read(file,235);fail("foreign process accepted");}catch(IOException expected){assertTrue(expected.getMessage().contains("PID/schema"));}}finally{file.delete();}
 }
 @Test public void corruptRingFailsExplicitly()throws Exception{File file=Files.createTempFile("bad-ring",".ring").toFile();try{try{NativeAllocatorEvidence.read(file,1);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("size"));}}finally{file.delete();}}
 @Test public void isolationProfilesAreExplicitAndRejectUnknown()throws Exception{assertEquals(0,QuestNativeDiagnostics.profile("baseline"));assertEquals(1,QuestNativeDiagnostics.profile("no_stdio_tee"));assertEquals(2,QuestNativeDiagnostics.profile("no_exit_hooks"));assertEquals(3,QuestNativeDiagnostics.profile("no_sdl_hooks"));assertEquals(4,QuestNativeDiagnostics.profile("no_allocator_probe"));try{QuestNativeDiagnostics.profile("disable-everything");fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("Unknown"));}}
 @Test public void configReadsAreBoundedWithoutNewAndroidApi()throws Exception{File file=Files.createTempFile("quest-profile",".json").toFile();try{Files.write(file.toPath(),"{\"profile\":\"no_stdio_tee\"}".getBytes(StandardCharsets.UTF_8));assertEquals("no_stdio_tee",QuestNativeDiagnostics.readProfile(file));Files.write(file.toPath(),new byte[4097]);try{QuestNativeDiagnostics.readProfile(file);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("4096"));}Files.write(file.toPath(),"bad-json".getBytes(StandardCharsets.UTF_8));try{QuestNativeDiagnostics.readProfile(file);fail();}catch(JSONException expected){assertNotNull(expected.getMessage());}}finally{file.delete();}}
}
