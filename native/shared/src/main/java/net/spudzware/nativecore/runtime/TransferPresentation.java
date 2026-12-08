package net.spudzware.nativecore.runtime;

import org.json.JSONObject;
import java.util.Locale;

public final class TransferPresentation {
    private TransferPresentation() {}
    public static String elapsed(JSONObject job,long now) {
        long start=job.optLong("started",now),end=job.optBoolean("workerActive")?now:job.optLong("ended",now);
        long seconds=Math.max(0,(end-start)/1000);
        return seconds>=3600?String.format(Locale.ROOT,"%dh %02dm",seconds/3600,(seconds%3600)/60)
            :String.format(Locale.ROOT,"%dm %02ds",seconds/60,seconds%60);
    }
    public static String summary(JSONObject job,long now) {
        JSONObject d=job.optJSONObject("downloads");String result="Elapsed "+elapsed(job,now);
        if(d!=null){long speed=job.optBoolean("workerActive")?Math.max(0,d.optLong("speed")):0;
            result+=" · "+RuntimeStorage.bytes(speed)+"/s · "+RuntimeStorage.bytes(Math.max(0,d.optLong("received")))+" received";}
        return result;
    }
}
