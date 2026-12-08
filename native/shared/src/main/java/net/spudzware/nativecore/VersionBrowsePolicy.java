package net.spudzware.nativecore;
import org.json.*;
import java.util.*;
/** Filter the small public index, not thousands of per-version/library requests. */
public final class VersionBrowsePolicy {
    private VersionBrowsePolicy(){}
    public static String[] filters(boolean snapshots){return snapshots?new String[]{"ALL","RELEASES","SNAPSHOTS","VR COMPATIBLE","INSTALLED"}:new String[]{"ALL","RELEASES","VR COMPATIBLE","INSTALLED"};}
    public static JSONArray filter(JSONArray rows,String filter,boolean snapshots,Set<String> installed)throws Exception{
        JSONArray out=new JSONArray();for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String id=row.optString("minecraftVersion",row.optString("id")),type=row.optString("type","release");boolean saved=installed.contains(id),vr=row.optBoolean("selectable");if(type.equals("snapshot")&&!snapshots)continue;if(filter.equals("RELEASES")&&!type.equals("release")||filter.equals("SNAPSHOTS")&&!type.equals("snapshot")||filter.equals("VR COMPATIBLE")&&!vr||filter.equals("INSTALLED")&&!saved)continue;out.put(new JSONObject(row.toString()).put("installed",saved));}return out;
    }
    public static JSONArray page(JSONArray rows,int offset,int size)throws Exception{if(offset<0||size<1||size>50)throw new IllegalArgumentException("Invalid version page");JSONArray out=new JSONArray();for(int i=offset;i<rows.length()&&i<offset+size;i++)out.put(rows.get(i));return out;}
}
