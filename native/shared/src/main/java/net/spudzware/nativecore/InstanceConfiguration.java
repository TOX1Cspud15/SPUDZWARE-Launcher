package net.spudzware.nativecore;

import net.spudzware.nativecore.runtime.RuntimeLease;
import net.spudzware.nativecore.runtime.SpudzwareMinecraftRuntime;
import net.spudzware.nativecore.runtime.loader.LoaderMetadata;
import org.json.*;
import java.io.IOException;
import java.util.Arrays;

/** A reviewed configuration is a draft until Apply; neither operation installs files. */
public final class InstanceConfiguration {
    private InstanceConfiguration() {}

    public static JSONObject draft(JSONObject original, String minecraft, String loader,
                                    String loaderVersion, JSONObject questProfile, int javaMajor) throws Exception {
        ContentPolicy.minecraftId(minecraft);
        if (!Arrays.asList(ContentPolicy.LOADERS).contains(loader)) throw new IOException("Unknown loader.");
        String version = loader.equals("vanilla") ? "" : LoaderMetadata.version(loaderVersion);
        JSONObject next = new JSONObject(original.toString());
        boolean changed = !minecraft.equals(original.optString("minecraftVersion"))
            || !loader.equals(original.optString("loader")) || !version.equals(original.optString("loaderVersion"));
        next.put("minecraftVersion", minecraft).put("loader", loader).put("loaderVersion", version)
            .put("versionMode", "MANUAL").put("loaderMode", "MANUAL");
        if (changed) {
            next.remove("knownGoodStack"); next.remove("resolvedLoaderVersion");
            next.put("installState", "UPDATE_AVAILABLE").put("validationState", new JSONObject()
                .put("filesVerified", false).put("gameLaunchVerified", false).put("physicalDeviceVerified", false));
        }
        if (questProfile != null) {
            if (!QuestVRCompatibilityResolver.selectable(questProfile)
                || !minecraft.equals(questProfile.optString("minecraftVersion"))
                || !loader.equals(questProfile.optString("loaderType"))
                || !version.equals(questProfile.optString("loaderVersion")))
                throw new IOException("The resolved Quest profile does not match your selection.");
            next = QuestVRCompatibilityResolver.select(next, questProfile, "MANUAL");
        } else {
            next.put("javaRuntime", new JSONObject().put("majorVersion", javaMajor));
            if (changed) next.put("runtimeProfile", new JSONObject().put("complete", false).put("status", "NOT_INSTALLED"));
        }
        return next;
    }

    public static JSONObject apply(NativeInstances instances, JSONObject original, JSONObject draft) throws Exception {
        String id = original.getString("id");
        if (!id.equals(draft.getString("id"))) throw new IOException("Instance identity changed; review again.");
        try (RuntimeLease ignored = RuntimeLease.acquire(instances.directory(id))) {
            synchronized (instances) {
                JSONObject selected = instances.selected("");
                if (selected == null || !id.equals(selected.optString("id"))
                    || !SpudzwareMinecraftRuntime.selectionFingerprint(original)
                        .equals(SpudzwareMinecraftRuntime.selectionFingerprint(instances.get(id))))
                    throw new IOException("The instance changed while you were reviewing. Open the picker again.");
                // Keep unrelated settings edited while the resolver was running.
                JSONObject current = instances.get(id), next = new JSONObject(current.toString());
                for (String key : new String[]{"minecraftVersion","loader","loaderVersion","versionMode","loaderMode",
                    "javaRuntime","runtimeProfile","renderer","questStack","platform","vr","installState","validationState"})
                    if (draft.has(key)) next.put(key, draft.get(key));
                next.remove("knownGoodStack"); next.remove("resolvedLoaderVersion");
                if (draft.has("knownGoodStack")) next.put("knownGoodStack", draft.get("knownGoodStack"));
                instances.replace(id, next); instances.select(id);
                return next;
            }
        }
    }
}
