package net.spudzware.launcher.quest;
import android.graphics.*;import android.os.*;import android.view.*;import android.widget.*;
import net.spudzware.nativecore.runtime.*;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import java.lang.reflect.*;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestSessionUi4036Test {
 private static void set(Object o,String n,Object v)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);f.set(o,v);}
 private static Object get(Object o,String n)throws Exception{Field f=o.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(o);}
 @Test public void realOwnershipReleaseRemovesAndroidLaunchOverlayBeforeFirstStereoMilestone()throws Exception{
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();
  SurfaceView surface=new SurfaceView(activity);TextView status=new TextView(activity);LaunchConsoleView console=new LaunchConsoleView(activity,id->{});
  set(activity,"quest",true);set(activity,"surface",surface);set(activity,"status",status);set(activity,"launchConsole",console);
  activity.onQuestXrState(1);Shadows.shadowOf(Looper.getMainLooper()).idle();
  assertEquals(View.GONE,status.getVisibility());assertEquals(View.GONE,console.getVisibility());assertEquals(0f,surface.getAlpha(),0f);assertFalse((Boolean)get(activity,"firstFrame"));assertNull(Shadows.shadowOf(activity).getNextStartedActivity());
 }
 @Test public void suspendedConsoleShowsRealResumeLogsAndQuitControls()throws Exception{
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();LaunchConsoleView view=new LaunchConsoleView(activity,id->{});
  JSONObject paused=new JSONObject().put("state","GAME_SUSPENDED").put("terminal",false).put("jvmEntered",true).put("stage","MINECRAFT PAUSED").put("session",new JSONObject().put("instanceName","My VR World").put("minecraftVersion","1.21.11").put("loader","Fabric + Vivecraft"));
  view.render(paused);assertEquals("MINECRAFT PAUSED",((TextView)get(view,"title")).getText().toString());assertEquals(View.VISIBLE,((Button)get(view,"resume")).getVisibility());
  view.render(new JSONObject(paused.toString()).put("state","GAME_XR_LOST"));assertEquals(View.GONE,((Button)get(view,"resume")).getVisibility());
 }
 @Test public void releasedSpatialPanelDoesNotUploadOrRepaintWhileGameOwnsXr()throws Exception{
  RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();QuestLaunchUi panel=new QuestLaunchUi(activity);
  JSONObject value=new JSONObject().put("state","STARTING_JVM").put("console","fixture");panel.render(value);String signature=(String)get(panel,"last");panel.ownershipReleased();panel.render(new JSONObject(value.toString()).put("console","game active"));assertEquals(signature,get(panel,"last"));panel.close();
 }
}
