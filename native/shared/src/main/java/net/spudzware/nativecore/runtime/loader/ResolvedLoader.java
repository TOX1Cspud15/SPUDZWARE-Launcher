package net.spudzware.nativecore.runtime.loader;

import org.json.*;
import java.io.File;

/** Immutable resolution; modern installers include their own client processor plan. */
public final class ResolvedLoader {
    public final String type, version;
    public final JSONObject launch, installer;
    public final File archive;
    public ResolvedLoader(String type, String version, JSONObject launch, JSONObject installer, File archive) throws Exception {
        this.type=type; this.version=version; this.launch=launch; this.installer=installer; this.archive=archive;
        if (launch!=null) launch.put("spudzwareLoaderType",type).put("spudzwareLoaderVersion",version);
    }
    public int javaRequired(int minecraftJava) { JSONObject j=launch==null?null:launch.optJSONObject("javaVersion"); return Math.max(minecraftJava,j==null?minecraftJava:j.optInt("majorVersion",minecraftJava)); }
}
