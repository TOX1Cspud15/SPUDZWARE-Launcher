package net.spudzware.nativecore.runtime;

import android.os.Debug;
import org.json.*;
import java.io.*;
import java.util.*;

/** Event samples, not a profiler or a polling loop. ART heap is distinct from the embedded Minecraft JVM. */
public final class RuntimeMemorySnapshot {
    private RuntimeMemorySnapshot() {}
    private static Map<String,Long> proc(String path)throws IOException {
        Map<String,Long> values=new HashMap<>();try(BufferedReader reader=new BufferedReader(new FileReader(path),4096)){
            String line;int count=0;while((line=reader.readLine())!=null&&count++<256){String[] parts=line.trim().split("\\s+");if(parts.length>1)try{values.put(parts[0].replace(":",""),Long.parseLong(parts[1]));}catch(NumberFormatException ignored){}}
        }return values;
    }
    public static JSONObject capture(String phase,JSONObject session)throws Exception {
        int pid=android.os.Process.myPid();Debug.MemoryInfo memory=new Debug.MemoryInfo();Debug.getMemoryInfo(memory);Runtime art=Runtime.getRuntime();
        JSONObject row=new JSONObject().put("time",System.currentTimeMillis()).put("pid",pid).put("sessionId",session.optString("sessionId")).put("instanceId",session.optString("instanceId")).put("receiptGeneration",session.optString("receiptGeneration","UNAVAILABLE")).put("phase",phase)
            .put("processPssKiB",memory.getTotalPss()).put("privateDirtyKiB",memory.getTotalPrivateDirty()).put("artHeapUsedBytes",art.totalMemory()-art.freeMemory()).put("artHeapCommittedBytes",art.totalMemory()).put("nativeMallocAllocatedBytes",Debug.getNativeHeapAllocatedSize())
            .put("minecraftJvmHeap","UNMEASURED").put("gpuAllocationBytes","UNMEASURED").put("notes","PSS=Android Debug.MemoryInfo; RSS/HWM/system=procfs. Native malloc overlaps process memory; categories must not be summed. ART heap is not Java21 heap.");
        try{Map<String,Long> status=proc("/proc/self/status");for(String key:new String[]{"VmRSS","VmHWM","VmSize","VmStk","Threads"})if(status.containsKey(key))row.put(key+(key.equals("Threads")?"":"KiB"),status.get(key));}catch(IOException error){row.put("rssStatus","UNAVAILABLE");}
        try{Map<String,Long> system=proc("/proc/meminfo");for(String key:new String[]{"MemTotal","MemAvailable","MemFree"})if(system.containsKey(key))row.put("system"+key+"KiB",system.get(key));}catch(IOException error){row.put("systemMemoryStatus","UNAVAILABLE");}
        return row;
    }
}
