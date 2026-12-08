package net.spudzware.nativecore.runtime;

import java.io.IOException;
import org.json.JSONObject;

/** QuestCraft-style early VLoader ready signal; the existing SPUD XR cleanup remains the owner. */
public final class QuestGameReadyHandoffTest {
    static final String FLAG = "questcraftGameReadyTest";
    static final String ENV = "SPUDZWARE_QUEST_GAME_READY_TEST";
    private QuestGameReadyHandoffTest() {}
    static boolean selection(JSONObject config) throws IOException {
        Object value = config.opt(FLAG);
        if (value != null && value != JSONObject.NULL && !(value instanceof Boolean))
            throw new IOException(FLAG + " must be boolean");
        if (!Boolean.TRUE.equals(value)) return false;
        if (!"baseline".equals(config.optString("profile", "baseline")))
            throw new IOException("Quest game-ready handoff requires baseline diagnostics");
        for (String mode : new String[]{"eglProviderTest", "presentationObserverTest"})
            if (!"off".equals(config.optString(mode, "off")))
                throw new IOException("Quest game-ready handoff cannot combine with " + mode);
        for (String flag : new String[]{"retireLauncherActivityTest", "transparentParentTest", "knownColorProjection",
                "captureEyeImages", "capturePresentation", "copyPresentationAB", "copyCompletionAB", "copyCompositionAB"})
            if (config.optBoolean(flag, false))
                throw new IOException("Quest game-ready handoff cannot combine with " + flag);
        return true;
    }
}
