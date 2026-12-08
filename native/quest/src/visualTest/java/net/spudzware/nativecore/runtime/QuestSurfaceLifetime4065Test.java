package net.spudzware.nativecore.runtime;

import android.app.Activity;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowSystemClock;
import java.time.Duration;
import java.util.*;
import static org.junit.Assert.*;

/** Production Android-only controller with explicit frame/holder-drain doubles; not Meta emulation. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestSurfaceLifetime4065Test {
 Activity activity;FrameLayout root;SurfaceView surface;QuestSurfaceLifetimeTest test;List<JSONObject> events;String refusal="";long frame=0;
 @Before public void setup()throws Exception{
  QuestSurfaceLifetimeTest.configure(new JSONObject());activity=Robolectric.buildActivity(Activity.class).setup().visible().get();
  root=new FrameLayout(activity);surface=new SurfaceView(activity);surface.setAlpha(0f);root.addView(surface,new FrameLayout.LayoutParams(1680,1760));activity.setContentView(root);
  Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(surface.isAttachedToWindow());events=new ArrayList<>();
 }
 @After public void cleanup()throws Exception{if(test!=null)test.close();QuestSurfaceLifetimeTest.configure(new JSONObject());}
 void create(){test=new QuestSurfaceLifetimeTest(new Handler(Looper.getMainLooper()),new QuestSurfaceLifetimeTest.Owner(){public View surface(){return surface;}public String refusal(){return refusal;}public void record(JSONObject v){events.add(v);}},"same-session",42,7);}
 String phase()throws Exception{return events.get(events.size()-1).getString("phase");}
 JSONObject visual()throws Exception{
  JSONArray views=new JSONArray();for(int i=0;i<2;i++)views.put(new JSONObject().put("eye",i).put("image",new JSONObject().put("swapchain",30+i).put("imageRect",new JSONArray("[0,0,1680,1760]")).put("arrayIndex",0)).put("fov",new JSONArray("[-0.8,0.8,0.8,-0.8]")));
  JSONObject comp=new JSONObject().put("owner","MINECRAFT_VIVECRAFT").put("session",22).put("environmentBlendMode",1).put("layerCount",1).put("layers",new JSONArray().put(new JSONObject().put("type",35).put("flags",0).put("space",28).put("views",views)));
  return new JSONObject().put("pid",42).put("snapshotClock","CLOCK_MONOTONIC").put("sampledAtMonotonicMs",SystemClock.uptimeMillis()).put("sessionRunning",true).put("visibleSession",true).put("sessionState",5).put("contextMatches",true).put("latestXrResult",0).put("firstApiFailure","").put("acceptedStereoFrames",30).put("frame",++frame).put("viewCount",2).put("layerCount",1).put("eglBridge",new JSONObject().put("mode","QUEST_PBUFFER").put("lastEglError",12288).put("display","0x10").put("context","0x20").put("surface","0x30")).put("activeComposition",comp);
 }
 void step(long ms)throws Exception{ShadowSystemClock.advanceBy(Duration.ofMillis(ms));test.observe(visual());}
 void detach()throws Exception{create();step(0);assertEquals("BASELINE",phase());step(20000);assertEquals("DETACHING",phase());assertEquals(View.GONE,surface.getVisibility());test.detached();assertEquals("DETACHED",phase());}
 @Test public void strictSelectionDefaultOffAndAllConflictsRefused()throws Exception{
  assertFalse(QuestSurfaceLifetimeTest.selection(new JSONObject()));assertFalse(QuestSurfaceLifetimeTest.enabled());
  for(Object invalid:new Object[]{"true",1,new JSONObject(),new JSONArray()})assertThrows(java.io.IOException.class,()->QuestSurfaceLifetimeTest.selection(new JSONObject().put("surfaceLifetimeTest",invalid)));
  assertTrue(QuestSurfaceLifetimeTest.selection(new JSONObject().put("surfaceLifetimeTest",true)));
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB","questcraftGameReadyTest","retireLauncherActivityTest","transparentParentTest","colorProjectionAB"})assertThrows(java.io.IOException.class,()->QuestSurfaceLifetimeTest.selection(new JSONObject().put("surfaceLifetimeTest",true).put(flag,true)));
  for(String key:new String[]{"eglProviderTest","presentationObserverTest","profile"})assertThrows(java.io.IOException.class,()->QuestSurfaceLifetimeTest.selection(new JSONObject().put("surfaceLifetimeTest",true).put(key,"other")));
 }
 @Test public void diagnosticEntryClearsPriorSelectionBeforeAnyProductionOrSessionGate()throws Exception{
  QuestSurfaceLifetimeTest.configure(new JSONObject().put("surfaceLifetimeTest",true));assertTrue(QuestSurfaceLifetimeTest.enabled());
  assertFalse(QuestNativeDiagnostics.prepare(activity,null,null));assertFalse(QuestSurfaceLifetimeTest.enabled());assertEquals(View.VISIBLE,surface.getVisibility());
 }
 @Test public void noQualifiedGameExpiresWithoutTouchingViewOrActivity()throws Exception{
  create();refusal="NOT_QUEST_GLFW_RUNTIME";step(0);ShadowSystemClock.advanceBy(Duration.ofMillis(121000));Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("REFUSED",phase());assertEquals(View.VISIBLE,surface.getVisibility());assertFalse(activity.isFinishing());
 }
 @Test public void sameViewReturnsAfterBoundedIntervalAndSameGameAdvances()throws Exception{
  ViewParent original=surface.getParent();detach();assertEquals(0f,surface.getAlpha(),0f);
  step(19999);assertEquals("DETACHED",phase());step(1);assertEquals("RESTORING",phase());assertEquals(View.VISIBLE,surface.getVisibility());assertSame(original,surface.getParent());
  test.restored();assertEquals("RETURN",phase());step(10000);assertEquals("COMPLETE",phase());assertFalse(activity.isFinishing());assertFalse(Shadows.shadowOf(activity).isTaskMovedToBack());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
  int n=events.size();step(30000);assertEquals(n,events.size());assertEquals(0f,surface.getAlpha(),0f);
 }
 @Test public void focusLossDuringDetachedRestoresWithoutFinishingOrRetrying()throws Exception{
  detach();JSONObject v=visual().put("sessionState",4);test.observe(v);assertEquals("RESTORING",phase());assertEquals(View.VISIBLE,surface.getVisibility());test.restored();assertEquals("INVALID_RESTORED",phase());assertFalse(activity.isFinishing());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
 }
 @Test public void sessionContextSurfaceOrProjectionChangeInvalidatesAndRestores()throws Exception{
  for(String field:new String[]{"session","context","surface","flags","chain","rectangle"}){
   detach();JSONObject v=visual(),c=v.getJSONObject("activeComposition"),l=c.getJSONArray("layers").getJSONObject(0),im=l.getJSONArray("views").getJSONObject(0).getJSONObject("image");
   if(field.equals("session"))c.put("session",23);else if(field.equals("flags"))l.put("flags",1);else if(field.equals("chain"))im.put("swapchain",99);else if(field.equals("rectangle"))im.put("imageRect",new JSONArray("[0,0,840,1760]"));else v.getJSONObject("eglBridge").put(field,"0x40");
   test.observe(v);assertEquals(field,"RESTORING",phase());test.restored();assertEquals(field,"INVALID_RESTORED",phase());test.close();
  }
 }
 @Test public void staleOrUnchangingFramesNeverTriggerIntervention()throws Exception{
  create();step(0);JSONObject v=visual().put("sampledAtMonotonicMs",SystemClock.uptimeMillis()-4000);test.observe(v);assertEquals("INVALID_UNCHANGED",phase());assertEquals(View.VISIBLE,surface.getVisibility());
  create();step(0);v=visual().put("frame",frame-1);test.observe(v);assertEquals("INVALID_UNCHANGED",phase());
 }
 @Test public void unsupportedRuntimeWrongPidOrMissingNativeEvidenceDoNotDetach()throws Exception{
  create();refusal="NOT_QUEST_GLFW_RUNTIME";step(0);assertEquals("WAITING",phase());refusal="";
  test.observe(visual().put("pid",43));assertEquals("WAITING",phase());JSONObject v=visual();v.getJSONObject("eglBridge").put("mode","ANDROID_WINDOW_OR_NOT_INITIALIZED");test.observe(v);assertEquals("WAITING",phase());
  step(20000);assertEquals("BASELINE",phase());assertEquals(View.VISIBLE,surface.getVisibility());
 }
 @Test public void missingDestroyCallbackRestoresAndMissingRecreateCallbackOnlyReports()throws Exception{
  create();step(0);step(20000);ShadowSystemClock.advanceBy(Duration.ofMillis(6000));Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("RESTORING",phase());assertEquals(View.VISIBLE,surface.getVisibility());
  ShadowSystemClock.advanceBy(Duration.ofMillis(6000));Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("RESTORE_UNVERIFIED",phase());assertFalse(activity.isFinishing());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
 }
 @Test public void freshFrameWatchdogRestoresEvenIfObserverStops()throws Exception{
  detach();ShadowSystemClock.advanceBy(Duration.ofMillis(6000));Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("RESTORING",phase());assertEquals(View.VISIBLE,surface.getVisibility());test.restored();assertEquals("INVALID_RESTORED",phase());
 }
 @Test public void unexpectedSurfaceDestructionAndOwnerClosingRefuseFurtherIntervention()throws Exception{
  create();step(0);test.detached();assertEquals("INVALID_UNCHANGED",phase());assertEquals(View.VISIBLE,surface.getVisibility());
  create();step(0);refusal="RUNTIME_CLOSING_OR_FAILED";step(20000);assertEquals("INVALID_UNCHANGED",phase());assertEquals(View.VISIBLE,surface.getVisibility());
 }
 @Test public void activityDestructionCancelsCallbacksWithoutNewSurfaceOrQuit()throws Exception{
  detach();test.close();assertEquals("CLOSED_WITH_ACTIVITY",phase());int count=events.size();step(30000);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(count,events.size());assertFalse(activity.isFinishing());assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
 }
}
