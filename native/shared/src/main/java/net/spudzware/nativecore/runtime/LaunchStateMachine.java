package net.spudzware.nativecore.runtime;
import org.json.*;
/** The event reducer is authoritative. Focus/lifecycle observations never imply game exit. */
public final class LaunchStateMachine {
 public enum State{IDLE,PREPARING,VALIDATING,STARTING_RUNTIME,STARTING_JVM,STARTING_MINECRAFT,STARTING_OPENXR,WAITING_FOR_GAME,RUNNING,GAME_SUSPENDING,GAME_SUSPENDED,GAME_RESUMING,GAME_XR_LOST,STOPPING,EXITED,FAILED,CANCELLED}
 private State state=State.IDLE;private String stage="Preparing launch",classification="",error="";
 private JSONObject failure;private Integer exitCode;private boolean terminal,jvm,gameFrames,visualProtocol;
 private final JSONObject facets=new JSONObject();
 public static JSONObject ownedEvent(JSONObject event,int runtimePid)throws JSONException{
  String type=event.optString("type");boolean processTerminal=java.util.Arrays.asList("JVM_EXIT","JLI_RETURN","JLI_LAUNCH_RETURN","NATIVE_SIGNAL","ANDROID_NATIVE_CRASH","ANDROID_LOW_MEMORY","PROCESS_ENDED","PROCESS_STATUS").contains(type);
  if(runtimePid<=0||!processTerminal||event.optInt("pid")==runtimePid)return event;
  return new JSONObject(event.toString()).put("reportedType",type).put("type",event.optInt("pid")>0?"CHILD_PROCESS_EXIT":"UNOWNED_RUNTIME_EVENT").put("runtimePid",runtimePid).put("ignoredForRuntimeState",true);
 }
 public synchronized void apply(JSONObject event,int runtimePid)throws JSONException{apply(ownedEvent(event,runtimePid));}
 public synchronized void apply(JSONObject event)throws JSONException{
  String type=event.optString("type"),detail=event.optString("detail");
  String origin=event.optString("origin",event.optString("source"));
  if(origin.equals("spudzware_panel")){
   facets.put("BootstrapStage",type);
   if(type.equals("XR_TAKEOVER_REQUEST")||type.equals("LAUNCHER_FADING")){state=State.STARTING_OPENXR;stage="ENTERING MINECRAFT...";facets.put("Handoff",type);}
   return;
  }
  if(type.equals("XR_VISUAL_PROTOCOL")){visualProtocol=true;return;}
  if(type.equals("XR_VISUAL_ATTENTION")){facets.put("VisualAttention",detail);return;}
  if(type.startsWith("XR_")&&origin.equals("spudzware_game_visual")){
   if(java.util.Arrays.asList("XR_INSTANCE_READY","XR_SESSION_READY","XR_SWAPCHAINS_READY","XR_SESSION_RUNNING","XR_FIRST_WAIT_FRAME","XR_FIRST_BEGIN_FRAME","XR_FIRST_LEFT_EYE_RENDER","XR_FIRST_RIGHT_EYE_RENDER","XR_FIRST_END_FRAME","XR_FIRST_PRESENTED_FRAME").contains(type)){facets.put("LastVisualMilestone",type);facets.put(type,"OBSERVED");if(!gameFrames&&state!=State.GAME_SUSPENDED&&state!=State.GAME_XR_LOST){state=State.WAITING_FOR_GAME;stage=type.replace('_',' ');}}
   return;
  }
  if(type.equals("CHILD_PROCESS_EXIT")||type.equals("UNOWNED_RUNTIME_EVENT")){facets.put("IgnoredProcessEvent",new JSONObject(event.toString()));return;}
  if(type.equals("LIFECYCLE")){String facet=event.optString("facet","RuntimeActivity");facets.put(facet,detail);if(facet.equals("RuntimeActivity")&&detail.contains("onDestroy BEGIN")&&detail.contains("finishReason=NONE"))facets.put("UnrequestedActivityDestroy",detail);return;}
  if(type.equals("PROCESS_ALIVE")){facets.put("MinecraftProcess","ALIVE");return;}
  if(type.equals("PROCESS_STATUS")){if(event.opt("code") instanceof Number)facets.put("ProcessStatus",event.getInt("code")).put("ProcessStatusSource",detail);return;}
  if(type.equals("ANDROID_LOW_MEMORY")){facets.put("MinecraftProcess","ENDED").put("AndroidExitReason",3);if(!classification.equals("NATIVE_SIGNAL")){fail(event,"ANDROID_LOW_MEMORY",detail);terminal=true;}return;}
  if(type.equals("ANDROID_NATIVE_CRASH")){
   if(!(event.opt("code") instanceof Number)||event.optInt("code")<=0)return;
   facets.put("NativeSignal",event.getInt("code")).put("NativeSignalSource",event.optString("origin","Android native crash evidence"));
   if(event.has("abortMessage"))facets.put("NativeAbortMessage",event.optString("abortMessage"));
   int crashingTid=event.optInt("crashingTid",event.optInt("tid"));if(crashingTid>0)facets.put("NativeCrashingTid",crashingTid);
   if(!event.optString("threadName").isEmpty())facets.put("NativeCrashingThread",event.getString("threadName"));
   if(exitCode!=null){facets.put("ObservedJavaExitCodeBeforeNativeCrash",exitCode);exitCode=null;}
   if(!classification.equals("NATIVE_SIGNAL")){fail(event,"NATIVE_SIGNAL","Native fatal signal "+event.getInt("code")+" ("+event.optString("origin","Android native crash evidence")+")");terminal=true;}return;
  }
  if(type.equals("PROCESS_ENDED")&&terminal){facets.put("MinecraftProcess","ENDED");return;}
  if(terminal)return;
  if(state==State.STOPPING&&!java.util.Arrays.asList("JLI_RETURN","JLI_LAUNCH_RETURN","JVM_EXIT","NATIVE_SIGNAL","PROCESS_ENDED","USER_FORCE_STOP").contains(type))return;
  switch(type){
   case "PREPARING":state=State.PREPARING;break;
   case "VALIDATING":state=State.VALIDATING;break;
   case "RUNTIME_PREPARE":state=State.STARTING_RUNTIME;break;
   case "JVM_PREPARE":state=State.STARTING_JVM;facets.put("JVM","STARTING");break;
   case "JLI_ARGUMENTS_READY":facets.put("NativeArgc",event.optInt("code"));return;
   case "JLI_LIBRARY_LOADED":case "JLI_ENTRY_RESOLVED":case "JVM_OUTPUT_ACTIVE":facets.put(type,"CONFIRMED");return;
   case "JLI_LAUNCH_ENTER":case "JLI_ENTERED":jvm=true;state=State.STARTING_JVM;facets.put("JVM","JLI_LAUNCH_ENTERED");break;
   case "JAVA_MAIN_STARTING":facets.put("JavaMain","STARTING_OBSERVED");return;
   case "JAVA_MAIN_REACHED":facets.put("JavaMain","REAL_JAVA_OUTPUT_OBSERVED");return;
   case "FABRIC_STARTED":case "MINECRAFT_STARTED":if(!gameFrames)state=State.STARTING_MINECRAFT;facets.put("JVM","EXECUTING_JAVA");break;
   case "RESOURCES_LOADING":facets.put("Resources","LOADING_OBSERVED");break;
   case "AUDIO_READY":facets.put("Audio","SOUND_ENGINE_STARTED");break;
   case "VIVECRAFT_STARTED":facets.put("Vivecraft","INITIALIZATION_OBSERVED");break;
   case "OPENXR_HANDOFF_BEGIN":case "OPENXR_HANDOFF":case "OPENXR_REQUEST":if(!gameFrames)state=State.STARTING_OPENXR;facets.put("OpenXR","GAME_INSTANCE_REQUESTED");break;
   case "OPENXR_HANDOFF_COMPLETE":facets.put("BootstrapOpenXR","DESTROYED_BEFORE_GAME_LOADER_INIT");stage="Bootstrap OpenXR released; preparing game loader";return;
   case "OPENXR_LOADER_INIT_BEGIN":state=State.STARTING_OPENXR;facets.put("GameOpenXRLoader","INITIALIZING");stage="Initializing Minecraft / Vivecraft OpenXR loader";return;
   case "OPENXR_LOADER_INIT_END":facets.put("GameOpenXRLoader",event.optInt("code")>=0?"INITIALIZED":"FAILED rc="+event.optInt("code"));return;
   case "XR_INSTANCE_CREATED":facets.put("GameOpenXRInstance","CREATED");return;
   case "OPENXR_FOCUS":facets.put("OpenXRSessionState",event.optInt("code"));return;
   case "OPENXR_SESSION_ENDED":gameFrames=false;if(state!=State.GAME_SUSPENDED&&state!=State.GAME_XR_LOST)state=State.WAITING_FOR_GAME;facets.put("OpenXR","GAME_SESSION_ENDED");stage="Game OpenXR session ended; waiting for runtime restart or actual exit";return;
   case "OPENXR_PROGRESS":if((event.optInt("flags")&28)==28)facets.put("Controllers","BOTH_POSES_AND_ACTION_SYNC_OBSERVED");facets.put("OpenXRFlags",event.optInt("flags")).put("StereoFrames",event.optInt("frames"));return;
   case "OPENXR_SESSION":if(!gameFrames)state=State.WAITING_FOR_GAME;facets.put("OpenXR","GAME_SESSION_CREATED");break;
   case "FRAMEBUFFER_READY":state=State.WAITING_FOR_GAME;facets.put("Renderer","FRAMEBUFFER_READY");break;
   case "GAME_FRAME":if(state==State.GAME_SUSPENDED||state==State.GAME_XR_LOST)return;if(visualProtocol&&!facets.has("XR_FIRST_PRESENTED_FRAME"))return;gameFrames=true;state=State.RUNNING;facets.put("OpenXR","GAME_FRAMES_OBSERVED");break;
   case "GAME_SUSPENDING":state=State.GAME_SUSPENDING;stage="Pausing Minecraft VR; keeping the JVM alive";return;
   case "GAME_SUSPENDED":gameFrames=false;state=State.GAME_SUSPENDED;facets.put("OpenXR","SESSION_STOPPED_OBJECTS_RETAINED").put("Resumable",true);stage="MINECRAFT PAUSED";return;
   case "GAME_RESUMING":if(state==State.GAME_SUSPENDED||state==State.GAME_RESUMING){state=State.GAME_RESUMING;stage="RESUMING MINECRAFT...";}return;
   case "GAME_RESUMED":gameFrames=true;state=State.RUNNING;facets.put("OpenXR","GAME_FRAMES_OBSERVED");stage="Minecraft resumed in the same JVM";return;
   case "GAME_XR_LOST":gameFrames=false;state=State.GAME_XR_LOST;facets.put("Resumable",false);stage="VR session lost; Minecraft process retained. View logs or quit session.";return;
   case "STOP_REQUEST":state=State.STOPPING;break;
   case "CANCEL":if(!jvm){state=State.CANCELLED;classification="USER_CANCELLED";terminal=true;}else return;break;
   case "USER_FORCE_STOP":state=State.EXITED;classification="USER_FORCE_STOP";terminal=true;break;
   case "JLI_LAUNCH_RETURN":case "JLI_RETURN":case "JVM_EXIT":
    if(!(event.opt("code") instanceof Number))return;
    exitCode=event.getInt("code");classification=type.equals("JVM_EXIT")?"JVM_EXIT":"JLI_RETURN";if(exitCode==0){if(facets.has("UnrequestedActivityDestroy"))fail(event,"ACTIVITY_DESTROYED","Android destroyed the runtime Activity without a recorded launcher quit request; JVM later exited 0. Task-removal caller remains unknown.");else if(jvm&&!gameFrames&&state!=State.STOPPING)fail(event,"EXIT_BEFORE_GAME","JVM exited 0 before qualified Minecraft stereo frames. This is not verified gameplay.");else state=State.EXITED;}else fail(event,classification,(type.equals("JVM_EXIT")?"JVM exit hook reported code ":"JLI_Launch returned rc=")+exitCode);terminal=true;facets.put("JVM","EXITED");break;
   case "NATIVE_SIGNAL":if(!(event.opt("code") instanceof Number)||event.getInt("code")<=0)return;fail(event,"NATIVE_SIGNAL","Native fatal signal "+event.optInt("code"));facets.put("NativeSignal",event.optInt("code"));terminal=true;break;
   case "JLI_CAPTURE_FAILURE":case "JLI_LOADER_FAILURE":fail(event,"NATIVE_INITIALIZATION_FAILURE",type.equals("JLI_CAPTURE_FAILURE")?"Native stdout/stderr did not acknowledge both pre-JLI probes":"JLI library/entrypoint initialization failed");facets.put("NativeLoaderResult",event.optInt("code"));terminal=true;stage="JLI library/entrypoint initialization failed; inspect stderr";return;
   case "PREPARATION_FAILED":fail(event,detail.contains("INCOMPATIBLE QUEST MOD [")||detail.contains("Known incompatible Quest mod cannot be safely deactivated")?"INCOMPATIBLE_MOD":"RUNTIME_INITIALIZATION_FAILURE",detail.isEmpty()?"Runtime preparation raised an explicit error (no detail supplied)":detail);error=detail;terminal=true;break;
   case "PROCESS_ENDED":facets.put("MinecraftProcess","ENDED");fail(event,"ANDROID_PROCESS_EXIT",detail.isEmpty()?"Android observation confirmed the runtime process ended; JVM return status unknown":detail);error=detail;terminal=true;break;
   default:return;
  }
  if(!detail.isEmpty())stage=detail;
  else if(type.equals("JLI_ENTERED")||type.equals("JLI_LAUNCH_ENTER"))stage="JLI_Launch entered";
  else if(type.equals("JLI_RETURN")||type.equals("JLI_LAUNCH_RETURN"))stage="JLI_Launch returned rc="+exitCode;
  else if(type.equals("JVM_EXIT"))stage="JVM exit hook reported "+exitCode;
  else if(type.equals("OPENXR_HANDOFF"))stage="Releasing launch panel for Minecraft OpenXR";
  else if(type.equals("OPENXR_REQUEST"))stage="Minecraft requested its OpenXR instance";
  else if(type.equals("OPENXR_SESSION"))stage="Game OpenXR session created; waiting for game frames";
 }
 private void fail(JSONObject event,String kind,String reason)throws JSONException{String from=state.name();failure=new JSONObject().put("from",from).put("to","FAILED").put("reason",reason).put("source",event.optString("origin",event.optString("source","LaunchStateMachine.apply")+"/"+event.optString("type"))).put("event",event.optString("type")).put("time",event.optLong("time")).put("stage",stage).put("runtimeAlive",facets.optString("MinecraftProcess").equals("ALIVE")?Boolean.TRUE:facets.optString("MinecraftProcess").equals("ENDED")?Boolean.FALSE:JSONObject.NULL).put("jvmState",facets.optString("JVM","NOT_STARTED")).put("jliState",event.optString("type").contains("RETURN")?"RETURNED rc="+event.optInt("code"):event.optString("type").equals("JVM_EXIT")?"EXIT_HOOK rc="+event.optInt("code"):jvm?"ENTERED":"NOT_ENTERED").put("activityState",facets.optString("RuntimeActivity","UNKNOWN")).put("openxrState",facets.optString("OpenXR","NOT_REQUESTED"));state=State.FAILED;classification=kind;android.util.Log.e("SPUDZWARE-LAUNCH-STATE",failure.toString());}
 public synchronized JSONObject snapshot()throws JSONException{return new JSONObject().put("state",state.name()).put("stage",stage).put("terminal",terminal).put("jvmEntered",jvm).put("gameFramesObserved",gameFrames).put("classification",classification).put("exitCode",exitCode==null?JSONObject.NULL:exitCode).put("error",error).put("failure",failure==null?JSONObject.NULL:new JSONObject(failure.toString())).put("failureReason",failure==null?"":failure.optString("reason")).put("facets",new JSONObject(facets.toString()));}
 public static String outputFact(String line){
  String text=line.trim();if(text.startsWith("/")||text.startsWith("\\")||text.startsWith("Runtime environment ")||text.startsWith("Runtime game directory=")||text.startsWith("SPUDZWARE 40"))return null;String value=line.toLowerCase(java.util.Locale.ROOT);
  if(value.contains("exception")||value.contains("error")||value.startsWith("-d")||value.startsWith("-x"))return null;
  if(value.contains("loading minecraft")&&value.contains("fabric loader"))return "FABRIC_STARTED";
  if(value.contains("sound engine started"))return "AUDIO_READY";
  if(value.contains("reloading resourcemanager")||value.contains("loading resources"))return "RESOURCES_LOADING";
  if(value.contains("vivecraft")&&(value.contains("initializ")||value.contains("starting vivecraft")))return "VIVECRAFT_STARTED";
  if(value.contains("starting minecraft")||value.contains("setting user:"))return "MINECRAFT_STARTED";
  return null;
 }
}
