package net.spudzware.nativecore;

import net.spudzware.nativecore.runtime.RuntimeLog;
import org.json.JSONArray;
import org.json.JSONObject;

/** Public content errors are brief; full redacted diagnostics stay in details. */
public final class ContentPresentation {
    private ContentPresentation() {}
    public static String issue(String raw) {
        String value=RuntimeLog.safe(raw==null?"Content operation needs attention. View technical details.":raw).trim();
        if(value.startsWith("{")||value.startsWith("[")) {
            try {
                JSONObject row=value.startsWith("[")?new JSONArray(value).optJSONObject(0):new JSONObject(value);
                String title=text(row,"title","name");
                String detail=text(row,"detail","message");
                value=title+(title.isEmpty()||detail.isEmpty()?"":": ")+detail;
                if(value.isEmpty())value="Modpack needs attention. View technical details.";
            } catch(Exception ignored) {value="Modpack needs attention. View technical details.";}
        }
        return value.length()>280?value.substring(0,240)+"… View technical details.":value;
    }
    private static String text(JSONObject row,String first,String second) {
        if(row==null)return "";Object value=row.opt(first);if(!(value instanceof String))value=row.opt(second);
        return value instanceof String?(String)value:"";
    }
}
