package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.AsyncCleanup;
import java.util.concurrent.*;
import java.util.function.Consumer;
/** Independent cleanup deadline, never a wait on the Activity or JLI executor. */
public final class RuntimeShutdown {
    private RuntimeShutdown() {}
    public static void step(String name,Runnable action){long began=System.nanoTime();android.util.Log.i("SPUDZWARE-LIFECYCLE","cleanup BEGIN "+name);try{action.run();}finally{android.util.Log.i("SPUDZWARE-LIFECYCLE","cleanup END "+name+" ms="+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-began));}}
    public static Future<?> begin(Runnable cleanup,Consumer<Boolean> finished,long timeoutMs){
        Future<?> work=AsyncCleanup.execute("runtime resources",cleanup);
        return AsyncCleanup.execute("runtime shutdown coordinator",()->{
            boolean timedOut=false;
            try{work.get(timeoutMs,TimeUnit.MILLISECONDS);}
            catch(TimeoutException e){timedOut=true;work.cancel(false);}
            catch(InterruptedException e){Thread.currentThread().interrupt();timedOut=true;work.cancel(false);}
            catch(ExecutionException e){android.util.Log.e("SPUDZWARE-LIFECYCLE","Runtime resource cleanup failed",e.getCause());}
            finished.accept(timedOut);
        });
    }
}
