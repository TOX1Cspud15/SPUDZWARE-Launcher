package net.spudzware.launcher.quest;

import net.spudzware.nativecore.QuestVRCompatibilityResolver;
import net.spudzware.nativecore.runtime.QuestRuntimeContract;
import net.spudzware.nativecore.runtime.RuntimeManifest;
import org.json.JSONObject;

/** Saving a recipe is not permission to execute it or evidence of visible VR gameplay. */
final class QuestCreationPolicy {
    static String problem(JSONObject recipe, RuntimeManifest manifest) {
        if (recipe == null) return "No exact pinned Quest runtime recipe. Resolve the selected loader first.";
        if ("vanilla".equals(recipe.optString("loaderType"))) return "Vanilla is unavailable for Quest VR. Choose Fabric or another available loader.";
        if (recipe.optString("status").equals("BROKEN")) return "Quest recipe revoked; existing data is preserved.";
        if (QuestVRCompatibilityResolver.verified(recipe)) return "";
        if (!recipe.optString("status").equals("EXPERIMENTAL")) return "No installable experimental Quest recipe is available.";
        try {
            // The same structural contract used by installation; never replace it with a status flag.
            QuestRuntimeContract.validate(recipe, manifest, null);
            for (int i=0;i<recipe.getJSONArray("nativeLibraries").length();i++)
                net.spudzware.nativecore.ContentPolicy.fileName(recipe.getJSONArray("nativeLibraries").getJSONObject(i).getString("filename"));
            JSONObject java=recipe.getJSONObject("javaRuntime"), artifact=java.getJSONObject("artifact");
            if (java.getInt("majorVersion")!=artifact.getInt("majorVersion") || !artifact.getString("abi").equals("arm64-v8a"))
                return "Pinned Java major/ARM64 ABI does not match this recipe.";
            return "";
        } catch (Exception invalid) {
            return "Incomplete or incompatible pinned Quest recipe: "+invalid.getMessage();
        }
    }
}
