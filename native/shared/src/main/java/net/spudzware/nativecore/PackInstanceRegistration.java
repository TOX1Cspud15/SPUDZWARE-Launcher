package net.spudzware.nativecore;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import java.io.*;

/** Synchronous local registration. No network, ownership request or runtime preflight happens first. */
public final class PackInstanceRegistration {
    private PackInstanceRegistration() {}
    public static JSONObject register(NativeInstances store,JSONObject plan,int ramMb)throws Exception {
        if(!plan.optBoolean("pack"))throw new IOException("Not a reviewed modpack plan.");JSONObject req=plan.getJSONObject("packRequirements"),item=plan.getJSONArray("files").getJSONObject(0);
        String project=ContentPolicy.id(item.getString("projectId"));ContentPolicy.minecraftId(req.getString("minecraftVersion"));ContentPolicy.id(req.getString("loader"));
        if(!item.optBoolean("pack")||!item.optString("sha512").matches("[a-f0-9]{128}"))throw new IOException("Reviewed pack hash is missing.");
        JSONObject target=null;String resume=plan.optString("resumeInstanceId");JSONArray existing=store.read();
        if(!resume.isEmpty()){target=store.get(resume);if(!project.equals(target.optString("modpackProjectId"))||!ModpackReleasePolicy.sameRequirements(target,req))throw new IOException("Saved pack target changed. Existing instances are preserved.");}
        if(target==null&&!plan.optBoolean("createAnother"))for(int n=0;n<existing.length();n++){JSONObject candidate=existing.getJSONObject(n);if(project.equals(candidate.optString("modpackProjectId"))&&ModpackReleasePolicy.sameRequirements(candidate,req)){
            JSONObject vr=candidate.optJSONObject("vr");
            if(plan.optBoolean("quest")&&plan.has("enableVr")&&(vr!=null&&vr.optBoolean("enabled"))!=plan.optBoolean("enableVr"))continue;
            target=candidate;break;
        }}
        if(target!=null&&NativeOperations.activeInstance(target.getString("id"))&&!NativeOperations.currentInstance(target.getString("id")))throw new IOException("This instance already has an active worker.");
        if(target==null){String name=item.getString("name");target=NativeInstances.create(name.substring(0,Math.min(64,name.length())),req.getString("minecraftVersion"),ramMb).put("loader",req.getString("loader")).put("loaderVersion",req.optString("loaderVersion")).put("versionMode","MANUAL").put("loaderMode","MANUAL").put("modpackProjectId",project).put("modpackInstallState","SETTING UP").put("platform",plan.optBoolean("quest")?"quest":"android");target.put("vr",new JSONObject().put("enabled",plan.optBoolean("quest")&&plan.optBoolean("enableVr")));store.add(target);}
        String id=target.getString("id");plan.put("instanceId",id).put("resumeInstanceId",id).put("minecraftVersion",req.getString("minecraftVersion")).put("loader",req.getString("loader")).put("acceptUnknownCompatibility",true);plan.remove("createAnother");
        if(plan.optBoolean("quest")){plan.put("loaderVersion",req.optString("loaderVersion"));plan.remove("selectionFingerprint");}
        JSONObject saved=new JSONObject(plan.toString()),compact=new JSONObject(req.toString());compact.remove("index");compact.remove("files");saved.put("packRequirements",compact);
        boolean contentReady=reviewedFml(plan)&&committedPack(target,plan)!=null;
        target.put("modpackInstallPlan",saved).put("modpackInstallState","SETTING UP").put("modpackContentReady",contentReady);store.replace(id,target);if(!NativeOperations.currentInstance(id))store.select(id);NativeOperations.bind(id);return target;
    }
    static boolean reviewedFml(JSONObject plan){
        String loader=plan.optString("loader");
        return plan.optBoolean("quest")&&plan.optBoolean("enableVr")&&(loader.equals("forge")||loader.equals("neoforge"));
    }
    static JSONObject committedPack(JSONObject instance,JSONObject plan)throws JSONException {
        if(!instance.optBoolean("modpackContentReady")||instance.optString("contentRevision").isEmpty())return null;
        JSONArray mods=instance.optJSONArray("mods"),files=plan.optJSONArray("files");
        JSONObject item=files==null?null:files.optJSONObject(0);
        if(mods==null||item==null||files.length()!=1||!item.optBoolean("pack")
            ||!item.optString("sha512").matches("[a-f0-9]{128}"))return null;
        for(int n=0;n<mods.length();n++){
            JSONObject record=mods.optJSONObject(n);
            if(record!=null&&record.optBoolean("pack")&&record.optBoolean("imported")&&record.optBoolean("enabled")
                &&item.optString("projectId").equals(record.optString("projectId"))&&item.optString("versionId").equals(record.optString("versionId"))
                &&item.optString("sha512").equals(record.optString("sha512"))
                &&plan.optBoolean("includeOptionalFiles")==record.optBoolean("includeOptionalFiles")
                &&record.optJSONObject("packFiles")!=null)return record;
        }
        return null;
    }
}
