package net.spudzware.nativecore.runtime.loader;
import org.json.*;
import java.io.IOException;
import java.util.*;

public class FabricResolver implements LoaderResolver {
    public String type(){return "fabric";}
    protected String api(){return "https://meta.fabricmc.net/v2/versions/loader/";}
    public JSONArray versions(String mc,LoaderMetadata metadata)throws Exception{
        JSONArray rows=(JSONArray)metadata.json(api()+LoaderRegistry.minecraft(mc));
        if(rows.length()>4000)throw new IOException("Loader version count exceeds budget");
        ArrayList<String> names=new ArrayList<>();Map<String,Boolean> stable=new HashMap<>();Map<String,Integer> java=new HashMap<>();
        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i),l=row.getJSONObject("loader");String v=LoaderMetadata.version(l.getString("version"));names.add(v);stable.put(v,l.optBoolean("stable",LoaderMetadata.stable(v)));JSONObject launcher=row.optJSONObject("launcherMeta");if(launcher!=null&&launcher.has("min_java_version")){int minimum=launcher.getInt("min_java_version");if(minimum<8||minimum>99)throw new IOException("Invalid published loader Java requirement");java.put(v,minimum);}}
        JSONArray result=LoaderMetadata.ordered(names);for(int i=0;i<result.length();i++){JSONObject r=result.getJSONObject(i);String v=r.getString("version");r.put("stable",stable.get(v));if(java.containsKey(v))r.put("minimumJava",java.get(v));}return result;
    }
    public ResolvedLoader resolve(String mc,String requested,LoaderMetadata metadata)throws Exception{
        JSONArray choices=versions(mc,metadata);String version=LoaderMetadata.choose(choices,requested);
        JSONObject launch=(JSONObject)metadata.json(api()+LoaderRegistry.minecraft(mc)+"/"+version+"/profile/json");
        if(!mc.equals(launch.optString("inheritsFrom")))throw new IOException(type()+" profile targets another Minecraft version");
        launch.getString("mainClass");launch.getJSONArray("libraries");
        // The API's launcher metadata may require newer Java even when the
        // generated inheritance profile omits javaVersion (notably old games).
        for(int i=0;i<choices.length();i++){JSONObject choice=choices.getJSONObject(i);if(version.equals(choice.getString("version"))&&choice.has("minimumJava")){JSONObject existing=launch.optJSONObject("javaVersion");int minimum=Math.max(choice.getInt("minimumJava"),existing==null?8:existing.optInt("majorVersion",8));launch.put("javaVersion",existing==null?new JSONObject().put("majorVersion",minimum):new JSONObject(existing.toString()).put("majorVersion",minimum));}}
        return new ResolvedLoader(type(),version,launch,null,null);
    }
}
