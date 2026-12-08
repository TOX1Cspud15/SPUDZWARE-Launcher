package net.spudzware.nativecore;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** The same original SPUDZWARE vector-world covers bundled by the desktop UI. */
public final class BuiltinArtwork {
    private BuiltinArtwork() {}
    public static final String[] IDS = {"meadow", "twilight", "mesa", "frost", "vanilla", "fabric", "forge", "neoforge", "quilt", "survival", "creative", "modded", "shaders", "vr", "technical"};
    public static final String[] LABELS = {"Meadow", "Violet Peaks", "Ember Mesa", "Frozen Valley", "Vanilla", "Fabric", "Forge", "NeoForge", "Quilt", "Survival", "Creative", "Modded", "Shaders", "VR", "Technical"};
    private static final Map<String, Bitmap> CACHE = new HashMap<>();

    public static boolean valid(String id) {
        return java.util.Arrays.asList(IDS).contains(id);
    }

    public static synchronized Bitmap image(Context context, String id) {
        if (!valid(id)) id = "vanilla";
        Bitmap bitmap = CACHE.get(id);
        if (bitmap != null && !bitmap.isRecycled()) return bitmap;
        try (InputStream in = context.getAssets().open("instance-covers/" + id + ".png")) {
            bitmap = BitmapFactory.decodeStream(in);
            if (bitmap != null) CACHE.put(id, bitmap);
            return bitmap;
        } catch (Exception ignored) {
            return null;
        }
    }
}
