package net.spudzware.nativecore.runtime;

import android.os.Handler;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;
import org.json.*;
import java.io.IOException;

/** Opt-in Android SurfaceView lifetime test. Contains no native, XR, JVM or quit calls. */
public final class QuestSurfaceLifetimeTest {
 static final String FLAG="surfaceLifetimeTest";
 static final long BASELINE_MS=20000,DETACHED_MS=20000,RETURN_MS=10000,CALLBACK_MS=5000;
 private static volatile boolean selected;
 interface Owner { View surface(); String refusal(); void record(JSONObject event); }
 static boolean selection(JSONObject config)throws IOException {
  Object v=config.opt(FLAG);
  if(v!=null&&v!=JSONObject.NULL&&!(v instanceof Boolean))throw new IOException(FLAG+" must be boolean");
  if(!Boolean.TRUE.equals(v))return false;
  if(!"baseline".equals(config.optString("profile","baseline")))throw new IOException("Surface lifetime test requires baseline diagnostics");
  for(String mode:new String[]{"eglProviderTest","presentationObserverTest"})if(!"off".equals(config.optString(mode,"off")))throw new IOException("Surface lifetime test cannot combine with "+mode);
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB","questcraftGameReadyTest","retireLauncherActivityTest","transparentParentTest","colorProjectionAB"})
   if(config.optBoolean(flag,false))throw new IOException("Surface lifetime test cannot combine with "+flag);
  return true;
 }
 static void configure(JSONObject config)throws IOException {selected=selection(config);}
 static boolean enabled(){return selected;}

