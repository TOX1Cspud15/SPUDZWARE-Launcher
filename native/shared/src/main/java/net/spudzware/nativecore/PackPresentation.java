package net.spudzware.nativecore;

import org.json.*;
import java.util.*;
import net.spudzware.nativecore.runtime.RuntimeLog;

/** Public pack states come from the worker, with resolver internals kept in Details. */
public final class PackPresentation {
    private PackPresentation() {}
    public static String advertisedLoaders(JSONObject result) {
        LinkedHashSet<String> loaders=new LinkedHashSet<>();
        for(String key:new String[]{"display_categories","categories"}){
            JSONArray values=result.optJSONArray(key);
            if(values==null)continue;
            for(int i=0;i<values.length();i++){
                String loader=values.optString(i);
                if(net.spudzware.nativecore.runtime.ModpackReleasePolicy.questLoader(loader))
                    loaders.add(loader.toUpperCase(Locale.ROOT));
            }
        }
        return loaders.isEmpty()?"Loader shown in review":String.join(" / ",loaders);
    }
    public static String reviewedTarget(JSONObject plan,JSONObject instance) {
        JSONObject pack=plan==null?null:plan.optJSONObject("packRequirements");
        if(pack!=null)return "PACK REQUIREMENTS: Minecraft "+pack.optString("minecraftVersion")+" · "
            +pack.optString("loader").toUpperCase(Locale.ROOT)+" "+pack.optString("loaderVersion")+" · Quest ARM64";
        if(instance==null)return "TARGET: Unknown · Quest ARM64";
        return "TARGET: "+instance.optString("name")+" · MC "+instance.optString("minecraftVersion")+" · "
            +instance.optString("loader")+" · Quest ARM64";
    }
    public static boolean pending(JSONObject instance) {
        return instance != null && !instance.optString("modpackProjectId").isEmpty()
            && !Arrays.asList("READY", "CONTENT READY").contains(instance.optString("modpackInstallState"));
    }
    public static String label(JSONObject instance) {
        if (instance == null) return "Select an instance";
        if (NativeOperations.activeInstance(instance.optString("id"))) return NativeOperations.instancePhase(instance.optString("id"));
        String state = instance.optString("modpackInstallState", "INTERRUPTED");
        if (state.equals("RESUME REQUIRED")) return "INTERRUPTED";
        if (state.equals("SETTING UP")) return "SETUP QUEUED";
        return state;
    }
    public static List<String> actions(JSONObject job) {
        boolean active = job.optBoolean("workerActive");
        if (job.optString("kind").equals("server")) return active ? Arrays.asList("cancel", "host") : Arrays.asList("host");
        if (active) return Arrays.asList("pause", "cancel");
        String state = job.optString("status");
        if (Arrays.asList("READY", "CONTENT READY").contains(state)) return Arrays.asList("open");
        if (state.equals("NEEDS ATTENTION")) return Arrays.asList("resolve", "review", "cancel", "remove");
        if (state.equals("FAILED")) return Arrays.asList("retry", "review", "cancel", "remove");
        if (state.equals("CANCELLED")) return Arrays.asList("resume", "review", "remove");
        return Arrays.asList("resume", "review", "cancel", "remove");
    }
    public static String title(String action) {
        switch (action) {
            case "pause": return "PAUSE";
            case "cancel": return "CANCEL";
            case "resume": return "RESUME";
            case "retry": return "RETRY";
            case "resolve": return "RESOLVE";
            case "review": return "REVIEW";
            case "remove": return "REMOVE INCOMPLETE INSTANCE";
            case "host": return "OPEN LOCAL HOSTING";
            default: return "OPEN INSTANCE";
        }
    }
    public static String title(String action, JSONObject job) {
        return action.equals("remove") && !job.optString("kind").equals("modpack") ? "REMOVE DOWNLOAD ENTRY" : title(action);
    }
    public static String issue(String raw) {
        String value = raw == null ? "" : raw;
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("loader mismatch") || lower.contains("cannot be loaded")) return "A staged mod does not support the selected loader.";
        if (lower.contains("minecraft") && (lower.contains("conflict") || lower.contains("needs"))) return "A staged mod requires a different Minecraft version.";
        if (lower.contains("included twice") || lower.contains("duplicate mod") || lower.contains("mod conflict")) return "Two top-level versions of a mod were found.";
        if (lower.contains("dependency missing")) return "A required mod dependency is missing.";
        if (lower.contains("breaks") || lower.contains("dependency version conflict") || lower.contains("incompatible mods")) return "Some staged mods have incompatible requirements.";
        if (lower.contains("ownership") || lower.contains("microsoft") || lower.contains("java edition")) return "Connect Microsoft and verify Minecraft Java ownership before installing its runtime.";
        if (lower.contains("cancelled") || lower.contains("canceled")) return "Installation stopped. Verified downloads remain available.";
        if (lower.contains("timeout") || lower.contains("timed out") || lower.contains("network")) return "The download could not finish. Check your connection and retry.";
        if (value.startsWith("{") || value.startsWith("[") || value.length() > 300) return "This installation needs review. Open technical details for the recorded error.";
        String clean = RuntimeLog.safe(value).replace('\n', ' ').trim();
        return clean.isEmpty() ? "Review this installation to continue." : clean.length() > 100 ? clean.substring(0, 97) + "…" : clean;
    }
    public static String summary(JSONObject proposal) {
        StringBuilder out = new StringBuilder("Minecraft ").append(proposal.optString("minecraftVersion")).append(" · ")
            .append(proposal.optString("loader")).append(' ').append(proposal.optString("loaderVersion"));
        out.append("\n\n").append(proposal.optBoolean("recommended") ? "RESOLUTION READY" : "AUTOMATIC RESOLUTION NOT RECOMMENDED");
        JSONArray removals = proposal.optJSONArray("removals");
        if (removals != null) for (int n = 0; n < Math.min(8, removals.length()); n++) {
            JSONObject row = removals.optJSONObject(n); if (row == null) continue;
            out.append("\n\nRemove: ").append(row.optString("modId", row.optString("filename"))).append("\n").append(issue(row.optString("reason")));
        }
        JSONArray facts = proposal.optJSONArray("facts"); int nested = 0, required = 0, optional = 0;
        if (facts != null) for (int n = 0; n < facts.length(); n++) { JSONObject row = facts.optJSONObject(n); if (row == null) continue;
            if (row.optBoolean("nested")) nested++;
            JSONObject deps = row.optJSONObject("depends"); if (deps != null) required += deps.length();
            JSONObject soft = row.optJSONObject("recommends"); if (soft != null) optional += soft.length();
            soft = row.optJSONObject("_checkedOptional"); if (soft != null) optional += soft.length();
        }
        out.append("\n\nGraph checked: ").append(required).append(" required · ").append(optional).append(" optional · ").append(nested).append(" embedded modules.");
        out.append("\n\n").append(proposal.optString("summary"));
        out.append("\n\nResolve only reviews files. Apply changes the staged instance only, rechecks the remaining mods and records exact hashes. Your original pack, worlds and shared cache are preserved.");
        return out.toString();
    }
}
