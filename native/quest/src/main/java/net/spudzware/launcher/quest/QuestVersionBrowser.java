package net.spudzware.launcher.quest;

import net.spudzware.nativecore.QuestVRCompatibilityResolver;
import org.json.*;
import java.time.Instant;
import java.util.*;

/** Discovery only. Never changes a recipe, instance, launch permission or runtime. */
final class QuestVersionBrowser {
    static final int ACTION_BASE=90000;
    private QuestVersionBrowser() {}
    static String[] filters(boolean snapshots) {
        return snapshots
            ? new String[]{"ALL","RELEASES","SNAPSHOTS","PRERELEASES","VR COMPATIBLE","INSTALLED"}
            : new String[]{"ALL","RELEASES","VR COMPATIBLE","INSTALLED"};
    }
    static boolean prerelease(String id) {
        return id.toLowerCase(Locale.ROOT).matches(".*(?:-pre[0-9-]*|-rc[0-9-]*| pre-release.*| release candidate.*)$");
    }
    /** Limit new Quest selections to 1.19+. Instance storage and official metadata remain intact. */
    static JSONArray supportedRange(JSONArray rows) throws Exception {
        Instant floor=null;
        for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);
            if(row.optString("minecraftVersion").equals("1.19")&&row.has("releaseTime"))
                floor=Instant.parse(row.getString("releaseTime"));
        }
        JSONArray out=new JSONArray();
        for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);String id=row.getString("minecraftVersion");
            if(row.optString("type").equals("old_alpha")||row.optString("type").equals("old_beta"))continue;
            java.util.regex.Matcher release=java.util.regex.Pattern.compile("^(\\d+)\\.(\\d+)(?:\\.\\d+)*$").matcher(id);
            boolean keep=false;
            if(release.matches()) {
                java.math.BigInteger major=new java.math.BigInteger(release.group(1)),minor=new java.math.BigInteger(release.group(2));
                keep=major.compareTo(java.math.BigInteger.ONE)>0
                    ||major.equals(java.math.BigInteger.ONE)&&minor.compareTo(java.math.BigInteger.valueOf(19))>=0;
            }
            if(!release.matches()&&floor!=null&&row.has("releaseTime"))
                keep=!Instant.parse(row.getString("releaseTime")).isBefore(floor);
            if(keep)out.put(new JSONObject(row.toString()));
        }
        return out;
    }
    static JSONArray ordered(JSONArray official, JSONArray choices, String latestRelease) throws Exception {
        Map<String,JSONObject> records=new HashMap<>();
        for(int i=0;i<official.length();i++) {
            JSONObject row=official.getJSONObject(i);
            Instant.parse(row.getString("releaseTime"));
            records.put(row.getString("id"),row);
        }
        List<JSONObject> rows=new ArrayList<>();
        for(int i=0;i<choices.length();i++) {
            JSONObject row=new JSONObject(choices.getJSONObject(i).toString()),meta=records.get(row.getString("minecraftVersion"));
            row.put("officialAvailable",meta!=null).put("latestOfficial",meta!=null&&latestRelease.equals(meta.getString("id")));
            if(meta!=null)row.put("type",meta.getString("type")).put("releaseTime",meta.getString("releaseTime"));
            rows.add(row);
        }
        rows.sort((a,b)->{
            int latest=Boolean.compare(b.optBoolean("latestOfficial"),a.optBoolean("latestOfficial"));
            if(latest!=0)return latest;
            int officialFirst=Boolean.compare(b.optBoolean("officialAvailable"),a.optBoolean("officialAvailable"));
            if(officialFirst!=0)return officialFirst;
            if(!a.optBoolean("officialAvailable"))return 0;
            return Instant.parse(b.optString("releaseTime")).compareTo(Instant.parse(a.optString("releaseTime")));
        });
        JSONArray result=new JSONArray();for(JSONObject row:rows)result.put(row);return result;
    }
    static JSONArray filter(JSONArray rows,String filter,boolean snapshots,Set<String> installed,String query) throws Exception {
        String search=query==null?"":query.trim().toLowerCase(Locale.ROOT);
        JSONArray result=new JSONArray();
        for(int i=0;i<rows.length();i++) {
            JSONObject row=rows.getJSONObject(i);String id=row.getString("minecraftVersion"),type=row.optString("type");
            boolean preview=type.equals("snapshot"),pre=preview&&prerelease(id),saved=installed.contains(id);
            if(preview&&!snapshots||!id.toLowerCase(Locale.ROOT).contains(search))continue;
            if(filter.equals("RELEASES")&&!type.equals("release")
                ||filter.equals("SNAPSHOTS")&&(!preview||pre)
                ||filter.equals("PRERELEASES")&&!pre
                ||filter.equals("BETA")&&!type.equals("old_beta")
                ||filter.equals("ALPHA")&&!type.equals("old_alpha")
                ||filter.equals("VR COMPATIBLE")&&!row.optBoolean("selectable")
                ||filter.equals("INSTALLED")&&!saved)continue;
            result.put(new JSONObject(row.toString()).put("installed",saved));
        }
        return result;
    }
    static JSONArray withoutVanilla(JSONArray rows)throws JSONException {
        JSONArray supported=new JSONArray();
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.getJSONObject(i);
            if(!"vanilla".equals(row.optString("type")))supported.put(row);
        }
        return supported;
    }
    static String compatibility(JSONObject profile) {
        if(QuestVRCompatibilityResolver.verified(profile))return "VR VERIFIED";
        if(profile!=null&&Arrays.asList("BROKEN","UNSUPPORTED").contains(profile.optString("status")))return "UNSUPPORTED";
        if(profile!=null&&profile.optString("status").equals("EXPERIMENTAL")&&profile.optBoolean("complete")&&profile.optBoolean("integrationImplemented"))return "INSTALLATION REQUIRED";
        return "UNTESTED";
    }
    static boolean optionalTesting(JSONObject instance,JSONObject acceptedPin,boolean developer) {
        if(!developer||instance==null||acceptedPin==null||QuestReleasePolicy.matches(instance,acceptedPin))return false;
        JSONObject recipe=instance.optJSONObject("questStack");
        return recipe!=null&&instance.optString("minecraftVersion").equals(recipe.optString("minecraftVersion"))
            &&instance.optString("loader").equals(recipe.optString("loaderType"))
            &&instance.optString("loaderVersion").equals(recipe.optString("loaderVersion"))&&recipe.optString("status").equals("EXPERIMENTAL")
            &&recipe.optBoolean("complete")&&recipe.optBoolean("integrationImplemented");
    }
    static void requireSeparateInstance(JSONObject original,JSONObject profile,boolean creating)throws java.io.IOException {
        if(!creating&&original!=null&&profile!=null&&!original.optString("minecraftVersion").equals(profile.optString("minecraftVersion")))
            throw new java.io.IOException("Use NEW INSTANCE for another Minecraft version. World save formats can be incompatible; keep this instance and back up any world before copying it.");
    }
}
