package net.spudzware.nativecore;
import net.spudzware.launcher.mobile.hosting.ServiceAccount;
import net.spudzware.launcher.mobile.hosting.HostHttp;
import org.json.*;
import java.io.IOException;

/** Read-only reuse of the existing ServerPC routes; Quest cannot host/start a server. */
public final class LauncherServices {
    public static JSONArray servers(ServiceAccount account) throws Exception {
        try(HostHttp http=new HostHttp()){return servers(account,http);}
    }
    public static JSONArray servers(ServiceAccount account,HostHttp http) throws Exception {
        JSONObject response=http.api(ProductionConfig.SERVERS_PATH,"GET",null,account.token());JSONArray source=response.getJSONArray("servers"),safe=new JSONArray();if(source.length()>50)throw new IOException("Server list exceeds limit.");
        for(int i=0;i<source.length();i++){JSONObject server=source.getJSONObject(i);String host=server.getString("hostname");if(!host.matches("[a-z0-9](?:[a-z0-9-]{0,22}[a-z0-9])?\\.spudzware\\.net"))throw new IOException("Invalid server address.");safe.put(new JSONObject().put("name",server.optString("name",host)).put("hostname",host).put("state",server.optString("state",server.optString("status","Unknown"))));}return safe;
    }
}
