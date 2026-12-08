package net.spudzware.nativecore.runtime;
import org.junit.Test;import static org.junit.Assert.*;import java.io.*;import java.nio.file.*;import java.util.*;import org.json.*;
public class QuestRuntime4034Test {
 private LaunchSession replay(String run)throws Exception{
  String base="/quest-runtime4034/"+run+"/";String metadata=new String(getClass().getResourceAsStream(base+"instance.json").readAllBytes(),"UTF-8");JSONObject info=new JSONObject(metadata);File instance=Files.createTempDirectory("quest-real-replay-").resolve(info.getString("instanceId")).toFile(),folder=new File(instance,"launches/"+info.getString("sessionId"));assertTrue(folder.mkdirs());
  for(String name:new String[]{"instance.json","events.ndjson","runtime.log","stderr.log","native-exit.json","native-fatal.log"})try(InputStream input=getClass().getResourceAsStream(base+name)){if(input!=null)Files.copy(input,new File(folder,name).toPath());}
  return LaunchSession.open(instance,info.getString("sessionId"),Collections.emptyList());
 }
 @Test public void realBuildBChild127DoesNotHideMainSigabrt()throws Exception{
  LaunchSession session=replay("123848");JSONObject state=session.refresh();assertEquals("NATIVE_SIGNAL",state.getString("classification"));assertTrue(state.isNull("exitCode"));JSONObject f=state.getJSONObject("facets");assertEquals(6,f.getInt("NativeSignal"));assertEquals(7807,f.getJSONObject("IgnoredProcessEvent").getInt("pid"));assertEquals(7523,f.getJSONObject("IgnoredProcessEvent").getInt("runtimePid"));assertTrue(f.has("JavaMain"));assertEquals("FRAMEBUFFER_READY",f.getString("Renderer"));assertFalse(LaunchSession.failureText(state).contains("JVM_EXIT · exit 127"));
 }
 @Test public void realBuildAStillReportsItsDistinctPreMainPointerAbort()throws Exception{
  JSONObject state=replay("123645").refresh();assertEquals("NATIVE_SIGNAL",state.getString("classification"));assertTrue(state.isNull("exitCode"));assertFalse(state.getJSONObject("facets").has("JavaMain"));assertTrue(state.getJSONObject("facets").getString("NativeAbortMessage").contains("0x78da2470e0"));
 }
 @Test public void childCannotTerminateLiveGameButOwnerCan()throws Exception{
  LaunchStateMachine state=new LaunchStateMachine();state.apply(new JSONObject().put("type","JLI_LAUNCH_ENTER").put("pid",7523),7523);state.apply(new JSONObject().put("type","JVM_EXIT").put("pid",7807).put("code",127),7523);assertFalse(state.snapshot().getBoolean("terminal"));state.apply(new JSONObject().put("type","MINECRAFT_STARTED").put("pid",7523),7523);state.apply(new JSONObject().put("type","GAME_FRAME").put("pid",7523),7523);assertEquals("RUNNING",state.snapshot().getString("state"));state.apply(new JSONObject().put("type","JVM_EXIT").put("pid",7523).put("code",1),7523);assertEquals("JVM_EXIT",state.snapshot().getString("classification"));assertEquals(1,state.snapshot().getInt("exitCode"));
 }
 @Test public void foreignOrUnidentifiedTerminalFactsAreNotOwnerEvidence()throws Exception{
  LaunchStateMachine state=new LaunchStateMachine();state.apply(new JSONObject().put("type","ANDROID_NATIVE_CRASH").put("pid",999).put("code",6),7523);state.apply(new JSONObject().put("type","JVM_EXIT").put("code",127),7523);assertFalse(state.snapshot().getBoolean("terminal"));assertEquals("UNOWNED_RUNTIME_EVENT",state.snapshot().getJSONObject("facets").getJSONObject("IgnoredProcessEvent").getString("type"));
 }
 @Test public void realMainNativeCrashTakesPriorityOverExitHookDuringTeardown()throws Exception{
  LaunchStateMachine state=new LaunchStateMachine();state.apply(new JSONObject().put("type","JVM_EXIT").put("pid",7523).put("code",0),7523);state.apply(new JSONObject().put("type","ANDROID_NATIVE_CRASH").put("pid",7523).put("code",6),7523);assertEquals("NATIVE_SIGNAL",state.snapshot().getString("classification"));assertTrue(state.snapshot().isNull("exitCode"));assertEquals(0,state.snapshot().getJSONObject("facets").getInt("ObservedJavaExitCodeBeforeNativeCrash"));
 }
}
