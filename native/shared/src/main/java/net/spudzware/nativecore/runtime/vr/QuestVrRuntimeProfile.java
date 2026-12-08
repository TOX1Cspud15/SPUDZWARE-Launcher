package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.ResolvedLoader;
import org.json.*;

/** Exact instance composition; installation validation and hardware acceptance are separate. */
public final class QuestVrRuntimeProfile {
    public final JSONObject value, recipe;
    public QuestVrRuntimeProfile(JSONObject minecraft, JSONObject recipe, ResolvedLoader loader, RuntimeManifest manifest) throws Exception {
        this.recipe = new JSONObject(recipe.toString());
        int requested = Math.max(MinecraftMetadata.javaMajor(minecraft), recipe.getJSONObject("javaRuntime").getInt("majorVersion"));
        int major = loader.javaRequired(requested); if (major == 16) major = 17;
        JSONObject renderer = recipe.getJSONObject("questRenderer");
        value = new JSONObject().put("schemaVersion", 1).put("revision", 4016).put("platform", "QUEST")
            .put("minecraftVersion", minecraft.getString("id")).put("loaderType", loader.type).put("loaderVersion", loader.version)
            .put("javaVersion", major).put("javaRuntimePackage", manifest.java(major, "arm64-v8a"))
            .put("minecraftManifest", minecraft).put("minecraftClient", minecraft.getJSONObject("downloads").getJSONObject("client"))
            .put("libraries", minecraft.getJSONArray("libraries")).put("assets", minecraft.getJSONObject("assetIndex"))
            .put("nativeLibraries", recipe.getJSONArray("nativeLibraries")).put("questArm64Libraries", recipe.getJSONArray("nativeLibraries"))
            .put("renderer", renderer).put("rendererVersion", renderer.getString("version"))
            .put("vivecraftVersion", recipe.getJSONObject("questVivecraft").getString("version"))
            .put("vivecraftVariant", recipe.optString("vivecraftVariant", "FABRIC_OPENXR"))
            .put("vivecraftArtifact", recipe.getJSONObject("questVivecraft"))
            .put("vivecraftSelection", recipe.optJSONObject("vivecraftSelection"))
            .put("openXRRuntime", recipe.getJSONObject("openxrLoader")).put("controllerBindings", recipe.getJSONObject("controllerBindings"))
            .put("requiredMods", recipe.getJSONArray("requiredMods")).put("optionalMods", recipe.getJSONArray("recommendedMods"))
            .put("compatibilityRuntime", recipe.optJSONObject("compatibilityRuntime") == null ? new JSONObject().put("type", "NONE") : recipe.getJSONObject("compatibilityRuntime"))
            .put("jvmArgs", new JSONArray().put("-Dos.version=Android").put("-Dorg.lwjgl.openxr.explicitInit=false"))
            .put("gameArgs", new JSONArray()).put("minimumQuestVersion", "Quest 2 / Android API 29 / ARM64 / GLES 3")
            .put("architecture", "arm64-v8a").put("vrAPI", "OpenXR").put("runtimeCatalogRevision", manifest.data.optInt("revision"))
            .put("minimumAndroidAPI", 29).put("environment", new JSONObject())
            .put("validationRules", new JSONArray().put("EXACT_SELECTION").put("PINNED_ARTIFACTS").put("ANDROID_ARM64_ELF").put("OPENXR_ABI").put("ENTRYPOINT_AND_MOD_DEPENDENCIES"))
            .put("runtimeFamily", new MinecraftVersionFamily(minecraft).id).put("complete", true)
            .put("status", recipe.optString("status", "EXPERIMENTAL")).put("failureReason", "")
            .put("validationResults", new JSONObject().put("metadataResolved", true).put("filesValidated", false)
                .put("minecraftProcessStarted", false).put("menuReached", false).put("openXRInitialized", false).put("vrGameplayVerified", false))
            .put("standalone", true).put("desktopVrRequired", false);
    }
    public static void requireSelection(JSONObject instance, JSONObject profile) throws Exception {
        if (!instance.getString("minecraftVersion").equals(profile.getString("minecraftVersion"))
            || !instance.optString("loader", "vanilla").equals(profile.getString("loaderType"))
            || !instance.optString("loaderVersion").isEmpty() && !instance.optString("loaderVersion").equals(profile.getString("loaderVersion")))
            throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VALIDATION, "BROKEN", "VR runtime belongs to another Minecraft/loader selection");
        if (!profile.optBoolean("complete") || !profile.optBoolean("standalone") || profile.optBoolean("desktopVrRequired"))
            throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VALIDATION, "PENDING", "Standalone VR composition is incomplete");
    }
}
