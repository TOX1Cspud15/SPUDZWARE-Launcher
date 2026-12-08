package net.spudzware.nativecore.runtime;
import org.json.*;
import java.util.*;
/** Installation eligibility is EXPERIMENTAL; it never certifies on-device game acceptance. */
public final class MinecraftRuntimeProfile {
    public final JSONObject value;public final boolean complete;
    public MinecraftRuntimeProfile(JSONObject instance,JSONObject metadata,RuntimeDevice device,RuntimeManifest manifest,JSONObject quest)throws Exception {
        this(instance,metadata,device,manifest,quest!=null,quest);
    }
    public MinecraftRuntimeProfile(JSONObject instance,JSONObject metadata,RuntimeDevice device,RuntimeManifest manifest,boolean questTarget,JSONObject quest)throws Exception {
        int requested=MinecraftMetadata.javaMajor(metadata),major=requested==16?17:requested;MinecraftVersionFamily family=new MinecraftVersionFamily(metadata);String bridge=family.lwjgl,loader=instance.optString("loader","vanilla");JSONArray missing=new JSONArray();
        if(!instance.optString("minecraftVersion").equals(metadata.getString("id")))missing.put("Official version does not match selected instance");
        if(!Arrays.asList("arm64-v8a","x86_64").contains(device.abi))missing.put("Android ABI not integrated");if(device.api<26)missing.put("Android API 26 or later required");if(device.gles<0x30000)missing.put("GLES 3 renderer required");
        if(!family.implemented)missing.put(family.pendingReason());
        try{NativeRuntimeSelection.generation(manifest,family,device.abi);}catch(Exception e){missing.put(e.getMessage());}
        try{new net.spudzware.nativecore.runtime.loader.LoaderRegistry().resolver(loader);}catch(Exception e){missing.put(e.getMessage());}
        try{manifest.java(major,device.abi);}catch(Exception e){missing.put(e.getMessage());}
        int minimum=major>=17?1536:768;if(instance.optInt("ramMb",0)<minimum||instance.optInt("ramMb",0)+768>device.ramMb)missing.put("Increase available game memory; minimum "+minimum+" MB");
        boolean vr=instance.optJSONObject("vr")!=null&&instance.optJSONObject("vr").optBoolean("enabled");
        if(!questTarget&&vr)missing.put("Use the Quest launcher for standalone VR");
        if(questTarget){if(device.api<29)missing.put("Quest Android API 29 or later required");if(!device.abi.equals("arm64-v8a"))missing.put("Quest ARM64 required");if(quest==null||!quest.optBoolean("integrationImplemented")||!quest.optString("minecraftVersion").equals(metadata.getString("id"))||!quest.optString("loaderType").equals(loader))missing.put("Matching Quest VR recipe pending");else try{QuestRuntimeContract.validate(quest,manifest,metadata);}catch(Exception failure){missing.put(failure.getMessage());}if(!manifest.data.getJSONObject("quest").optBoolean("integrated"))missing.put("Quest native bridge pending");}
        complete=missing.length()==0;value=new JSONObject().put("schemaVersion",1).put("revision",4014).put("minecraftVersion",metadata.getString("id")).put("loader",loader).put("javaMajor",major).put("javaRequired",requested).put("abi",device.abi).put("lwjglVersion",bridge).put("renderer","MobileGlues 2.0.0 GLES 3").put("quest",questTarget).put("complete",complete).put("status",complete?"EXPERIMENTAL":"PENDING").put("gameStartupVerified",false).put("missingComponents",missing).put("minimumRamMb",minimum).put("catalogueRevision",manifest.data.optInt("revision"))
            .put("platform",questTarget?"quest":"android").put("versionFamily",family.id).put("windowSystem",family.windowSystem)
            .put("recommendedRamMb",major>=25?3072:major>=17?2048:1024).put("libraries",metadata.getJSONArray("libraries"))
            .put("assets",metadata.optJSONObject("assetIndex")).put("launchArguments",metadata.optJSONObject("arguments")!=null?metadata.getJSONObject("arguments").optJSONArray("game"):metadata.optString("minecraftArguments"))
            .put("jvmArguments",metadata.optJSONObject("arguments")!=null?metadata.getJSONObject("arguments").optJSONArray("jvm"):new JSONArray())
            .put("supportedLoaders",new JSONArray(new net.spudzware.nativecore.runtime.loader.LoaderRegistry().types())).put("recommendedLoader",questTarget?"fabric":"vanilla")
            .put("audio","Packaged OpenAL Soft").put("input",questTarget?"OpenXR Touch controller bindings":"Android touch overlay and gamepad")
            .put("runtimeComponents",new JSONObject().put("Java",missing.toString().contains("Java")?"PENDING":"DOWNLOAD_REQUIRED").put("Minecraft","DOWNLOAD_REQUIRED")
                .put("Renderer",family.implemented?"PACKAGED":"ADAPTER_PENDING").put("Natives",family.implemented?"PACKAGED":"ADAPTER_PENDING")
                .put("OpenXR",questTarget?"PACKAGED":"NOT_REQUIRED").put("VR",questTarget&&quest!=null?quest.optString("status","PENDING"):questTarget?"PENDING":"NOT_REQUIRED").put("Mods","SELECTED_INSTANCE"));
    }
}
