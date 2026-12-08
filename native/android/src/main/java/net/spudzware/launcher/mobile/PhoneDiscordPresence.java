package net.spudzware.launcher.mobile;

import android.app.*;
import android.content.*;
import android.os.*;
import java.lang.ref.WeakReference;
import net.spudzware.nativecore.runtime.RuntimeGameActivity;

/** Official Discord Android RPC. No bot token, account linking, audio or game hooks. */
final class PhoneDiscordPresence implements Application.ActivityLifecycleCallbacks {
    private final Application app;
    private final PhoneDiscordPolicy policy=new PhoneDiscordPolicy();
    private volatile WeakReference<Activity> current=new WeakReference<>(null);
    private Handler worker;private boolean active;private Boolean lastGame;private long nextPublish,nextAttempt;
    private PhoneDiscordPresence(Application a){app=a;}
    static void install(Application app){app.registerActivityLifecycleCallbacks(new PhoneDiscordPresence(app));}
    static boolean enabled(Context c){return c.getSharedPreferences("phone-presence",0).getBoolean("discord",true);}
    static void enabled(Context c,boolean value){c.getSharedPreferences("phone-presence",0).edit().putBoolean("discord",value).apply();}
    private synchronized void wake(){
        if(worker!=null)return;
        HandlerThread thread=new HandlerThread("SPUDZWARE-Mobile-Discord",android.os.Process.THREAD_PRIORITY_BACKGROUND);thread.start();worker=new Handler(thread.getLooper());worker.post(this::tick);
    }
    private void tick(){
        long now=SystemClock.elapsedRealtime();Activity a=current.get();boolean visible=policy.visible(now);
        try{
            if(!visible||!enabled(app)||a==null){if(active){nativeClose();active=false;lastGame=null;}nextAttempt=0;}
            else if(!active&&now>=nextAttempt){
                nextAttempt=now+30000;
                if(app.getPackageManager().resolveService(new Intent("com.discord.socialsdk.rpc.IDiscordRpcService").setPackage("com.discord"),0)!=null){
                    com.discord.socialsdk.DiscordSocialSdkInit.setEngineActivity(a);
                    System.loadLibrary("spudzware_mobile_discord");nativeCreate();active=true;lastGame=null;nextPublish=0;
                }
            }
            if(active){boolean game=policy.playing();if(lastGame==null||lastGame!=game||now>=nextPublish){com.discord.socialsdk.DiscordSocialSdkInit.setEngineActivity(a);nativePublish(game);lastGame=game;nextPublish=now+30000;}nativePump();}
        }catch(RuntimeException|LinkageError unavailable){
            if(active)try{nativeClose();}catch(RuntimeException|LinkageError ignored){}
            active=false;lastGame=null;nextAttempt=now+30000;
            android.util.Log.w("SPUDZWARE-Discord","Mobile presence unavailable; launcher and Minecraft continue normally ("+unavailable.getClass().getSimpleName()+")");
        }
        synchronized(this){
            if(!policy.visible(SystemClock.elapsedRealtime())){worker.getLooper().quitSafely();worker=null;current=new WeakReference<>(null);return;}
            worker.postDelayed(this::tick,active?100:1000);
        }
    }
    @Override public void onActivityResumed(Activity a){synchronized(this){current=new WeakReference<>(a);policy.resumed(System.identityHashCode(a),a instanceof RuntimeGameActivity);wake();}}
    @Override public void onActivityPaused(Activity a){policy.paused(System.identityHashCode(a),SystemClock.elapsedRealtime());}
    @Override public void onActivityDestroyed(Activity a){policy.destroyed(System.identityHashCode(a),SystemClock.elapsedRealtime());}
    @Override public void onActivityCreated(Activity a,Bundle state){}
    @Override public void onActivityStarted(Activity a){}
    @Override public void onActivityStopped(Activity a){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle state){}
    private static native void nativeCreate();private static native void nativePublish(boolean game);
    private static native void nativePump();private static native void nativeClose();
}
