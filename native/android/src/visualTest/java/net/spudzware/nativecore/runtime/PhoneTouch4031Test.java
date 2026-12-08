package net.spudzware.nativecore.runtime;

import android.app.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.util.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=34,qualifiers="w720dp-h360dp-xhdpi") @LooperMode(LooperMode.Mode.PAUSED)
public class PhoneTouch4031Test {
    final List<String> events=new ArrayList<>();
    GameInput input;PhoneTouchGestures touch;Handler clock;AtomicBoolean grabbed=new AtomicBoolean(true);
    int target=1;boolean block=true,point;long time;
    @Before public void setup(){PhoneTouchState.clear();org.lwjgl.glfw.CallbackBridge.grabbing=true;
        input=new GameInput(new GameInput.Events(){public void key(int c,int a,int m){events.add("k"+c+"="+a);}public void mouse(int b,int a){events.add("m"+b+"="+a);}public void cursor(float x,float y){events.add("cursor");}public void scroll(double y){}public void character(char c){}});
        clock=new Handler(Looper.getMainLooper());touch=new PhoneTouchGestures(input,clock,grabbed::get,()->new PhoneTouchState.Snapshot(true,target,block,500,300,false,point,SystemClock.uptimeMillis()),60,8,()->{});
    }
    @After public void cleanup(){touch.cancel();clock.removeCallbacksAndMessages(null);PhoneTouchState.clear();org.lwjgl.glfw.CallbackBridge.grabbing=false;}
    private void send(int action,int[] ids,float... xy){MotionEvent.PointerProperties[] props=new MotionEvent.PointerProperties[ids.length];MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[ids.length];for(int n=0;n<ids.length;n++){props[n]=new MotionEvent.PointerProperties();props[n].id=ids[n];props[n].toolType=MotionEvent.TOOL_TYPE_FINGER;coords[n]=new MotionEvent.PointerCoords();coords[n].x=xy[n*2];coords[n].y=xy[n*2+1];coords[n].pressure=coords[n].size=1;}
        MotionEvent e=MotionEvent.obtain(0,time+=20,action,ids.length,props,coords,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);touch.event(e,1000,600);e.recycle();}
    private void tap(float x,float y){send(MotionEvent.ACTION_DOWN,new int[]{4},x,y);send(MotionEvent.ACTION_UP,new int[]{4},x,y);}
    @Test public void floatingMovementWorksAtSeveralLeftLocations(){for(int x:new int[]{40,220,440}){events.clear();send(0,new int[]{7},x,300);send(2,new int[]{7},x,220);assertTrue(events.contains("k87=1"));send(1,new int[]{7},x,220);assertEquals("k87=0",events.get(events.size()-1));}}
    @Test public void movingAndLookingUsePointerIdsEvenAfterReordering(){send(0,new int[]{7},200,300);send(5|(1<<8),new int[]{7,19},200,300,800,300);send(2,new int[]{19,7},850,300,200,200);assertTrue(events.contains("k87=1"));assertTrue(events.contains("cursor"));send(6,new int[]{19,7},850,300,200,200);assertFalse(events.contains("k87=0"));send(1,new int[]{7},200,200);assertTrue(events.contains("k87=0"));}
    @Test public void blockTapPlacesWithoutAttacking(){tap(800,300);assertTrue(events.contains("m1=1"));assertFalse(events.contains("m0=1"));Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(80));assertTrue(events.contains("m1=0"));}
    @Test public void entityTapAttacksEvenWithBlockInHand(){target=2;tap(800,300);assertTrue(events.contains("m0=1"));assertFalse(events.contains("m1=1"));}
    @Test public void dragLooksWithoutAttackingOrPlacing(){send(0,new int[]{1},800,300);send(2,new int[]{1},830,330);send(1,new int[]{1},830,330);assertEquals(Collections.singletonList("cursor"),events);}
    @Test public void longPressMinesAndReleaseDoesNotPlace(){send(0,new int[]{1},800,300);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350));assertTrue(events.contains("m0=1"));send(1,new int[]{1},800,300);assertTrue(events.contains("m0=0"));assertFalse(events.contains("m1=1"));}
    @Test public void cancelReleasesMovementAndMining(){send(0,new int[]{1},200,300);send(2,new int[]{1},200,200);send(5|(1<<8),new int[]{1,8},200,200,800,300);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350));send(3,new int[]{1,8},200,200,800,300);assertTrue(events.contains("k87=0"));assertTrue(events.contains("m0=0"));}
    @Test public void menuTouchesClickMinecraftInsteadOfMoving(){grabbed.set(false);tap(120,120);assertEquals(Arrays.asList("cursor","m0=1","cursor","m0=0"),events);}
    @Test public void nineMinecraftHotbarSlotsSelectDirectly(){for(int n=0;n<9;n++){events.clear();tap((160+n*20+10)*2,590);assertEquals(Arrays.asList("k"+(49+n)+"=1","k"+(49+n)+"=0"),events);}}
    @Test public void hiddenHudAndExpiredContextDoNotInterceptHotbar(){PhoneTouchState.Snapshot s=new PhoneTouchState.Snapshot(true,1,true,500,300,true,SystemClock.uptimeMillis());assertEquals(-1,s.hotbar(500,590,1000,600));s=new PhoneTouchState.Snapshot(true,1,true,500,300,false,SystemClock.uptimeMillis()-1000);assertEquals(-1,s.hotbar(500,590,1000,600));assertEquals(-1,s.tapButton());}
    @Test public void pointTapKeepsExactScreenLocationAndNeverAlsoClicks(){point=true;tap(820,310);assertEquals("tap,0.82,0.51666665",PhoneTouchState.command());assertTrue(events.isEmpty());}
    @Test public void pointHoldHasReleaseAndDeadManStop(){point=true;send(0,new int[]{1},820,310);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350));assertTrue(PhoneTouchState.command().startsWith("hold,0.82,"));send(1,new int[]{1},820,310);assertEquals("stop",PhoneTouchState.command());assertFalse(events.contains("m0=1"));assertFalse(events.contains("m1=1"));PhoneTouchState.request(true,.3f,.4f);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300));assertEquals("stop",PhoneTouchState.command());}
    @Test public void leftStationaryHoldCanMineButLeftDragBecomesMovement(){point=true;send(0,new int[]{1},200,300);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350));assertEquals("hold,0.2,0.5",PhoneTouchState.command());send(2,new int[]{1},200,200);assertEquals("stop",PhoneTouchState.command());assertTrue(events.contains("k87=1"));}
    @Test public void contextRejectsMalformedUnboundedAndInvalidPackets(){PhoneTouchState.accept("1,1,2,1,500,300,0,1");assertTrue(PhoneTouchState.snapshot().pointInput);assertEquals(0,PhoneTouchState.snapshot().tapButton());for(String p:new String[]{"1,1,9,1,500,300,0","1,1,1,1,999999,300,0","1,1","x".repeat(110)})PhoneTouchState.accept(p);assertEquals(2,PhoneTouchState.snapshot().target);}
    private View button(View v,String label){if(v instanceof TextView&&((TextView)v).getText().toString().equals(label))return v;if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View b=button(((ViewGroup)v).getChildAt(i),label);if(b!=null)return b;}return null;}
    private TouchGameOverlay overlay(Activity a){TouchGameOverlay v=new TouchGameOverlay(a,input,()->fail("Pause must not exit to SPUDZWARE"));a.setContentView(v);v.measure(View.MeasureSpec.makeMeasureSpec(1440,1073741824),View.MeasureSpec.makeMeasureSpec(720,1073741824));v.layout(0,0,1440,720);Shadows.shadowOf(Looper.getMainLooper()).idle();return v;}
    @Test public void pauseAndInventoryOpenMinecraftWithoutLauncherDialog(){try(var c=Robolectric.buildActivity(Activity.class).setup()){TouchGameOverlay v=overlay(c.get());button(v,"Pause").performClick();button(v,"Inventory").performClick();assertTrue(events.containsAll(Arrays.asList("k256=1","k256=0","k69=1","k69=0")));assertNull(org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog());}}
    @Test public void sneakAndSprintAreTogglesAndHideReleasesThem(){try(var c=Robolectric.buildActivity(Activity.class).setup()){TouchGameOverlay v=overlay(c.get());button(v,"Sneak").performClick();button(v,"Sprint").performClick();assertTrue(events.containsAll(Arrays.asList("k340=1","k341=1")));assertFalse(events.contains("k340=0"));v.setVisibility(View.GONE);assertTrue(events.containsAll(Arrays.asList("k340=0","k341=0")));}}
    @Test public void actualHudSplitsMovementAndJumpToDifferentFingers(){try(var c=Robolectric.buildActivity(Activity.class).setup()){
        TouchGameOverlay v=overlay(c.get());View jump=button(v,"Jump");assertNotNull(jump);float jx=jump.getX()+jump.getWidth()/2f,jy=jump.getY()+jump.getHeight()/2f;
        hudEvent(v,0,new int[]{3},200,300);hudEvent(v,2,new int[]{3},200,100);assertTrue(events.contains("k87=1"));
        hudEvent(v,5|(1<<8),new int[]{3,9},200,100,jx,jy);assertTrue("Second finger must press Jump while first keeps moving",events.contains("k32=1"));assertFalse(events.contains("k87=0"));
        hudEvent(v,6|(1<<8),new int[]{3,9},200,100,jx,jy);assertTrue(events.contains("k32=0"));assertFalse(events.contains("k87=0"));hudEvent(v,1,new int[]{3},200,100);assertTrue(events.contains("k87=0"));
    }}
    @Test public void heldActionButtonsCanDragToLookWithoutReleasing(){for(String label:new String[]{"Jump","Attack","Place"})try(var c=Robolectric.buildActivity(Activity.class).setup()){
        TouchGameOverlay v=overlay(c.get());View b=button(v,label);float x=b.getX()+b.getWidth()/2f,y=b.getY()+b.getHeight()/2f;events.clear();String held=label.equals("Jump")?"k32":label.equals("Attack")?"m0":"m1";
        hudEvent(v,0,new int[]{3},x,y);hudEvent(v,2,new int[]{3},x+45,y+35);assertTrue(events.contains(held+"=1"));assertTrue(events.contains("cursor"));assertFalse(events.contains(held+"=0"));hudEvent(v,1,new int[]{3},x+45,y+35);assertTrue(events.contains(held+"=0"));
    }}
    @Test public void separateLookFingerDoesNotReleaseHeldAttack(){try(var c=Robolectric.buildActivity(Activity.class).setup()){
        TouchGameOverlay v=overlay(c.get());View b=button(v,"Attack");float x=b.getX()+b.getWidth()/2f,y=b.getY()+b.getHeight()/2f;events.clear();
        hudEvent(v,0,new int[]{3},x,y);hudEvent(v,5|(1<<8),new int[]{3,9},x,y,850,500);hudEvent(v,2,new int[]{3,9},x,y,910,500);assertTrue(events.contains("cursor"));assertFalse(events.contains("m0=0"));hudEvent(v,6|(1<<8),new int[]{3,9},x,y,910,500);assertFalse(events.contains("m0=0"));hudEvent(v,1,new int[]{3},x,y);assertTrue(events.contains("m0=0"));
    }}
    @Test public void heldPlaceAndLookNeverStartsAutomaticMiningOrExtraTap(){try(var c=Robolectric.buildActivity(Activity.class).setup()){
        TouchGameOverlay v=overlay(c.get());PhoneTouchState.accept("1,1,1,1,500,300,0,1");View b=button(v,"Place");float x=b.getX()+b.getWidth()/2f,y=b.getY()+b.getHeight()/2f;events.clear();
        hudEvent(v,0,new int[]{3},x,y);hudEvent(v,5|(1<<8),new int[]{3,9},x,y,850,500);Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(400));assertFalse(events.contains("m0=1"));assertEquals("",PhoneTouchState.command());hudEvent(v,6|(1<<8),new int[]{3,9},x,y,850,500);assertFalse(events.contains("m1=0"));assertEquals("",PhoneTouchState.command());hudEvent(v,1,new int[]{3},x,y);assertTrue(events.contains("m1=0"));
    }}
    @Test public void cancellingHeldActionReleasesItAndStopsButtonLook(){try(var c=Robolectric.buildActivity(Activity.class).setup()){
        TouchGameOverlay v=overlay(c.get());View b=button(v,"Attack");float x=b.getX()+b.getWidth()/2f,y=b.getY()+b.getHeight()/2f;hudEvent(v,0,new int[]{3},x,y);hudEvent(v,3,new int[]{3},x,y);assertTrue(events.contains("m0=0"));events.clear();hudEvent(v,2,new int[]{3},x+45,y+35);assertFalse(events.contains("cursor"));
    }}
    private void hudEvent(View view,int action,int[] ids,float... xy){MotionEvent.PointerProperties[] props=new MotionEvent.PointerProperties[ids.length];MotionEvent.PointerCoords[] coords=new MotionEvent.PointerCoords[ids.length];for(int n=0;n<ids.length;n++){props[n]=new MotionEvent.PointerProperties();props[n].id=ids[n];props[n].toolType=MotionEvent.TOOL_TYPE_FINGER;coords[n]=new MotionEvent.PointerCoords();coords[n].x=xy[n*2];coords[n].y=xy[n*2+1];coords[n].size=coords[n].pressure=1;}MotionEvent e=MotionEvent.obtain(0,time+=20,action,ids.length,props,coords,0,0,1,1,0,0,InputDevice.SOURCE_TOUCHSCREEN,0);assertTrue(view.dispatchTouchEvent(e));e.recycle();}
    @Test public void oldCustomLayoutSurvivesAndSprintIsAddedOnce()throws Exception {JSONArray old=TouchLayout.load(null,2);old.remove(9);old.getJSONObject(1).put("x",.37).put("size",91);JSONArray upgraded=TouchLayout.load(old.toString(),2);assertEquals(10,upgraded.length());assertEquals(.37,upgraded.getJSONObject(1).getDouble("x"),.001);assertEquals(91,upgraded.getJSONObject(1).getInt("size"));assertEquals(10,TouchLayout.load(upgraded.toString(),2).length());}
    @Test public void inventoryRightClickReleasesOnCancelAndNormalTapReturnsToLeft(){
        grabbed.set(false);tap(600,300);events.clear();touch.menuButton(1);
        send(MotionEvent.ACTION_DOWN,new int[]{8},600,300);assertTrue(events.contains("m1=1"));
        send(MotionEvent.ACTION_CANCEL,new int[]{8},600,300);assertTrue(events.contains("m1=0"));
        events.clear();touch.menuButton(0);tap(500,300);assertTrue(events.contains("m0=1"));assertTrue(events.contains("m0=0"));
    }
}