 private final Handler ui;private final Owner owner;private final View surface;private final ViewParent parent;
 private final int originalVisibility,pid,task;private final String session;
 private final long created=SystemClock.uptimeMillis();
 private long phaseAt=created,lastObservation=created,lastFrame=-1;private String fingerprint="",phase="WAITING",invalid="";
 private boolean closed,destroyed,restored;private String lastRefusal="";private final Runnable watchdog=this::watchdog;
 QuestSurfaceLifetimeTest(Handler ui,Owner owner,String session,int pid,int task){
  this.ui=ui;this.owner=owner;this.session=session;this.pid=pid;this.task=task;
  surface=owner.surface();parent=surface.getParent();originalVisibility=surface.getVisibility();
  note("WAITING_FOR_FOCUSED_GLFW_PBUFFER");ui.postDelayed(watchdog,1000);
 }
 private void note(String reason){try{owner.record(new JSONObject().put("phase",phase).put("reason",reason).put("sessionId",session).put("runtimePid",pid).put("taskId",task)
  .put("uptimeMs",SystemClock.uptimeMillis()).put("clock","CLOCK_MONOTONIC").put("frame",lastFrame).put("identity",fingerprint)
  .put("surfaceVisibility",surface.getVisibility()).put("originalVisibility",originalVisibility).put("destroyCallbackDrained",destroyed)
  .put("restoreCallbackDrained",restored).put("invalidReason",invalid).put("physicalVisibilityVerified",false));}catch(JSONException impossible){throw new IllegalStateException(impossible);}}
 private static String pointer(JSONObject e,String key)throws JSONException{String s=e.getString(key);if(!s.matches("0x[0-9a-fA-F]+")||s.matches("0x0+"))throw new JSONException("Missing live EGL "+key);return s;}
 static String identity(JSONObject v)throws JSONException {
  if(!v.getBoolean("sessionRunning")||!v.getBoolean("visibleSession")||v.getInt("sessionState")!=5||!v.getBoolean("contextMatches")||v.getInt("latestXrResult")!=0||!v.optString("firstApiFailure","").isEmpty()||v.getInt("acceptedStereoFrames")<30)throw new JSONException("Game not focused/qualified");
  if(v.getInt("layerCount")!=1||v.getInt("viewCount")!=2)throw new JSONException("Changed stereo layer count");
  JSONObject e=v.getJSONObject("eglBridge");if(!"QUEST_PBUFFER".equals(e.getString("mode"))||e.getInt("lastEglError")!=12288)throw new JSONException("Not a healthy Quest pbuffer");
  StringBuilder s=new StringBuilder(pointer(e,"display")).append('/').append(pointer(e,"context")).append('/').append(pointer(e,"surface"));
  JSONObject c=v.getJSONObject("activeComposition");if(!"MINECRAFT_VIVECRAFT".equals(c.getString("owner"))||c.getLong("session")==0||c.getInt("environmentBlendMode")!=1||c.getInt("layerCount")!=1)throw new JSONException("Changed game owner/blend");
  JSONArray layers=c.getJSONArray("layers");if(layers.length()!=1)throw new JSONException("Changed projection");JSONObject layer=layers.getJSONObject(0);
  if(layer.getInt("type")!=35||layer.getLong("flags")!=0||layer.getLong("space")==0)throw new JSONException("Unsupported projection");
  s.append('/').append(c.getLong("session")).append('/').append(layer.getLong("space"));JSONArray views=layer.getJSONArray("views");
  if(views.length()!=2)throw new JSONException("Not stereo");long left=0;
  for(int i=0;i<2;i++){JSONObject view=views.getJSONObject(i),image=view.getJSONObject("image");long chain=image.getLong("swapchain");JSONArray rect=image.getJSONArray("imageRect");
   if(view.getInt("eye")!=i||chain==0||image.getInt("arrayIndex")!=0||rect.length()!=4||rect.getInt(0)!=0||rect.getInt(1)!=0||rect.getInt(2)<=0||rect.getInt(3)<=0||i==1&&chain==left)throw new JSONException("Unsupported eye subimage");
   if(i==0)left=chain;s.append('/').append(chain).append(':').append(rect).append(':').append(view.getJSONArray("fov"));
  }return s.toString();
 }
 void observe(JSONObject value){
  if(closed)return;long now=SystemClock.uptimeMillis();String refusal=owner.refusal();
  try{
   if(!refusal.isEmpty())throw new JSONException(refusal);
   if(surface.getParent()!=parent||owner.surface()!=surface)throw new JSONException("Android view identity changed");
   if(value.getInt("pid")!=pid||!"CLOCK_MONOTONIC".equals(value.getString("snapshotClock")))throw new JSONException("Wrong process/clock");
   long age=now-value.getLong("sampledAtMonotonicMs");if(age<0||age>3500)throw new JSONException("Stale frame snapshot");
   String key=identity(value);long frame=value.getLong("frame");if(frame<=lastFrame)throw new JSONException("Game frames stopped advancing");
   if(!fingerprint.isEmpty()&&!fingerprint.equals(key))throw new JSONException("Game EGL/session/projection identity changed");
   if(phase.equals("WAITING")){
    if(originalVisibility!=View.VISIBLE||!surface.isAttachedToWindow())throw new JSONException("Original Android surface view not attached/visible");
    fingerprint=key;phase="BASELINE";phaseAt=now;
   }
   lastFrame=frame;lastObservation=now;
   if(phase.equals("BASELINE")&&now-phaseAt>=BASELINE_MS){phase="DETACHING";phaseAt=now;note("REQUEST_ANDROID_SURFACE_GONE");surface.setVisibility(View.GONE);}
   else if(phase.equals("DETACHED")&&now-phaseAt>=DETACHED_MS)restore("BOUNDED_DETACHED_INTERVAL_COMPLETE");
   else if(phase.equals("RETURN")&&now-phaseAt>=RETURN_MS)complete("COMPLETE","SAME_GAME_IDENTITY_ADVANCING_AFTER_RESTORE");
   else note("QUALIFIED_GAME_FRAME");
  }catch(JSONException invalidState){if(!phase.equals("WAITING"))abort(invalidState.getMessage());else if(!lastRefusal.equals(invalidState.getMessage())){lastRefusal=invalidState.getMessage();note("WAITING_REFUSAL: "+lastRefusal);}}
 }
 void detached(){if(closed)return;if(phase.equals("BASELINE")||phase.equals("RETURN")){abort("UNEXPECTED_ANDROID_SURFACE_DESTRUCTION");return;}if(!phase.equals("DETACHING"))return;destroyed=true;phase="DETACHED";phaseAt=SystemClock.uptimeMillis();note("ANDROID_SURFACE_DESTROY_AND_NATIVE_DETACH_DRAINED");}
 void restored(){if(closed||!phase.equals("RESTORING"))return;restored=true;phaseAt=SystemClock.uptimeMillis();
  if(invalid.isEmpty()){phase="RETURN";note("ANDROID_SURFACE_RECREATION_AND_NATIVE_BIND_DRAINED");}else complete("INVALID_RESTORED",invalid);
 }
 void abort(String reason){if(closed)return;if(invalid.isEmpty())invalid=reason;
  if(phase.equals("WAITING")||phase.equals("BASELINE")){complete("INVALID_UNCHANGED",invalid);return;}
  if(phase.equals("RETURN")){complete("INVALID_RESTORED",invalid);return;}
  if(!phase.equals("RESTORING"))restore("INVALID_COMPARISON_RESTORE_REQUESTED");else note("RESTORING_INVALID_COMPARISON");
 }
 private void restore(String why){phase="RESTORING";phaseAt=SystemClock.uptimeMillis();note(why);surface.setVisibility(originalVisibility);}
 private void complete(String state,String why){phase=state;note(why);closed=true;ui.removeCallbacks(watchdog);}
 private void watchdog(){if(closed)return;long now=SystemClock.uptimeMillis();
  if(phase.equals("WAITING")&&now-created>120000)complete("REFUSED","NO_QUALIFIED_GAME_WITHIN_BOUND");
  else if((phase.equals("DETACHING")||phase.equals("RESTORING"))&&now-phaseAt>CALLBACK_MS){
   if(phase.equals("DETACHING"))abort("SURFACE_DESTROY_CALLBACK_NOT_DRAINED");
   else complete("RESTORE_UNVERIFIED","SURFACE_RECREATION_CALLBACK_NOT_DRAINED_NO_FORCE_STOP");
  }else if(!phase.equals("WAITING")&&now-lastObservation>5000)abort("FRESH_GAME_FRAME_OBSERVATION_STOPPED");
  if(!closed)ui.postDelayed(watchdog,1000);
 }
 void close(){if(closed)return;complete("CLOSED_WITH_ACTIVITY","ACTIVITY_DESTROYING_NO_NEW_SURFACE_OR_QUIT_REQUEST");}
}
