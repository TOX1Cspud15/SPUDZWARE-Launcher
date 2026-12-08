package net.spudzware.nativecore.runtime;
import org.json.JSONObject;
/** Quest-only evidence policy. Never stops a process or changes a task/activity. */
public final class QuestVisualWatchdog {
 private QuestVisualWatchdog(){}
 public static boolean needsAttention(JSONObject visual){return visual.optBoolean("sessionRunning")&&visual.optLong("runningForMs")>=20000&&visual.optLong("acceptedStereoFrames")==0;}
 public static boolean previousNeedsAttention(JSONObject state,boolean recorded){
  JSONObject visual=state.optJSONObject("visual");boolean frames=state.optBoolean("gameFramesObserved")||(visual!=null&&visual.optLong("acceptedStereoFrames")>=30);
  String kind=state.optString("classification");boolean failed=state.optString("state").equals("FAILED");
  boolean endedWithoutFrames=state.optBoolean("terminal")&&state.optBoolean("jvmEntered")&&!frames&&!kind.equals("USER_CANCELLED");
  return failed||endedWithoutFrames||recorded&&!frames;
 }
}
