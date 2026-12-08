package net.spudzware.nativecore.runtime;

import android.app.*;import android.content.*;import android.content.pm.ActivityInfo;
import android.hardware.input.InputManager;import android.os.*;import android.view.*;import android.widget.*;
import org.junit.*;import org.junit.runner.RunWith;import static org.junit.Assert.*;
import org.robolectric.*;import org.robolectric.annotation.*;import org.robolectric.shadows.*;
import java.util.*;import java.lang.reflect.*;import java.util.concurrent.atomic.AtomicBoolean;
import org.libsdl.app.SDLActivity;import org.lwjgl.glfw.CallbackBridge;

/** Real Android events, actual game-Activity methods and touch View; no JNI, JVM or user data. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
@LooperMode(LooperMode.Mode.PAUSED)
public class PhoneControlsTest {
    static final Map<Integer,InputDevice> DEVICES=new LinkedHashMap<>();
    private static final int SOURCES=InputDevice.SOURCE_GAMEPAD|InputDevice.SOURCE_JOYSTICK;
    private Recording events;private GameInput input;private PhoneGamepad pad;
    private static class Recording implements GameInput.Events,PhoneGamepad.Output {
        final List<String> log=new ArrayList<>();float x,y;
        public void key(int code,int action,int modifiers){log.add("key:"+code+":"+action);}public void key(int code,boolean down){key(code,down?1:0,0);}
        public void mouse(int button,int action){log.add("mouse:"+button+":"+action);}public void mouse(int button,boolean down){mouse(button,down?1:0);}
        public void cursor(float x,float y){this.x=x;this.y=y;log.add("cursor");}public void absolute(float x,float y){cursor(x,y);}public void relative(float x,float y){cursor(x,y);}
        public void scroll(double amount){log.add("scroll:"+amount);}public void character(char c){log.add("char:"+c);}
    }
    private InputDevice device(int id,int sources,boolean alternate){
        InputDeviceBuilder b=InputDeviceBuilder.newBuilder().setId(id).setName("Xbox fixture").setExternal(true).setSources(sources).setVendorId(0x45e).setProductId(0xb13);
        for(int axis:new int[]{MotionEvent.AXIS_X,MotionEvent.AXIS_Y,alternate?MotionEvent.AXIS_RX:MotionEvent.AXIS_Z,alternate?MotionEvent.AXIS_RY:MotionEvent.AXIS_RZ})b.addMotionRange(axis,InputDevice.SOURCE_JOYSTICK,-1,1,.2f,0,0);
        InputDevice device=b.build();DEVICES.put(id,device);
        return device;
    }
    @Before public void setup(){DEVICES.clear();events=new Recording();input=new GameInput(events);pad=new PhoneGamepad(events,DEVICES::get);device(7,SOURCES,false);CallbackBridge.grabbing=false;}
    @After public void cleanup(){pad.release();DEVICES.clear();CallbackBridge.grabbing=false;}
    private KeyEvent key(int code,boolean down){return new KeyEvent(0,0,down?KeyEvent.ACTION_DOWN:KeyEvent.ACTION_UP,code,0,0,7,0,0,InputDevice.SOURCE_GAMEPAD);}
    private MotionEvent motion(int id,float x,float y,int rxAxis,float rx,int ryAxis,float ry,float lt,float rt,float hatX,float hatY){
        MotionEvent.PointerProperties property=new MotionEvent.PointerProperties();property.id=0;property.toolType=MotionEvent.TOOL_TYPE_UNKNOWN;
        MotionEvent.PointerCoords coords=new MotionEvent.PointerCoords();coords.setAxisValue(MotionEvent.AXIS_X,x);coords.setAxisValue(MotionEvent.AXIS_Y,y);coords.setAxisValue(rxAxis,rx);coords.setAxisValue(ryAxis,ry);coords.setAxisValue(MotionEvent.AXIS_LTRIGGER,lt);coords.setAxisValue(MotionEvent.AXIS_RTRIGGER,rt);coords.setAxisValue(MotionEvent.AXIS_HAT_X,hatX);coords.setAxisValue(MotionEvent.AXIS_HAT_Y,hatY);
        return MotionEvent.obtain(0,0,MotionEvent.ACTION_MOVE,1,new MotionEvent.PointerProperties[]{property},new MotionEvent.PointerCoords[]{coords},0,0,1,1,id,0,InputDevice.SOURCE_JOYSTICK,0);
    }
    private void move(float x,float y,float rx,float ry,float lt,float rt,boolean world){MotionEvent e=motion(7,x,y,MotionEvent.AXIS_Z,rx,MotionEvent.AXIS_RZ,ry,lt,rt,0,0);try{assertTrue(pad.motion(e,world));}finally{e.recycle();}}
    @Test public void recordedSdlPortraitRequestIsConstrainedOnlyForPhoneGame()throws Exception {
        RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();activity.setIntent(new Intent().putExtra("quest",false));
        Field singleton=SDLActivity.class.getDeclaredField("mSingleton");singleton.setAccessible(true);Object previous=singleton.get(null);singleton.set(null,activity);
        try{SDLActivity.setOrientation(320,480,false,"");assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,activity.getRequestedOrientation());
            activity.setIntent(new Intent().putExtra("quest",true));SDLActivity.setOrientation(320,480,false,"");assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,activity.getRequestedOrientation());
        }finally{singleton.set(null,previous);}
    }
    @Test public void phoneAllowsBothLandscapeDirectionsButDoesNotChangeLauncher(){
        RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();activity.setIntent(new Intent().putExtra("quest",false));
        for(int orientation:new int[]{ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,ActivityInfo.SCREEN_ORIENTATION_USER}){activity.setRequestedOrientation(orientation);assertEquals(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,activity.getRequestedOrientation());}
        Activity launcher=Robolectric.buildActivity(Activity.class).get();launcher.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,launcher.getRequestedOrientation());
    }
    @Test public void leftStickMovesAndRecentersWithoutStuckKeys(){move(1,-1,0,0,0,0,true);assertTrue(events.log.contains("key:68:1"));assertTrue(events.log.contains("key:87:1"));move(0,0,0,0,0,0,true);assertTrue(events.log.contains("key:68:0"));assertTrue(events.log.contains("key:87:0"));}
    @Test public void rightStickLooksAndDeadZonePreventsDrift(){move(0,0,.1f,.1f,0,0,true);pad.tick(2340,1080,true);assertFalse(events.log.contains("cursor"));move(0,0,.8f,-.6f,0,0,true);pad.tick(2340,1080,true);assertEquals(7.2f,events.x,.001f);assertEquals(-5.4f,events.y,.001f);}
    @Test public void alternateRightStickAxesAreReadFromDeviceRanges(){device(8,SOURCES,true);MotionEvent e=motion(8,0,0,MotionEvent.AXIS_RX,.8f,MotionEvent.AXIS_RY,.5f,0,0,0,0);try{assertEquals(8,e.getDeviceId());assertNotNull("RX range",DEVICES.get(8).getMotionRange(MotionEvent.AXIS_RX,e.getSource()));assertEquals(.8f,e.getAxisValue(MotionEvent.AXIS_RX),.001f);assertTrue(pad.motion(e,true));pad.tick(2340,1080,true);assertEquals(7.2f,events.x,.001f);assertEquals(4.5f,events.y,.001f);}finally{e.recycle();}}
    @Test public void triggersUseExpectedXboxActionsAndRelease(){move(0,0,0,0,1,1,true);assertTrue(events.log.contains("mouse:0:1"));assertTrue(events.log.contains("mouse:1:1"));move(0,0,0,0,0,0,true);assertTrue(events.log.contains("mouse:0:0"));assertTrue(events.log.contains("mouse:1:0"));}
    @Test public void digitalAndAnalogTriggerReportsDoNotReleaseEachOther(){pad.button(key(KeyEvent.KEYCODE_BUTTON_R2,true),true);move(0,0,0,0,0,1,true);pad.button(key(KeyEvent.KEYCODE_BUTTON_R2,false),true);assertEquals(0,Collections.frequency(events.log,"mouse:0:0"));move(0,0,0,0,0,0,true);assertEquals(1,Collections.frequency(events.log,"mouse:0:0"));}
    @Test public void aJumpsYOpensInventoryAndBStartOpenGameMenu(){int[] buttons={KeyEvent.KEYCODE_BUTTON_A,KeyEvent.KEYCODE_BUTTON_Y,KeyEvent.KEYCODE_BUTTON_B,KeyEvent.KEYCODE_BUTTON_START,KeyEvent.KEYCODE_BUTTON_THUMBL,KeyEvent.KEYCODE_BUTTON_THUMBR};int[] keys={32,69,256,256,341,340};for(int i=0;i<buttons.length;i++){pad.button(key(buttons[i],true),true);pad.button(key(buttons[i],false),true);assertTrue(events.log.contains("key:"+keys[i]+":1"));assertTrue(events.log.contains("key:"+keys[i]+":0"));}}
    @Test public void bumpersCycleHotbarOncePerPress(){pad.button(key(KeyEvent.KEYCODE_BUTTON_L1,true),true);pad.button(key(KeyEvent.KEYCODE_BUTTON_L1,true),true);pad.button(key(KeyEvent.KEYCODE_BUTTON_L1,false),true);pad.button(key(KeyEvent.KEYCODE_BUTTON_R1,true),true);assertEquals(1,Collections.frequency(events.log,"scroll:1.0"));assertEquals(1,Collections.frequency(events.log,"scroll:-1.0"));}
    @Test public void menuStickMovesPointerAndASelectsWithoutJump(){move(1,0,0,0,0,0,false);pad.tick(2340,1080,false);assertEquals(1182,events.x,.001f);assertEquals(540,events.y,.001f);pad.button(key(KeyEvent.KEYCODE_BUTTON_A,true),false);pad.button(key(KeyEvent.KEYCODE_BUTTON_A,false),false);assertTrue(events.log.contains("mouse:0:1"));assertTrue(events.log.contains("mouse:0:0"));assertFalse(events.log.contains("key:32:1"));}
    @Test public void dpadNavigatesMenuAndAConfirmsKeyboardFocus(){pad.button(key(KeyEvent.KEYCODE_DPAD_DOWN,true),false);pad.button(key(KeyEvent.KEYCODE_DPAD_DOWN,false),false);pad.button(key(KeyEvent.KEYCODE_BUTTON_A,true),false);assertTrue(events.log.contains("key:264:1"));assertTrue(events.log.contains("key:257:1"));assertFalse(events.log.contains("mouse:0:1"));}
    @Test public void modeChangeReleasesWorldMovementAndHeldActions(){move(0,-1,0,0,0,1,true);pad.tick(2340,1080,false);assertTrue(events.log.contains("key:87:0"));assertTrue(events.log.contains("mouse:0:0"));}
    @Test public void disconnectReleasesHeldButtonsAndStopsLook(){move(0,-1,1,0,0,1,true);pad.disconnected(7);assertTrue(events.log.contains("key:87:0"));assertTrue(events.log.contains("mouse:0:0"));events.log.clear();pad.tick(2340,1080,true);assertTrue(events.log.isEmpty());}
    @Test public void keyboardAndMouseAreNotTreatedAsControllers(){InputDevice keyboard=device(11,InputDevice.SOURCE_KEYBOARD,false);assertFalse(PhoneGamepad.controller(keyboard));KeyEvent event=new KeyEvent(0,0,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_A,0,0,11,0,0,InputDevice.SOURCE_KEYBOARD);assertFalse(pad.button(event,true));}
    private static final class Devices implements PhoneControllerUi.Devices {
        final Map<Integer,InputDevice> connected=new LinkedHashMap<>();InputManager.InputDeviceListener listener;int closes;
        public int[] ids(){return connected.keySet().stream().mapToInt(Integer::intValue).toArray();}public InputDevice device(int id){return connected.get(id);}public void listen(InputManager.InputDeviceListener l){listener=l;}public void unlisten(InputManager.InputDeviceListener l){assertSame(listener,l);listener=null;closes++;}
        void add(InputDevice device){connected.put(device.getId(),device);listener.onInputDeviceAdded(device.getId());}void remove(int id){connected.remove(id);listener.onInputDeviceRemoved(id);}
    }
    @Test public void touchButtonsHideOnConnectAndReturnOnDisconnectWithoutChangingLayout(){
        Activity activity=Robolectric.buildActivity(Activity.class).setup().get();View touch=new FrameLayout(activity);Devices devices=new Devices();AtomicBoolean ready=new AtomicBoolean(true);
        activity.getSharedPreferences("controls",0).edit().putString("layout","saved-custom-layout").commit();
        try(PhoneControllerUi ui=new PhoneControllerUi(devices,touch,ready::get,input,pad)){
            assertEquals(View.VISIBLE,touch.getVisibility());devices.add(DEVICES.get(7));assertEquals(View.GONE,touch.getVisibility());devices.remove(7);assertEquals(View.VISIBLE,touch.getVisibility());assertEquals("saved-custom-layout",activity.getSharedPreferences("controls",0).getString("layout",null));
        }assertEquals(1,devices.closes);
    }
    @Test public void alreadyConnectedPadHidesTouchBeforeAndAfterFirstFrameAndOtherDevicesDoNot(){
        Activity activity=Robolectric.buildActivity(Activity.class).setup().get();View touch=new View(activity);Devices devices=new Devices();devices.connected.put(7,DEVICES.get(7));AtomicBoolean ready=new AtomicBoolean(false);
        try(PhoneControllerUi ui=new PhoneControllerUi(devices,touch,ready::get,input,pad)){
            assertEquals(View.GONE,touch.getVisibility());ready.set(true);ui.refresh();assertEquals(View.GONE,touch.getVisibility());devices.add(device(12,InputDevice.SOURCE_KEYBOARD,false));devices.remove(7);assertEquals(View.VISIBLE,touch.getVisibility());
        }
    }
    @Test public void removingOneOfTwoControllersKeepsTouchHiddenUntilLastDisconnect(){Activity activity=Robolectric.buildActivity(Activity.class).setup().get();View touch=new View(activity);Devices devices=new Devices();try(PhoneControllerUi ui=new PhoneControllerUi(devices,touch,()->true,input,pad)){devices.add(DEVICES.get(7));devices.add(device(8,SOURCES,false));devices.remove(7);assertEquals(View.GONE,touch.getVisibility());devices.remove(8);assertEquals(View.VISIBLE,touch.getVisibility());}}
    private void field(RuntimeGameActivity activity,String name,Object value)throws Exception{Field f=RuntimeGameActivity.class.getDeclaredField(name);f.setAccessible(true);f.set(activity,value);}
    private Object field(RuntimeGameActivity activity,String name)throws Exception{Field f=RuntimeGameActivity.class.getDeclaredField(name);f.setAccessible(true);return f.get(activity);}
    @Test public void actualFirstGameFrameCannotReshowTouchButtonsOverConnectedController()throws Exception {
        RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();activity.setIntent(new Intent().putExtra("quest",false));
        FrameLayout root=new FrameLayout(activity);SurfaceView surface=new SurfaceView(activity);View touch=new View(activity);touch.setTag("hud");root.addView(surface);root.addView(touch);
        field(activity,"surface",surface);field(activity,"status",new TextView(activity));field(activity,"input",input);field(activity,"phoneGamepad",pad);Devices devices=new Devices();devices.connected.put(7,DEVICES.get(7));
        try(PhoneControllerUi ui=new PhoneControllerUi(devices,touch,()->{try{return (Boolean)field(activity,"firstFrame");}catch(Exception e){throw new AssertionError(e);}},input,pad)) {
            field(activity,"phoneControllerUi",ui);assertEquals(View.GONE,touch.getVisibility());activity.onGameFrame();Shadows.shadowOf(Looper.getMainLooper()).idle();
            assertTrue((Boolean)field(activity,"firstFrame"));assertEquals(View.GONE,touch.getVisibility());devices.remove(7);assertEquals(View.VISIBLE,touch.getVisibility());
        } finally {((java.util.concurrent.ExecutorService)field(activity,"evidenceWorker")).shutdownNow();}
    }
    @Test public void realActivityConsumesControllerButtonsThroughExistingInputWithoutKeyboardText()throws Exception{
        RuntimeGameActivity activity=Robolectric.buildActivity(RuntimeGameActivity.class).get();activity.setIntent(new Intent().putExtra("quest",false));field(activity,"input",input);field(activity,"phoneGamepad",new PhoneGamepad(PhoneGamepad.output(input)));field(activity,"nativeReady",true);field(activity,"firstFrame",true);CallbackBridge.grabbing=true;
        assertTrue(activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_BUTTON_Y,true)));assertTrue(activity.dispatchKeyEvent(key(KeyEvent.KEYCODE_BUTTON_Y,false)));assertEquals(Arrays.asList("key:69:1","key:69:0"),events.log);
    }
}
