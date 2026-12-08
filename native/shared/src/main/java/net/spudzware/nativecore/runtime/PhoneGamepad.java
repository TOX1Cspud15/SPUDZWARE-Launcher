package net.spudzware.nativecore.runtime;

import android.view.*;
import java.util.*;
import java.util.function.IntFunction;

/** Phone-only Xbox-style mapping into the existing keyboard/mouse input bridge. */
public final class PhoneGamepad {
    public interface Output {
        void key(int key,boolean down);void mouse(int button,boolean down);
        void relative(float x,float y);void absolute(float x,float y);void scroll(double amount);
    }
    public static Output output(GameInput input){return new Output(){
        public void key(int key,boolean down){input.key(key,down);}public void mouse(int button,boolean down){input.mouse(button,down);}
        public void relative(float x,float y){input.cursor(x,y);}public void absolute(float x,float y){input.absolute(x,y);}public void scroll(double amount){inputScroll(input,amount);}
    };}
    private static void inputScroll(GameInput input,double amount){org.lwjgl.glfw.CallbackBridge.nativeSendScroll(0,amount);}
    private final Output out;
    private final PhoneGamepadProfile profile;
    private final IntFunction<InputDevice> devices;
    private final Map<String,Integer> held=new HashMap<>();
    private final Map<Integer,Integer> pressed=new HashMap<>();
    private float moveX,moveY,lookX,lookY,cursorX,cursorY;
    private int deviceId=Integer.MIN_VALUE;private Boolean world;private boolean cursorReady,keyboardMenu;
    public PhoneGamepad(Output output){this(output,InputDevice::getDevice);}
    public PhoneGamepad(Output output,IntFunction<InputDevice> devices){this(output,devices,PhoneGamepadProfile.defaults());}
    PhoneGamepad(Output output,IntFunction<InputDevice> devices,PhoneGamepadProfile profile){
        out=output;this.devices=devices;this.profile=profile;
    }
    public static boolean controller(InputDevice device){return device!=null&&!device.isVirtual()&&(device.supportsSource(InputDevice.SOURCE_GAMEPAD)||device.supportsSource(InputDevice.SOURCE_JOYSTICK));}
    public static boolean controller(KeyEvent event){return event.isFromSource(InputDevice.SOURCE_GAMEPAD)||event.isFromSource(InputDevice.SOURCE_JOYSTICK)||controller(event.getDevice());}
    private void selectDevice(int id){if(deviceId!=id){release();deviceId=id;}}
    private void mode(boolean grabbed){if(world==null||world!=grabbed){release();world=grabbed;cursorReady=false;keyboardMenu=false;}}
    // Mouse codes are negative, keeping keyboard and mouse holds in separate namespaces.
    private void hold(String source,int value){
        Integer old=held.get(source);if(Objects.equals(old,value))return;
        if(old!=null){held.remove(source);if(!held.containsValue(old))emit(old,false);}
        if(value!=0){boolean already=held.containsValue(value);held.put(source,value);if(!already)emit(value,true);}
    }
    private void emit(int value,boolean down){if(value<0)out.mouse(-value-1,down);else out.key(value,down);}
    public synchronized boolean button(KeyEvent event,boolean grabbed){
        if(!controller(event)||event.getAction()!=KeyEvent.ACTION_DOWN&&event.getAction()!=KeyEvent.ACTION_UP)return false;
        int code=event.getKeyCode();if(!supported(code))return false;
        selectDevice(event.getDeviceId());mode(grabbed);
        String source="button:"+code;
        if(event.getAction()==KeyEvent.ACTION_UP){pressed.remove(code);hold(source,0);return true;}
        if(pressed.containsKey(code))return true;
        pressed.put(code,1);
        Integer remap=grabbed?profile.binding(code):null;
        if(remap!=null){
            if(remap==PhoneGamepadProfile.PREVIOUS_SLOT)out.scroll(1);
            else if(remap==PhoneGamepadProfile.NEXT_SLOT)out.scroll(-1);
            else hold(source,remap);
            return true;
        }
        int binding=0;
        switch(code){
            case KeyEvent.KEYCODE_BUTTON_A:binding=grabbed?32:keyboardMenu?257:-1;break;
            case KeyEvent.KEYCODE_BUTTON_B:case KeyEvent.KEYCODE_BACK:binding=256;break;
            case KeyEvent.KEYCODE_BUTTON_X:binding=grabbed?70:0;break;
            case KeyEvent.KEYCODE_BUTTON_Y:binding=grabbed?69:0;break;
            case KeyEvent.KEYCODE_BUTTON_START:binding=256;break;
            case KeyEvent.KEYCODE_BUTTON_SELECT:binding=258;break;
            case KeyEvent.KEYCODE_BUTTON_THUMBL:binding=grabbed?341:0;break;
            case KeyEvent.KEYCODE_BUTTON_THUMBR:binding=grabbed?340:0;break;
            case KeyEvent.KEYCODE_BUTTON_L2:binding=grabbed?-2:0;break;
            case KeyEvent.KEYCODE_BUTTON_R2:binding=-1;break;
            case KeyEvent.KEYCODE_BUTTON_L1:out.scroll(1);break;
            case KeyEvent.KEYCODE_BUTTON_R1:out.scroll(-1);break;
            case KeyEvent.KEYCODE_DPAD_UP:keyboardMenu=!grabbed;binding=grabbed?87:265;break;
            case KeyEvent.KEYCODE_DPAD_DOWN:keyboardMenu=!grabbed;binding=grabbed?83:264;break;
            case KeyEvent.KEYCODE_DPAD_LEFT:keyboardMenu=!grabbed;binding=grabbed?65:263;break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:keyboardMenu=!grabbed;binding=grabbed?68:262;break;
        }
        hold(source,binding);return true;
    }
    private static boolean supported(int code){switch(code){
        case KeyEvent.KEYCODE_BUTTON_A:case KeyEvent.KEYCODE_BUTTON_B:case KeyEvent.KEYCODE_BUTTON_X:case KeyEvent.KEYCODE_BUTTON_Y:
        case KeyEvent.KEYCODE_BUTTON_START:case KeyEvent.KEYCODE_BUTTON_SELECT:case KeyEvent.KEYCODE_BUTTON_THUMBL:case KeyEvent.KEYCODE_BUTTON_THUMBR:
        case KeyEvent.KEYCODE_BUTTON_L1:case KeyEvent.KEYCODE_BUTTON_R1:case KeyEvent.KEYCODE_BUTTON_L2:case KeyEvent.KEYCODE_BUTTON_R2:
        case KeyEvent.KEYCODE_DPAD_UP:case KeyEvent.KEYCODE_DPAD_DOWN:case KeyEvent.KEYCODE_DPAD_LEFT:case KeyEvent.KEYCODE_DPAD_RIGHT:case KeyEvent.KEYCODE_BACK:return true;
        default:return false;
    }}
    private float axis(MotionEvent event,InputDevice device,int axis){
        float value=event.getAxisValue(axis);InputDevice.MotionRange range=device==null?null:device.getMotionRange(axis,event.getSource());
        float selected=axis==MotionEvent.AXIS_HAT_X||axis==MotionEvent.AXIS_HAT_Y?.15f:profile.deadZone();
        float dead=range==null?selected:Math.max(selected,range.getFlat());
        return !Float.isFinite(value)||Math.abs(value)<=dead?0:Math.max(-1,Math.min(1,value));
    }
    public synchronized boolean motion(MotionEvent event,boolean grabbed){
        if(!event.isFromSource(InputDevice.SOURCE_JOYSTICK)||event.getActionMasked()!=MotionEvent.ACTION_MOVE)return false;
        selectDevice(event.getDeviceId());mode(grabbed);
        InputDevice device=devices.apply(event.getDeviceId());boolean alternate=device!=null&&device.getMotionRange(MotionEvent.AXIS_Z,event.getSource())==null&&device.getMotionRange(MotionEvent.AXIS_RX,event.getSource())!=null;
        axes(axis(event,device,MotionEvent.AXIS_X),axis(event,device,MotionEvent.AXIS_Y),axis(event,device,alternate?MotionEvent.AXIS_RX:MotionEvent.AXIS_Z),axis(event,device,alternate?MotionEvent.AXIS_RY:MotionEvent.AXIS_RZ),
            Math.max(event.getAxisValue(MotionEvent.AXIS_LTRIGGER),event.getAxisValue(MotionEvent.AXIS_BRAKE)),Math.max(event.getAxisValue(MotionEvent.AXIS_RTRIGGER),event.getAxisValue(MotionEvent.AXIS_GAS)),axis(event,device,MotionEvent.AXIS_HAT_X),axis(event,device,MotionEvent.AXIS_HAT_Y),grabbed);
        return true;
    }
    synchronized void axes(float x,float y,float rx,float ry,float left,float right,float hatX,float hatY,boolean grabbed){
        mode(grabbed);moveX=x;moveY=y;lookX=rx;lookY=ry;
        if(!grabbed&&(x!=0||y!=0||rx!=0||ry!=0))keyboardMenu=false;
        hold("left",grabbed&&x<-.25f?65:0);hold("right",grabbed&&x>.25f?68:0);hold("forward",grabbed&&y<-.25f?87:0);hold("backward",grabbed&&y>.25f?83:0);
        if(!grabbed&&(hatX!=0||hatY!=0))keyboardMenu=true;
        hold("hat-left",hatX<-.5f?(grabbed?65:263):0);hold("hat-right",hatX>.5f?(grabbed?68:262):0);hold("hat-up",hatY<-.5f?(grabbed?87:265):0);hold("hat-down",hatY>.5f?(grabbed?83:264):0);
        hold("left-trigger",grabbed&&left>.4f?-2:0);hold("right-trigger",right>.4f?-1:0);
    }
    public synchronized void tick(int width,int height,boolean grabbed){
        // A mode transition must release old movement without losing the latest
        // physical stick values on the next fresh controller MotionEvent.
        mode(grabbed);
        if(grabbed){if(lookX!=0||lookY!=0)out.relative(lookX*9*profile.sensitivity(),lookY*9*profile.sensitivity());}
        else if(width>0&&height>0){
            boolean first=!cursorReady;
            if(!cursorReady){cursorX=width*.5f;cursorY=height*.5f;cursorReady=true;}
            float dx=moveX!=0?moveX:lookX,dy=moveY!=0?moveY:lookY;
            cursorX=Math.max(0,Math.min(width-1,cursorX+dx*12));cursorY=Math.max(0,Math.min(height-1,cursorY+dy*12));
            if(deviceId!=Integer.MIN_VALUE&&(first||dx!=0||dy!=0))out.absolute(cursorX,cursorY);
        }
    }
    public synchronized void disconnected(int id){if(deviceId==id){release();deviceId=Integer.MIN_VALUE;}}
    public synchronized void release(){Set<Integer> values=new HashSet<>(held.values());held.clear();pressed.clear();for(int value:values)emit(value,false);moveX=moveY=lookX=lookY=0;cursorReady=false;}
}
