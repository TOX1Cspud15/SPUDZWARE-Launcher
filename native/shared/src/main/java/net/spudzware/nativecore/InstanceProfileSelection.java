package net.spudzware.nativecore;

import org.json.*;
import java.io.IOException;
import java.util.Arrays;

/** Retargeting uses another UUID when needed: old mods/configs/worlds never migrate implicitly. */
public final class InstanceProfileSelection {
    public static JSONObject target(JSONObject old,String version,String loader)throws Exception{
        ContentPolicy.minecraftId(version);if(!Arrays.asList(ContentPolicy.LOADERS).contains(loader))throw new IOException("Unsupported loader.");
        if(old!=null&&version.equals(old.optString("minecraftVersion"))&&loader.equals(old.optString("loader")))return new JSONObject(old.toString());
        String name=old==null?"My Minecraft instance":old.optString("name")+" · "+version+" "+loader;
        JSONObject out=NativeInstances.create(name.substring(0,Math.min(64,name.length())),version,old==null?1536:old.optInt("ramMb",1536));
        out.put("loader",loader).put("loaderMode","MANUAL").put("versionMode","MANUAL");
        if(old!=null){out.put("performanceProfile",old.optString("performanceProfile","Automatic"));JSONObject vr=old.optJSONObject("vr");if(vr!=null)out.put("vr",new JSONObject(vr.toString()));}
        return out;
    }
    public static JSONObject quest(JSONObject old,JSONObject profile,String versionMode,String loaderMode)throws Exception{
        if(profile==null||!loaderMode.equals("MANUAL")&&!loaderMode.equals("AUTO"))throw new IOException("Choose a valid Quest recipe and loader mode.");
        JSONObject target=target(old,profile.getString("minecraftVersion"),profile.getString("loaderType"));if(old==null)target.put("ramMb",net.spudzware.nativecore.runtime.QuestMemoryLimit.DEFAULT_MB);else if(old.optJSONObject("questLaunchOptions")!=null)target.put("questLaunchOptions",new JSONObject(old.getJSONObject("questLaunchOptions").toString()));target.put("loaderMode",loaderMode);
        JSONObject out=QuestVRCompatibilityResolver.select(target,profile,versionMode);out.put("loaderMode",loaderMode);return out;
    }
}
