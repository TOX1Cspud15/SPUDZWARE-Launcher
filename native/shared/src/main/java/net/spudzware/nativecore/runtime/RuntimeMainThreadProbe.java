package net.spudzware.nativecore.runtime;
import android.os.*;
import android.util.Log;
import java.util.concurrent.*;
/** Reports a stalled ART UI thread without entering JNI, declaring JVM exit or changing tasks. */
final class RuntimeMainThreadProbe implements AutoCloseable {
    private final Handler ui;
    private final Thread main;
    private final ScheduledExecutorService observer;
    private volatile long lastBeat=SystemClock.uptimeMillis(),lastReport;
    private volatile boolean closed;
    private volatile String phase="onCreate";
    private final Runnable beat=new Runnable(){public void run(){if(!closed){lastBeat=SystemClock.uptimeMillis();ui.postDelayed(this,1000);}}};
    RuntimeMainThreadProbe(Handler handler){
        ui=handler;main=handler.getLooper().getThread();
        observer=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"SPUDZWARE-UI-observer");t.setDaemon(true);return t;});
        ui.post(beat);observer.scheduleWithFixedDelay(this::sample,1,1,TimeUnit.SECONDS);
    }
    void phase(String value){phase=value;}
    private void sample(){long now=SystemClock.uptimeMillis();if(closed||now-lastBeat<4000||now-lastReport<5000)return;lastReport=now;
        StringBuilder message=new StringBuilder("UI heartbeat stalled ms=").append(now-lastBeat).append(" lastCallback=").append(phase).append("; no runtime exit inferred");
        for(StackTraceElement frame:main.getStackTrace())message.append("\n  at ").append(frame);
        Log.e("SPUDZWARE-LIFECYCLE",message.toString());
    }
    @Override public void close(){closed=true;ui.removeCallbacks(beat);observer.shutdown();}
}
