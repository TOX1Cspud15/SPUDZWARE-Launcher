package net.spudzware.nativecore.runtime;
import android.app.Activity;
import android.content.Intent;
import android.os.Process;
import android.util.Log;
/** No disk, JNI, JVM lock or network operation on a lifecycle callback. */
public final class RuntimeLifecycleLog {
    private RuntimeLifecycleLog(){}
    public static void event(Activity activity,String event,String state){
        Intent intent=activity.getIntent();
        String session=intent==null?null:intent.getStringExtra("launchSessionId");
        if(session==null||!session.matches("[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}"))session="UNATTRIBUTED";
        Log.i("SPUDZWARE-LIFECYCLE",activity.getClass().getSimpleName()+" "+event+
            " sessionId="+session+" monotonicMs="+android.os.SystemClock.elapsedRealtime()+" clock=CLOCK_BOOTTIME tid="+Process.myTid()+" pid="+Process.myPid()+" task="+activity.getTaskId()+" finishing="+activity.isFinishing()+
            " changingConfig="+activity.isChangingConfigurations()+" flags=0x"+Integer.toHexString(intent==null?0:intent.getFlags())+" "+state);
    }
    public static void request(Activity activity,String action,String reason,String state){
        event(activity,action+" reason="+reason,state);
        Log.i("SPUDZWARE-LIFECYCLE",action+" caller",new Throwable("SPUDZWARE request stack; not a runtime exception"));
    }
}
