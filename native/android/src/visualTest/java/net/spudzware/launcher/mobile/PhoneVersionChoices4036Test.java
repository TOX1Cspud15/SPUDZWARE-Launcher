package net.spudzware.launcher.mobile;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class PhoneVersionChoices4036Test {
    @Test public void targetedFiveVersionsRemainDiscoverableInOrder()throws Exception {
        JSONArray official=new JSONArray();for(String version:PhoneVersionChoices.RELEASES)official.put(new JSONObject().put("id",version).put("type","release"));
        JSONArray choices=PhoneVersionChoices.available(official);assertEquals(5,choices.length());for(int n=0;n<choices.length();n++)assertEquals(PhoneVersionChoices.RELEASES[n],choices.getJSONObject(n).getString("id"));
    }
    @Test public void unavailableOrSnapshotVersionsNeverGetInvented()throws Exception {
        JSONArray official=new JSONArray().put(new JSONObject().put("id","26.2").put("type","snapshot")).put(new JSONObject().put("id","26.1").put("type","release"));
        JSONArray choices=PhoneVersionChoices.available(official);assertEquals(1,choices.length());assertEquals("26.1",choices.getJSONObject(0).getString("id"));
    }
    @Test public void otherOfficialVersionsAndExistingMetadataAreNotRemovedOrPromoted()throws Exception {
        JSONArray official=new JSONArray().put(new JSONObject().put("id","1.21.11").put("type","release")).put(new JSONObject().put("id","26.2").put("type","release"));String before=official.toString();
        PhoneVersionChoices.available(official);assertEquals(before,official.toString());assertEquals(2,official.length());assertFalse(official.getJSONObject(1).has("verified"));
    }
}
