package net.spudzware.launcher.quest;
import android.app.*;
import android.content.*;
import android.os.*;
import java.lang.ref.WeakReference;
import net.spudzware.nativecore.runtime.RuntimeGameActivity;

/** Official Android RPC, on a separate worker. No token, OAuth, voice or game callbacks. */
final class QuestDiscordPresence implements Application.ActivityLifecycleCallbacks {
    private static final String PREF="discordPresence";
    private final Application application;private final QuestDiscordPolicy policy=new QuestDiscordPolicy();
    private volatile WeakReference<Activity> current=new WeakReference<>(null);
    private Handler worker;private boolean active;private Boolean lastPlaying;private long nextPublish,nextAttempt;
    private QuestDiscordPresence(Application app){application=app;}
    static void install(Application app){app.registerActivityLifecycleCallbacks(new QuestDiscordPresence(app));}
    static boolean enabled(Context c){return c.getSharedPreferences("vr-comfort",0).getBoolean(PREF,true);}
    static void toggle(Context c){c.getSharedPreferences("vr-comfort",0).edit().putBoolean(PREF,!enabled(c)).apply();}
    private synchronized void wake(){if(worker!=null)return;HandlerThread thread=new HandlerThread("SPUDZWARE-Discord",android.os.Process.THREAD_PRIORITY_BACKGROUND);thread.start();worker=new Handler(thread.getLooper());worker.post(this::tick);}
    private boolean discordAvailable(){return application.getPackageManager().resolveService(new Intent("com.discord.socialsdk.rpc.IDiscordRpcService").setPackage("com.discord"),0)!=null;}
    private void tick(){
        long now=SystemClock.elapsedRealtime();boolean wanted=enabled(application)&&policy.visible(now);Activity activity=current.get();
        try {
            if(!wanted||activity==null){if(active){nativeClose();active=false;lastPlaying=null;}nextAttempt=0;}
            else if(!active&&now>=nextAttempt){
                nextAttempt=now+30000;
                if(discordAvailable()){
                    com.discord.socialsdk.DiscordSocialSdkInit.setEngineActivity(activity);
                    System.loadLibrary("spudzware_discord");nativeCreate();active=true;lastPlaying=null;nextPublish=0;
                }
            }
            if(active){
                boolean game=policy.playing();
                if(lastPlaying==null||lastPlaying!=game||now>=nextPublish){com.discord.socialsdk.DiscordSocialSdkInit.setEngineActivity(activity);nativePublish(game);lastPlaying=game;nextPublish=now+30000;}
                nativePump();
            }
        }catch(RuntimeException|LinkageError unavailable){
            if(active)try{nativeClose();}catch(RuntimeException|LinkageError ignored){}
            active=false;lastPlaying=null;nextAttempt=now+30000;
            android.util.Log.w("SPUDZWARE-Discord","Presence unavailable; Minecraft continues normally ("+unavailable.getClass().getSimpleName()+")");
        }
        worker.postDelayed(this::tick,active?50:1000);
    }
    @Override public void onActivityResumed(Activity a){current=new WeakReference<>(a);policy.resumed(System.identityHashCode(a),a instanceof RuntimeGameActivity);wake();}
    @Override public void onActivityPaused(Activity a){policy.paused(System.identityHashCode(a),SystemClock.elapsedRealtime());}
    @Override public void onActivityCreated(Activity a,Bundle b){}
    @Override public void onActivityStarted(Activity a){}
    @Override public void onActivityStopped(Activity a){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
    @Override public void onActivityDestroyed(Activity a){}
    private static native void nativeCreate();
    private static native void nativePublish(boolean playing);
    private static native void nativePump();
    private static native void nativeClose();
}
