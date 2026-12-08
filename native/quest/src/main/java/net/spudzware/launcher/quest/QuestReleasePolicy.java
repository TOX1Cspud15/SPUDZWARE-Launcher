package net.spudzware.launcher.quest;

import android.content.Context;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import java.io.*;
import java.util.*;

/** Local normal-Play admission for the user's repeat-playable recipe; no global version certification. */
final class QuestReleasePolicy {
    private QuestReleasePolicy() {}
    private static volatile JSONObject catalog;
    private static volatile RuntimeManifest runtime;
    private static synchronized void load(Context context)throws Exception {
        if(catalog!=null&&runtime!=null)return;
        JSONObject next;
        try(InputStream in=context.getAssets().open("quest-confirmed-play.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>1024*1024)throw new IOException("Confirmed profile catalog exceeds limit");out.write(b,0,n);}
            next=new JSONObject(out.toString("UTF-8"));
        }
        if(next.getInt("schemaVersion")!=1||next.getJSONArray("profiles").length()>32)throw new IOException("Unsupported confirmed profile catalog");
        RuntimeManifest nextRuntime=RuntimeManifest.load(context);runtime=nextRuntime;catalog=next;
    }
    static boolean matches(JSONObject instance, JSONObject pin) {
        if(instance==null||pin==null)return false;
        try {
            JSONObject recipe=instance.getJSONObject("questStack"),vr=recipe.getJSONObject("questVivecraft"),renderer=recipe.getJSONObject("questRenderer");
            if(!Arrays.asList("EXPERIMENTAL","VERIFIED").contains(recipe.optString("status"))||!recipe.optBoolean("complete")||!recipe.optBoolean("integrationImplemented"))return false;
            for(JSONObject selected:new JSONObject[]{instance,recipe})
                if(!pin.getString("minecraftVersion").equals(selected.getString("minecraftVersion"))||!pin.getString("loaderVersion").equals(selected.getString("loaderVersion")))return false;
            return pin.optString("loaderType","fabric").equals(instance.getString("loader"))&&pin.optString("loaderType","fabric").equals(recipe.getString("loaderType"))
                &&"arm64-v8a".equals(recipe.getString("architecture"))
                &&pin.getInt("javaMajor")==recipe.getJSONObject("javaRuntime").getInt("majorVersion")
                &&pin.getString("vivecraftVersion").equals(vr.getString("version"))
                &&pin.getString("vivecraftSha256").equals(vr.getString("checksum"))
                &&pin.getString("vivecraftReleaseTagRevision").equals(vr.getString("sourceRevision"))
                &&"MobileGlues".equals(renderer.getString("name"))&&"2.0.0".equals(renderer.getString("version"))
                &&pin.optString("windowSystem","GLFW").equals(renderer.getString("windowSystem"))&&pin.getString("nativeGeneration").equals(renderer.getString("nativeGeneration"));
        }catch(Exception missing){return false;}
    }
    static boolean runtimeMatches(JSONObject pin,RuntimeManifest manifest){
        try{
            if(!pin.getBoolean("userConfirmed")||pin.optString("evidence").isEmpty()||!"Quest3S".equals(pin.getString("testedDevice")))return false;
            if(!pin.getString("javaArtifactSha256").equals(manifest.java(pin.getInt("javaMajor"),"arm64-v8a").getString("checksum")))return false;
            if(pin.has("javaBridgeSha256")){
                JSONObject generation=manifest.data.getJSONObject("nativeGenerations").getJSONObject(pin.getString("nativeGeneration"));
                JSONArray assets=generation.getJSONArray("javaAssets");JSONObject overrides=generation.optJSONObject("javaAssetsByMinecraft");
                if(overrides!=null&&overrides.has(pin.getString("minecraftVersion")))assets=overrides.getJSONArray(pin.getString("minecraftVersion"));
                boolean found=false;
                for(int i=0;i<assets.length();i++){JSONObject a=assets.getJSONObject(i);if(QuestSdlJavaReceipt.bridgeAsset(a)&&(!a.has("replacesAsset")||pin.getString("minecraftVersion").equals(a.optString("minecraftVersion"))&&pin.getString("windowSystem").equals(a.optString("windowSystem")))&&pin.getString("javaBridgeSha256").equals(a.optString("checksum")))found=true;}
                if(!found||!pin.getString("graphicsProviderSha256").equals(manifest.data.getJSONObject("quest").getJSONObject("sdlShaderCompilerFix").getString("checksum")))return false;
            }
            return true;
        }catch(Exception unavailable){return false;}
    }
    static boolean accepted(JSONObject instance,JSONObject profiles,RuntimeManifest manifest){
        try{if(profiles.getInt("schemaVersion")!=1)return false;JSONArray rows=profiles.getJSONArray("profiles");
            for(int i=0;i<rows.length();i++){JSONObject pin=rows.getJSONObject(i);if(matches(instance,pin)&&runtimeMatches(pin,manifest)&&pin.getString("javaArtifactSha256").equals(instance.getJSONObject("questStack").getJSONObject("javaRuntime").getJSONObject("artifact").getString("checksum")))return true;}
        }catch(Exception unavailable){}return false;
    }
    static boolean accepted(Context context,JSONObject instance){try{load(context);return accepted(instance,catalog,runtime);}catch(Exception unavailable){return false;}}
    static boolean acceptedRecipe(Context context,JSONObject recipe){
        if(recipe==null)return false;
        try{return accepted(context,new JSONObject().put("minecraftVersion",recipe.getString("minecraftVersion")).put("loader",recipe.getString("loaderType")).put("loaderVersion",recipe.getString("loaderVersion")).put("questStack",recipe));}catch(Exception missing){return false;}
    }
    /** Adds acceptance to catalog copies, never rewrites a selected instance or an installed receipt. */
    static QuestVersionManifest annotate(Context context,QuestVersionManifest source)throws Exception{
        load(context);JSONArray rows=source.profiles(),pins=catalog.getJSONArray("profiles");
        Map<String,Integer> indexes=new HashMap<>();
        for(int i=0;i<rows.length();i++){
            JSONObject p=rows.getJSONObject(i);
            indexes.put(p.getString("minecraftVersion")+"/"+p.getString("loaderType"),i);
        }
        for(int i=0;i<pins.length();i++){
            JSONObject pin=pins.getJSONObject(i);
            Integer index=indexes.get(pin.getString("minecraftVersion")+"/"+pin.getString("loaderType"));
            JSONObject existing=index==null?null:rows.getJSONObject(index);
            if(existing!=null&&(existing.optString("status").equals("BROKEN")||acceptedRecipe(context,existing)))continue;
            JSONObject tested=new JSONObject(pin.getJSONObject("recipe").toString());
            if(!acceptedRecipe(context,tested))continue;
            // A newer untested recipe may remain selectable manually; keep the confirmed default.
            if(index==null)rows.put(tested);
            else rows.put(index,tested);
        }
        for(int i=0;i<rows.length();i++){JSONObject p=rows.getJSONObject(i);if(!acceptedRecipe(context,p))continue;
            p.put("status","VERIFIED");JSONObject validation=p.optJSONObject("validation")==null?new JSONObject():new JSONObject(p.getJSONObject("validation").toString());
            validation.put("headsetPassed",true).put("evidence",catalog.optString("revision","quest-confirmed-play")+": exact user-confirmed Quest3S combination").put("scope","Exact pinned Minecraft/Fabric/Vivecraft/runtime only; other combinations require testing");p.put("validation",validation);
        }
        return new QuestVersionManifest(new JSONObject().put("schemaVersion",2).put("revision",source.revision+"-"+catalog.optString("revision","confirmed")).put("profiles",rows));
    }
    /** Keep the same per-attempt host proof used by the successful reviewed launch. */
    static void recordPublic(Context context,LaunchSession session,JSONObject instance)throws Exception{
        if(!QuestRuntimeHost.requested(context)||!QuestRuntimeHost.normalDefault(context))return;
        if(instance.optString("minecraftVersion").equals(QuestRuntimeHost.profile(context).optString("minecraftVersion")))return;
        if(!accepted(context,instance)&&!QuestVRCompatibilityResolver.verified(instance.optJSONObject("questStack")))throw new IOException("Normal Play requires an exact confirmed Quest profile");
        QuestHostVersionAdmission.record(session,instance,true);
        session.fact("PUBLIC_PLAY_ACCEPTANCE","Exact tested recipe; preserved same-attempt host proof; no diagnostic intervention");
    }
}
