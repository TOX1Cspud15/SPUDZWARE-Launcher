package net.spudzware.nativecore;

import org.json.*;
import java.io.IOException;
import java.time.Instant;

/** Official release discovery is separate from the hash-pinned, tested mobile recipe. */
public final class QuestDiscovery {
    public static final String PROJECT="wGoQDPN5";
    private QuestDiscovery(){}
    private static boolean contains(JSONArray a,String value){for(int i=0;i<a.length();i++)if(value.equals(a.optString(i)))return true;return false;}
    public static void validateFeed(JSONArray feed)throws Exception {
        if(feed.length()==0)throw new IOException("Vivecraft release metadata is empty; retry.");
        if(feed.length()>10000)throw new IOException("Vivecraft release index exceeds limit.");
        for(int i=0;i<feed.length();i++){
            JSONObject row=feed.getJSONObject(i);
            if(!PROJECT.equals(row.optString("project_id")))throw new IOException("Vivecraft project identity mismatch.");
            ContentPolicy.id(row.getString("id"));Instant.parse(row.getString("date_published"));
            row.getJSONArray("game_versions");row.getJSONArray("loaders");row.getJSONArray("dependencies");
            if(!java.util.Arrays.asList("release","beta","alpha").contains(row.getString("version_type")))throw new IOException("Invalid Vivecraft release channel.");
            artifact(row); // An empty/unpinned release is not proof of an available binary.
        }
    }
    private static JSONObject artifact(JSONObject row)throws Exception {
        JSONArray files=row.getJSONArray("files");JSONObject selected=null;
        for(int n=0;n<files.length();n++){
            JSONObject f=files.getJSONObject(n);if(!f.getString("filename").endsWith(".jar"))continue;
            ContentPolicy.fileName(f.getString("filename"));ContentPolicy.url(f.getString("url"),true);
            if(f.getLong("size")<=0||!f.getJSONObject("hashes").optString("sha512").matches("[a-f0-9]{128}"))throw new IOException("Vivecraft artifact is not pinned.");
            if(selected==null||f.optBoolean("primary"))selected=f;
            if(f.optBoolean("primary"))break;
        }
        if(selected==null)throw new IOException("Vivecraft release has no JAR artifact.");return selected;
    }
    /** Metadata only: never downloads or promotes a desktop JAR to a Quest runtime. */
    public static JSONObject newest(String mc,String loader,JSONArray feed,boolean prereleases)throws Exception {
        JSONObject best=null;for(int i=0;i<feed.length();i++){
            JSONObject r=feed.getJSONObject(i);if(!PROJECT.equals(r.optString("project_id")))throw new IOException("Vivecraft project identity mismatch.");
            if(!contains(r.getJSONArray("game_versions"),mc)||!contains(r.getJSONArray("loaders"),loader)||!prereleases&&!r.optString("version_type").equals("release"))continue;
            if(best==null||Instant.parse(r.getString("date_published")).isAfter(Instant.parse(best.getString("date_published"))))best=r;
        }
        if(best==null)return null;
        return new JSONObject().put("projectId",PROJECT).put("releaseId",best.getString("id")).put("version",best.getString("version_number")).put("published",best.getString("date_published")).put("channel",best.getString("version_type")).put("gameVersions",best.getJSONArray("game_versions")).put("loaders",best.getJSONArray("loaders")).put("dependencies",best.getJSONArray("dependencies")).put("artifact",artifact(best));
    }
    public static JSONObject status(String mc,String loader,JSONArray feed,JSONObject mobile,boolean online,Boolean loaderAvailable,boolean bridge)throws Exception{
        ContentPolicy.minecraftId(mc);JSONObject release=newest(mc,loader,feed,false);boolean anyVersion=false;
        for(int i=0;i<feed.length();i++){JSONObject r=feed.getJSONObject(i);if("release".equals(r.optString("version_type"))&&contains(r.getJSONArray("game_versions"),mc))anyVersion=true;}
        boolean exact=mobile!=null&&mc.equals(mobile.optString("minecraftVersion"))&&loader.equals(mobile.optString("loaderType"));
        boolean verified=exact&&QuestVRCompatibilityResolver.verified(mobile),port=exact&&mobile.optBoolean("complete")&&mobile.optBoolean("integrationImplemented")&&QuestVRCompatibilityResolver.selectable(mobile),enabled=false;String state,reason,code;
        if(exact&&mobile.optString("status").equals("BROKEN")){state="QUEST SUPPORT REVOKED";code="QUEST_REVOKED";reason="This exact mobile recipe was revoked; installed data is retained.";}
        else if(verified&&bridge&&Boolean.TRUE.equals(loaderAvailable)){state="AVAILABLE / PLAYABLE ON QUEST";code="AVAILABLE";enabled=true;reason="Exact Quest recipe has recorded headset acceptance; pinned files still require validation."+(online?"":" Upstream metadata is stale/unavailable; this verified recipe is retained.");}
        else if(!online){state="OFFLINE / CANNOT VERIFY";code="METADATA_UNAVAILABLE";reason="Unable to check current Vivecraft releases — retry."+(release==null?"":" Cached Vivecraft "+release.getString("version")+" exists; metadata may be outdated.");}
        else if(Boolean.FALSE.equals(loaderAvailable)){state="WAITING FOR LOADER";code="LOADER_UNAVAILABLE";reason="Selected loader has no matching published release.";}
        else if(release==null){state=anyVersion?"VIVECRAFT LOADER UNSUPPORTED":"WAITING FOR VIVECRAFT";code=anyVersion?"VIVECRAFT_LOADER_UNSUPPORTED":"VIVECRAFT_NOT_RELEASED";reason=anyVersion?"Vivecraft exists for this Minecraft version, but declares no stable "+loader+" artifact.":"No stable Vivecraft artifact declares Minecraft "+mc+" for "+loader+".";}
        else if(!bridge){state="LAUNCHER UPDATE REQUIRED";code="LAUNCHER_UPDATE_REQUIRED";reason="Vivecraft is available; required ARM64/OpenXR bridge is absent from this APK.";}
        else if(!verified){state=port?"QUEST PORT AVAILABLE · VR UNVERIFIED":"WAITING FOR QUEST PORT / RUNTIME";code="QUEST_RUNTIME_UNVERIFIED";reason="Vivecraft "+release.getString("version")+" is available for "+loader+(port?"; pinned Quest port recipe exists, but physical VR gameplay is unverified.":"; no complete pinned Quest port/runtime recipe is available.");}
        else{state="WAITING FOR LOADER";code="LOADER_UNCHECKED";reason="Check the exact selected loader before enabling installation.";}
        String upstream=release==null?(online?(anyVersion?"Vivecraft: no stable "+loader+" artifact":"Waiting for Vivecraft for "+loader):"Unable to check Vivecraft — retry"):(online?"Vivecraft ":"Cached Vivecraft ")+release.getString("version")+" available";
        return new JSONObject().put("minecraftVersion",mc).put("loader",loader).put("status",state).put("label",state).put("reasonCode",code).put("reason",reason).put("upstreamLabel",upstream).put("upstreamRelease",release==null?JSONObject.NULL:release).put("selectable",enabled).put("upstreamVivecraftAvailable",release!=null).put("questPortAvailable",port).put("questRuntimeVerified",verified&&bridge&&Boolean.TRUE.equals(loaderAvailable)).put("metadataFresh",online).put("loaderChecked",loaderAvailable!=null).put("source","Mojang / official Vivecraft "+PROJECT+" / independent trusted Quest recipe");
    }
}
