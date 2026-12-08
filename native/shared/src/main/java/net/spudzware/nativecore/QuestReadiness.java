package net.spudzware.nativecore;

import org.json.*;
import java.util.*;

/** One truthful Home status; detailed component state stays on the Details page. */
public final class QuestReadiness {
    public static String overall(boolean busy,boolean offline,boolean service,boolean account,boolean instance,boolean files,boolean java,boolean loader,boolean renderer,boolean vr,boolean mods){
        if(busy)return "SETTING UP…";if(offline)return "OFFLINE";
        return service&&account&&instance&&files&&java&&loader&&renderer&&vr&&mods?"EVERYTHING READY ✓":"ACTION NEEDED";
    }
    public static int modCount(JSONObject instance){int count=0;JSONArray mods=instance==null?null:instance.optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++){JSONObject m=mods.optJSONObject(i);if(m!=null&&!m.optBoolean("pack"))count++;}return count;}
    public static boolean matches(JSONObject instance){JSONObject p=instance==null?null:instance.optJSONObject("questStack");return p!=null&&p.optString("minecraftVersion").equals(instance.optString("minecraftVersion"))&&p.optString("loaderType").equals(instance.optString("loader"));}
    public static String vrLabel(JSONObject instance){JSONObject p=instance==null?null:instance.optJSONObject("questStack");return p!=null&&!matches(instance)?"LOADER CHANGE REQUIRED":QuestVRCompatibilityResolver.label(p);}
    public static String selection(JSONObject instance){return instance==null?"No instance selected":instance.optString("name")+" · Minecraft "+instance.optString("minecraftVersion")+" · "+instance.optString("loader")+" · "+modCount(instance)+" Mods";}
}
