package net.spudzware.nativecore.runtime;

import org.json.*;
import java.util.Locale;

/** A sizing guide, never a claim that a pack has been tested on a headset. */
public final class PackPerformanceReview {
    private PackPerformanceReview() {}
    public static JSONObject inspect(JSONObject requirements, boolean optional) throws JSONException {
        JSONArray rows=requirements.optJSONArray("files"), warnings=new JSONArray();
        long bytes=0; int mods=0,unknown=0;
        if(rows!=null) for(int i=0;i<rows.length();i++) {
            JSONObject file=rows.getJSONObject(i),env=file.optJSONObject("env");
            String client=env==null?"required":env.optString("client","required");
            if(client.equals("unsupported")||client.equals("optional")&&!optional)continue;
            long size=file.optLong("fileSize",-1);if(size>0)bytes+=size;else unknown++;
            String path=file.optString("path").toLowerCase(Locale.ROOT);
            if(path.startsWith("mods/"))mods++;
            // Filename matches are warnings only. Exact artifact policy still decides compatibility.
            if(path.startsWith("shaderpacks/"))warnings.put("Shader pack: may be too demanding for standalone VR.");
            if(path.matches("mods/(optifine|vivecraft|sodium|iris|embeddium|rubidium)[-_+].*"))
                warnings.put(file.optString("path")+": renderer/VR mod; needs the Quest-compatible version.");
        }
        int low=mods>150?3072:mods>60?2048:1024, high=mods>150?4096:mods>60?3072:2048;
        if(requirements.optString("loader").equals("forge")||requirements.optString("loader").equals("neoforge")) {
            low=Math.max(low,2048);high=Math.max(high,3072);
            warnings.put("Forge-family packs can take longer to start and use more memory on Quest.");
        }
        if(mods>150)warnings.put("Large pack: may exceed standalone headset memory even at reduced settings.");
        return new JSONObject().put("downloadBytes",bytes).put("unknownSizes",unknown).put("modCount",mods)
            .put("ramLowMiB",low).put("ramHighMiB",high).put("warnings",warnings)
            .put("estimateOnly",true);
    }
}
