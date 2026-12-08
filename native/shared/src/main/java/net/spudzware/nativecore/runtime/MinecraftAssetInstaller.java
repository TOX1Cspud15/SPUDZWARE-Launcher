package net.spudzware.nativecore.runtime;

import org.json.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Bounded shared-cache downloads. Duplicate objects have one writer; every child is cancellable. */
public final class MinecraftAssetInstaller {
    private MinecraftAssetInstaller() {}
    public static void download(JSONObject index,File assets,RuntimeFiles files,long deadline) throws Exception {
        JSONObject objects=index.getJSONObject("objects");
        if(objects.length()>30000)throw new IOException("Minecraft asset count exceeds budget.");
        LinkedHashMap<String,JSONObject> unique=new LinkedHashMap<>();Iterator<String> names=objects.keys();
        while(names.hasNext()){
            JSONObject object=objects.getJSONObject(names.next());String hash=object.getString("hash");long size=object.getLong("size");
            if(!hash.matches("[a-f0-9]{40}")||size<=0)throw new IOException("Invalid Minecraft asset identity.");
            JSONObject old=unique.put(hash,new JSONObject().put("hash",hash).put("size",size));
            if(old!=null&&old.getLong("size")!=size)throw new IOException("Conflicting shared asset sizes.");
        }
        ArrayList<JSONObject> rows=new ArrayList<>(unique.values());
        int count=Math.min(6,rows.size());if(count==0)return;
        AtomicInteger next=new AtomicInteger(),done=new AtomicInteger();AtomicReference<Exception> failure=new AtomicReference<>();
        ExecutorService pool=Executors.newFixedThreadPool(count);ArrayList<Future<?>> jobs=new ArrayList<>();
        try{
            for(int i=0;i<count;i++)jobs.add(pool.submit(()->{
                RuntimeFiles child=files.worker();
                try{
                    for(int n;(n=next.getAndIncrement())<rows.size()&&failure.get()==null;){
                        files.check(deadline);JSONObject a=rows.get(n);String hash=a.getString("hash");
                        File target=RuntimeFiles.safe(assets,"objects/"+hash.substring(0,2)+"/"+hash);
                        child.install(new JSONObject().put("url","https://resources.download.minecraft.net/"+hash.substring(0,2)+"/"+hash)
                            .put("checksum",hash).put("size",a.getLong("size")),target,deadline);
                        files.stage("Minecraft assets",done.incrementAndGet(),rows.size());
                    }
                }catch(Exception error){if(failure.compareAndSet(null,error))files.cancelWorkers();}
                finally{files.releaseWorker(child);}
            }));
            for(Future<?> job:jobs){long remaining=deadline-System.nanoTime();if(remaining<=0)throw new TimeoutException("Asset install deadline");job.get(remaining,TimeUnit.NANOSECONDS);}
            if(failure.get()!=null)throw failure.get();files.check(deadline);
        }catch(TimeoutException error){throw new InterruptedIOException("Asset installation reached its time limit; checked downloads are retained.");}
        finally{
            files.cancelWorkers();pool.shutdownNow();
            try{pool.awaitTermination(5,TimeUnit.SECONDS);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        }
    }
}
