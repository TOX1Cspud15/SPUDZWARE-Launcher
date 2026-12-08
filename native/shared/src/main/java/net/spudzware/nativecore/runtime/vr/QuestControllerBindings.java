package net.spudzware.nativecore.runtime.vr;
import org.json.*;
/** Validate values directly; Android can escape slash characters when serializing JSON. */
public final class QuestControllerBindings {
    private QuestControllerBindings() {}
    public static boolean complete(JSONObject bindings) {
        if(bindings==null || !"Vivecraft XRBindings".equals(bindings.optString("provider")) || !"/interaction_profiles/oculus/touch_controller".equals(bindings.optString("interactionProfile")))return false;
        JSONArray paths=bindings.optJSONArray("paths");boolean left=false,right=false;
        if(paths!=null)for(int i=0;i<paths.length();i++){left|="/user/hand/left".equals(paths.optString(i));right|="/user/hand/right".equals(paths.optString(i));}
        return left&&right;
    }
}
