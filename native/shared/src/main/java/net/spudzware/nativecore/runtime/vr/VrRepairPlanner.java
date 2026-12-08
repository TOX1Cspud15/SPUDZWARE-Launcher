package net.spudzware.nativecore.runtime.vr;

import net.spudzware.nativecore.runtime.*;
import org.json.*;
import java.io.*;
import java.util.*;

/** Plans only corrupt runtime-owned files. User worlds, settings and arbitrary mods are protected. */
public final class VrRepairPlanner {
    private VrRepairPlanner() {}
    public static JSONArray missing(JSONObject receipt, File filesRoot, File cache, File instance, long deadline) throws Exception {
        Map<String, JSONObject> sources = new HashMap<>(); JSONArray declared = receipt.optJSONArray("repairSources");
        if (declared != null) for (int i = 0; i < declared.length(); i++) { JSONObject row = declared.getJSONObject(i); sources.put(row.getString("path"), row.getJSONObject("artifact")); }
        Set<String> runtimeMods = new HashSet<>(); JSONObject vr = receipt.optJSONObject("questVrRuntime");
        if (vr != null) { runtimeMods.add(vr.getString("vivecraftInstalledFile")); JSONArray mods = vr.getJSONArray("requiredMods"); for (int i = 0; i < mods.length(); i++) runtimeMods.add(mods.getJSONObject(i).getString("filename")); }
        JSONObject recipe = receipt.optJSONObject("questRecipe");
        if (recipe != null) { JSONArray optional = recipe.getJSONArray("recommendedMods"); for (int i = 0; i < optional.length(); i++) runtimeMods.add(optional.getJSONObject(i).getString("filename")); }
        String runtimeRoot = new File(instance, "runtime4010").getCanonicalPath() + File.separator;
        String cacheRoot = cache.getCanonicalPath() + File.separator, modsRoot = new File(instance, "game/mods").getCanonicalPath() + File.separator;
        JSONArray repairs = new JSONArray(), rows = receipt.getJSONArray("files");
        for (int i = 0; i < rows.length(); i++) {
            if (Thread.currentThread().isInterrupted() || System.nanoTime() > deadline) throw new InterruptedIOException("Repair planning deadline");
            JSONObject row = rows.getJSONObject(i); File target = RuntimeFiles.safe(filesRoot, row.getString("path"));
            if (target.isFile() && target.length() == row.getLong("size") && RuntimeFiles.sha256(target, deadline).equals(row.getString("sha256"))) continue;
            String path = target.getCanonicalPath();
            boolean owned = path.startsWith(runtimeRoot) || path.startsWith(cacheRoot) || path.startsWith(modsRoot) && runtimeMods.contains(target.getName());
            if (!owned) throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VALIDATION, "BROKEN", "User file preserved: " + target.getName() + "; repair or disable that mod separately");
            JSONObject artifact = sources.get(row.getString("path"));
            if (artifact == null && path.startsWith(new File(cache, "assets/objects").getCanonicalPath() + File.separator)) {
                String hash = target.getName();
                if (!hash.matches("[a-f0-9]{40}")) throw new IOException("Invalid repair asset identity");
                artifact = new JSONObject().put("url", "https://resources.download.minecraft.net/" + hash.substring(0, 2) + "/" + hash).put("checksum", hash).put("size", row.getLong("size"));
            }
            repairs.put(new JSONObject(row.toString()).put("artifact", artifact == null ? new JSONObject().put("repairType", "FML_GENERATED") : artifact));
        }
        return repairs;
    }
    public static void inline(RuntimeFiles files, File target, long deadline) throws Exception {
        if (target.length() > 2 * 1024 * 1024) throw new IOException("Generated repair configuration too large");
        JSONObject source = new JSONObject().put("repairType", "INLINE_BYTES").put("checksum", RuntimeFiles.sha256(target, deadline))
            .put("bytes", Base64.getEncoder().encodeToString(java.nio.file.Files.readAllBytes(target.toPath())));
        files.recordRepairSource(target, source);
    }
    public static void restore(JSONObject source, File target, RuntimeFiles files, File cache, long deadline) throws Exception {
        String type = source.optString("repairType");
        if (type.equals("INLINE_BYTES")) {
            byte[] bytes = Base64.getDecoder().decode(source.getString("bytes"));
            if (bytes.length > 2 * 1024 * 1024) throw new IOException("Generated configuration repair budget exceeded");
            File part = new File(target + ".partial"); part.getParentFile().mkdirs(); try (OutputStream out = new FileOutputStream(part)) { out.write(bytes); }
            if (!RuntimeFiles.hash(part, source.getString("checksum"), deadline).equals(source.getString("checksum"))) throw new IOException("Generated configuration checksum mismatch");
            RuntimeFiles.move(part, target);
        } else if (type.equals("VIVECRAFT_PORT")) {
            JSONObject artifact = source.getJSONObject("upstreamArtifact"); File original = files.fetch(artifact, deadline);
            File port = VrArchivePort.installForRevision(original,new File(cache,"vr-ports"),artifact,
                source.getJSONObject("contract"),deadline,source.optString("questSessionPatch"));
            RuntimeFiles.copy(port, target);
        } else if (type.isEmpty()) files.install(source, target, deadline);
        else throw new IOException("This generated component needs its selected loader client processors");
    }
}
