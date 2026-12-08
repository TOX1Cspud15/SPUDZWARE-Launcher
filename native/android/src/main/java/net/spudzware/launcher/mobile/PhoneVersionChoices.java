package net.spudzware.launcher.mobile;
import org.json.*;
/** Discoverable choices with phone-specific adapters; gameplay confirmation is separate. */
final class PhoneVersionChoices {
    static final String[] RELEASES={"26.3","26.2","26.1.2","26.1.1","26.1"};
    static JSONArray available(JSONArray official) {
        JSONArray result=new JSONArray();
        for(String version:RELEASES)for(int n=0;n<official.length();n++){
            JSONObject row=official.optJSONObject(n);
            if(row!=null&&version.equals(row.optString("id"))&&"release".equals(row.optString("type"))){result.put(row);break;}
        }
        return result;
    }
}
