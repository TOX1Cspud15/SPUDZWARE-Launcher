package net.spudzware.nativecore.runtime;

import org.json.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Pre-JVM admission only: never starts Java, loads a native library or owns XR. */
public final class QuestHostVersionAdmission {
    private static final String PERMIT="questHostExperimentalRecipe";
    private static final String SELECTION="questHostExperimentalSelection";
    private static final String INSTANCE="questHostExperimentalInstance";
    private static final String SESSION="questHostExperimentalSession";
    private QuestHostVersionAdmission() {}

    private static String canonical(Object value,int depth)throws Exception {
        if(depth>32)throw new IOException("Experimental recipe nesting exceeds limit");
        if(value==null||value==JSONObject.NULL)return "null";
        if(value instanceof JSONObject){JSONObject o=(JSONObject)value;TreeSet<String> keys=new TreeSet<>();Iterator<String> names=o.keys();while(names.hasNext())keys.add(names.next());StringBuilder b=new StringBuilder("{");for(String key:keys){if(b.length()>1)b.append(',');b.append(JSONObject.quote(key)).append(':').append(canonical(o.get(key),depth+1));}return b.append('}').toString();}
        if(value instanceof JSONArray){JSONArray a=(JSONArray)value;StringBuilder b=new StringBuilder("[");for(int i=0;i<a.length();i++){if(i>0)b.append(',');b.append(canonical(a.get(i),depth+1));}return b.append(']').toString();}
        if(value instanceof String)return JSONObject.quote((String)value);
        if(value instanceof Boolean||value instanceof Number)return value.toString();
        throw new IOException("Unsupported recipe field type");
    }
    private static String digest(JSONObject recipe)throws Exception {
        byte[] bytes=canonical(recipe,0).getBytes(StandardCharsets.UTF_8);
        if(bytes.length>1024*1024)throw new IOException("Experimental recipe exceeds limit");
        return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }
    /** Discovery can describe the same pinned JAR under another display filename.
     * Keep executable/source identities exact; only bounded presentation/provenance
     * annotations and the existing default archive-adaptation label may differ.
     */
    private static boolean sameVivecraft(Object selected,Object installed)throws Exception {
        if(canonical(selected,0).equals(canonical(installed,0)))return true;
        if(!(selected instanceof JSONObject)||!(installed instanceof JSONObject))return false;
        JSONObject a=new JSONObject(selected.toString()),b=new JSONObject(installed.toString());
        for(String key:new String[]{"name","filename","published","releaseTag","sourceReferenceNote","sourceReferenceVerification"}){
            for(JSONObject record:new JSONObject[]{a,b})if(record.has(key)){
                Object value=record.get(key);if(!(value instanceof String)||((String)value).length()>4096||((String)value).indexOf('\0')>=0)return false;
                if(key.equals("filename")){try{net.spudzware.nativecore.ContentPolicy.fileName((String)value);}catch(IOException unsafe){return false;}if(!((String)value).endsWith(".jar"))return false;}
                record.remove(key);
            }
        }
        // VrArchivePort always performs this preserved adaptation. Its label is
        // optional in discovered metadata; unknown/different policies stay exact.
        String standard="STRIP_DESKTOP_NATIVE_PAYLOADS_V1";
        if(!a.has("adaptation")&&standard.equals(b.optString("adaptation")))a.put("adaptation",standard);
        if(!b.has("adaptation")&&standard.equals(a.optString("adaptation")))b.put("adaptation",standard);
        return canonical(a,0).equals(canonical(b,0));
    }
    /** Called only after the launcher's existing review/consent/account checks. */
    public static void record(LaunchSession session,JSONObject instance,boolean experimental)throws Exception {
        if(!experimental)return;
        if(session==null||!instance.getString("id").equals(session.info.getString("instanceId")))throw new IOException("Experimental host authorization belongs to another instance");
        JSONObject recipe=instance.getJSONObject("questStack");
        if(!reviewed(recipe)||!recipe.getBoolean("complete"))throw new IOException("Host requires a complete reviewed or confirmed recipe");
        session.info.put(SESSION,session.id()).put(INSTANCE,instance.getString("id")).put(SELECTION,SpudzwareMinecraftRuntime.selectionFingerprint(instance)).put(PERMIT,digest(recipe));
        // QuestLaunchIdentity.selected/task persists these fields with the same launch session.
    }
    public static void validate(JSONObject session,JSONObject instance,JSONObject receipt,RuntimeManifest manifest,JSONObject metadata)throws Exception {
        String id=instance.getString("id"),mc=instance.getString("minecraftVersion"),loader=instance.getString("loader"),version=instance.getString("loaderVersion");
        JSONObject selected=instance.getJSONObject("questStack"),recipe=receipt.getJSONObject("questRecipe"),p=receipt.getJSONObject("profile"),installedLoader=receipt.getJSONObject("loaderMetadata");
        if(session.optString(SESSION).isEmpty()||!session.optString(SESSION).equals(session.getString("sessionId"))||!id.equals(session.optString("instanceId"))||!id.equals(session.optString(INSTANCE))
            ||!SpudzwareMinecraftRuntime.selectionFingerprint(instance).equals(session.optString(SELECTION))
            ||!session.optString(SELECTION).equals(receipt.optString("selectionFingerprint"))
            ||!digest(selected).equals(session.optString(PERMIT)))throw new IOException("Experimental host requires this attempt's exact instance/recipe consent; review again");
        if(!reviewed(selected)||!reviewed(recipe)||instance.optJSONObject("vr")==null||!instance.getJSONObject("vr").getBoolean("enabled"))throw new IOException("Host VR recipe changed, was disabled or was revoked");
        net.spudzware.nativecore.runtime.loader.QuestHostLoaderContract.validate(loader,version,recipe,installedLoader);
        for(JSONObject record:new JSONObject[]{selected,recipe,receipt})if(!mc.equals(record.getString("minecraftVersion")))throw new IOException("Experimental host Minecraft selection/receipt mismatch");
        if(!mc.equals(metadata.getString("id"))||!mc.equals(p.getString("minecraftVersion"))||!loader.equals(recipe.getString("loaderType"))||!version.equals(recipe.getString("loaderVersion"))
            ||!loader.equals(installedLoader.getString("spudzwareLoaderType"))||!version.equals(installedLoader.getString("spudzwareLoaderVersion")))throw new IOException("Experimental host loader/metadata mismatch");
        for(String key:new String[]{"minecraftVersion","loaderType","loaderVersion","questVivecraft","javaRuntime","questRenderer","nativeLibraries","adapterContract","controllerBindings","launchConfiguration","compatibilityRuntime","requiredMods"}){
            boolean same=key.equals("questVivecraft")?sameVivecraft(selected.opt(key),recipe.opt(key)):canonical(selected.opt(key),0).equals(canonical(recipe.opt(key),0));
            if(!same)throw new IOException("Experimental host installed recipe differs from reviewed "+key);
        }
        QuestRuntimeContract.validate(recipe,manifest,metadata);
        int java=recipe.getJSONObject("javaRuntime").getInt("majorVersion");JSONObject approved=manifest.java(java,"arm64-v8a");
        if(p.getInt("javaMajor")!=java||!p.getBoolean("quest")||!"arm64-v8a".equals(p.getString("abi"))
            ||!approved.getString("checksum").equals(receipt.getJSONObject("javaArtifact").getString("checksum")))throw new IOException("Experimental host Android Java receipt mismatch");
        MinecraftVersionFamily family=new MinecraftVersionFamily(metadata);JSONObject renderer=recipe.getJSONObject("questRenderer");
        if(!family.implemented||!NativeRuntimeSelection.identity(family).equals(receipt.getString("nativeGeneration"))
            ||!family.windowSystem.equals(p.getString("windowSystem"))||!family.windowSystem.equals(renderer.getString("windowSystem"))||!NativeRuntimeSelection.identity(family).equals(renderer.getString("nativeGeneration"))
            ||!"MobileGlues".equals(renderer.getString("name"))||!"2.0.0".equals(renderer.getString("version")))throw new IOException("Experimental host window/graphics/native generation mismatch");
        JSONObject launch=recipe.getJSONObject("launchConfiguration");
        if(!"OPENXR".equals(launch.getString("provider"))||!"XR_KHR_opengl_es_enable".equals(launch.getString("graphicsBinding")))throw new IOException("Experimental host requires the reviewed GLES OpenXR contract");
    }
    private static boolean reviewed(JSONObject recipe){return recipe!=null&&(recipe.optString("status").equals("EXPERIMENTAL")||net.spudzware.nativecore.QuestVRCompatibilityResolver.verified(recipe));}
}
