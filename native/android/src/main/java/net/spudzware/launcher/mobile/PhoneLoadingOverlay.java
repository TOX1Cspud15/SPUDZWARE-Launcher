package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import net.spudzware.nativecore.runtime.RuntimeLoadingPresentation;
import org.json.JSONObject;

/** A normal Android overlay above the existing game SurfaceView. No JNI, polling or launch work. */
public final class PhoneLoadingOverlay extends FrameLayout implements RuntimeLoadingPresentation {
    private final TextView source;
    private final TextView title, detail, prepare, open;
    private final ProgressBar progress;
    private final TextWatcher watcher;
    private boolean released, terminal;
    private String lastMessage;

    public PhoneLoadingOverlay(Activity activity, FrameLayout root, TextView status, JSONObject instance) {
        super(activity);
        source = status;
        setTag("phone-loading");
        setBackground(PhoneHomeStyle.wallpaper(activity, true));
        // Cover loading touches without changing the SurfaceView or its native window.
        setClickable(true);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout page = new LinearLayout(activity);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        int space = dp(20);
        page.setPadding(space, dp(14), space, dp(14));
        scroll.addView(page, new ScrollView.LayoutParams(-1, -2));

        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(22), dp(20), dp(22), dp(20));
        panel.setBackground(PhoneHomeStyle.glass(activity, false));
        page.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        page.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int width = Math.max(1, Math.min(dp(520), page.getWidth() - page.getPaddingLeft() - page.getPaddingRight()));
            if (panel.getLayoutParams().width != width) {
                panel.getLayoutParams().width = width;
                panel.requestLayout();
            }
        });

        LinearLayout brand = new LinearLayout(activity);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(brand, new LinearLayout.LayoutParams(-1, -2));
        ImageView logo = PhoneBranding.logo(activity);
        brand.addView(logo, new LinearLayout.LayoutParams(dp(40), dp(40)));
        LinearLayout wordmark = new LinearLayout(activity);
        wordmark.setOrientation(LinearLayout.VERTICAL);
        wordmark.setPadding(dp(11), 0, 0, 0);
        brand.addView(wordmark, new LinearLayout.LayoutParams(0, -2, 1));
        PhoneHomeStyle.label(wordmark, "SPUDZWARE", 16, PhoneHomeStyle.WHITE, true);
        TextView tagline = PhoneHomeStyle.label(wordmark, "YOUR WORLD. YOUR WAY.", 9, PhoneHomeStyle.LILAC, false);
        tagline.setLetterSpacing(.1f);

        PhoneHomeStyle.space(panel, 20);
        title = PhoneHomeStyle.label(panel, "Preparing Minecraft", 25, PhoneHomeStyle.WHITE, true);
        title.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        PhoneHomeStyle.space(panel, 7);
        String version = instance == null ? "" : instance.optString("minecraftVersion");
        String loader = instance == null ? "" : instance.optString("loader");
        TextView selection = PhoneHomeStyle.label(panel,
            version.isEmpty() ? "Your selected instance" : "Minecraft " + version +
                (loader.isEmpty() || loader.equals("vanilla") ? "" : " · " + loader.toUpperCase(Locale.ROOT)),
            13, PhoneHomeStyle.LILAC, false);
        selection.setMaxLines(2);

        PhoneHomeStyle.space(panel, 18);
        detail = PhoneHomeStyle.label(panel, "Checking your selected runtime…", 13, PhoneHomeStyle.MUTED, false);
        detail.setMinLines(2);
        detail.setMaxLines(4);
        detail.setEllipsize(TextUtils.TruncateAt.END);
        PhoneHomeStyle.space(panel, 14);
        progress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setIndeterminateTintList(ColorStateList.valueOf(0xffc38bff));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(0xff493354));
        progress.setContentDescription("Minecraft loading, progress varies by instance");
        panel.addView(progress, new LinearLayout.LayoutParams(-1, dp(5)));
        PhoneHomeStyle.space(panel, 14);
        LinearLayout steps = new LinearLayout(activity);
        panel.addView(steps, new LinearLayout.LayoutParams(-1, -2));
        prepare = step(steps, "1  Prepare files");
        open = step(steps, "2  Open Minecraft");
        PhoneHomeStyle.space(panel, 17);
        TextView hint = PhoneHomeStyle.label(panel, "Minecraft will appear here automatically.", 11, PhoneHomeStyle.MUTED, false);
        hint.setGravity(Gravity.CENTER);

        watcher = new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) { render(s.toString()); }
            public void afterTextChanged(Editable text) {}
        };
        // Attach only after construction succeeds, so the original status remains a safe fallback.
        render(status.getText().toString());
        root.addView(this, new FrameLayout.LayoutParams(-1, -1));
        status.addTextChangedListener(watcher);
        status.setVisibility(View.GONE);
    }

    private int dp(int value) { return PhoneUi.dp(getContext(), value); }
    private TextView step(LinearLayout parent, String label) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(11);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(4), dp(7), dp(4), dp(7));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMargins(dp(3), 0, dp(3), 0);
        parent.addView(view, params);
        return view;
    }
    private void chip(TextView view, boolean active) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(active ? 0xff493166 : 0x70231b31);
        background.setCornerRadius(dp(9));
        if (active) background.setStroke(dp(1), 0xff9971c6);
        view.setBackground(background);
        view.setTextColor(active ? PhoneHomeStyle.WHITE : PhoneHomeStyle.MUTED);
    }
    private void render(String text) {
        if (released || terminal || text.equals(lastMessage)) return;
        lastMessage = text;
        boolean starting = text.equals("Starting Minecraft…");
        String lower = text.toLowerCase(Locale.ROOT);
        boolean checking = lower.startsWith("checking") || lower.startsWith("validating");
        title.setText(starting ? "Opening Minecraft" : checking ? "Checking game files" : "Preparing Minecraft");
        // Existing account/validation messages are the source of truth. No guessed percentages or log dump.
        detail.setText(starting ? "Starting the game. Waiting for Minecraft’s display…" :
            text.startsWith("Checking the selected runtime") ? "Checking your selected runtime…" : text);
        prepare.setText(starting ? "✓  Files ready" : "1  Prepare files");
        chip(prepare, !starting);
        chip(open, starting);
    }
    @Override public void gameFrame() {
        if (!terminal) close(); // Only the existing real game-frame callback dismisses loading.
    }
    @Override public void failed() {
        if (released || terminal) return;
        terminal = true;
        source.removeTextChangedListener(watcher);
        progress.setVisibility(View.GONE);
        title.setText("Minecraft could not start");
        detail.setText("See the error message for details. Your installed files are preserved.");
        prepare.setVisibility(View.GONE);
        open.setVisibility(View.GONE);
    }
    @Override public void close() {
        if (released) return;
        released = true;
        source.removeTextChangedListener(watcher);
        if (getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) getParent()).removeView(this);
        setBackground(null);
        removeAllViews();
    }
}
