package net.spudzware.nativecore.runtime;

import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

/** Bounded, read-only validation. Only the caller may activate an installation. */
public final class RuntimeValidation {
    private static final ThreadLocal<RuntimeValidation> ACTIVE = new ThreadLocal<>();
    private final File status, log;
    private final RuntimeFiles.Progress progress;
    private final long started = System.nanoTime(), deadline, stepNanos;
    private volatile boolean closed;
    private volatile Step step;
    private long emitted, persisted;
    private static final class Step {
        final String name, path; final long started, deadline;
        Step(String name, File path, long budget, long overall) {
            this.name=name;this.path=path==null?"":path.getAbsolutePath();
            started=System.nanoTime();deadline=Math.min(overall,started+budget);
        }
    }
    private RuntimeValidation(File directory,RuntimeFiles.Progress progress,long overallMs,long stepMs)throws Exception {
        directory.mkdirs();status=new File(directory,"validation-status.json");log=new File(directory,"validation-diagnostics.jsonl");
        this.progress=progress;deadline=started+TimeUnit.MILLISECONDS.toNanos(overallMs);stepNanos=TimeUnit.MILLISECONDS.toNanos(stepMs);
        step=new Step("Validation receipt and paths",directory,stepNanos,deadline);
        try(OutputStream out=new FileOutputStream(log)){out.write(new byte[0]);}
        event("START",null,true);
    }
    public static <T> T run(File directory,RuntimeFiles.Progress progress,Callable<T> checks)throws Exception {
        return run(directory,progress,TimeUnit.MINUTES.toMillis(8),TimeUnit.SECONDS.toMillis(90),checks);
    }
    static <T> T run(File directory,RuntimeFiles.Progress progress,long overallMs,long stepMs,Callable<T> checks)throws Exception {
        RuntimeValidation validation=new RuntimeValidation(directory,progress,overallMs,stepMs);
        ExecutorService executor=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"Quest-local-validation");t.setDaemon(true);return t;});
        Future<T> task=executor.submit(()->{ACTIVE.set(validation);try{return checks.call();}finally{ACTIVE.remove();}});
        try {
            while(true) {
                if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Validation cancelled: "+validation.description());
                long remaining=Math.min(validation.deadline,validation.step.deadline)-System.nanoTime();
                if(remaining<=0)throw new IOException("Validation timed out: "+validation.description()+". Retry validation; verified downloads are kept.");
                try {T result=task.get(Math.min(remaining,TimeUnit.MILLISECONDS.toNanos(100)),TimeUnit.NANOSECONDS);
                    validation.closed=true;validation.event("PASS",null,true);return result;
                } catch(TimeoutException waiting) { /* Monitor deadline even if a filesystem/archive call does not return. */ }
            }
        } catch(ExecutionException failure) {
            Throwable cause=failure.getCause();
            Exception error=cause instanceof Exception?(Exception)cause:new IOException(cause.getClass().getSimpleName()+": "+String.valueOf(cause.getMessage()),cause);
            validation.closed=true;validation.event("FAIL",error,true);
            if(error instanceof InterruptedIOException)throw error;
            if(validation.progress!=null)validation.progress.update("Validation failed: "+error.getMessage()+"\n"+validation.description(),0,1);
            throw new IOException(error.getMessage()+"\nValidation step: "+validation.description(),error);
        } catch(InterruptedException interrupted) {
            Thread.currentThread().interrupt();InterruptedIOException error=new InterruptedIOException("Validation cancelled: "+validation.description());
            validation.closed=true;validation.event("CANCELLED",error,true);throw error;
        } catch(Exception failure) {
            validation.closed=true;validation.event(failure instanceof InterruptedIOException?"CANCELLED":"FAIL",failure,true);throw failure;
        } finally {validation.closed=true;task.cancel(true);executor.shutdownNow();}
    }
    private String description(){Step s=step;return s.name+(s.path.isEmpty()?"":" ["+s.path+"]");}
    public static void at(String name,File path)throws IOException {
        RuntimeValidation v=ACTIVE.get();if(v==null)return;check();
        v.event("STEP_PASS",null,false);v.step=new Step(name,path,v.stepNanos,v.deadline);v.event("STEP_START",null,false);
        long now=System.nanoTime();if(now-v.emitted>TimeUnit.MILLISECONDS.toNanos(200)){
            v.emitted=now;android.util.Log.i("SPUDZWARE-VALIDATION",v.description());
            if(v.progress!=null)v.progress.update("Validating: "+v.description(),0,1);
        }
    }
    public static void check()throws IOException {
        RuntimeValidation v=ACTIVE.get();if(v==null)return;
        if(v.closed||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Validation cancelled: "+v.description());
        if(System.nanoTime()>=Math.min(v.deadline,v.step.deadline))throw new IOException("Validation timed out: "+v.description());
    }
    public static void bytes(File file,long done,long total)throws IOException {
        check();RuntimeValidation v=ACTIVE.get();if(v==null)return;long now=System.nanoTime();
        if(now-v.emitted>TimeUnit.MILLISECONDS.toNanos(250)){
            v.emitted=now;v.event("PROGRESS",null,false);
            if(v.progress!=null)v.progress.update("Validating: "+v.step.name+" ["+file.getAbsolutePath()+"]",done,total);
        }
    }
    private synchronized void event(String state,Exception error,boolean force)throws IOException {
        try {
            Step s=step;JSONObject row=new JSONObject().put("state",state).put("step",s.name).put("path",s.path)
                .put("elapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started))
                .put("stepElapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-s.started))
                .put("time",System.currentTimeMillis());
            if(error!=null)row.put("error",RuntimeLog.safe(error.getMessage()));
            if(force)android.util.Log.i("SPUDZWARE-VALIDATION",row.toString());
            if(force||System.nanoTime()-persisted>TimeUnit.MILLISECONDS.toNanos(500)){
                RuntimeFiles.write(status,row);persisted=System.nanoTime();
            }
            if(log.length()<4*1024*1024||force)try(OutputStream out=new FileOutputStream(log,true)){
                out.write((row+"\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch(IOException e){throw e;}catch(Exception e){throw new IOException("Cannot write validation diagnostics",e);}
    }
}
