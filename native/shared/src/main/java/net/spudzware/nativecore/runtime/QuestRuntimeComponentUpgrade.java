package net.spudzware.nativecore.runtime;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Base64;

/** Update the active Quest receipt and its component together, under the instance lease. */
final class QuestRuntimeComponentUpgrade {
    interface Validator { void validate(JSONObject receipt) throws Exception; }

    private QuestRuntimeComponentUpgrade() {}

    static JSONObject install(File filesRoot, File instance, JSONObject previous, File mobile, String revision,
                              long deadline, Validator validator) throws Exception {
        File pointer = new File(ManagedRuntimePaths.runtimeBase(instance), "current.json");
        JSONObject active = RuntimeFiles.object(pointer);
        String generation = previous.getString("generation");
        if (!generation.equals(active.getString("generation")))
            throw new IOException("Active Quest runtime changed during the component update. Press Play again.");

        File dir = ManagedRuntimePaths.generation(instance, generation);
        JSONObject receipt = new JSONObject(previous.toString());
        JSONObject vr = receipt.getJSONObject("questVrRuntime");
        File priorConfig = new File(vr.getString("runtimeConfig"));
        File config = new File(dir, "quest-vr-runtime.json");
        File managed = new File(dir, "managed-mods.json");
        File target = RuntimeFiles.safe(new File(instance, "game/mods"), vr.getString("vivecraftInstalledFile"));
        String oldHash = vr.getString("vivecraftInstalledSha256");
        String hash = RuntimeFiles.sha256(mobile, deadline);

        // A content-only generation may inherit the earlier VR config. Write a new copy
        // inside the active generation and point its receipt and repair records there.
        vr.put("runtimeConfig", config.getAbsolutePath()).put("vivecraftInstalledSha256", hash).put("questSessionPatch", revision);
        JSONObject mods = RuntimeFiles.object(managed).put(target.getName(), hash);
        File stagedConfig = new File(dir, "session-upgrade-config.json");
        File stagedManaged = new File(dir, "session-upgrade-mods.json");
        File stagedReceipt = new File(dir, "session-upgrade-receipt.json");
        File stagedPin = new File(dir, "session-upgrade-pin.json");
        String prefix = RuntimeFiles.relative(instance, dir) + "/";
        try {
            RuntimeFiles.write(stagedConfig, vr);
            RuntimeFiles.write(stagedManaged, mods);
            try (InstanceTransaction tx = new InstanceTransaction(instance, "runtime", deadline)) {
                tx.put("game/mods/" + target.getName(), mobile, false, oldHash);
                tx.put(prefix + config.getName(), stagedConfig, false, pin(config, deadline));
                tx.put(prefix + managed.getName(), stagedManaged, false, pin(managed, deadline));
                restamp(filesRoot, receipt, target, target, deadline, revision);
                restamp(filesRoot, receipt, priorConfig, config, deadline, null);
                restamp(filesRoot, receipt, managed, managed, deadline, null);
                validator.validate(receipt);

                RuntimeFiles.write(stagedReceipt, receipt);
                RuntimeFiles.write(stagedPin, new JSONObject().put("sha256", RuntimeFiles.sha256(stagedReceipt, deadline)));
                for (String name : new String[]{"installed.json", "receipt-recovery.json", "receipt-recovery-pin.json"}) {
                    File record = new File(dir, name);
                    tx.put(prefix + name, name.equals("receipt-recovery-pin.json") ? stagedPin : stagedReceipt,
                        false, pin(record, deadline));
                }
                RuntimeFiles.write(pointer, active.put("transactionToken", tx.token));
                tx.commit();
            }
        } finally {
            for (File staged : new File[]{stagedConfig, stagedManaged, stagedReceipt, stagedPin})
                Files.deleteIfExists(staged.toPath());
        }
        return receipt;
    }

    private static String pin(File file, long deadline) throws Exception {
        return file.isFile() ? RuntimeFiles.sha256(file, deadline) : null;
    }

    private static void restamp(File root, JSONObject receipt, File prior, File next, long deadline, String revision)
        throws Exception {
        String oldPath = RuntimeFiles.relative(root, prior);
        String path = RuntimeFiles.relative(root, next);
        String hash = RuntimeFiles.sha256(next, deadline);
        JSONArray files = receipt.getJSONArray("files"), sources = receipt.getJSONArray("repairSources");
        boolean stamped = false;
        for (int i = 0; i < files.length(); i++) {
            JSONObject row = files.getJSONObject(i);
            if (oldPath.equals(row.getString("path"))) {
                row.put("path", path).put("sha256", hash).put("size", next.length());
                stamped = true;
            }
        }
        if (!stamped) throw new IOException("Missing installed Quest component record: " + prior.getName());

        JSONObject source = null;
        for (int i = 0; i < sources.length(); i++) {
            JSONObject row = sources.getJSONObject(i);
            if (oldPath.equals(row.getString("path"))) {
                source = row;
                break;
            }
        }
        if (revision != null) {
            if (source == null) throw new IOException("Missing Vivecraft recovery record");
            source.getJSONObject("artifact").put("questSessionPatch", revision);
        } else {
            if (source == null) {
                source = new JSONObject();
                sources.put(source);
            }
            source.put("path", path).put("artifact", new JSONObject().put("repairType", "INLINE_BYTES")
                .put("checksum", hash).put("bytes", Base64.getEncoder().encodeToString(Files.readAllBytes(next.toPath()))));
        }
    }
}
