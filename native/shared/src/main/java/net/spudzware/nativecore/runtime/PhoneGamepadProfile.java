package net.spudzware.nativecore.runtime;

import android.content.Context;
import android.util.AtomicFile;
import android.view.KeyEvent;
import org.json.JSONObject;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Configuration used by the phone game process at the next launch. */
public final class PhoneGamepadProfile {
    public static final int PROFILE_COUNT = 3;
    public static final int[] BUTTONS = {
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_X,
        KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1,
        KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR
    };
    public static final String[] BUTTON_NAMES = {
        "A", "B", "X", "Y", "Left bumper", "Right bumper", "Left stick click", "Right stick click"
    };
    public static final String[] ACTIONS = {
        "Default", "Jump", "Sneak", "Sprint", "Attack", "Use", "Inventory", "Swap hands", "Pause",
        "Previous hotbar slot", "Next hotbar slot", "Unbound"
    };
    static final int PREVIOUS_SLOT = Integer.MAX_VALUE;
    static final int NEXT_SLOT = Integer.MAX_VALUE - 1;
    private static final int[] BINDINGS = {0, 32, 340, 341, -1, -2, 69, 70, 256, PREVIOUS_SLOT, NEXT_SLOT, 0};

    private final JSONObject settings;
    private PhoneGamepadProfile(JSONObject settings) { this.settings = settings; }
    static PhoneGamepadProfile defaults() { return new PhoneGamepadProfile(new JSONObject()); }

    public static int active(JSONObject data) {
        return Math.max(0, Math.min(PROFILE_COUNT - 1, data.optInt("active")));
    }

    public static JSONObject profile(JSONObject data, int slot) {
        JSONObject selected = data.optJSONObject("profile" + slot);
        return selected == null ? new JSONObject() : selected;
    }

    public static int choice(JSONObject data, int key) {
        int index = data.optInt("button" + key);
        return index >= 0 && index < ACTIONS.length ? index : 0;
    }

    public static float deadZone(JSONObject data) { return bounded(data, "deadZone", 0.15, 0.05, 0.45); }
    public static float sensitivity(JSONObject data) { return bounded(data, "sensitivity", 1, 0.5, 2); }

    private static float bounded(JSONObject data, String key, double fallback, double low, double high) {
        double value = data.optDouble(key, fallback);
        return (float) (Double.isFinite(value) ? Math.max(low, Math.min(high, value)) : fallback);
    }

    Integer binding(int key) {
        int choice = choice(settings, key);
        return choice == 0 ? null : BINDINGS[choice];
    }

    float deadZone() { return deadZone(settings); }
    float sensitivity() { return sensitivity(settings); }

    static PhoneGamepadProfile load(Context context) {
        try {
            JSONObject data = read(context);
            return new PhoneGamepadProfile(profile(data, active(data)));
        } catch (Exception error) {
            return defaults();
        }
    }

    public static JSONObject read(Context context) throws Exception {
        try {
            return new JSONObject(new String(file(context).readFully(), StandardCharsets.UTF_8));
        } catch (FileNotFoundException missing) {
            return new JSONObject();
        }
    }

    public static void save(Context context, JSONObject data) throws IOException {
        AtomicFile file = file(context);
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            stream.write(data.toString().getBytes(StandardCharsets.UTF_8));
            file.finishWrite(stream);
        } catch (IOException error) {
            file.failWrite(stream);
            throw error;
        }
    }

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getFilesDir(), "phone-controller-profiles.json"));
    }
}
