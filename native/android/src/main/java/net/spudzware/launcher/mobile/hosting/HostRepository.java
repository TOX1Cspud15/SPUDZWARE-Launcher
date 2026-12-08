package net.spudzware.launcher.mobile.hosting;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Server metadata/config are public data; session and agent tokens never enter these files. */
public final class HostRepository {
    public final File root;private final ServiceAccount account;
    public HostRepository(Context context,ServiceAccount account){root=new File(context.getFilesDir(),"local-servers");root.mkdirs();this.account=account;}
    public File directory(String id) throws IOException {return HostFiles.child(root,HostProtocol.id(id));}
    public synchronized JSONObject read(String id) throws Exception {File file=new File(directory(id),"spudzware-server.json");if(!file.isFile()||file.length()>131072)throw new IOException("Server configuration is unavailable.");return new JSONObject(new String(java.nio.file.Files.readAllBytes(file.toPath()),StandardCharsets.UTF_8));}
    public synchronized void save(JSONObject record) throws Exception {validate(record);HostFiles.atomic(new File(directory(record.getString("id")),"spudzware-server.json"),record.toString(2).getBytes(StandardCharsets.UTF_8));}
    public synchronized JSONArray list() throws Exception {JSONArray all=new JSONArray();File[] folders=root.listFiles();if(folders!=null)for(File folder:folders){try{all.put(read(folder.getName()));}catch(Exception ignored){}}return all;}
    public JSONObject create(String name,String subdomain,String version,String software,int ram,int players,int view,int simulation,boolean eula) throws Exception {
        if(!eula)throw new IOException("Read and accept the Minecraft EULA before creating a server.");
        if(name.trim().isEmpty()||name.length()>48||name.chars().anyMatch(Character::isISOControl))throw new IOException("Enter a server name of up to 48 characters.");HostProtocol.hostname(subdomain+".spudzware.net");
        JSONObject settings=settings(version,software,ram,players,view,simulation);
        JSONObject response=account.request("/api/launcher/local-host/servers","POST",new JSONObject().put("name",name.trim()).put("subdomain",subdomain).put("settings",settings));
        if(response.has("ok")&&!response.optBoolean("ok"))throw new IOException("ServerPC did not create the route.");JSONObject server=response.getJSONObject("server");validate(server);
        JSONObject accepted=server.getJSONObject("settings");if(!version.equals(accepted.getString("minecraftVersion"))||!software.equals(accepted.getString("software")))throw new IOException("ServerPC returned different server software; refresh before retrying.");
        server.put("eulaAccepted",true).put("accountId",account.account().getString("id")).put("platform","android");save(server);return server;
    }
    public JSONObject agent(String id) throws Exception {
        JSONObject saved=read(id);JSONObject identity=account.account();if(identity==null||!identity.getString("id").equals(saved.getString("accountId")))throw new IOException("This server belongs to a different SPUDZWARE account.");
        JSONObject response=account.request("/api/launcher/local-host/servers/"+HostProtocol.id(id)+"/agent-token","POST",new JSONObject().put("deviceId",account.deviceId()).put("deviceName","Android SPUDZWARE"));
        HostHttp.credential(response.getString("token"));HostProtocol.tunnel(response.getString("websocketUrl"),response.getInt("protocolVersion"));JSONObject remote=response.getJSONObject("server");validate(remote);
        if(!id.equals(remote.getString("id"))||!saved.getString("hostname").equals(remote.getString("hostname")))throw new IOException("ServerPC route identity changed; refresh before hosting.");return response;
    }
    public void update(String id,JSONObject settings) throws Exception {
        validateSettings(settings);JSONObject old=read(id);JSONObject response=account.request("/api/launcher/local-host/servers/"+HostProtocol.id(id),"PATCH",new JSONObject().put("name",old.getString("name")).put("subdomain",old.getString("subdomain")).put("settings",settings));JSONObject server=response.getJSONObject("server");validate(server);if(!id.equals(server.getString("id")))throw new IOException("Server identity mismatch.");server.put("eulaAccepted",old.optBoolean("eulaAccepted")).put("accountId",old.getString("accountId"));save(server);
    }
    public void delete(String id) throws Exception {JSONObject response=account.request("/api/launcher/local-host/servers/"+HostProtocol.id(id),"DELETE",null);if(!response.optBoolean("ok"))throw new IOException("ServerPC did not confirm deletion.");HostFiles.deleteTree(directory(id));}
    public static JSONObject settings(String version,String software,int ram,int players,int view,int simulation) throws Exception {
        JSONObject value=new JSONObject().put("minecraftVersion",version).put("software",software).put("ramMb",ram).put("maxPlayers",players).put("viewDistance",view).put("simulationDistance",simulation).put("preferredLocalPort",25565).put("javaArgs","");validateSettings(value);return value;
    }
    public static void validateSettings(JSONObject s) throws Exception {
        if(!s.getString("minecraftVersion").matches("[A-Za-z0-9._-]{1,40}")||!(s.getString("software").equals("vanilla")||s.getString("software").equals("paper")))throw new IOException("This development host supports Vanilla and experimental Paper only.");
        int ram=s.getInt("ramMb"),players=s.getInt("maxPlayers"),view=s.getInt("viewDistance"),simulation=s.getInt("simulationDistance"),port=s.getInt("preferredLocalPort");
        if(ram<512||ram>4096||players<1||players>50||view<2||view>12||simulation<2||simulation>12||port<1024||port>65535||!s.optString("javaArgs").trim().isEmpty())throw new IOException("Invalid or unsafe Android server settings.");
    }
    public static void validate(JSONObject value) throws Exception {HostProtocol.id(value.getString("id"));HostProtocol.hostname(value.getString("hostname"));if(!value.getString("hostname").equals(value.getString("subdomain")+".spudzware.net"))throw new IOException("Server hostname mismatch.");validateSettings(value.getJSONObject("settings"));}
}
