package net.spudzware.launcher.quest;
import android.app.Activity;
/** Existing original SPUDZWARE renderer, attached to the runtime Activity/process during boot. */
final class QuestLaunchVr {
 static {System.loadLibrary("spudzware_quest");}
 private static native long handoffCallback();
 private static native void nativeStart(Activity owner);
 private static native boolean adoptHome(Activity owner);
 static void start(Activity owner){
  net.spudzware.nativecore.runtime.RuntimeNativeBridge.registerQuestHandoff(handoffCallback());
  if(owner.getIntent().getBooleanExtra(net.spudzware.nativecore.runtime.QuestRuntimeHost.EXTRA,false)){
   if(!adoptHome(owner))throw new IllegalStateException("Retained SPUDZWARE loading panel could not transfer; Minecraft was not started");
  }else nativeStart(owner);
 }
 static native void beginFade();
 static native void stop();
 static native void panel(int[] pixels);
 static native void layout(int[] buttons,int epoch);
}
