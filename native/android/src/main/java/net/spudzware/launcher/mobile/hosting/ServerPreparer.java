package net.spudzware.launcher.mobile.hosting;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Official server downloads only; never copies paid Minecraft client content. */
public final class ServerPreparer {
    public static final String MANIFEST="https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private final Context context;private final HostHttp http;private final RuntimeManager.Progress progress;
    public ServerPreparer(Context context,HostHttp http,RuntimeManager.Progress progress){this.context=context;this.http=http;this.progress=progress;}
    public JSONArray versions() throws Exception {JSONArray all=http.metadata(MANIFEST).getJSONArray("versions"),releases=new JSONArray();for(int i=0;i<all.length();i++){JSONObject v=all.getJSONObject(i);if(v.optString("type").equals("release")&&v.optString("releaseTime").compareTo("2021-11")>=0)releases.put(v.getString("id"));}return releases;}
    public File prepare(JSONObject record,File server,int port) throws Exception {
        HostRepository.validate(record);if(!record.optBoolean("eulaAccepted"))throw new IOException("Accept the Minecraft EULA before starting a server.");JSONObject settings=record.getJSONObject("settings");String version=settings.getString("minecraftVersion");progress.update("Checking Minecraft "+version+"…");
        JSONArray versions=http.metadata(MANIFEST).getJSONArray("versions");JSONObject selected=null;for(int i=0;i<versions.length();i++){JSONObject item=versions.getJSONObject(i);if(version.equals(item.getString("id"))){selected=item;break;}}
        if(selected==null||!selected.optString("type").equals("release"))throw new IOException("Choose an official stable Minecraft release.");
        JSONObject metadata=http.metadata(selected.getString("url"));int major=metadata.optJSONObject("javaVersion")==null?8:metadata.getJSONObject("javaVersion").getInt("majorVersion");
        if(major<17)throw new IOException("This Android hosting build supports Minecraft releases requiring Java 17, 21 or 25.");File runtime=new RuntimeManager(context,http,progress).ensure(major);
        JSONObject artifact;String algorithm,hash;
        if(settings.getString("software").equals("vanilla")){artifact=metadata.getJSONObject("downloads").getJSONObject("server");algorithm="SHA-1";hash=artifact.getString("sha1");}
        else {JSONObject build=http.metadata("https://fill.papermc.io/v3/projects/paper/versions/"+version+"/builds/latest");if(!"STABLE".equals(build.optString("channel"))&&!"RECOMMENDED".equals(build.optString("channel")))throw new IOException("No stable Paper build is available for this version.");artifact=build.getJSONObject("downloads").getJSONObject("server:default");algorithm="SHA-256";hash=artifact.getJSONObject("checksums").getString("sha256");}
        server.mkdirs();progress.update("Downloading "+settings.getString("software")+" server…");http.download(artifact.getString("url"),new File(server,"server.jar"),algorithm,hash,512L*1024*1024,(done,total)->progress.update("Preparing server: "+(total>0?done*100/total+"%":done/1024/1024+" MB")));
        for(String name:new String[]{"logs","backups","mods","tmp"})new File(server,name).mkdirs();
        HostFiles.atomic(new File(server,"eula.txt"),("# Accepted explicitly in SPUDZWARE server creation\neula=true\n").getBytes(StandardCharsets.UTF_8));
        java.util.Properties properties=new java.util.Properties();File config=new File(server,"server.properties");if(config.isFile())try(InputStream in=new FileInputStream(config)){properties.load(in);}
        properties.setProperty("server-ip","127.0.0.1");properties.setProperty("server-port",String.valueOf(port));properties.setProperty("online-mode","true");properties.setProperty("enable-status","true");properties.setProperty("enable-rcon","false");properties.setProperty("enable-query","false");properties.setProperty("max-players",String.valueOf(settings.getInt("maxPlayers")));properties.setProperty("view-distance",String.valueOf(settings.getInt("viewDistance")));properties.setProperty("simulation-distance",String.valueOf(settings.getInt("simulationDistance")));properties.setProperty("level-name","world");properties.setProperty("motd",record.getString("name"));properties.setProperty("network-compression-threshold","256");
        HostAccess.defaults(properties);
        ByteArrayOutputStream encoded=new ByteArrayOutputStream();properties.store(encoded,"SPUDZWARE Android Local Hosting");HostFiles.atomic(config,encoded.toByteArray());return runtime;
    }
}
