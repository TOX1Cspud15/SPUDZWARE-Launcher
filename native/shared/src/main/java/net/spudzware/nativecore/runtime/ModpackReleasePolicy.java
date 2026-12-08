package net.spudzware.nativecore.runtime;

import org.json.*;
import java.util.*;

/** Stable releases are considered newest first; alpha/beta require an explicit opt-in. */
public final class ModpackReleasePolicy {
    private ModpackReleasePolicy() {}
    public static List<JSONObject> candidates(JSONArray versions,boolean prereleases)throws Exception {
        if(versions.length()>2000)throw new java.io.IOException("Modpack release list exceeds the review budget.");
        List<JSONObject> result=new ArrayList<>();for(int i=0;i<versions.length();i++){JSONObject v=versions.getJSONObject(i);if(prereleases||v.optString("version_type").equals("release"))result.add(v);}
        result.sort((a,b)->b.optString("date_published").compareTo(a.optString("date_published")));return result;
    }
    public static JSONObject archive(JSONObject version)throws Exception {
        JSONObject selected=null;JSONArray files=version.getJSONArray("files");for(int i=0;i<files.length();i++){JSONObject f=files.getJSONObject(i);if(f.getString("filename").endsWith(".mrpack")&&(selected==null||f.optBoolean("primary")))selected=f;}
        if(selected==null)throw new java.io.IOException("This release has no Modrinth client pack archive.");return selected;
    }
    /** The publisher's filename identifies the archive type, never its local storage path. */
    public static String questArchiveStorageName(String sha512) throws java.io.IOException {
        if (sha512==null || !sha512.matches("[a-f0-9]{128}")) throw new java.io.IOException("SHA-512 is missing.");
        return "modpack-"+sha512+".mrpack";
    }
    /** Discovery can review an untested pack; its exact recipe is validated before install. */
    public static boolean questLoader(String type){
        return "fabric".equals(type)||"forge".equals(type)||"neoforge".equals(type)||"quilt".equals(type);
    }
    public static boolean matchesReleaseRequirements(JSONObject release,JSONObject requirements) {
        return contains(release.optJSONArray("game_versions"),requirements.optString("minecraftVersion"))
            &&contains(release.optJSONArray("loaders"),requirements.optString("loader"));
    }
    private static boolean contains(JSONArray values,String expected) {
        if(values==null||expected.isEmpty())return false;
        for(int i=0;i<values.length();i++)if(expected.equals(values.optString(i)))return true;
        return false;
    }
    public static boolean sameRequirements(JSONObject instance,JSONObject requirements){return instance!=null&&instance.optString("minecraftVersion").equals(requirements.optString("minecraftVersion"))&&instance.optString("loader").equals(requirements.optString("loader"))&&instance.optString("loaderVersion").equals(requirements.optString("loaderVersion"));}
}
