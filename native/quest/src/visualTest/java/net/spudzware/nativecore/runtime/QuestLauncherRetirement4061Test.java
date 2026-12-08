package net.spudzware.nativecore.runtime;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.os.Bundle;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestLauncherRetirement4061Test {
    private static void writeText(Path path,String value)throws Exception{Files.write(path,value.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    private static String readText(Path path)throws Exception{return new String(Files.readAllBytes(path),java.nio.charset.StandardCharsets.UTF_8);}
    private static final String SID="20261018-000000-11111111-1111-1111-1111-111111111111";
    private JSONObject visual(long frame,long now)throws Exception {
        return new JSONObject().put("sessionId",SID).put("pid",42).put("sampledAtMonotonicMs",now)
            .put("receivedClock","CLOCK_BOOTTIME").put("sessionRunning",true).put("visibleSession",true)
            .put("sessionState",5).put("contextMatches",true).put("frame",frame).put("acceptedStereoFrames",30)
            .put("viewCount",2).put("layerCount",1).put("latestXrResult",0).put("firstApiFailure","")
            .put("activeComposition",new JSONObject().put("owner","MINECRAFT_VIVECRAFT"));
    }
    @Test public void selectionIsStrictOffByDefaultAndExclusive()throws Exception {
        assertFalse(QuestLauncherRetirementTest.selection(new JSONObject()));
        assertFalse(QuestLauncherRetirementTest.selection(new JSONObject().put(QuestLauncherRetirementTest.FLAG,false)));
        assertThrows(IOException.class,()->QuestLauncherRetirementTest.selection(new JSONObject().put(QuestLauncherRetirementTest.FLAG,"true")));
        assertTrue(QuestLauncherRetirementTest.selection(new JSONObject().put(QuestLauncherRetirementTest.FLAG,true)));
        for(String flag:new String[]{"transparentParentTest","knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})
            assertThrows(IOException.class,()->QuestLauncherRetirementTest.selection(new JSONObject().put(QuestLauncherRetirementTest.FLAG,true).put(flag,true)));
        for(String mode:new String[]{"profile","eglProviderTest","presentationObserverTest"})
            assertThrows(IOException.class,()->QuestLauncherRetirementTest.selection(new JSONObject().put(QuestLauncherRetirementTest.FLAG,true).put(mode,"other")));
    }
    @Test public void productionAndAbsentPrivateConfigCannotArmTest()throws Exception {
        Context c=RuntimeEnvironment.getApplication();ApplicationInfo app=org.robolectric.Shadows.shadowOf(c.getPackageManager()).getInternalMutablePackageInfo(c.getPackageName()).applicationInfo;
        File config=new File(c.getFilesDir(),"quest-native-diagnostics.json");Files.deleteIfExists(config.toPath());
        assertFalse(QuestLauncherRetirementTest.requested(c));
        int prior=app.flags;Bundle meta=app.metaData;app.metaData=new Bundle();app.metaData.putBoolean("spudzware.quest.nativeDiagnostics",true);
        writeText(config.toPath(),"{\"retireLauncherActivityTest\":true}");
        try {
            app.flags&=~ApplicationInfo.FLAG_DEBUGGABLE;assertFalse(QuestLauncherRetirementTest.requested(c));
            app.flags|=ApplicationInfo.FLAG_DEBUGGABLE;app.metaData.putBoolean("spudzware.quest.nativeDiagnostics",false);assertFalse(QuestLauncherRetirementTest.requested(c));
            app.metaData.putBoolean("spudzware.quest.nativeDiagnostics",true);assertTrue(QuestLauncherRetirementTest.requested(c));
        } finally {app.flags=prior;app.metaData=meta;Files.deleteIfExists(config.toPath());}
    }
    @Test public void staleWrongOwnerOrUnfocusedEvidenceNeverQualifies()throws Exception {
        JSONObject good=visual(1,10000);assertTrue(QuestLauncherRetirementTest.eligible(good,SID,42,10000));
        assertFalse(QuestLauncherRetirementTest.eligible(good,SID,42,16000));
        assertFalse(QuestLauncherRetirementTest.eligible(good,SID,42,9999));
        assertFalse(QuestLauncherRetirementTest.eligible(good,"other",42,10000));
        assertFalse(QuestLauncherRetirementTest.eligible(good,SID,43,10000));
        for(String key:new String[]{"sessionRunning","visibleSession","contextMatches"})assertFalse(QuestLauncherRetirementTest.eligible(new JSONObject(good.toString()).put(key,false),SID,42,10000));
        for(String key:new String[]{"sessionState","acceptedStereoFrames","frame","viewCount","layerCount"})assertFalse(QuestLauncherRetirementTest.eligible(new JSONObject(good.toString()).put(key,0),SID,42,10000));
        assertFalse(QuestLauncherRetirementTest.eligible(new JSONObject(good.toString()).put("latestXrResult",-1),SID,42,10000));
        assertFalse(QuestLauncherRetirementTest.eligible(new JSONObject(good.toString()).put("firstApiFailure","failure"),SID,42,10000));
    }
    @Test public void requiresTwentySecondsOfAdvancingFramesAndOnlyFiresOnce()throws Exception {
        QuestLauncherRetirementTest.Baseline b=new QuestLauncherRetirementTest.Baseline();
        for(int i=0;i<8;i++)assertFalse(b.sample(visual(i+1,10000+i*2500),SID,42,10000+i*2500,true));
        assertTrue(b.sample(visual(9,30000),SID,42,30000,true));
        assertFalse(b.sample(visual(10,32500),SID,42,32500,true));
    }
    @Test public void repeatedReadIsIgnoredButStallFocusLossAndUnknownLivenessRestartBaseline()throws Exception {
        for(int mode=0;mode<3;mode++){
            QuestLauncherRetirementTest.Baseline b=new QuestLauncherRetirementTest.Baseline();
            assertFalse(b.sample(visual(1,10000),SID,42,10000,true));
            assertFalse(b.sample(visual(1,10000),SID,42,11000,true));assertEquals(10000,b.beganAt());
            JSONObject bad=visual(mode==0?1:2,15000);if(mode==1)bad.put("sessionState",3);
            assertFalse(b.sample(bad,SID,42,15000,mode!=2));assertEquals(-1,b.beganAt());
            assertFalse(b.sample(visual(3,17500),SID,42,17500,true));
            assertFalse(b.sample(visual(4,30000),SID,42,30000,true));
            assertTrue(b.sample(visual(5,37500),SID,42,37500,true));
        }
    }
}
