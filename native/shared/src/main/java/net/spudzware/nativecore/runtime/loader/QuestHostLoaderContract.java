package net.spudzware.nativecore.runtime.loader;

import org.json.*;
import java.io.IOException;

/** Pre-JVM loader identity/entrypoint check. Does not load graphics or own XR. */
public final class QuestHostLoaderContract {
    private QuestHostLoaderContract() {}
    public static void validate(String type,String version,JSONObject recipe,JSONObject installed)throws Exception {
        if(!type.equals(recipe.getString("loaderType"))||!version.equals(recipe.getString("loaderVersion"))
            ||!type.equals(installed.getString("spudzwareLoaderType"))||!version.equals(installed.getString("spudzwareLoaderVersion")))
            throw new IOException("Host loader selection/recipe/installation mismatch");
        String main=installed.getString("mainClass");
        JSONObject compatibility=recipe.optJSONObject("compatibilityRuntime");
        String bridge=compatibility==null?"":compatibility.optString("type");
        if(type.equals("fabric")){
            if(!main.equals("net.fabricmc.loader.impl.launch.knot.KnotClient")&&!main.equals("net.fabricmc.loader.launch.knot.KnotClient"))throw new IOException("Host requires the actual Fabric client entrypoint");
        }else if(type.equals("quilt")){
            if(!main.equals("org.quiltmc.loader.impl.launch.knot.KnotClient")||!bridge.equals("QUILT")
                ||!main.equals(compatibility.optString("actualEntrypoint"))||compatibility.optString("fabricLoaderVersion").isEmpty()
                ||!compatibility.getString("fabricLoaderVersion").equals(recipe.optString("fabricCompatibilityVersion")))
                throw new IOException("Host requires the reviewed Quilt entrypoint and provided Fabric compatibility version");
            boolean found=false;JSONArray libraries=installed.getJSONArray("libraries");
            for(int i=0;i<libraries.length();i++)found|=libraries.getJSONObject(i).optString("name").equals("org.quiltmc:quilt-loader:"+version);
            if(!found)throw new IOException("Host Quilt library does not match the selected version");
        }else if(type.equals("forge")||type.equals("neoforge")){
            // FML cannot consume a Fabric Vivecraft entrypoint without its
            // explicit, reviewed translation component. Never relabel the mod.
            if(!bridge.equals("NATIVE_FML")&&!bridge.equals("SINYTRA_CONNECTOR"))throw new IOException("Host requires a reviewed native FML Vivecraft component or Connector composition");
            if(bridge.equals("NATIVE_FML")&&!type.equals(compatibility.optString("loaderType")))throw new IOException("Host native FML component targets another loader");
            if(bridge.equals("SINYTRA_CONNECTOR")&&recipe.getJSONArray("requiredMods").length()==0)throw new IOException("Host FML translation dependencies are missing");
            JSONObject resolved=recipe.optJSONObject("resolvedLoaderMetadata");
            if(resolved==null||!main.equals(resolved.getString("mainClass")))throw new IOException("Host requires the exact reviewed FML client entrypoint");
            if(main.equals("net.fabricmc.loader.impl.launch.knot.KnotClient")||main.startsWith("org.quiltmc."))throw new IOException("FML cannot launch a relabelled Fabric/Quilt entrypoint");
            // Retain the installer's exact module/launch arguments. Only its
            // stage-local library root is expected to change at installation.
            for(String key:new String[]{"arguments","minecraftArguments","libraries"}){
                Object expected=resolved.opt(key),actual=installed.opt(key);
                if(expected==null?actual!=null:actual==null||!equivalent(expected,actual))throw new IOException("Installed FML "+key+" differs from the reviewed installer");
            }
        }else throw new IOException("Quest host has no reviewed adapter for "+type);
    }
    private static boolean equivalent(Object a,Object b)throws Exception {
        if(a instanceof JSONObject&&b instanceof JSONObject){JSONObject x=(JSONObject)a,y=(JSONObject)b;if(x.length()!=y.length())return false;java.util.Iterator<String> keys=x.keys();while(keys.hasNext()){String k=keys.next();if(!y.has(k)||!equivalent(x.get(k),y.get(k)))return false;}return true;}
        if(a instanceof JSONArray&&b instanceof JSONArray){JSONArray x=(JSONArray)a,y=(JSONArray)b;if(x.length()!=y.length())return false;for(int i=0;i<x.length();i++)if(!equivalent(x.get(i),y.get(i)))return false;return true;}
        return a.equals(b);
    }
}
