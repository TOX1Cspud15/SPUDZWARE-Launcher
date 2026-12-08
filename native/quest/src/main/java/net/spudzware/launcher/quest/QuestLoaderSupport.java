package net.spudzware.launcher.quest;

import android.content.Context;
import org.json.*;
import net.spudzware.nativecore.QuestVersionManifest;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Display-only recorded component audit. Never grants Play or overrides a resolved recipe. */
final class QuestLoaderSupport {
    private static volatile JSONObject audit;
    private QuestLoaderSupport() {}
    static JSONArray annotate(Context context,String minecraft,QuestVersionManifest manifest,JSONArray rows)throws Exception {
        JSONObject data=audit;
        if(data==null) {
            try(InputStream in=context.getAssets().open("quest-loader-support.json");ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[8192];int n;
                while((n=in.read(buffer))!=-1){if(out.size()+n>256*1024)throw new IOException("Quest loader audit too large");out.write(buffer,0,n);}
                data=new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
                if(data.optInt("schemaVersion")!=1)throw new IOException("Unknown Quest loader audit schema");
                audit=data;
            }catch(Exception unavailable){return rows;}
        }
        try{return annotate(data,minecraft,manifest,rows);}catch(JSONException unavailable){return rows;}
    }
    static JSONArray annotate(JSONObject data,String minecraft,QuestVersionManifest manifest,JSONArray rows)throws Exception {
        JSONArray result=new JSONArray(rows.toString()),records=data.getJSONArray("rows");
        for(int i=0;i<result.length();i++) {
            JSONObject row=result.getJSONObject(i);String type=row.optString("type");
            if(manifest.profile(minecraft,type)!=null||row.optBoolean("selectable"))continue;
            for(int j=0;j<records.length();j++) {
                JSONObject record=records.getJSONObject(j);
                if(!minecraft.equals(record.optString("minecraftVersion"))||!type.equals(record.optString("loader")))continue;
                // Live publisher data can supersede the bundled availability result.
                if(record.optString("status").equals("NOT_PUBLISHED")&&row.optBoolean("upstreamAvailable"))continue;
                if(record.optString("status").equals("VR_PORT_REQUIRED")||record.optString("status").equals("DEPENDENCY_REQUIRED")) {
                    row.put("status","VR COMPONENT REQUIRED").put("label","VR COMPONENT REQUIRED").put("reason",record.getString("reason")+" Checked "+data.optString("checkedDate")+"; Refresh can discover newer components.");
                } else if(record.optString("status").equals("SOURCE_COMPONENT_AVAILABLE")) {
                    row.put("status","VR COMPONENT AVAILABLE").put("label","RESOLVE AND REVIEW").put("reason",record.getString("reason"));
                }
                break;
            }
        }
        return result;
    }
}
