package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import net.spudzware.nativecore.runtime.PhoneGamepadProfile;
import org.json.JSONObject;

import java.util.Locale;

final class PhoneControllerProfiles {
    private PhoneControllerProfiles() {}

    static void show(Activity activity) {
        try {
            JSONObject data = PhoneGamepadProfile.read(activity);
            int active = PhoneGamepadProfile.active(data);
            String[] labels = new String[PhoneGamepadProfile.PROFILE_COUNT];
            for (int i = 0; i < labels.length; i++) labels[i] = "Profile " + (i + 1) + (i == active ? " · Active" : "");
            new AlertDialog.Builder(activity).setTitle("Controller profiles")
                .setItems(labels, (dialog, index) -> edit(activity, data, index))
                .setNegativeButton("Close", null).show();
        } catch (Exception error) {
            Toast.makeText(activity, "Could not read saved controller profiles.", Toast.LENGTH_LONG).show();
        }
    }

    private static void edit(Activity activity, JSONObject data, int slot) {
        JSONObject profile = PhoneGamepadProfile.profile(data, slot);
        LinearLayout body = PhoneUi.form(activity);
        PhoneUi.text(body, "Game bindings apply when a world opens. Menus keep their standard controls.", 14, PhoneUi.MUTED);
        SeekBar deadZone = slider(body, "Stick dead zone", 5, 45,
            Math.round(PhoneGamepadProfile.deadZone(profile) * 100));
        SeekBar sensitivity = slider(body, "Look sensitivity", 50, 200,
            Math.round(PhoneGamepadProfile.sensitivity(profile) * 100));
        Spinner[] bindings = new Spinner[PhoneGamepadProfile.BUTTONS.length];
        for (int i = 0; i < bindings.length; i++) {
            PhoneUi.text(body, PhoneGamepadProfile.BUTTON_NAMES[i], 14, PhoneUi.MUTED);
            Spinner spinner = new Spinner(activity, Spinner.MODE_DIALOG);
            ArrayAdapter<String> choices = new ArrayAdapter<>(activity,
                android.R.layout.simple_spinner_item, PhoneGamepadProfile.ACTIONS);
            choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spinner.setAdapter(choices);
            spinner.setSelection(PhoneGamepadProfile.choice(profile, PhoneGamepadProfile.BUTTONS[i]));
            body.addView(spinner, new LinearLayout.LayoutParams(-1, PhoneUi.dp(activity, 48)));
            bindings[i] = spinner;
        }
        new AlertDialog.Builder(activity).setTitle("Controller profile " + (slot + 1))
            .setView(PhoneUi.scrolled(activity, body))
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save and use", (dialog, which) -> {
                try {
                    JSONObject updated = new JSONObject()
                        .put("deadZone", (deadZone.getProgress() + 5) / 100.0)
                        .put("sensitivity", (sensitivity.getProgress() + 50) / 100.0);
                    for (int i = 0; i < bindings.length; i++)
                        updated.put("button" + PhoneGamepadProfile.BUTTONS[i], bindings[i].getSelectedItemPosition());
                    data.put("active", slot).put("profile" + slot, updated);
                    PhoneGamepadProfile.save(activity, data);
                    Toast.makeText(activity, "Controller profile saved for the next game.", Toast.LENGTH_SHORT).show();
                } catch (Exception error) {
                    Toast.makeText(activity, "Could not save the controller profile.", Toast.LENGTH_LONG).show();
                }
            }).show();
    }

    private static SeekBar slider(LinearLayout body, String name, int min, int max, int value) {
        TextView label = PhoneUi.text(body, valueLabel(name, value), 14, PhoneUi.MUTED);
        SeekBar bar = new SeekBar(body.getContext());
        bar.setContentDescription(name);
        bar.setMax(max - min);
        bar.setProgress(value - min);
        body.addView(bar, new LinearLayout.LayoutParams(-1, PhoneUi.dp(body.getContext(), 48)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar slider, int progress, boolean user) {
                label.setText(valueLabel(name, progress + min));
            }
            @Override public void onStartTrackingTouch(SeekBar slider) {}
            @Override public void onStopTrackingTouch(SeekBar slider) {}
        });
        return bar;
    }

    private static String valueLabel(String name, int value) {
        return String.format(Locale.getDefault(), "%s · %d%%", name, value);
    }
}
