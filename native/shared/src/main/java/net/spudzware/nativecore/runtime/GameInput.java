package net.spudzware.nativecore.runtime;
import android.view.*;
import org.lwjgl.glfw.CallbackBridge;
import java.util.*;
/** Touch, keyboard, mouse and Android controllers send the same real GLFW events. */
public final class GameInput {
    public interface Events {void key(int code,int action,int modifiers);void mouse(int button,int action);void cursor(float x,float y);void scroll(double amount);void character(char c);}
    private final Events events;private final Set<Integer> keys=new HashSet<>(),buttons=new HashSet<>();private float x,y,lookX,lookY;
    public GameInput(){this(new Events(){public void key(int c,int a,int m){CallbackBridge.nativeSendKey(c,0,a,m);}public void mouse(int b,int a){CallbackBridge.nativeSendMouseButton(b,a,0);}public void cursor(float x,float y){CallbackBridge.nativeSendCursorPos(x,y);}public void scroll(double y){CallbackBridge.nativeSendScroll(0,y);}public void character(char c){CallbackBridge.nativeSendChar(c);}});}
    public GameInput(Events events){this.events=events;}
    public void key(int code,boolean down){boolean changed=down?keys.add(code):keys.remove(code);if(changed)events.key(code,down?1:0,0);}
    public void mouse(int button,boolean down){boolean changed=down?buttons.add(button):buttons.remove(button);if(changed)events.mouse(button,down?1:0);}
    public void tap(int code){key(code,true);key(code,false);}
    public void action(String name,boolean down){switch(name){case "Jump":key(32,down);break;case "Sneak":key(340,down);break;case "Sprint":key(341,down);break;case "Attack":mouse(0,down);break;case "Use":mouse(1,down);break;case "Inventory":key(69,down);break;case "Chat":key(84,down);break;case "Pause":key(256,down);break;}}
    public void move(float dx,float dy){key(65,dx<-.25);key(68,dx>.25);key(87,dy<-.25);key(83,dy>.25);}
    public void cursor(float dx,float dy){x+=dx;y+=dy;events.cursor(x,y);}
    public void absolute(float x,float y){this.x=x;this.y=y;events.cursor(x,y);}
    public void slot(int slot){tap(49+Math.max(0,Math.min(8,slot)));}
    public boolean button(KeyEvent event,boolean down){int c=event.getKeyCode();String action=null;switch(c){case KeyEvent.KEYCODE_BUTTON_A:action="Jump";break;case KeyEvent.KEYCODE_BUTTON_B:action="Sneak";break;case KeyEvent.KEYCODE_BUTTON_X:action="Inventory";break;case KeyEvent.KEYCODE_BUTTON_START:action="Pause";break;case KeyEvent.KEYCODE_BUTTON_L1:action="Attack";break;case KeyEvent.KEYCODE_BUTTON_R1:action="Use";break;case KeyEvent.KEYCODE_BUTTON_Y:if(down)events.scroll(1);return true;}if(action!=null){action(action,down);return true;}
        int key=-1;if(c>=KeyEvent.KEYCODE_A&&c<=KeyEvent.KEYCODE_Z)key=65+c-KeyEvent.KEYCODE_A;else if(c>=KeyEvent.KEYCODE_0&&c<=KeyEvent.KEYCODE_9)key=48+c-KeyEvent.KEYCODE_0;else switch(c){case KeyEvent.KEYCODE_SPACE:key=32;break;case KeyEvent.KEYCODE_ENTER:key=257;break;case KeyEvent.KEYCODE_ESCAPE:key=256;break;case KeyEvent.KEYCODE_TAB:key=258;break;case KeyEvent.KEYCODE_DEL:key=259;break;case KeyEvent.KEYCODE_FORWARD_DEL:key=261;break;case KeyEvent.KEYCODE_DPAD_LEFT:key=263;break;case KeyEvent.KEYCODE_DPAD_RIGHT:key=262;break;case KeyEvent.KEYCODE_DPAD_UP:key=265;break;case KeyEvent.KEYCODE_DPAD_DOWN:key=264;break;case KeyEvent.KEYCODE_SHIFT_LEFT:key=340;break;case KeyEvent.KEYCODE_SHIFT_RIGHT:key=344;break;case KeyEvent.KEYCODE_CTRL_LEFT:key=341;break;case KeyEvent.KEYCODE_CTRL_RIGHT:key=345;break;case KeyEvent.KEYCODE_ALT_LEFT:key=342;break;case KeyEvent.KEYCODE_ALT_RIGHT:key=346;break;}
        if(key>=0){int modifiers=(event.isShiftPressed()?1:0)|(event.isCtrlPressed()?2:0)|(event.isAltPressed()?4:0)|(event.isMetaPressed()?8:0);boolean changed=down?keys.add(key):keys.remove(key);if(changed||down&&event.getRepeatCount()>0)events.key(key,down?(event.getRepeatCount()>0?2:1):0,modifiers);if(down&&event.getUnicodeChar()>=32&&!event.isCtrlPressed()&&!event.isAltPressed())events.character((char)event.getUnicodeChar());return true;}return false;
    }
    public boolean controller(MotionEvent event){if((event.getSource()&InputDevice.SOURCE_JOYSTICK)!=InputDevice.SOURCE_JOYSTICK)return false;move(event.getAxisValue(MotionEvent.AXIS_X),event.getAxisValue(MotionEvent.AXIS_Y));lookX=dead(event.getAxisValue(MotionEvent.AXIS_Z));lookY=dead(event.getAxisValue(MotionEvent.AXIS_RZ));mouse(0,event.getAxisValue(MotionEvent.AXIS_LTRIGGER)>.4);mouse(1,event.getAxisValue(MotionEvent.AXIS_RTRIGGER)>.4);return true;}
    private static float dead(float value){return Math.abs(value)<.15?0:value;}
    public void lookTick(){if(lookX!=0||lookY!=0)cursor(lookX*9,lookY*9);}
    public void release(){for(int key:new ArrayList<>(keys))key(key,false);for(int b:new ArrayList<>(buttons))mouse(b,false);lookX=lookY=0;}
}
