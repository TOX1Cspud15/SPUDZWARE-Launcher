package net.spudzware.launcher.quest;

import net.spudzware.nativecore.runtime.SpudzwareMinecraftRuntime;
import org.json.JSONObject;
import java.io.IOException;

/** Exact consent carried by one already-authorized launch attempt, never a reusable menu grant. */
final class QuestLaunchAttempt {
    private final String instance,selection,recipe;
    private String session;
    QuestLaunchAttempt(JSONObject selected)throws Exception {
        instance=selected.getString("id");
        selection=SpudzwareMinecraftRuntime.selectionFingerprint(selected);
        recipe=QuestExperimentalReview.identity(selected.getJSONObject("questStack"));
        if(recipe.isEmpty())throw new IOException("Reviewed runtime identity is missing");
    }
    void bindSession(String session)throws IOException {
        if(this.session!=null||session==null||session.isEmpty())throw new IOException("Reviewed attempt cannot be reused for another launch session");
        this.session=session;
    }
    void requireCurrent(String session,JSONObject current,JSONObject policy,boolean complete)throws Exception {
        if(current==null||this.session==null||!this.session.equals(session)||!instance.equals(current.optString("id"))
                ||!selection.equals(SpudzwareMinecraftRuntime.selectionFingerprint(current))
                ||!recipe.equals(QuestExperimentalReview.identity(current.optJSONObject("questStack")))
                ||!complete||policy!=null&&"BROKEN".equals(policy.optString("status")))
            throw new IOException("Reviewed launch changed or was revoked during preparation; review this instance again.");
    }
}
