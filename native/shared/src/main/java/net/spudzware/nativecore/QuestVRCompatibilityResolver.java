package net.spudzware.nativecore;

import org.json.*;
import java.io.IOException;

/** Quest profiles, not desktop Vivecraft matches, decide selection. Official ordering comes from Mojang. */
public final class QuestVRCompatibilityResolver {
    public static boolean selectable(JSONObject p){return p!=null&&(p.optString("status").equals("VERIFIED")||p.optString("status").equals("EXPERIMENTAL"));}
    public static boolean verified(JSONObject p){return p!=null&&p.optString("status").equals("VERIFIED")&&p.optBoolean("complete")&&p.optJSONObject("validation")!=null&&p.optJSONObject("validation").optBoolean("headsetPassed")&&!p.optJSONObject("validation").optString("evidence").isEmpty();}
    public static JSONObject latest(JSONArray official,QuestVersionManifest manifest,JSONObject retained){
        JSONObject best=verified(retained)?retained:null;
        JSONArray candidates=manifest.profiles();for(int i=0;i<candidates.length();i++){JSONObject p=candidates.optJSONObject(i);if(verified(p)&&(best==null||compare(p,best,official)>0))best=p;}
        return best;
    }
    /** Official ordering wins. Retained full recipes survive a missing/incomplete official feed. */
    public static int compare(JSONObject a,JSONObject b,JSONArray official){
        String av=a.optString("minecraftVersion"),bv=b.optString("minecraftVersion");int ai=-1,bi=-1;
        for(int i=0;i<official.length();i++){JSONObject row=official.optJSONObject(i);if(row==null)continue;String id=row.optString("id");if(id.equals(av))ai=i;if(id.equals(bv))bi=i;}
        if(ai>=0&&bi>=0&&ai!=bi)return Integer.compare(bi,ai);
        if(!av.equals(bv)){String[] aa=av.split("\\."),bb=bv.split("\\.");try{for(int i=0;i<Math.max(aa.length,bb.length);i++){int n=Integer.compare(i<aa.length?Integer.parseInt(aa[i]):0,i<bb.length?Integer.parseInt(bb[i]):0);if(n!=0)return n;}}catch(NumberFormatException ignored){return a.optString("releaseTime").compareTo(b.optString("releaseTime"));}}
        return Boolean.compare(a.optBoolean("recommendedLoader"),b.optBoolean("recommendedLoader"));
    }
    public static String label(JSONObject profile){if(profile==null)return "QUEST VR SUPPORT PENDING";switch(profile.optString("status")){case "VERIFIED":return verified(profile)?"QUEST VR READY ✓":"ACTION NEEDED";case "EXPERIMENTAL":return "QUEST VR EXPERIMENTAL";case "PENDING":return "QUEST VR SUPPORT PENDING";case "BROKEN":return "QUEST VR BROKEN";default:return "UNSUPPORTED";}}
    public static String pending(String official,JSONObject usable){return usable==null?"No verified Quest VR profile is available yet.":official.equals(usable.optString("minecraftVersion"))?"Using latest verified Quest VR version: "+official:"Quest VR support for "+official+" is pending. Keeping verified "+usable.optString("minecraftVersion")+" available.";}
    public static JSONObject select(JSONObject instance,JSONObject profile,String mode)throws Exception{
        if(!selectable(profile))throw new IOException("Quest VR support for this version is not available.");
        if(!mode.equals("MANUAL")&&!mode.equals("AUTO"))throw new IOException("Invalid version mode.");
        if(mode.equals("AUTO")&&!verified(profile))throw new IOException("Latest VR Compatible requires a verified standalone stack.");
        if(mode.equals("MANUAL")&&instance.optString("loaderMode").equals("MANUAL")&&!instance.optString("loader").equals(profile.optString("loaderType")))throw new IOException("Loader change required. Choose the loader explicitly; your current instance is preserved.");
        JSONObject out=new JSONObject(instance.toString());String version=profile.getString("minecraftVersion");
        if(!out.optString("minecraftVersion").equals(version))throw new IOException("Use a separate instance for another version; existing mods and worlds stay intact.");
        out.put("versionMode",mode).put("loaderMode",mode.equals("AUTO")?"AUTO":instance.optString("loaderMode","MANUAL")).put("loader",profile.getString("loaderType")).put("loaderVersion",profile.getString("loaderVersion"))
            .put("javaRuntime",profile.getJSONObject("javaRuntime")).put("questStack",new JSONObject(profile.toString()))
            .put("vr",(out.optJSONObject("vr")==null?new JSONObject():out.optJSONObject("vr")).put("enabled",true).put("runtime","Quest OpenXR"))
            .put("platform","quest").put("runtimeProfile",new JSONObject(profile.toString())).put("renderer",profile.getJSONObject("questRenderer"));if(verified(profile))out.put("knownGoodStack",profile);
        return out;
    }
    /** Refreshing metadata cannot silently override a manual version or replace its installed stack. */
    public static boolean mayAutoUpdate(JSONObject instance,JSONObject next){return instance!=null&&instance.optString("versionMode","MANUAL").equals("AUTO")&&!instance.optString("loaderMode","AUTO").equals("MANUAL")&&verified(next)&&instance.optString("minecraftVersion").equals(next.optString("minecraftVersion"));}
    public static void requireReviewTarget(JSONObject plan,JSONObject selected)throws Exception{
        if(plan==null||selected==null||!plan.optString("instanceId").equals(selected.optString("id"))||!plan.optString("minecraftVersion").equals(selected.optString("minecraftVersion"))||!plan.optString("loader").equals(selected.optString("loader"))||plan.has("selectionFingerprint")&&!plan.getString("selectionFingerprint").equals(net.spudzware.nativecore.runtime.SpudzwareMinecraftRuntime.selectionFingerprint(selected))||plan.has("loaderVersion")&&!plan.getString("loaderVersion").equals(selected.optString("loaderVersion")))throw new IOException("The selected instance or version changed. Review downloads again for this instance.");
    }
}
