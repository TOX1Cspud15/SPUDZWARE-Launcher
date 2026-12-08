package net.spudzware.nativecore.runtime;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** Publisher metadata establishes eligibility. Only exact reviewed artifact pins establish Quest compatibility. */
public final class QuestModCompatibility {
    private final JSONObject manifest;
    public QuestModCompatibility(JSONObject value)throws Exception{if(value.optInt("schemaVersion")!=1)throw new IOException("Unsupported Quest mod compatibility manifest");manifest=new JSONObject(value.toString());}
    public static QuestModCompatibility load(Context context)throws Exception{
        try(InputStream in=context.getAssets().open("quest-mod-compatibility.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(out.size()+n>1024*1024)throw new IOException("Quest mod policy too large");out.write(buffer,0,n);}return new QuestModCompatibility(new JSONObject(out.toString(StandardCharsets.UTF_8.name())));}
    }
    private static boolean contains(JSONArray rows,String value){if(rows==null)return false;for(int i=0;i<rows.length();i++)if(value.equals(rows.optString(i)))return true;return false;}
    private boolean reviewedScope(JSONObject instance,JSONObject review){return review.optString("verification").equals("DEVICE_TESTED")&&review.optString("abi").equals("arm64-v8a")&&review.optString("platform").equals("quest")&&review.optString("renderer").equals("MobileGlues/OpenXR")&&review.optInt("bridgeVersionCode") == manifest.optInt("bridgeVersionCode",-1)&&instance.optString("minecraftVersion").equals(review.optString("minecraftVersion"))&&instance.optString("loader").equals(review.optString("loader"))&&instance.optString("loaderVersion").equals(review.optString("loaderVersion"));}
    /** Old pinned recipes are candidates, not device reviews. Apply the same exact-artifact gate before downloading. */
    public JSONArray reviewedRecommendations(JSONObject instance,JSONArray artifacts)throws Exception{
        JSONArray allowed=new JSONArray(),reviews=manifest.getJSONArray("reviewedReleases");if(artifacts==null)return allowed;
        for(int i=0;i<artifacts.length();i++){
            JSONObject artifact=artifacts.getJSONObject(i);if(rejection(instance,artifact)!=null)continue;
            String pin=artifact.optString("checksum");if(!pin.matches("[a-f0-9]{128}"))continue;
            for(int n=0;n<reviews.length();n++){JSONObject review=reviews.getJSONObject(n);if(reviewedScope(instance,review)&&review.optString("releaseChannel").equals("release")&&pin.equals(review.optString("sha512"))){allowed.put(new JSONObject(artifact.toString()));break;}}
        }return allowed;
    }
    private boolean approved(JSONObject instance,JSONObject version)throws Exception{
        if(!version.optString("version_type").equals("release")||!contains(version.optJSONArray("game_versions"),instance.optString("minecraftVersion"))||!contains(version.optJSONArray("loaders"),instance.optString("loader")))return false;
        if(rejection(instance,version)!=null)return false;
        JSONArray reviews=manifest.getJSONArray("reviewedReleases"),files=version.getJSONArray("files");
        for(int i=0;i<reviews.length();i++){JSONObject review=reviews.getJSONObject(i);if(!review.optString("verification").equals("DEVICE_TESTED")||!review.optString("abi").equals("arm64-v8a")||!review.optString("platform").equals("quest")||!review.optString("renderer").equals("MobileGlues/OpenXR")||review.optInt("bridgeVersionCode")!=manifest.optInt("bridgeVersionCode",-1))continue;
            if(!instance.optString("minecraftVersion").equals(review.optString("minecraftVersion"))||!instance.optString("loader").equals(review.optString("loader"))||!instance.optString("loaderVersion").equals(review.optString("loaderVersion"))||!version.optString("project_id").equals(review.optString("projectId"))||!version.optString("id").equals(review.optString("versionId")))continue;
            for(int n=0;n<files.length();n++){JSONObject file=files.getJSONObject(n);if((file.optBoolean("primary")||files.length()==1)&&review.optString("sha512").matches("[a-f0-9]{128}")&&review.getString("sha512").equals(file.getJSONObject("hashes").optString("sha512")))return true;}
        }return false;
    }
    public JSONObject newest(JSONObject instance,JSONArray candidates)throws Exception{
        JSONObject best=null;Instant published=null;
        for(int i=0;i<candidates.length();i++){JSONObject candidate=candidates.getJSONObject(i);if(!approved(instance,candidate))continue;Instant date;try{date=Instant.parse(candidate.getString("date_published"));}catch(Exception malformed){continue;}
            if(best==null||date.isAfter(published)||date.equals(published)&&candidate.getString("id").compareTo(best.getString("id"))>0){best=candidate;published=date;}}
        if(best==null){for(int i=0;i<candidates.length();i++){JSONObject blocked=rejection(instance,candidates.getJSONObject(i));if(blocked!=null)throw new IOException(blockMessage(blocked));}throw new IOException("NO VERIFIED QUEST RELEASE: no stable artifact has reviewed compatibility for Minecraft "+instance.optString("minecraftVersion")+" / "+instance.optString("loader")+" "+instance.optString("loaderVersion")+" / ARM64 MobileGlues/OpenXR. Desktop/Fabric metadata alone is insufficient. No files changed.");}return best;
    }
    /** Manual installation permits matching Java mods; it does not create a device review. */
    public JSONObject installCandidate(JSONObject instance,JSONArray candidates,boolean pinnedDependency)throws Exception{
        JSONObject best=null;Instant published=null;String reason="No release matches this Minecraft version and loader.";
        for(int i=0;i<candidates.length();i++){
            JSONObject candidate=candidates.getJSONObject(i);String loader=instance.optString("loader");
            if(!contains(candidate.optJSONArray("game_versions"),instance.optString("minecraftVersion"))||!(contains(candidate.optJSONArray("loaders"),loader)||loader.equals("quilt")&&contains(candidate.optJSONArray("loaders"),"fabric")))continue;
            if(!pinnedDependency&&!candidate.optString("version_type").equals("release"))continue;
            JSONObject blocked=rejection(instance,candidate);if(blocked!=null){reason=blockMessage(blocked);continue;}
            String project=candidate.optString("project_id");
            if(java.util.Arrays.asList("AANobbMI","YL57xq9U","wGoQDPN5").contains(project)&&!approved(instance,candidate)){
                reason="This graphics/VR replacement needs an exact reviewed Quest port. Keep the launcher’s supplied OpenXR graphics components; ordinary Java mods can be installed separately.";continue;
            }
            Instant date;try{date=Instant.parse(candidate.getString("date_published"));}catch(Exception invalid){continue;}
            if(best==null||date.isAfter(published)||date.equals(published)&&candidate.optString("id").compareTo(best.optString("id"))>0){best=candidate;published=date;}
        }
        if(best==null)throw new IOException(reason+" No files changed.");return best;
    }
    public String installationStatus(JSONObject instance,JSONObject version)throws Exception{return approved(instance,version)?"REVIEWED EXACT ARTIFACT":"UNVERIFIED · game/loader match; Quest gameplay not tested";}
    /** Negative reviews apply to every activation path, including retained files and manual imports. */
    public JSONObject rejection(JSONObject instance,JSONObject record)throws Exception{
        JSONArray rules=manifest.optJSONArray("blockedReleases");if(rules==null)return null;
        for(int i=0;i<rules.length();i++){
            JSONObject rule=rules.getJSONObject(i);
            if(!contains(rule.optJSONArray("minecraftVersions"),instance.optString("minecraftVersion"))||!contains(rule.optJSONArray("loaders"),instance.optString("loader")))continue;
            boolean identity=contains(rule.optJSONArray("projectIds"),record.optString("projectId",record.optString("project_id")))||contains(rule.optJSONArray("modIds"),record.optString("modId"));
            boolean version=contains(rule.optJSONArray("versionIds"),record.optString("versionId",record.optString("id")))||contains(rule.optJSONArray("versions"),record.optString("version",record.optString("version_number")));
            boolean pinned=rule.optString("upstreamSha512").matches("[a-f0-9]{128}")&&rule.optString("upstreamSha512").equals(record.optString("sha512",record.optString("checksum")));
            if(identity&&version||pinned||contains(rule.optJSONArray("upstreamChecksums"),record.optString("checksum",record.optString("sha512"))))return new JSONObject(rule.toString());
        }return null;
    }
    public JSONObject inspect(JSONObject instance,File file,JSONObject record)throws Exception{
        JSONObject blocked=rejection(instance,record);if(blocked!=null)return blocked;
        JSONArray facts=ModDependencyGraph.describe(java.util.Collections.singletonList(file),instance.optString("loader"));
        for(int i=0;i<facts.length();i++){
            JSONObject fact=facts.getJSONObject(i),identity=new JSONObject(record.toString()).put("modId",fact.optString("id")).put("version",fact.optString("version"));
            blocked=rejection(instance,identity);if(blocked!=null)return blocked;
        }return null;
    }
    public void requireAllowed(JSONObject instance,JSONObject record,File file)throws Exception{
        JSONObject blocked=file==null?rejection(instance,record):inspect(instance,file,record);
        if(blocked!=null)throw new IOException(blockMessage(blocked));
    }
    public static String blockMessage(JSONObject rule){return "INCOMPATIBLE QUEST MOD ["+rule.optString("id")+"]: "+rule.optString("reason")+" Enable, Restore and Repair cannot reactivate it. The original file/history can be retained; a replacement needs a reviewed Quest compatibility change.";}
    public JSONObject annotate(JSONObject instance,JSONObject row,File file)throws Exception{
        JSONObject rule=rejection(instance,row);
        if(row.optBoolean("blocked"))row.put("compatibility","UNKNOWN · current Quest gameplay unverified");
        for(String key:new String[]{"blocked","compatibilityRule","compatibilityReason","compatibilityEvidence"})row.remove(key);
        if(rule==null&&file!=null&&file.isFile())try{rule=inspect(instance,file,row);}catch(Exception unreadable){if(Thread.currentThread().isInterrupted())throw unreadable;row.put("metadataError","Cannot inspect mod: "+unreadable.getMessage());}
        if(rule!=null)row.put("blocked",true).put("compatibilityRule",rule.getString("id")).put("compatibilityReason",rule.getString("reason")).put("compatibilityEvidence",rule.optJSONArray("evidence")).put("compatibility","INCOMPATIBLE · "+rule.getString("reason"));
        return row;
    }
    public JSONObject baseline(JSONObject instance,boolean enabled)throws Exception{
        return new JSONObject().put("requested",enabled).put("platform","quest").put("minecraftVersion",instance.optString("minecraftVersion")).put("loader",instance.optString("loader")).put("loaderVersion",instance.optString("loaderVersion")).put("selected",new JSONArray()).put("installedCount",0)
            .put("status",enabled?"No verified compatible performance mods available yet":"Performance mods opted out").put("exclusions",new JSONArray(manifest.getJSONArray("evaluations").toString())).put("reviewedAt",manifest.optString("reviewedAt")).put("deviceTested",false);
    }
}
