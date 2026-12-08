package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.QuestDiscovery;
import net.spudzware.nativecore.runtime.ModDependencyGraph;
import net.spudzware.nativecore.runtime.RuntimeManifest;
import net.spudzware.nativecore.runtime.loader.ResolvedLoader;
import org.json.*;
import java.io.IOException;
import java.time.Instant;
import java.util.*;

/** Release availability, reviewed Android ABI compatibility and headset acceptance are separate facts. */
public final class QuestVivecraftSelection {
    private QuestVivecraftSelection() {}

    public static List<JSONObject> published(JSONArray releases) throws Exception {
        List<JSONObject> result = new ArrayList<>();
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.getJSONObject(i);
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) continue;
            Instant.parse(release.getString("published_at"));
            result.add(release);
        }
        result.sort((a, b) -> Instant.parse(b.optString("published_at")).compareTo(Instant.parse(a.optString("published_at"))));
        return result;
    }

    /** The JAR's declaration is authoritative; release titles, tags and filenames are not game requirements. */
    public static JSONObject fabric(JSONObject mod, String minecraft, String loader, String loaderVersion) throws Exception {
        if (!"vivecraft".equals(mod.optString("id"))) throw new IOException("Published artifact is not Vivecraft");
        JSONObject depends = mod.getJSONObject("depends");
        if (!ModDependencyGraph.compatible(minecraft, depends.get("minecraft"))) throw new IOException("Published Vivecraft declares another Minecraft generation");
        if (loader.equals("fabric") && !loaderVersion.isEmpty() && depends.has("fabricloader")
            && !ModDependencyGraph.compatible(loaderVersion, depends.get("fabricloader")))
            throw new IOException("Published Vivecraft requires Fabric " + depends.get("fabricloader") + ", selected " + loaderVersion);
        return depends;
    }

    public static JSONObject report(String minecraft, String loader, JSONObject component, JSONObject official,
                                    String officialState, String policy, String reason, boolean complete) throws Exception {
        JSONObject artifact = component.getJSONObject("artifact");
        String availability = officialState.equals("UNAVAILABLE") || officialState.equals("OFFLINE_CACHE") ? "UNKNOWN"
            : official == null ? "NOT_LISTED" : "AVAILABLE";
        return new JSONObject().put("minecraftVersion", minecraft).put("selectedLoader", loader)
            .put("officialProjectId", QuestDiscovery.PROJECT).put("officialMetadataState", officialState)
            .put("officialAvailability", availability)
            .put("officialRelease", official == null ? JSONObject.NULL : official)
            .put("officialVivecraftAvailable", official != null)
            .put("selectedQuestArtifact", new JSONObject(artifact.toString()))
            .put("versionExplanation", "Selected Quest artifact " + artifact.optString("version")
                + (official == null ? "; no current official release match was established. " : "; official release for this selection: " + official.optString("version") + ". ")
                + "The reviewed Android/EGL/OpenXR adaptation and its native ABI are required; desktop release availability alone cannot replace them.")
            .put("policy", policy).put("reason", reason).put("questDiscoveryComplete", complete)
            .put("questNativeContractRequired", true).put("questGameplayVerified", false);
    }

    /** Select an actual managed ARM64 runtime satisfying the complete declared Java constraint. */
    public static int javaVersion(JSONObject depends, int minecraftMinimum, RuntimeManifest manifest, ResolvedLoader loader) throws Exception {
        int minimum = loader == null ? minecraftMinimum : loader.javaRequired(minecraftMinimum), best = Integer.MAX_VALUE;
        JSONArray runtimes = manifest.data.getJSONArray("javaRuntimes");
        Object constraint = depends.opt("java");
        for (int i = 0; i < runtimes.length(); i++) {
            JSONObject runtime = runtimes.getJSONObject(i); int major = runtime.getInt("majorVersion");
            if (runtime.optString("abi").equals("arm64-v8a") && major >= minimum
                && (constraint == null || ModDependencyGraph.compatible(Integer.toString(major), constraint))) best = Math.min(best, major);
        }
        if (best == Integer.MAX_VALUE) throw new IOException("No managed Android ARM64 Java runtime satisfies Vivecraft's declared Java requirement " + constraint + " and Minecraft/loader minimum " + minimum);
        return best;
    }

    public static String explanation(JSONObject selection) {
        return selection == null ? "" : selection.optString("versionExplanation") + " " + selection.optString("reason");
    }
}
