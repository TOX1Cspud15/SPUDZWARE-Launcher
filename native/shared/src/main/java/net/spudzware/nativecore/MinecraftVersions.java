package net.spudzware.nativecore;

import org.json.*;
import java.io.IOException;
import java.util.*;

/** Current official manifest shape and ordering; no compiled game-version list. */
public final class MinecraftVersions {
    public final String latestRelease,latestSnapshot;public final JSONArray all=new JSONArray(),releases=new JSONArray(),snapshots=new JSONArray(),legacy=new JSONArray();
    public MinecraftVersions(JSONObject manifest)throws Exception{
        JSONObject latest=manifest.getJSONObject("latest");latestRelease=ContentPolicy.minecraftId(latest.getString("release"));latestSnapshot=ContentPolicy.minecraftId(latest.getString("snapshot"));
        JSONArray source=manifest.getJSONArray("versions");if(source.length()==0||source.length()>5000)throw new IOException("Invalid official version manifest.");
        List<JSONObject> entries=new ArrayList<>();Set<String> ids=new HashSet<>();boolean releaseFound=false,snapshotFound=false;
        for(int i=0;i<source.length();i++){JSONObject entry=source.getJSONObject(i);String id=ContentPolicy.minecraftId(entry.getString("id"));ContentPolicy.url(entry.getString("url"),false);if(!ids.add(id))throw new IOException("Duplicate official version.");String type=entry.getString("type");releaseFound|=id.equals(latestRelease)&&type.equals("release");snapshotFound|=id.equals(latestSnapshot);entries.add(entry);}
        if(!releaseFound||!snapshotFound)throw new IOException("Latest official versions are absent from the manifest.");
        entries.sort((a,b)->b.optString("releaseTime").compareTo(a.optString("releaseTime")));
        for(JSONObject entry:entries){all.put(entry);if(entry.getString("type").equals("release"))releases.put(entry);else if(entry.getString("type").equals("snapshot"))snapshots.put(entry);else legacy.put(entry);}
    }
    public JSONArray visible(boolean snapshotsEnabled)throws Exception{JSONArray out=new JSONArray();for(int i=0;i<all.length();i++){JSONObject row=all.getJSONObject(i);if(snapshotsEnabled||!row.getString("type").equals("snapshot"))out.put(row);}return out;}
}
