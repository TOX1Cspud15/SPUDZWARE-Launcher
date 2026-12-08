package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.runtime.*;
import org.json.*;
import java.io.*;
import java.util.*;
import java.util.zip.ZipFile;

/** File/entrypoint/config validation; it deliberately makes no hardware OpenXR/gameplay claim. */
public final class QuestVrValidator {
    private QuestVrValidator() {}
    private static void require(boolean condition, VrRuntimeFailure.Stage stage, String reason) throws VrRuntimeFailure {
        if (!condition) throw new VrRuntimeFailure(stage, "BROKEN", reason);
    }
    public static JSONObject validate(JSONObject instance, JSONObject receipt, File game, File natives, RuntimeManifest manifest, long deadline) throws Exception {
        return validate(instance, receipt, game, natives, manifest, deadline, false);
    }
    /** Called only after the runtime verifier has checked the full Java receipt and APK natives. */
    public static JSONObject validateAfterCoreChecks(JSONObject instance, JSONObject receipt, File game, File natives, RuntimeManifest manifest, long deadline) throws Exception {
        return validate(instance, receipt, game, natives, manifest, deadline, true);
    }
    private static JSONObject validate(JSONObject instance, JSONObject receipt, File game, File natives, RuntimeManifest manifest, long deadline, boolean coreChecked) throws Exception {
        RuntimeValidation.at("Quest VR selection and runtime recipe",game);JSONObject profile = receipt.getJSONObject("questVrRuntime"); QuestVrRuntimeProfile.requireSelection(instance, profile);
        JSONObject results = new JSONObject();
        require(receipt.getJSONObject("profile").getString("abi").equals("arm64-v8a"), VrRuntimeFailure.Stage.QUEST_NATIVE, "Quest requires ARM64");
        int major = profile.getInt("javaVersion");
        require(receipt.getJSONObject("profile").getInt("javaMajor") == major, VrRuntimeFailure.Stage.JAVA, "Selected Java and VR profile disagree");
        String javaPin = profile.getJSONObject("javaRuntimePackage").getString("checksum");
        require(javaPin.equals(receipt.getJSONObject("javaArtifact").getString("checksum")), VrRuntimeFailure.Stage.JAVA, "Java and VR artifact pins disagree");
        if (!coreChecked) SpudzwareJavaRuntimeManager.verify(new File(receipt.getString("javaHome")), major, "arm64-v8a", javaPin, deadline);
        results.put("Java", "FILES_VALIDATED");
        QuestRuntimeContract.validate(receipt.getJSONObject("questRecipe"), manifest, RuntimeFiles.object(new File(receipt.getString("metadataPath"))));
        JSONArray classpath = receipt.getJSONArray("classpath"); boolean client = false, main = false;
        String entry = receipt.getString("mainClass").replace('.', '/') + ".class";
        for (int i = 0; i < classpath.length(); i++) {
            File f = new File(classpath.getString(i)); RuntimeValidation.at("Minecraft client / loader JAR entries",f); require(f.isFile(), VrRuntimeFailure.Stage.MINECRAFT, "Missing library: " + f.getName());
            try (ZipFile zip = new ZipFile(f)) { main |= zip.getEntry(entry) != null; client |= zip.getEntry("net/minecraft/client/main/Main.class") != null; }
        }
        require(client, VrRuntimeFailure.Stage.MINECRAFT, "Minecraft client class is missing");
        require(main, VrRuntimeFailure.Stage.LOADER, "Selected loader entrypoint is missing");
        results.put("Minecraft", "FILES_VALIDATED").put("Libraries", "FILES_VALIDATED").put("Loader", "ENTRYPOINT_VALIDATED");
        File index = new File(receipt.getString("assetRoot"), "indexes/" + receipt.getString("assetIndex") + ".json");
        RuntimeValidation.at("Asset index",index);JSONObject objects = RuntimeFiles.object(index).getJSONObject("objects");if(objects.length()>30000)throw new IOException("Asset validation exceeds 30000 objects"); Iterator<String> assets = objects.keys();
        while (assets.hasNext()) {
            JSONObject a = objects.getJSONObject(assets.next()); String hash = a.getString("hash");
            require(hash.matches("[a-f0-9]{40}"), VrRuntimeFailure.Stage.MINECRAFT, "Invalid asset identity");
            File f = RuntimeFiles.safe(new File(receipt.getString("assetRoot"), "objects"), hash.substring(0, 2) + "/" + hash);
            RuntimeValidation.at("Asset object "+hash,f);require(f.isFile() && f.length() == a.getLong("size"), VrRuntimeFailure.Stage.MINECRAFT, "Missing game asset " + hash);
            if (Thread.currentThread().isInterrupted() || System.nanoTime() > deadline) throw new InterruptedIOException("VR asset validation deadline");
        }
        results.put("Assets", "FILES_VALIDATED");
        File vr = RuntimeFiles.safe(new File(game, "mods"), profile.getString("vivecraftInstalledFile"));
        require(vr.isFile() && RuntimeFiles.sha256(vr, deadline).equals(profile.getString("vivecraftInstalledSha256")), VrRuntimeFailure.Stage.VIVECRAFT, "Managed Vivecraft component needs repair");
        QuestPublicProfileResolver.contract(vr, receipt.getJSONObject("questRecipe").getJSONObject("adapterContract")); MobileModPolicy.inspect(vr);
        try (ZipFile zip = new ZipFile(vr)) { require(zip.getEntry("org/vivecraft/client_vr/provider/openxr/MCOpenXR.class") != null, VrRuntimeFailure.Stage.VIVECRAFT, "Mobile gameplay OpenXR provider missing"); }
        results.put("Vivecraft", "MOBILE_COMPONENT_VALIDATED");
        JSONArray required = profile.getJSONArray("requiredMods");
        for (int i = 0; i < required.length(); i++) {
            JSONObject a = required.getJSONObject(i); File f = RuntimeFiles.safe(new File(game, "mods"), a.getString("filename"));
            require(f.isFile() && RuntimeFiles.hash(f, a.getString("checksum"), deadline).equals(a.getString("checksum")), VrRuntimeFailure.Stage.COMPATIBILITY, "Missing/corrupt VR compatibility component " + a.getString("filename"));
        }
        results.put("Compatibility", "PINNED_COMPONENTS_VALIDATED");
        if (!coreChecked) NativeRuntimeResolver.verify(manifest, "arm64-v8a", natives, true, deadline);
        require(new File(natives, "libmobileglues.so").isFile(), VrRuntimeFailure.Stage.RENDERER, "MobileGlues renderer is missing");
        results.put("Renderer", "FILES_VALIDATED").put("QuestARM64", "ELF_FILES_VALIDATED").put("OpenXR", "FILES_VALIDATED");
        RuntimeValidation.at("OpenXR controller bindings and Vivecraft configuration",game);JSONObject bindings = RuntimeFiles.object(new File(profile.getString("controllerConfig")));
        require(QuestControllerBindings.complete(bindings), VrRuntimeFailure.Stage.CONTROLLERS, "Touch controller bindings are incomplete");
        results.put("Controllers", "BINDINGS_VALIDATED");
        JSONObject config = RuntimeFiles.object(new File(game, "config/vivecraft-client-config.json"));
        require(config.optString("stereoProviderPluginID").equals("OPENXR") && (config.optBoolean("vrEnabled") || config.optString("vrEnabled").equals("true")), VrRuntimeFailure.Stage.OPENXR, "Vivecraft configuration must enable VR and select OPENXR; REPAIR preserves other options");
        JSONObject stored = RuntimeFiles.object(new File(profile.getString("runtimeConfig")));
        QuestVrRuntimeProfile.requireSelection(instance, stored);
        require(stored.getString("vivecraftInstalledSha256").equals(profile.getString("vivecraftInstalledSha256")), VrRuntimeFailure.Stage.VALIDATION, "Runtime configuration and receipt disagree");
        require(receipt.getString("mainClass").matches("[A-Za-z_$][A-Za-z0-9_.$]+") && instance.optInt("ramMb") >= 1536, VrRuntimeFailure.Stage.LAUNCH, "Invalid Quest launch entrypoint or memory arguments");
        results.put("Configuration", "VALIDATED").put("LaunchArguments", "STRUCTURE_VALIDATED").put("filesValidated", true)
            .put("minecraftProcessStarted", false).put("menuReached", false).put("openXRInitialized", false).put("vrGameplayVerified", false);
        return results;
    }
    /** Change only the two runtime-required keys; preserve all user comfort/gameplay settings. */
    public static File stageConfig(File game, File stage) throws Exception {
        File existing = new File(game, "config/vivecraft-client-config.json");
        JSONObject config = existing.isFile() ? RuntimeFiles.object(existing) : new JSONObject();
        config.put("vrEnabled", "true").put("stereoProviderPluginID", "OPENXR");
        File output = new File(stage, "vivecraft-default.json"); RuntimeFiles.write(output, config); return output;
    }
}
