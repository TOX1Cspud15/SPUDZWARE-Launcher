package net.spudzware.nativecore;
import android.util.Log;
import java.util.concurrent.*;
/** Process-scoped resource cleanup. Jobs never execute inline on the lifecycle caller. */
public final class AsyncCleanup {
    private static final ExecutorService IO=Executors.newCachedThreadPool(r->{Thread t=new Thread(r,"SPUDZWARE-cleanup");t.setDaemon(true);return t;});
    private AsyncCleanup() {}
    public static Future<?> sequence(String component,Runnable... actions){return execute(component,()->{Throwable failure=null;for(Runnable action:actions)try{action.run();}catch(Throwable error){if(failure==null)failure=error;else failure.addSuppressed(error);}if(failure!=null)throw new IllegalStateException(component+" resource cleanup failed",failure);});}
    public static Future<?> execute(String component,Runnable action){return IO.submit(()->{try{action.run();}catch(Throwable error){Log.e("SPUDZWARE-CLEANUP",component+" cleanup failed",error);throw error;}});}
}
