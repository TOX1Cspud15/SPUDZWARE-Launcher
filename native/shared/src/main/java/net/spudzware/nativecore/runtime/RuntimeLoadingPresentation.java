package net.spudzware.nativecore.runtime;

import android.app.Activity;
import android.widget.FrameLayout;
import android.widget.TextView;
import org.json.JSONObject;

/** Optional phone UI. Observes existing status/first-frame events; never drives the runtime. */
public interface RuntimeLoadingPresentation {
    static RuntimeLoadingPresentation phone(Activity activity, FrameLayout root, TextView status,
                                            JSONObject instance, boolean quest) {
        if (quest) return null;
        try {
            return (RuntimeLoadingPresentation) Class.forName("net.spudzware.launcher.mobile.PhoneLoadingOverlay")
                .getConstructor(Activity.class, FrameLayout.class, TextView.class, JSONObject.class)
                .newInstance(activity, root, status, instance);
        } catch (ReflectiveOperationException | LinkageError error) {
            // Presentation must never turn a previously valid launch into a failed launch.
            android.util.Log.w("SPUDZWARE-PHONE-UI", "Keeping the original loading status", error);
            return null;
        }
    }
    void gameFrame();
    void failed();
    void close();
}
