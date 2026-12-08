package net.spudzware.nativecore.runtime;
import org.json.*;
import java.util.*;
/** Density-independent saved control layout, shared by the editor and live game HUD. */
public final class TouchLayout {
    public static final String[] ACTIONS={"Move","Jump","Sneak","Attack","Use","Inventory","Hotbar","Chat","Pause","Sprint"};
    public static JSONArray load(String saved,float density)throws Exception {JSONArray old=saved==null?new JSONArray():new JSONArray(saved),out=new JSONArray();for(int i=0;i<ACTIONS.length;i++){JSONObject v=null;for(int j=0;j<old.length();j++){JSONObject row=old.optJSONObject(j);if(row!=null&&ACTIONS[i].equals(row.optString("name")))v=row;}if(v==null)v=defaults(i);else v=new JSONObject(v.toString());if(!v.optString("unit").equals("dp"))v.put("size",v.optDouble("size",80)/Math.max(.5,density));v.put("unit","dp").put("size",bound(v.optDouble("size",72),40,180)).put("opacity",bound(v.optDouble("opacity",.8),.15,1)).put("x",bound(v.optDouble("x"),0,.95)).put("y",bound(v.optDouble("y"),0,.95));out.put(v);}return out;}
    private static JSONObject defaults(int i)throws Exception {double[] x={.04,.86,.76,.87,.77,.68,.43,.05,.90,.66},y={.61,.64,.74,.30,.40,.12,.84,.10,.03,.74};return new JSONObject().put("name",ACTIONS[i]).put("x",x[i]).put("y",y[i]).put("size",i==0?130:64).put("unit","dp").put("opacity",.75);}
    private static double bound(double v,double min,double max){return Double.isFinite(v)?Math.max(min,Math.min(max,v)):min;}
}
