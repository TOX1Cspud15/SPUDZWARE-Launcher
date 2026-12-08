package org.lwjgl.glfw;
import android.content.*;
import java.lang.ref.WeakReference;
/** ART-facing input endpoint. The bundled Java bridge supplies the game-JVM-facing GLFW class. */
public final class CallbackBridge {
    public static WeakReference<Context> context=new WeakReference<>(null);public static volatile boolean grabbing;
    public interface GrabListener {void changed(boolean value);}public static GrabListener grabListener;
    public static String accessAndroidClipboard(int action,String text){Context c=context.get();if(c==null)return "";if(action==net.spudzware.nativecore.runtime.PhoneTouchState.BRIDGE_ACTION){if(c instanceof net.spudzware.nativecore.runtime.RuntimeGameActivity&&!((net.spudzware.nativecore.runtime.RuntimeGameActivity)c).isQuestRuntime()){net.spudzware.nativecore.runtime.PhoneTouchState.accept(text);return net.spudzware.nativecore.runtime.PhoneTouchState.command();}return "";}ClipboardManager m=(ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE);if(action==2002){android.net.Uri uri=android.net.Uri.parse(text==null?"":text);if("https".equals(uri.getScheme())||"http".equals(uri.getScheme()))new android.os.Handler(android.os.Looper.getMainLooper()).post(()->{try{c.startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(ActivityNotFoundException ignored){}});return "";}if(action==2000){m.setPrimaryClip(ClipData.newPlainText("Minecraft",text==null?"":text));return "";}ClipData d=m.getPrimaryClip();return d==null||d.getItemCount()==0?"":d.getItemAt(0).coerceToText(c).toString();}
    public static void onGrabStateChanged(boolean value){grabbing=value;GrabListener l=grabListener;if(l!=null)l.changed(value);}
    public static void onDirectInputEnable(){}
    public static volatile int windowWidth,windowHeight;
    public static boolean notifyLauncher(int type,int[] actions){return net.spudzware.nativecore.runtime.QuestSdlRuntime.notifyLauncher(type,actions);}
    public static void onSdlKey(int key,int scan,int action,int mods){net.spudzware.nativecore.runtime.QuestSdlRuntime.key(key,scan,action,mods);}
    public static void onSdlCursor(float x,float y){net.spudzware.nativecore.runtime.QuestSdlRuntime.cursor(x,y);}
    public static void onSdlMouse(int button,int action){net.spudzware.nativecore.runtime.QuestSdlRuntime.mouse(button,action);}
    public static void onSdlScroll(double x,double y){net.spudzware.nativecore.runtime.QuestSdlRuntime.scroll(x,y);}
    public static void onSdlChar(char c){net.spudzware.nativecore.runtime.QuestSdlRuntime.character(c);}
    public static void onCursorShapeChanged(int shape){}

    public static native void nativeSetUseInputStackQueue(boolean value);
    public static native boolean nativeSendChar(char c);
    public static native boolean nativeSendCharMods(char c,int modifiers);
    public static native void nativeSendKey(int key,int scan,int action,int modifiers);
    public static native void nativeSendCursorPos(float x,float y);
    public static native void nativeSendMouseButton(int button,int action,int modifiers);
    public static native void nativeSendScroll(double x,double y);
    public static native void nativeSendScreenSize(int width,int height);
    public static native void nativeSetWindowAttrib(int attr,int value);
}
