package net.spudzware.nativecore.runtime;

import org.json.*;
import java.io.IOException;
import java.util.*;

/** Checks a complete mobile/OpenXR recipe against the actual packaged adapter generation. */
public final class QuestRuntimeContract {
    private QuestRuntimeContract() {}
    private static boolean samePins(JSONObject x,JSONObject y)throws Exception{if(x==null||y==null)return x==y;if(x.length()!=y.length())return false;Iterator<String> keys=x.keys();while(keys.hasNext()){String key=keys.next();if(!x.getString(key).equals(y.optString(key)))return false;}return true;}
    private static boolean sameContract(JSONObject a,JSONObject b)throws Exception{return a.optString("bindingMode","NESTED_JARS").equals(b.optString("bindingMode","NESTED_JARS"))&&a.optString("openxrBindingSha256").equals(b.optString("openxrBindingSha256"))&&samePins(a.getJSONObject("classes"),b.getJSONObject("classes"))&&samePins(a.optJSONObject("bindings"),b.optJSONObject("bindings"))&&samePins(a.optJSONObject("bindingClasses"),b.optJSONObject("bindingClasses"));}

    public static void validate(JSONObject recipe,RuntimeManifest manifest,JSONObject metadata)throws Exception {
        if(recipe==null||!recipe.optBoolean("integrationImplemented")||!recipe.optBoolean("complete"))throw new IOException("Quest runtime recipe is incomplete.");
        String loader=recipe.getString("loaderType");
        if(!recipe.getString("architecture").equals("arm64-v8a")||!net.spudzware.nativecore.runtime.vr.VrLoaderAdapters.types().contains(loader)||!recipe.getString("xrRuntime").equals("Quest OpenXR"))throw new IOException("Quest recipe targets another native adapter.");
        if(metadata!=null&&(!recipe.getString("minecraftVersion").equals(metadata.getString("id"))||MinecraftMetadata.javaMajor(metadata)>recipe.getJSONObject("javaRuntime").getInt("majorVersion")||!new MinecraftVersionFamily(metadata).implemented))throw new IOException("Quest recipe does not match the actual Minecraft requirements.");
        if(loader.equals("forge")||loader.equals("neoforge")){JSONObject bridge=recipe.getJSONObject("compatibilityRuntime");boolean translation=bridge.optString("type").equals("SINYTRA_CONNECTOR")&&bridge.optJSONArray("artifacts")!=null&&bridge.getJSONArray("artifacts").length()>0;boolean nativeFml=bridge.optString("type").equals("NATIVE_FML")&&bridge.optJSONArray("declaredPlatformRequirements")!=null&&bridge.getJSONArray("declaredPlatformRequirements").length()>=2&&bridge.getJSONObject("artifact").getString("checksum").equals(recipe.getJSONObject("questVivecraft").getString("checksum"));if((!translation&&!nativeFml)||!bridge.getString("loaderType").equals(loader)||!bridge.getString("loaderVersion").equals(recipe.getString("loaderVersion")))throw new IOException("FML Quest recipe has no exact installed mobile VR component or compatibility bridge.");}
        if(loader.equals("vanilla")) {
            if(recipe.optString("vivecraftVariant").equals("VANILLA_INTERNAL_FABRIC_OPENXR")) {
                JSONObject bootstrap=recipe.getJSONObject("compatibilityRuntime");
                net.spudzware.nativecore.runtime.vr.QuestVrBootstrap.require(bootstrap,recipe.getString("minecraftVersion"),bootstrap.getJSONObject("launchMetadata"));
                if(!recipe.getString("loaderVersion").isEmpty()||recipe.getJSONObject("loaderChecksums").length()==0)
                    throw new IOException("Vanilla VR must preserve its public selection and pin its internal bootstrap.");
            } else if(!recipe.optString("vivecraftVariant").equals("VANILLA_OPENXR_MAIN"))
                throw new IOException("Vanilla Quest recipe requires an explicit OpenXR bootstrap.");
        }
        JSONObject java=recipe.getJSONObject("javaRuntime").getJSONObject("artifact"),approved=manifest.java(java.getInt("majorVersion"),"arm64-v8a");
        if(!java.getString("checksum").equals(approved.getString("checksum")))throw new IOException("Quest Java artifact differs from the approved Android runtime.");
        if(!recipe.getJSONObject("questRenderer").optBoolean("integrated")||!recipe.getJSONObject("questRenderer").getString("name").equals("MobileGlues"))throw new IOException("Quest renderer integration is missing.");
        if(!net.spudzware.nativecore.runtime.vr.QuestControllerBindings.complete(recipe.getJSONObject("controllerBindings")))throw new IOException("Quest controller bindings are missing.");
        JSONObject vr=recipe.getJSONObject("questVivecraft");boolean source=false;JSONObject q=manifest.data.getJSONObject("quest");JSONArray accepted=q.getJSONArray("acceptedSourceRevisions");for(int i=0;i<accepted.length();i++)source|=accepted.getString(i).equals(vr.getString("sourceRevision"));JSONObject contract=recipe.optJSONObject("adapterContract"),approvedContract=q.optJSONObject("adapterContract");if(contract!=null&&approvedContract!=null&&sameContract(contract,approvedContract)&&vr.optString("sourceRevision").matches("[a-f0-9]{40}"))source=true;JSONArray additional=q.optJSONArray("adapterContracts");if(contract!=null&&additional!=null&&vr.optString("sourceRevision").matches("[a-f0-9]{40}"))for(int i=0;i<additional.length();i++)if(sameContract(contract,additional.getJSONObject(i)))source=true;if(!source)throw new IOException("Quest VR native ABI is not approved for this APK.");
        if(contract!=null){boolean approvedAbi=approvedContract!=null&&sameContract(contract,approvedContract);if(additional!=null)for(int i=0;i<additional.length();i++)approvedAbi|=sameContract(contract,additional.getJSONObject(i));if(!approvedAbi)throw new IOException("Quest VR native ABI is not approved for this APK.");}
        List<JSONObject> artifacts=new ArrayList<>();artifacts.add(java);if(recipe.has("loaderProfile"))artifacts.add(recipe.getJSONObject("loaderProfile"));else if(recipe.has("fabricProfile"))artifacts.add(recipe.getJSONObject("fabricProfile"));else if(!recipe.has("resolvedLoaderMetadata"))throw new IOException("Resolved loader metadata missing.");artifacts.add(vr);
        for(String name:new String[]{"requiredMods","recommendedMods"}){JSONArray a=recipe.getJSONArray(name);for(int i=0;i<a.length();i++)artifacts.add(a.getJSONObject(i));}
        for(JSONObject a:artifacts){RuntimeFiles.artifactSource(a);RuntimeFiles.algorithm(a.getString("checksum"));if(a.getLong("size")<=0)throw new IOException("Quest artifact size/pin missing.");}
        if((loader.equals("fabric")||loader.equals("quilt"))&&recipe.getJSONObject("loaderChecksums").length()==0||!loader.equals("vanilla")&&recipe.getString("loaderVersion").isEmpty())throw new IOException("Quest loader pins are missing.");
        Set<String> natives=new HashSet<>();JSONArray rows=recipe.getJSONArray("nativeLibraries");for(int i=0;i<rows.length();i++)natives.add(rows.getJSONObject(i).getString("filename"));
        if(metadata!=null){JSONObject generation=NativeRuntimeSelection.generation(manifest,new MinecraftVersionFamily(metadata),"arm64-v8a");if(generation!=null){if(!generation.getString("nativeGeneration").equals(recipe.optString("nativeGeneration"))||!natives.contains("libspudzware_lwjgl34.so"))throw new IOException("Quest recipe is missing its matching mobile native generation.");JSONArray assets=generation.getJSONArray("nativeAssets");for(int i=0;i<assets.length();i++){JSONObject asset=assets.getJSONObject(i);boolean pinned=false;for(int j=0;j<rows.length();j++){JSONObject row=rows.getJSONObject(j);if(asset.getString("filename").equals(row.getString("filename"))&&asset.getString("checksum").equals(row.optString("checksum"))&&asset.getLong("size")==row.optLong("size"))pinned=true;}if(!pinned)throw new IOException("Quest native generation pin is missing: "+asset.getString("filename"));}}}
        for(String name:new String[]{"liblwjgl.so","liblwjgl_opengl.so","libmobileglues.so","libopenal.so","libpojavexec.so","libvloader.so","libopenxr_loader.so","libspudzware_openxr.so"})if(!natives.contains(name))throw new IOException("Quest native recipe is missing "+name);
    }
}
