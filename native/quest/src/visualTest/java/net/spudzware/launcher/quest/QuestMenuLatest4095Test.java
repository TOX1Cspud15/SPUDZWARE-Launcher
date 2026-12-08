package net.spudzware.launcher.quest;

import net.spudzware.nativecore.QuestVersionManifest;
import org.json.*;
import org.junit.Test;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;

public class QuestMenuLatest4095Test {
    private QuestVersionManifest manifest(String revision)throws Exception {
        return new QuestVersionManifest(new JSONObject().put("schemaVersion",2).put("revision",revision).put("profiles",new JSONArray()));
    }
    @Test public void twentyScrollRedrawsReadLatestOnlyOnceAndReturnIndependentCopies()throws Exception {
        QuestMenuLatest cache=new QuestMenuLatest();QuestVersionManifest manifest=manifest("one");JSONArray versions=new JSONArray();AtomicInteger reads=new AtomicInteger();
        QuestMenuLatest.Source source=()->{reads.incrementAndGet();return new JSONObject().put("minecraftVersion","26.3");};
        for(int i=0;i<20;i++)cache.display(manifest,versions,i*200,source).put("minecraftVersion","display-only-change");
        assertEquals(1,reads.get());assertEquals("26.3",cache.display(manifest,versions,4000,source).getString("minecraftVersion"));
    }
    @Test public void catalogRefreshOfficialRefreshAndTimeExpiryAllRefreshTheHint()throws Exception {
        QuestMenuLatest cache=new QuestMenuLatest();QuestVersionManifest one=manifest("one"),two=manifest("two");JSONArray original=new JSONArray(),changed=new JSONArray();AtomicInteger reads=new AtomicInteger();
        QuestMenuLatest.Source source=()->new JSONObject().put("read",reads.incrementAndGet());
        assertEquals(1,cache.display(one,original,0,source).getInt("read"));
        assertEquals(2,cache.display(two,original,100,source).getInt("read"));
        assertEquals(3,cache.display(two,changed,200,source).getInt("read"));
        assertEquals(4,cache.display(two,changed,5200,source).getInt("read"));
    }
    @Test public void missingHintIsCachedButSourceFailureDoesNotKeepAStaleSuccess()throws Exception {
        QuestMenuLatest cache=new QuestMenuLatest();QuestVersionManifest m=manifest("one");JSONArray versions=new JSONArray();AtomicInteger reads=new AtomicInteger();
        QuestMenuLatest.Source missing=()->{reads.incrementAndGet();return null;};
        assertNull(cache.display(m,versions,0,missing));assertNull(cache.display(m,versions,1000,missing));assertEquals(1,reads.get());
        assertThrows(java.io.IOException.class,()->cache.display(m,versions,6000,()->{throw new java.io.IOException("unavailable");}));
        assertEquals("fresh",cache.display(m,versions,6001,()->new JSONObject().put("value","fresh")).getString("value"));
    }
}
