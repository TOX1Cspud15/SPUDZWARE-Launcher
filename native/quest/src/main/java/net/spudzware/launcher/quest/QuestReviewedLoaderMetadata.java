package net.spudzware.launcher.quest;

import org.json.*;
import java.io.IOException;
import java.util.HashSet;
import net.spudzware.nativecore.runtime.RuntimeFiles;

/** Reuse exact loader metadata already bound into this reviewed recipe.
 * Generated profile response timestamps are mutable; executable binary pins are not.
 */
final class QuestReviewedLoaderMetadata {
    private QuestReviewedLoaderMetadata() {}
    static JSONObject fabricSnapshot(JSONObject recipe)throws Exception {
        if(!"fabric".equals(recipe.optString("loaderType")))return null;
        JSONObject metadata=recipe.optJSONObject("resolvedLoaderMetadata");if(metadata==null)return null;
        return validate(recipe,metadata,"fabric",recipe.getString("loaderVersion"));
    }
    static JSONObject reviewedSnapshot(JSONObject recipe)throws Exception {
        String loader=recipe.optString("loaderType");
        if(loader.equals("fabric"))return fabricSnapshot(recipe);
        if(loader.equals("quilt")){JSONObject metadata=recipe.optJSONObject("resolvedLoaderMetadata");return metadata==null?null:validate(recipe,metadata,loader,recipe.getString("loaderVersion"));}
        if(loader.equals("vanilla")&&recipe.optString("vivecraftVariant").equals("VANILLA_INTERNAL_FABRIC_OPENXR")) {
            JSONObject bootstrap=recipe.getJSONObject("compatibilityRuntime"),metadata=bootstrap.getJSONObject("launchMetadata");
            net.spudzware.nativecore.runtime.vr.QuestVrBootstrap.require(bootstrap,recipe.getString("minecraftVersion"),metadata);
            return validate(recipe,metadata,"fabric",bootstrap.getString("loaderVersion"));
        }
        return null;
    }
    private static JSONObject validate(JSONObject recipe,JSONObject metadata,String loader,String version)throws Exception {
        String mc=recipe.getString("minecraftVersion"),entry=loader.equals("quilt")?"org.quiltmc.loader.impl.launch.knot.KnotClient":"net.fabricmc.loader.impl.launch.knot.KnotClient";
        if(!mc.equals(metadata.optString("inheritsFrom"))||!loader.equals(metadata.optString("spudzwareLoaderType"))
                ||!version.equals(metadata.optString("spudzwareLoaderVersion"))
                ||!(loader+"-loader-"+version+"-"+mc).equals(metadata.optString("id"))
                ||!entry.equals(metadata.optString("mainClass")))
            throw new IOException("Reviewed loader metadata belongs to another Minecraft, loader or entry point. Resolve this exact loader again.");
        JSONObject pins=recipe.getJSONObject("loaderChecksums");JSONArray libraries=metadata.getJSONArray("libraries");HashSet<String> names=new HashSet<>();
        if(libraries.length()==0||libraries.length()>256)throw new IOException("Reviewed loader library list is invalid");
        for(int i=0;i<libraries.length();i++) {
            String name=libraries.getJSONObject(i).getString("name");JSONObject pin=pins.optJSONObject(name);
            if(!names.add(name)||pin==null||pin.optLong("size")<=0)throw new IOException("Reviewed loader library has no unique binary pin: "+name);
            RuntimeFiles.algorithm(pin.getString("checksum"));
        }
        // The existing review loop must independently fetch and verify EVERY pin below.
        // Never accept unrepresented extra binaries, or substitute a fresh unreviewed profile.
        if(names.size()!=pins.length())throw new IOException("Reviewed loader metadata and binary pins disagree");
        return new JSONObject(metadata.toString());
    }
}
