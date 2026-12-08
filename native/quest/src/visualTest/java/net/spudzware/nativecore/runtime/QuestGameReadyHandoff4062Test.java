package net.spudzware.nativecore.runtime;

import android.os.Bundle;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestGameReadyHandoff4062Test {
    @Test public void absentFalseAndNonBooleanNeverEnableHandoff()throws Exception {
        assertFalse(QuestGameReadyHandoffTest.selection(new JSONObject()));
        assertFalse(QuestGameReadyHandoffTest.selection(new JSONObject().put(QuestGameReadyHandoffTest.FLAG,false)));
        for(Object value:new Object[]{"true",1,"1"})assertThrows(IOException.class,()->QuestGameReadyHandoffTest.selection(new JSONObject().put(QuestGameReadyHandoffTest.FLAG,value)));
        assertTrue(QuestGameReadyHandoffTest.selection(new JSONObject().put(QuestGameReadyHandoffTest.FLAG,true)));
    }
    @Test public void allOtherExperimentsAreExcluded()throws Exception {
        for(String flag:new String[]{"retireLauncherActivityTest","transparentParentTest","knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})
            assertThrows(IOException.class,()->QuestGameReadyHandoffTest.selection(new JSONObject().put(QuestGameReadyHandoffTest.FLAG,true).put(flag,true)));
        for(String mode:new String[]{"profile","eglProviderTest","presentationObserverTest"})
            assertThrows(IOException.class,()->QuestGameReadyHandoffTest.selection(new JSONObject().put(QuestGameReadyHandoffTest.FLAG,true).put(mode,"different")));
    }
    @Test public void productionGateClearsInheritedTestEnvironmentBeforeReturning()throws Exception {
        android.content.Context context=RuntimeEnvironment.getApplication();
        android.content.pm.ApplicationInfo info=org.robolectric.Shadows.shadowOf(context.getPackageManager()).getInternalMutablePackageInfo(context.getPackageName()).applicationInfo;
        int flags=info.flags;Bundle meta=info.metaData;
        android.system.Os.setenv(QuestGameReadyHandoffTest.ENV,"1",true);
        try {
            info.flags&=~android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE;
            File instance=Files.createTempDirectory("gameready-instance").toFile();
            JSONObject profile=new JSONObject().put("id",instance.getName()).put("minecraftVersion","fixture");
            // LaunchSession validates only that bound instance directory identity is retained.
            LaunchSession session=LaunchSession.create(instance,profile,Collections.emptyList());
            assertFalse(QuestNativeDiagnostics.prepare(context,session,null));
            assertNull(android.system.Os.getenv(QuestGameReadyHandoffTest.ENV));
            assertFalse(new File(session.directory,"native-diagnostic-profile.json").exists());
        } finally {info.flags=flags;info.metaData=meta;android.system.Os.unsetenv(QuestGameReadyHandoffTest.ENV);}
    }
    @Test public void deployedVivecraftTimingAndNativeBoundaryRemainExplicit()throws Exception {
        File project=new File(System.getProperty("spudzware.project.root"));
        String source=new String(Files.readAllBytes(new File(project,"native/shared/src/main/cpp/spudzware_vloader.c").toPath()),StandardCharsets.UTF_8);
        assertTrue(source.contains("#ifdef SPUDZWARE_QUEST_GAME_READY_TEST"));
        assertTrue(source.contains("spudzware_game_ready_handoff(selected,spudzware_release_xr_bootstrap)"));
        assertTrue(source.contains("QUEST_GAME_READY_HANDOFF_BEGIN"));assertTrue(source.contains("QUEST_GAME_READY_HANDOFF_END"));
        assertFalse(source.contains("sleep("));assertFalse(source.contains("xrEndFrame("));assertFalse(source.contains("eglMakeCurrent("));
    }
}
