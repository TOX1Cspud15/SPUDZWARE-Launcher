package net.spudzware.launcher.quest;

import org.json.*;
import org.junit.Test;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class QuestVersionRange4095Test {
    private JSONObject row(String id,String type,String time)throws Exception {
        JSONObject row=new JSONObject().put("minecraftVersion",id).put("type",type);
        if(time!=null)row.put("releaseTime",time);
        return row;
    }
    @Test public void newSelectionFloorDoesNotRemoveOrMutateSavedInstances()throws Exception {
        JSONArray rows=new JSONArray().put(row("1.18.2","release",null)).put(row("1.19","release","2022-06-07T08:24:34Z"))
            .put(row("1.19.1","release",null)).put(row("1.21.11","release",null)).put(row("26.3","release",null))
            .put(row("b1.7.3","old_beta",null)).put(row("a1.2.6","old_alpha",null));
        String before=rows.toString();JSONArray supported=QuestVersionBrowser.supportedRange(rows);
        assertEquals(4,supported.length());assertEquals(before,rows.toString());
        assertEquals("1.19",supported.getJSONObject(0).getString("minecraftVersion"));
        supported.getJSONObject(0).put("name","copy");assertFalse(rows.getJSONObject(1).has("name"));
    }
    @Test public void previewAgeUsesOfficialReleaseTimeRatherThanSnapshotNameGuesses()throws Exception {
        JSONArray rows=new JSONArray().put(row("1.19","release","2022-06-07T08:24:34Z"))
            .put(row("22w01a","snapshot","2022-01-01T00:00:00Z"))
            .put(row("26.4-pre-1","snapshot","2026-11-01T00:00:00Z"))
            .put(row("27w01a","snapshot","2027-01-01T00:00:00Z"));
        JSONArray supported=QuestVersionBrowser.supportedRange(rows);assertEquals(3,supported.length());
        assertEquals("26.4-pre-1",supported.getJSONObject(1).getString("minecraftVersion"));
    }
    @Test public void everyRequestedReleaseAndConfirmedReleaseSurvivesTheFloor()throws Exception {
        Path root=Paths.get(System.getProperty("spudzware.project.root"));
        JSONObject targets=new JSONObject(new String(Files.readAllBytes(root.resolve("Reports/version-rollout4095/TARGETS.json")),java.nio.charset.StandardCharsets.UTF_8));
        JSONArray rows=new JSONArray();
        for(String key:new String[]{"requestedVersions","preserveConfirmedVersions"}) {
            JSONArray versions=targets.getJSONArray(key);
            for(int i=0;i<versions.length();i++)rows.put(row(versions.getString(i),"release",null));
        }
        assertEquals(29,QuestVersionBrowser.supportedRange(rows).length());
        rows.put(row("1.18.2","release",null));assertEquals(29,QuestVersionBrowser.supportedRange(rows).length());
    }
}
