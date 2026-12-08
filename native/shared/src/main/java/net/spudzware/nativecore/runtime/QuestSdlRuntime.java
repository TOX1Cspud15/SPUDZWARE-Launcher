package net.spudzware.nativecore.runtime;
import android.app.Activity;
import android.view.*;
import java.io.File;
import org.libsdl.app.*;
/** SDL3 endpoints live in ART; Minecraft stays in its managed Bionic JVM. */
public final class QuestSdlRuntime {
    public static volatile boolean enabled;
    private static SDLSurface binding;
    private static volatile boolean mainRegistered;
    private static int buttons;private static float cursorX,cursorY;
    private QuestSdlRuntime() {}
    public static void prepare(Activity activity,Surface surface,int width,int height,File natives)throws Exception {
        if(enabled)return;System.load(new File(natives,"libSDL3.so").getAbsolutePath());SDL.initialize();SDL.setContext(activity);SDL.setupJNI();enabled=true;
        try{binding=new SDLSurface(activity);SDLActivity.externalInitialize(binding,(ViewGroup)activity.findViewById(android.R.id.content),surface);binding.surfaceChanged(null,0,width,height);binding.nativeResize(width,height);}catch(Throwable error){enabled=false;throw new java.io.IOException("SDL3 Android surface initialization failed",error);}
    }
    /** Slow loads/JNI setup on the runtime worker; only View construction runs on UI. */
    public static void prepareNative(Activity activity,File natives){System.load(new File(natives,"libSDL3.so").getAbsolutePath());SDL.initialize();SDL.setContext(activity);SDL.setupJNI();mainRegistered=false;}
    public static void prepareBinding(Activity activity,Surface surface){binding=new SDLSurface(activity);SDLActivity.externalInitialize(binding,(ViewGroup)activity.findViewById(android.R.id.content),surface);enabled=true;}
    public static synchronized void activateSurface(int width,int height){if(enabled&&binding!=null){SDLActivity.onNativeSurfaceCreated();SDLActivity.onNativeSurfaceChanged();binding.nativeResize(width,height);}}
    public static boolean notifyLauncher(int type,int[] actions){if(type!=0||actions==null||actions.length==0||actions[0]!=0||!enabled)return false;SDLActivity.nativeInitMainThread();mainRegistered=true;SDLActivity.nativeResume();return true;}
    public static synchronized void resize(Surface surface,int width,int height){if(enabled&&binding!=null){SDLSurface.setNativeSurfaceReference(surface);SDLActivity.onNativeSurfaceCreated();SDLActivity.onNativeSurfaceChanged();binding.nativeResize(width,height);}}
    public static synchronized void pause(){if(enabled&&mainRegistered)SDLActivity.nativePause();}
    public static synchronized void resume(){if(enabled&&mainRegistered)SDLActivity.nativeResume();}
    /** A transient SurfaceView/Quest shell transition does not end the SDL runtime. */
    public static synchronized void detachSurface(){if(enabled&&mainRegistered)SDLActivity.onNativeSurfaceDestroyed();}
    public static synchronized void destroy(){if(enabled){if(mainRegistered)SDLActivity.onNativeSurfaceDestroyed();enabled=false;}binding=null;mainRegistered=false;}
    public static void key(int key,int scan,int action,int mods){
        int androidKey=-1;
        if(key>=65&&key<=90)androidKey=KeyEvent.KEYCODE_A+key-65;else if(key>=48&&key<=57)androidKey=KeyEvent.KEYCODE_0+key-48;else if(key>=290&&key<=301)androidKey=KeyEvent.KEYCODE_F1+key-290;
        else switch(key){case 32:androidKey=KeyEvent.KEYCODE_SPACE;break;case 256:androidKey=KeyEvent.KEYCODE_ESCAPE;break;case 257:androidKey=KeyEvent.KEYCODE_ENTER;break;case 258:androidKey=KeyEvent.KEYCODE_TAB;break;case 259:androidKey=KeyEvent.KEYCODE_DEL;break;case 261:androidKey=KeyEvent.KEYCODE_FORWARD_DEL;break;case 262:androidKey=KeyEvent.KEYCODE_DPAD_RIGHT;break;case 263:androidKey=KeyEvent.KEYCODE_DPAD_LEFT;break;case 264:androidKey=KeyEvent.KEYCODE_DPAD_DOWN;break;case 265:androidKey=KeyEvent.KEYCODE_DPAD_UP;break;case 340:androidKey=KeyEvent.KEYCODE_SHIFT_LEFT;break;case 341:androidKey=KeyEvent.KEYCODE_CTRL_LEFT;break;case 342:androidKey=KeyEvent.KEYCODE_ALT_LEFT;break;case 343:androidKey=KeyEvent.KEYCODE_META_LEFT;break;case 344:androidKey=KeyEvent.KEYCODE_SHIFT_RIGHT;break;case 345:androidKey=KeyEvent.KEYCODE_CTRL_RIGHT;break;case 346:androidKey=KeyEvent.KEYCODE_ALT_RIGHT;break;case 347:androidKey=KeyEvent.KEYCODE_META_RIGHT;break;}
        if(androidKey>=0){if(action==0)SDLActivity.onNativeKeyUp(androidKey);else SDLActivity.onNativeKeyDown(androidKey);}
    }
    public static void cursor(float x,float y){boolean relative=org.lwjgl.glfw.CallbackBridge.grabbing;SDLActivity.onNativeMouse(buttons,MotionEvent.ACTION_MOVE,relative?x-cursorX:x,relative?y-cursorY:y,relative);cursorX=x;cursorY=y;}
    public static void mouse(int button,int action){int bit=button==0?MotionEvent.BUTTON_PRIMARY:button==1?MotionEvent.BUTTON_SECONDARY:button==2?MotionEvent.BUTTON_TERTIARY:button==3?MotionEvent.BUTTON_BACK:MotionEvent.BUTTON_FORWARD;if(action==0)buttons&=~bit;else buttons|=bit;SDLActivity.onNativeMouse(buttons,action==0?MotionEvent.ACTION_UP:MotionEvent.ACTION_DOWN,cursorX,cursorY,false);}
    public static void scroll(double x,double y){SDLActivity.onNativeMouse(0,MotionEvent.ACTION_SCROLL,(float)x,(float)y,false);}
    public static void character(char c){SDLActivity.onNativeTextInput(String.valueOf(c));}
}
