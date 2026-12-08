package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.runtime.loader.*;
import org.json.*;

/** Vanilla VR retains its public selection and uses a declared, private mod bootstrap. */
public final class QuestVrBootstrap {
    private QuestVrBootstrap() {}

    public static JSONObject internalFabric(String minecraft, LoaderMetadata metadata) throws Exception {
        ResolvedLoader fabric = new LoaderRegistry().resolve("fabric", minecraft, "", metadata);
        return new JSONObject().put("type", "INTERNAL_FABRIC_BOOTSTRAP")
            .put("loaderType", "fabric").put("loaderVersion", fabric.version)
            .put("minecraftVersion", minecraft).put("launchMetadata", fabric.launch)
            .put("userSelectedLoader", "vanilla")
            .put("purpose", "Internal Vivecraft/OpenXR bootstrap; the instance remains Vanilla VR");
    }

    public static ResolvedLoader effective(ResolvedLoader selected, JSONObject recipe) throws Exception {
        if (!selected.type.equals("vanilla") || recipe == null) return selected;
        JSONObject bootstrap = recipe.optJSONObject("compatibilityRuntime");
        if (bootstrap == null || !bootstrap.optString("type").equals("INTERNAL_FABRIC_BOOTSTRAP")) return selected;
        JSONObject launch = new JSONObject(bootstrap.getJSONObject("launchMetadata").toString());
        require(bootstrap, recipe.getString("minecraftVersion"), launch);
        launch.put("spudzwareBootstrapLoaderType", "fabric")
            .put("spudzwareBootstrapLoaderVersion", bootstrap.getString("loaderVersion"));
        // The loader's public identity is still Vanilla. Its actual Knot entrypoint is explicit.
        return new ResolvedLoader("vanilla", "", launch, null, null);
    }

    public static void require(JSONObject bootstrap, String minecraft, JSONObject launch) throws Exception {
        if (!bootstrap.optString("loaderType").equals("fabric")
            || !bootstrap.optString("userSelectedLoader").equals("vanilla")
            || !bootstrap.optString("minecraftVersion").equals(minecraft)
            || !launch.optString("inheritsFrom").equals(minecraft)
            || !launch.optString("mainClass").equals("net.fabricmc.loader.impl.launch.knot.KnotClient")
            || !bootstrap.optString("loaderVersion").equals(launch.optString("spudzwareLoaderVersion")))
            throw new VrRuntimeFailure(VrRuntimeFailure.Stage.COMPATIBILITY, "BROKEN", "Internal Vanilla VR bootstrap does not match the selected Minecraft release");
        LoaderMetadata.version(bootstrap.getString("loaderVersion"));
    }
}
