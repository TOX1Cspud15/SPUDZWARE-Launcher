package net.spudzware.launcher.mobile.hosting;
import org.json.JSONObject;
/** Preserve the actual service failure on Overview without exposing credentials or raw JSON. */
public final class HostingStatus {
    private HostingStatus(){}
    public static String detail(JSONObject status){
        String server=status.optString("serverStatus"),relay=status.optString("tunnelStatus");
        if(!(server.equals("error")||server.equals("offline")||server.equals("online")&&!relay.equals("connected")))return "";
        String value=HostProtocol.safeLog(status.optString("message")).trim();
        return value.substring(0,Math.min(500,value.length()));
    }
}
