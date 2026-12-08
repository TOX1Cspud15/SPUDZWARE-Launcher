package net.spudzware.nativecore.runtime.loader;
import org.json.*;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import java.io.*;
import java.util.*;

public class ForgeResolver implements LoaderResolver {
    public String type(){return "forge";}
    public JSONArray versions(String mc,LoaderMetadata metadata)throws Exception{
        JSONObject all=(JSONObject)metadata.json("https://files.minecraftforge.net/net/minecraftforge/forge/maven-metadata.json");
        JSONArray rows=all.optJSONArray(mc);ArrayList<String> names=new ArrayList<>();
        if(rows!=null)for(int i=0;i<rows.length();i++){String v=rows.getString(i),prefix=mc+"-";if(v.startsWith(prefix))names.add(v.substring(prefix.length()));}
        return LoaderMetadata.ordered(names);
    }
    protected String coordinate(String mc,String version){return "net.minecraftforge:forge:"+mc+"-"+version+":installer";}
    protected String repository(String mc){return "https://maven.minecraftforge.net/";}
    public ResolvedLoader resolve(String mc,String requested,LoaderMetadata metadata)throws Exception{
        if(requested!=null&&requested.startsWith(mc+"-"))requested=requested.substring(mc.length()+1);
        String version=LoaderMetadata.choose(versions(mc,metadata),requested);
        JSONObject artifact=LoaderLibraries.pin(repository(mc)+LoaderLibraries.path(coordinate(mc,version)),metadata);
        File archive=metadata.files.fetch(artifact,metadata.deadline);
        JSONObject installer=LoaderInstaller.json(archive,"install_profile.json");
        JSONObject launch=installer.optJSONObject("versionInfo");
        if(launch==null)launch=LoaderInstaller.json(archive,"version.json");
        if(!mc.equals(launch.optString("inheritsFrom",installer.optString("minecraft"))))throw new IOException(type()+" installer targets another Minecraft version");
        launch.getString("mainClass");launch.getJSONArray("libraries");
        return new ResolvedLoader(type(),version,launch,installer,archive);
    }
}
