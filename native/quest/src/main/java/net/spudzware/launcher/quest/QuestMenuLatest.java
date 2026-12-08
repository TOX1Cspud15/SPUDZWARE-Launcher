package net.spudzware.launcher.quest;

import net.spudzware.nativecore.QuestVersionManifest;
import org.json.*;

/** Small display hint cache. Actions and launch authorization must never use this result. */
final class QuestMenuLatest {
    interface Source { JSONObject read() throws Exception; }
    private QuestVersionManifest manifest;
    private JSONArray official;
    private String snapshot;
    private long expires;
    private boolean loaded;
    JSONObject display(QuestVersionManifest next,JSONArray versions,long now,Source source)throws Exception {
        if(!loaded||manifest!=next||official!=versions||now>=expires) {
            JSONObject fresh=source.read();
            snapshot=fresh==null?null:fresh.toString();
            manifest=next;official=versions;expires=now+5000;loaded=true;
        }
        return snapshot==null?null:new JSONObject(snapshot);
    }
}
