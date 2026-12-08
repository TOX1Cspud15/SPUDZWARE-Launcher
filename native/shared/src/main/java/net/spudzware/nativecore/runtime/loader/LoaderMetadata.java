package net.spudzware.nativecore.runtime.loader;

import net.spudzware.nativecore.PublicMetadataCache;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Public metadata cache; executable artifacts still require upstream checksums. */
public final class LoaderMetadata {
    public final RuntimeFiles files;
    public final long deadline;
    private final PublicMetadataCache cache;
    public String source = "UPSTREAM";
    public LoaderMetadata(RuntimeFiles files, File directory, long deadline) {
        this.files = files; this.deadline = deadline;
        cache = new PublicMetadataCache(directory);
    }
    public byte[] bytes(String url) throws Exception {
        files.check(deadline); RuntimeFiles.url(url);
        long now = System.currentTimeMillis();
        byte[] fresh = null;
        try { fresh = cache.read(url, now, 600000); } catch (Exception ignored) {}
        if (fresh != null) { source = "CACHED"; return fresh; }
        try {
            byte[] value = files.read(url, 4 * 1024 * 1024, deadline);
            try{cache.write(url, value, now);}catch(IOException ignored){} source = "UPSTREAM"; return value;
        } catch (Exception failure) {
            files.check(deadline);
            byte[] old = null;
            try { old = cache.read(url, now, 7L * 24 * 60 * 60 * 1000); } catch (Exception ignored) {}
            if (old == null) throw failure;
            source = "OFFLINE_CACHE"; return old;
        }
    }
    public Object json(String url) throws Exception {
        Object value = new JSONTokener(new String(bytes(url), StandardCharsets.UTF_8)).nextValue();
        if (!(value instanceof JSONObject) && !(value instanceof JSONArray)) throw new IOException("Invalid loader metadata");
        return value;
    }
    public static String version(String value) throws IOException {
        if (value == null || !value.matches("[A-Za-z0-9_.+\\-]{1,96}") || value.contains("..")) throw new IOException("Invalid loader version");
        return value;
    }
    public static boolean stable(String version) { return !version.toLowerCase(Locale.ROOT).matches(".*(alpha|beta|snapshot|preview|rc).*"); }
    public static int compare(String a, String b) {
        String[] aa = a.split("[^0-9]+"), bb = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(aa.length, bb.length); i++) {
            long x = number(i < aa.length ? aa[i] : ""), y = number(i < bb.length ? bb[i] : "");
            int n = Long.compare(x, y); if (n != 0) return n;
        }
        return a.compareTo(b);
    }
    private static long number(String s) { try { return Long.parseLong(s); } catch (Exception ignored) { return 0; } }
    public static JSONArray ordered(Collection<String> items) throws Exception {
        ArrayList<String> sorted = new ArrayList<>(new LinkedHashSet<>(items));
        sorted.sort((a,b) -> -compare(a,b)); JSONArray out = new JSONArray();
        for (String item : sorted) out.put(new JSONObject().put("version", version(item)).put("stable", stable(item)));
        return out;
    }
    public static String choose(JSONArray choices, String requested) throws Exception {
        if(choices.length()==0)throw new UpstreamLoaderUnavailableException();
        if (requested != null && !requested.isEmpty()) {
            version(requested);
            for (int i=0; i<choices.length(); i++) if (requested.equals(choices.getJSONObject(i).getString("version"))) return requested;
            throw new IOException("Selected loader version is not available for this Minecraft version");
        }
        for (int i=0; i<choices.length(); i++) if (choices.getJSONObject(i).optBoolean("stable")) return choices.getJSONObject(i).getString("version");
        throw new IOException("No stable loader release; select a prerelease explicitly if intended");
    }
}
