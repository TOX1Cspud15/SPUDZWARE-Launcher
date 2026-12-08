package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.NativeInstances;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Settings are written on explicit preset/custom selection, never forced on every launch. */
public final class RuntimePerformanceSettings {
    public static final String[] PRESETS={"BATTERY / LOW","BALANCED","QUALITY","CUSTOM"};
    private RuntimePerformanceSettings() {}
    public static JSONObject preset(int mode,boolean quest,boolean newerHeadset)throws Exception {
        if(mode<0||mode>2)throw new IOException("Choose a preset or enter custom distances.");
        int[] render=quest?(newerHeadset?new int[]{6,10,14}:new int[]{4,6,10}):new int[]{6,10,14};int[] simulation=quest?new int[]{4,5,6}:new int[]{4,6,8};
        return new JSONObject().put("mode",PRESETS[mode]).put("renderDistance",render[mode]).put("simulationDistance",simulation[mode]).put("fancyGraphics",mode>0).put("graphicsMode",mode>0?1:0).put("clouds",mode>1?"fast":"off").put("particles",mode==0?"1":"0");
    }
    public static void save(NativeInstances instances,JSONObject selected,JSONObject settings)throws Exception {
        int render=settings.getInt("renderDistance"),simulation=settings.getInt("simulationDistance");if(render<2||render>24||simulation<2||simulation>Math.min(render,12))throw new IOException("Render distance: 2–24; simulation: 2–12 and no greater than render distance.");
        String id=selected.getString("id");try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(id))){JSONObject current=instances.get(id);File options=new File(instances.gameDirectory(id),"options.txt");LinkedHashMap<String,String> changes=new LinkedHashMap<>();changes.put("renderDistance",Integer.toString(render));changes.put("simulationDistance",Integer.toString(simulation));
            if(settings.has("fancyGraphics"))changes.put("fancyGraphics",Boolean.toString(settings.getBoolean("fancyGraphics")));if(settings.has("graphicsMode"))changes.put("graphicsMode",Integer.toString(settings.getInt("graphicsMode")));for(String key:new String[]{"clouds","particles"})if(settings.has(key))changes.put(key,settings.getString(key));
            String original=options.isFile()?new String(Files.readAllBytes(options.toPath()),StandardCharsets.UTF_8):"";if(original.length()>1024*1024)throw new IOException("Minecraft options file exceeds the safety limit.");String result=merge(original,changes);File stage=new File(instances.directory(id),"performance-options.tmp");stage.getParentFile().mkdirs();Files.write(stage.toPath(),result.getBytes(StandardCharsets.UTF_8));
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(15);String old=options.isFile()?RuntimeFiles.sha256(options,deadline):null;
            try(InstanceTransaction transaction=new InstanceTransaction(instances.directory(id),"content",deadline)){transaction.put("game/options.txt",stage,true,old);current.put("runtimePerformance",settings).put("performanceProfile",settings.optString("mode","CUSTOM")).put("contentRevision",transaction.token);instances.replace(id,current);transaction.commit();}stage.delete();}
    }
    private static final String BATTERY_RESTORE = "batterySaverRestore";
    private static final Map<String,String> BATTERY_OPTIONS = Map.of(
        "maxFps", "30", "renderDistance", "6", "simulationDistance", "4");

    public static boolean batterySaverEnabled(JSONObject instance) {
        return instance.optJSONObject(BATTERY_RESTORE) != null;
    }

    public static boolean toggleBatterySaver(NativeInstances instances, String id) throws Exception {
        File directory = instances.directory(id);
        try (RuntimeLease lease = RuntimeLease.acquire(directory)) {
            JSONObject current = instances.get(id);
            File options = new File(instances.gameDirectory(id), "options.txt");
            boolean existed = options.isFile();
            if (options.length() > 1024 * 1024) throw new IOException("Minecraft options file exceeds the safety limit.");
            String original = existed ? new String(Files.readAllBytes(options.toPath()), StandardCharsets.UTF_8) : "";
            JSONObject backup = current.optJSONObject(BATTERY_RESTORE);
            boolean enable = backup == null;
            String updated;
            if (enable) {
                backup = new JSONObject();
                for (String key : BATTERY_OPTIONS.keySet()) backup.put(key, JSONObject.NULL);
                for (String line : original.split("\\r?\\n")) {
                    int colon = line.indexOf(':');
                    if (colon < 0) continue;
                    String key = line.substring(0, colon);
                    if (BATTERY_OPTIONS.containsKey(key)) backup.put(key, line.substring(colon + 1));
                }
                updated = merge(original, BATTERY_OPTIONS);
                current.put(BATTERY_RESTORE, backup);
            } else {
                Map<String,String> restore = new LinkedHashMap<>();
                for (String key : BATTERY_OPTIONS.keySet()) {
                    if (!backup.isNull(key)) restore.put(key, backup.getString(key));
                }
                StringBuilder kept = new StringBuilder();
                for (String line : original.split("\\r?\\n")) {
                    int colon = line.indexOf(':');
                    if (colon >= 0 && BATTERY_OPTIONS.containsKey(line.substring(0, colon))) continue;
                    if (!line.isEmpty()) kept.append(line).append('\n');
                }
                updated = merge(kept.toString(), restore);
                current.remove(BATTERY_RESTORE);
            }
            File stage = File.createTempFile("battery-options-", ".tmp", directory);
            try {
                Files.write(stage.toPath(), updated.getBytes(StandardCharsets.UTF_8));
                long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(15);
                String prior = existed ? RuntimeFiles.sha256(options, deadline) : null;
                try (InstanceTransaction transaction = new InstanceTransaction(directory, "content", deadline)) {
                    transaction.put("game/options.txt", stage, true, prior);
                    current.put("contentRevision", transaction.token);
                    instances.replace(id, current);
                    transaction.commit();
                }
            } finally {
                Files.deleteIfExists(stage.toPath());
            }
            return enable;
        }
    }

    public static String merge(String original,Map<String,String> changes){StringBuilder result=new StringBuilder();Set<String> written=new HashSet<>();for(String line:original.split("\\r?\\n")){int colon=line.indexOf(':');String key=colon<0?"":line.substring(0,colon);if(changes.containsKey(key)){if(written.add(key))result.append(key).append(':').append(changes.get(key)).append('\n');}else if(!line.isEmpty())result.append(line).append('\n');}for(Map.Entry<String,String> entry:changes.entrySet())if(written.add(entry.getKey()))result.append(entry.getKey()).append(':').append(entry.getValue()).append('\n');return result.toString();}
}
