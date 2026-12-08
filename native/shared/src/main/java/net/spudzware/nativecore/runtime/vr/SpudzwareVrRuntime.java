package net.spudzware.nativecore.runtime.vr;

import android.content.Context;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Real Quest composition shared by install, modpack review, validation, play and repair. */
public final class SpudzwareVrRuntime {
    // Match the shared runtime metadata budget; the current bundled catalog exceeds 1 MiB.
    static final int MAX_CATALOG_BYTES = 4 * 1024 * 1024;
    private final RuntimeManifest manifest;
    private final QuestVersionManifest profiles;
    private final VivecraftResolver vivecraft;
    public SpudzwareVrRuntime(Context context, RuntimeManifest manifest, QuestVersionManifest profiles) throws Exception {
        this(manifest, profiles, readCatalog(context));
    }
    public SpudzwareVrRuntime(RuntimeManifest manifest, QuestVersionManifest profiles, JSONObject catalog) {
        this.manifest = manifest; this.profiles = profiles; vivecraft = new VivecraftResolver(catalog, manifest, profiles);
    }
    private static JSONObject readCatalog(Context context) throws Exception {
        return readCatalog(context.getAssets().open("quest-vivecraft-components.json"));
    }
    static JSONObject readCatalog(InputStream source) throws Exception {
        try (InputStream in = source) {
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) != -1) { if (out.size() + n > MAX_CATALOG_BYTES) throw new IOException("VR component catalog too large"); out.write(b, 0, n); }
            return new JSONObject(out.toString("UTF-8"));
        }
    }
    public QuestVrRuntimeProfile resolve(JSONObject instance, JSONObject minecraft, ResolvedLoader loader, LoaderMetadata metadata) throws Exception {
        if (!instance.optString("loader", "vanilla").equals(loader.type) || !instance.getString("minecraftVersion").equals(minecraft.getString("id")))
            throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER, "BROKEN", "Resolved loader changed the selected instance");
        MinecraftVersionFamily family = new MinecraftVersionFamily(minecraft);
        if (!family.implemented) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.RENDERER, "PENDING", family.pendingReason());
        metadata.files.stage("Resolving " + loader.type + " Vivecraft/OpenXR composition", 0, 1);
        JSONObject recipe = vivecraft.recipe(minecraft, loader, metadata);
        QuestVrRuntimeProfile result = new QuestVrRuntimeProfile(minecraft, recipe, loader, manifest);
        QuestVrRuntimeProfile.requireSelection(instance, result.value);
        metadata.files.stage("VR runtime metadata resolved · " + result.value.getString("vivecraftVariant")
            + " · " + QuestVivecraftSelection.explanation(recipe.optJSONObject("vivecraftSelection")), 1, 1);
        return result;
    }
    /** A pack's reviewed composition can be installed against the independently resolved FML launcher. */
    public static QuestVrRuntimeProfile reviewedPack(JSONObject instance,JSONObject minecraft,ResolvedLoader loader,
                                                    RuntimeManifest manifest,JSONObject recipe)throws Exception {
        if(!QuestVRCompatibilityResolver.selectable(recipe)||!loader.type.equals(recipe.optString("loaderType"))
            ||!loader.version.equals(recipe.optString("loaderVersion"))||loader.launch==null)
            throw new IOException("Reviewed modpack runtime no longer matches the selected loader.");
        QuestRuntimeContract.validate(recipe,manifest,minecraft);
        QuestHostLoaderContract.validate(loader.type,loader.version,recipe,loader.launch);
        QuestVrRuntimeProfile result=new QuestVrRuntimeProfile(minecraft,recipe,loader,manifest);
        QuestVrRuntimeProfile.requireSelection(instance,result.value);
        return result;
    }
    public static void cacheRecipe(Context context, QuestVrRuntimeProfile profile) throws Exception {
        String key = profile.value.getString("minecraftVersion") + "/" + profile.value.getString("loaderType") + "/" + profile.value.getString("loaderVersion");
        String hash = RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        JSONObject cached = new JSONObject(profile.recipe.toString()).put("cachedAt", System.currentTimeMillis())
            .put("runtimeCatalogRevision", profile.value.optInt("runtimeCatalogRevision"));
        RuntimeFiles.write(new File(context.getFilesDir(), "quest-public-runtime-profiles/" + hash + ".json"), cached);
    }
    public static JSONObject cachedRecipe(Context context, String mc, String type, String version, RuntimeManifest manifest, JSONObject minecraft) throws Exception {
        if (version == null) version = "";
        String key = mc + "/" + type + "/" + version;
        String hash = RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        File file = new File(context.getFilesDir(), "quest-public-runtime-profiles/" + hash + ".json");
        if (!file.isFile()) return null;
        try {
            JSONObject recipe = RuntimeFiles.object(file);
            long age = System.currentTimeMillis() - recipe.optLong("cachedAt");
            if (age < 0 || age > 600000 || recipe.optInt("runtimeCatalogRevision") != manifest.data.optInt("revision") || !mc.equals(recipe.optString("minecraftVersion"))
                || !type.equals(recipe.optString("loaderType")) || !version.equals(recipe.optString("loaderVersion"))) return null;
            QuestRuntimeContract.validate(recipe, manifest, minecraft); return recipe;
        } catch (IOException | JSONException invalid) { return null; }
    }
    public static JSONObject install(QuestVrRuntimeProfile profile, RuntimeFiles files, File cache, File stage, JSONArray activeMods, long deadline) throws Exception {
        files.stage("Installing reviewed Vivecraft mobile OpenXR component · "
            + QuestVivecraftSelection.explanation(profile.recipe.optJSONObject("vivecraftSelection")), 0, 1);
        JSONObject artifact = profile.recipe.getJSONObject("questVivecraft");
        File original = files.fetch(artifact, deadline);
        File mobile = VrArchivePort.install(original, new File(cache, "vr-ports"), artifact, profile.recipe.getJSONObject("adapterContract"), deadline);
        String name = ContentPolicy.fileName("Vivecraft-" + profile.value.getString("minecraftVersion") + "-mobile.jar");
        activeMods.put(new JSONObject().put("filename", name).put("source", mobile.getAbsolutePath()));
        JSONArray required = profile.recipe.getJSONArray("requiredMods");
        for (int i = 0; i < required.length(); i++) {
            JSONObject a = required.getJSONObject(i); File f = files.fetch(a, deadline); MobileModPolicy.inspect(f);
            activeMods.put(new JSONObject().put("filename", ContentPolicy.fileName(a.getString("filename"))).put("source", f.getAbsolutePath()));
        }
        File controller = new File(stage, "quest-controllers.json"), config = new File(stage, "quest-vr-runtime.json");
        RuntimeFiles.write(controller, profile.value.getJSONObject("controllerBindings"));
        JSONObject installed = new JSONObject(profile.value.toString()).put("workingDirectory", new File(stage.getParentFile().getParentFile().getParentFile(), "game").getAbsolutePath())
            .put("vivecraftInstalledFile", name)
            .put("vivecraftInstalledSha256", RuntimeFiles.sha256(mobile, deadline)).put("questSessionPatch", VrArchivePort.revision(artifact)).put("controllerConfig", controller.getAbsolutePath())
            .put("runtimeConfig", config.getAbsolutePath()).put("nativeLibraryNames", nativeNames(profile.recipe.getJSONArray("nativeLibraries")));
        RuntimeFiles.write(config, installed);
        files.stage("Vivecraft, controller bindings and explicit compatibility components installed", 1, 1);
        return installed;
    }
    private static JSONArray nativeNames(JSONArray libraries) throws Exception {
        JSONArray out = new JSONArray(); for (int i = 0; i < libraries.length(); i++) out.put(libraries.getJSONObject(i).getString("filename")); return out;
    }
    public static JSONArray translatedArtifacts(JSONObject installed) throws Exception {
        JSONArray out = new JSONArray();
        JSONObject bridge = installed.optJSONObject("compatibilityRuntime");
        if (bridge != null && bridge.optString("type").equals("SINYTRA_CONNECTOR"))
            out.put(new JSONObject().put("filename", installed.getString("vivecraftInstalledFile")).put("sha256", installed.getString("vivecraftInstalledSha256")));
        return out;
    }
    public static void appendJvm(List<String> args, JSONObject profile, File nativeDir) throws Exception {
        String lib = nativeDir.getAbsolutePath();
        Collections.addAll(args, "-Dorg.lwjgl.openxr.libname=" + lib + "/libspudzware_openxr.so", "-Dorg.lwjgl.openxr.explicitInit=false",
            "-Dspudzware.vr.profile=" + profile.getString("runtimeConfig"), "-Dspudzware.vr.controllers=" + profile.getString("controllerConfig"),
            "-Dspudzware.vr.loader=" + profile.getString("loaderType"), "-Dspudzware.vr.loaderVersion=" + profile.getString("loaderVersion"));
    }
}
