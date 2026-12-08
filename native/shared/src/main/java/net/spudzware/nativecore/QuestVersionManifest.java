package net.spudzware.nativecore;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Central per-version AND per-loader Quest recipes. A loader label never certifies a game. */
public final class QuestVersionManifest {
    private final LinkedHashMap<String,JSONObject> profiles=new LinkedHashMap<>();
    public final String revision;
    public static QuestVersionManifest load(Context context)throws Exception{
        // The 85-profile Quest catalogue is 7.4 MB. Keep the phone's 4 MB limit.
        int limit="net.spudzware.launcher.quest".equals(context.getPackageName())?8*1024*1024:4*1024*1024;
        try(InputStream in=context.getAssets().open("quest-vr-profiles.json")){
            ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;
            while((n=in.read(b))!=-1){if(out.size()+n>limit)throw new IOException("Quest manifest too large.");out.write(b,0,n);}
            return new QuestVersionManifest(new JSONObject(out.toString(StandardCharsets.UTF_8.name())));
        }
    }
    public static QuestVersionManifest current(Context context)throws Exception{QuestVersionManifest bundled=load(context);net.spudzware.nativecore.runtime.RuntimeManifest runtime=net.spudzware.nativecore.runtime.RuntimeManifest.load(context);JSONObject saved=net.spudzware.nativecore.runtime.RuntimeCatalogUpdates.saved(context,runtime,bundled);QuestVersionManifest base=saved==null?bundled:new QuestVersionManifest(saved.getJSONObject("questProfiles"));return net.spudzware.nativecore.runtime.QuestPublicProfileResolver.overlay(context,base,runtime);}
    public QuestVersionManifest(JSONObject data)throws Exception{
        int schema=data.getInt("schemaVersion");if(schema!=1&&schema!=2)throw new IOException("Unsupported Quest manifest.");revision=data.getString("revision");JSONArray rows=data.getJSONArray("profiles");if(rows.length()>512)throw new IOException("Too many Quest profiles.");
        for(int i=0;i<rows.length();i++){JSONObject p=rows.getJSONObject(i);String mc=ContentPolicy.minecraftId(p.getString("minecraftVersion")),loader=p.getString("loaderType");if(!Arrays.asList(ContentPolicy.LOADERS).contains(loader)||profiles.containsKey(key(mc,loader))||!Arrays.asList("VERIFIED","EXPERIMENTAL","PENDING","BROKEN","UNSUPPORTED").contains(p.getString("status"))||!p.getString("architecture").equals("arm64-v8a")||!p.getString("xrRuntime").equals("Quest OpenXR"))throw new IOException("Invalid Quest profile.");
            p.getJSONObject("javaRuntime");p.getJSONObject("questRenderer");p.getJSONObject("questVivecraft");p.getJSONArray("nativeLibraries");p.getJSONArray("requiredMods");p.getJSONArray("recommendedMods");
            if(p.optString("status").equals("VERIFIED")&&!QuestVRCompatibilityResolver.verified(p))throw new IOException("Unvalidated profile cannot be VERIFIED.");profiles.put(key(mc,loader),copy(p));}
    }
    private static String key(String mc,String loader){return mc+"/"+loader;}
    private static JSONObject copy(JSONObject p){try{return p==null?null:new JSONObject(p.toString());}catch(Exception e){throw new IllegalStateException(e);}}
    public JSONObject profile(String minecraft,String loader){return copy(profiles.get(key(minecraft,loader)));}
    /** Recommended recipe, never an implicit mutation of an instance's chosen loader. */
    private static int priority(JSONObject p){return QuestVRCompatibilityResolver.verified(p)?3:QuestVRCompatibilityResolver.selectable(p)?2:p.optString("status").equals("PENDING")?1:0;}
    public JSONObject profile(String minecraft){JSONObject best=null;for(JSONObject p:profiles.values())if(minecraft.equals(p.optString("minecraftVersion"))){if(best==null||priority(p)>priority(best)||priority(p)==priority(best)&&p.optBoolean("recommendedLoader")&&!best.optBoolean("recommendedLoader"))best=p;}return copy(best);}
    public JSONArray profiles(){JSONArray out=new JSONArray();for(JSONObject p:profiles.values())out.put(copy(p));return out;}
    public JSONArray loaders(String minecraft)throws Exception{
        JSONArray out=new JSONArray();JSONObject recommended=profile(minecraft);JSONArray declared=recommended==null?null:recommended.optJSONArray("loaders");
        LinkedHashSet<String> order=new LinkedHashSet<>();if(recommended!=null)order.add(recommended.optString("loaderType"));order.addAll(Arrays.asList(ContentPolicy.LOADERS));
        for(String type:order){JSONObject p=profile(minecraft,type),annotation=null;if(declared!=null)for(int i=0;i<declared.length();i++){JSONObject row=declared.optJSONObject(i);if(row!=null&&type.equals(row.optString("type")))annotation=row;}
            boolean selectable=QuestVRCompatibilityResolver.selectable(p),recommendedLoader=selectable&&recommended!=null&&type.equals(recommended.optString("loaderType"));
            out.put(new JSONObject().put("type",type).put("version",p==null?"":p.optString("loaderVersion")).put("resolverImplemented",true).put("status",p==null?"PENDING":p.optString("status")).put("recommended",recommendedLoader).put("selectable",selectable).put("label",p==null?"PENDING":QuestVRCompatibilityResolver.label(p)).put("reason",p==null?missingReason(minecraft,type):QuestVRCompatibilityResolver.verified(p)?"User-confirmed playable Quest3S VR for this exact Minecraft, loader and runtime.":"Compatible runtime components assembled; this loader combination has not been tested in the headset."));
        }return out;
    }
    public static String missingReason(String mc,String loader){
        if(loader.equals("vanilla"))return "Vanilla VR uses an explicit internal Fabric bootstrap when a compatible Android OpenXR Vivecraft component exists. No complete component recipe is resolved for "+mc;
        if(loader.equals("forge")||loader.equals("neoforge"))return "No complete reviewed Android OpenXR Vivecraft and "+loader+" dependency recipe is available for Minecraft "+mc+". Loader availability alone does not establish VR compatibility.";
        return "No complete pinned mobile OpenXR VR component/native ABI recipe for Minecraft "+mc+" with "+loader+"; desktop Vivecraft is not a standalone Quest component";
    }
    public JSONArray loaders(String minecraft,JSONArray upstream)throws Exception{
        JSONArray out=loaders(minecraft);for(int i=0;i<out.length();i++){JSONObject row=out.getJSONObject(i);for(int j=0;j<upstream.length();j++){JSONObject u=upstream.getJSONObject(j);if(!u.optString("type").equals(row.optString("type")))continue;if(u.has("vrReason")&&!row.optBoolean("selectable"))row.put("reason",u.optString("vrReason"));row.put("upstreamAvailable",u.optBoolean("upstreamAvailable")).put("upstreamVersions",u.optJSONArray("versions")).put("mobileStatus",u.optString("status"));if(u.optString("status").equals("UPSTREAM UNAVAILABLE")||u.optString("status").equals("NOT AVAILABLE")){row.put("selectable",false).put("status","UPSTREAM UNAVAILABLE").put("reason",u.optString("reason"));}else if(!row.optBoolean("selectable")&&u.optString("status").equals("PENDING"))row.put("reason",u.optString("reason")+"; "+row.optString("reason"));}}
        return out;
    }
    public JSONObject newestExperimental(JSONArray official){for(int i=0;i<official.length();i++){JSONObject row=official.optJSONObject(i),p=row==null?null:profile(row.optString("id"));if(p!=null&&p.optString("status").equals("EXPERIMENTAL")&&QuestVRCompatibilityResolver.selectable(p))return p;}for(JSONObject p:profiles.values())if(p.optString("status").equals("EXPERIMENTAL")&&QuestVRCompatibilityResolver.selectable(p))return copy(p);return null;}
    /** Supported candidates first; the newest official release and all other releases stay visible. */
    public JSONArray choices(JSONArray official)throws Exception{
        LinkedHashSet<String> names=new LinkedHashSet<>();for(JSONObject p:profiles.values())if(QuestVRCompatibilityResolver.verified(p))names.add(p.optString("minecraftVersion"));
        for(JSONObject p:profiles.values())if(QuestVRCompatibilityResolver.selectable(p))names.add(p.optString("minecraftVersion"));
        for(int i=0;i<official.length();i++){JSONObject row=official.optJSONObject(i);if(row!=null)names.add(row.getString("id"));}
        for(JSONObject p:profiles.values())names.add(p.optString("minecraftVersion"));
        JSONArray out=new JSONArray();String latest=official.length()==0?"":official.getJSONObject(0).getString("id");
        for(String mc:names){JSONObject p=profile(mc);String type="release";for(int i=0;i<official.length();i++)if(mc.equals(official.getJSONObject(i).optString("id"))){type=official.getJSONObject(i).optString("type","release");break;}out.put(new JSONObject().put("minecraftVersion",mc).put("type",type).put("status",p==null?"PENDING":p.getString("status")).put("label",QuestVRCompatibilityResolver.label(p)).put("reason",p==null?missingReason(mc,"fabric"):QuestVRCompatibilityResolver.verified(p)?"User-confirmed playable Quest3S VR for the exact recommended loader and runtime":"Complete standalone recipe; this combination still needs headset testing").put("selectable",QuestVRCompatibilityResolver.selectable(p)).put("latestOfficial",mc.equals(latest)));}return out;
    }
}
