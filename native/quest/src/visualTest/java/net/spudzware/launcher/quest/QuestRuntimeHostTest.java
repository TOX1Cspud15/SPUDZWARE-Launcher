package net.spudzware.launcher.quest;

import android.app.Application;
import android.content.*;
import android.content.pm.*;
import java.io.*;
import java.util.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.QuestVersionManifest;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestRuntimeHostTest {
    interface Checked {void run()throws Exception;}
    private void refuses(Checked action)throws Exception {try{action.run();fail("Expected admission refusal");}catch(IOException expected){assertFalse(expected.getMessage().isEmpty());}}
    private Application context(){return RuntimeEnvironment.getApplication();}
    private JSONObject profile()throws Exception{return QuestRuntimeHost.profile(context());}
    private JSONObject recipe()throws Exception{return QuestVersionManifest.load(context()).profile("1.21.11","fabric");}
    private JSONObject instance()throws Exception{return new JSONObject().put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5");}
    private JSONObject receipt()throws Exception{return new JSONObject().put("minecraftVersion","1.21.11").put("questRecipe",recipe()).put("loaderMetadata",new JSONObject().put("spudzwareLoaderVersion","0.19.5"))
        .put("profile",new JSONObject().put("javaMajor",21).put("quest",true).put("abi","arm64-v8a").put("windowSystem","GLFW")).put("nativeGeneration","ANDROID_GLFW_LWJGL33");}
    @After public void removeTestConfig(){new File(context().getFilesDir(),"quest-native-diagnostics.json").delete();}
    @Test public void ordinaryQuestPlayUsesCompiledDefaultWithoutPrivateActivation()throws Exception {
        boolean normal=Boolean.getBoolean("spudzware.quest.runtimeHostDefaultExpected");
        assertFalse(QuestRuntimeHost.selection(new JSONObject()));assertEquals(normal,QuestRuntimeHost.requested(context()));
        Intent i=RuntimeGameActivity.intent(context(),"an-instance",true);assertEquals(normal?QuestRuntimeHost.ACTIVITY:RuntimeGameActivity.class.getName(),i.getComponent().getClassName());assertEquals(normal,i.getBooleanExtra(QuestRuntimeHost.EXTRA,false));assertEquals(normal,i.getBooleanExtra(QuestRuntimeHost.DEFAULT_ACTIVATION,false));
        Intent phone=RuntimeGameActivity.intent(context(),"phone",false);assertEquals(RuntimeGameActivity.class.getName(),phone.getComponent().getClassName());
    }
    @Test public void hostConfigIsExplicitAndIsolated()throws Exception {
        assertTrue(QuestRuntimeHost.selection(new JSONObject().put("profile","baseline").put(QuestRuntimeHost.FLAG,true)));
        assertFalse(QuestRuntimeHost.selection(new JSONObject().put(QuestRuntimeHost.FLAG,false).put("surfaceLifetimeTest",true)));
        refuses(()->QuestRuntimeHost.selection(new JSONObject().put(QuestRuntimeHost.FLAG,"true")));
        refuses(()->QuestRuntimeHost.selection(new JSONObject().put(QuestRuntimeHost.FLAG,true).put("profile","no_exit_hooks")));
        for(String key:new String[]{"surfaceLifetimeTest","knownColorProjection","copyCompletionAB","eglProviderTest","captureEyeImages","unrecognizedFutureTest"})
            refuses(()->QuestRuntimeHost.selection(new JSONObject().put(QuestRuntimeHost.FLAG,true).put(key,false)));
    }
    @Test public void manifestUsesOnePrivateHostButRetainsLegacyIsolation()throws Exception {
        String pkg=context().getPackageName();PackageManager pm=context().getPackageManager();
        ActivityInfo host=pm.getActivityInfo(new ComponentName(pkg,QuestRuntimeHost.ACTIVITY),PackageManager.GET_DISABLED_COMPONENTS);
        assertEquals(pkg,host.processName);assertFalse(host.exported);
        boolean expected=Boolean.getBoolean("spudzware.quest.runtimeHostExpected");assertEquals(expected,host.enabled);
        assertEquals(Boolean.getBoolean("spudzware.quest.runtimeHostDefaultExpected"),pm.getApplicationInfo(pkg,PackageManager.GET_META_DATA).metaData.getBoolean(QuestRuntimeHost.DEFAULT_META));
        ActivityInfo legacy=pm.getActivityInfo(new ComponentName(pkg,RuntimeGameActivity.class.getName()),0);
        assertEquals(pkg+":minecraft",legacy.processName);
        assertEquals(RuntimeGameActivity.class,QuestHostRuntimeActivity.class.getSuperclass());
    }
    @Test public void selectedRouteRequiresActualApkCapability()throws Exception {
        RuntimeFiles.write(new File(context().getFilesDir(),"quest-native-diagnostics.json"),new JSONObject().put("profile","baseline").put(QuestRuntimeHost.FLAG,true));
        if(!Boolean.getBoolean("spudzware.quest.runtimeHostExpected")){refuses(()->QuestRuntimeHost.requested(context()));return;}
        assertTrue(QuestRuntimeHost.requested(context()));Intent i=RuntimeGameActivity.intent(context(),"same-instance",true);
        assertEquals(QuestRuntimeHost.ACTIVITY,i.getComponent().getClassName());assertTrue(i.getBooleanExtra(QuestRuntimeHost.EXTRA,false));assertEquals(0,i.getFlags());assertEquals("same-instance",i.getStringExtra("instanceId"));
    }
    @Test public void runtimeIdentityCannotCrossProcessOrComponent(){
        String pkg=context().getPackageName(),entry=QuestRuntimeHost.ACTIVITY;
        assertEquals("",QuestRuntimeHost.identityProblem(true,true,100,100,pkg,pkg,entry));
        assertFalse(QuestRuntimeHost.identityProblem(true,true,100,101,pkg,pkg,entry).isEmpty());
        assertFalse(QuestRuntimeHost.identityProblem(true,true,100,100,pkg+":minecraft",pkg,entry).isEmpty());
        assertFalse(QuestRuntimeHost.identityProblem(true,false,100,100,pkg,pkg,entry).isEmpty());
        assertFalse(QuestRuntimeHost.identityProblem(false,false,0,0,pkg,pkg,entry).isEmpty());
    }
    @Test public void authenticCatalogueCombinationIsAdmittedButNotVerified()throws Exception {
        QuestRuntimeHost.validateStack(profile(),instance(),receipt());assertEquals("EXPERIMENTAL",profile().getString("status"));assertFalse(profile().getBoolean("physicalVisibilityVerified"));
    }
    @Test public void otherVersionsAndStaleReceiptAreRefused()throws Exception {
        refuses(()->QuestRuntimeHost.validateStack(profile(),instance().put("minecraftVersion","1.20.1"),receipt()));
        refuses(()->QuestRuntimeHost.validateStack(profile(),instance().put("loaderVersion","0.19.4"),receipt()));
        JSONObject stale=receipt();stale.getJSONObject("loaderMetadata").put("spudzwareLoaderVersion","0.19.4");refuses(()->QuestRuntimeHost.validateStack(profile(),instance(),stale));
        JSONObject wrong=receipt();wrong.getJSONObject("profile").put("javaMajor",25);refuses(()->QuestRuntimeHost.validateStack(profile(),instance(),wrong));
    }
    @Test public void wrongNativeGenerationOrGraphicsProviderIsRefused()throws Exception {
        refuses(()->QuestRuntimeHost.validateStack(profile(),instance(),receipt().put("nativeGeneration","ANDROID_LWJGL34")));
        JSONObject wrong=receipt();wrong.getJSONObject("questRecipe").getJSONObject("questRenderer").put("name","LTW");refuses(()->QuestRuntimeHost.validateStack(profile(),instance(),wrong));
    }
    @Test public void modifiedVivecraftCannotEnterHost()throws Exception {
        JSONObject wrong=receipt();wrong.getJSONObject("questRecipe").getJSONObject("questVivecraft").put("checksum",String.join("",Collections.nCopies(64,"0")));
        refuses(()->QuestRuntimeHost.validateStack(profile(),instance(),wrong));
        refuses(()->QuestRuntimeHost.validateStack(profile().put("physicalVisibilityVerified",true),instance(),receipt()));
    }
    @Test public void cancellationBeforeJvmAllowsAReplacementAttempt()throws Exception {
        QuestRuntimeHost.Ownership owner=new QuestRuntimeHost.Ownership();owner.reserve("first");assertTrue(owner.blocksHome());owner.cancel("other");assertTrue(owner.owns("first"));owner.cancel("first");assertFalse(owner.blocksHome());owner.reserve("second");assertTrue(owner.owns("second"));
    }
    @Test public void cleanupBeforeJvmCanReleaseButFailedCleanupCannot()throws Exception {
        QuestRuntimeHost.Ownership owner=new QuestRuntimeHost.Ownership();owner.reserve("first");owner.cleaned("first",false);assertTrue(owner.blocksHome());owner.cleaned("first",true);assertFalse(owner.blocksHome());assertFalse(owner.canRetire("first"));
    }
    @Test public void activeGameCannotRetireOrBeReentered()throws Exception {
        QuestRuntimeHost.Ownership owner=new QuestRuntimeHost.Ownership();owner.reserve("first");owner.enter("first");owner.cancel("first");assertTrue(owner.blocksHome());assertFalse(owner.canRetire("first"));
        refuses(()->owner.enter("first"));refuses(()->owner.reserve("second"));owner.cleaned("first",true);assertFalse(owner.canRetire("first"));
    }
    @Test public void actualReturnAndSuccessfulCleanupAreBothRequired()throws Exception {
        QuestRuntimeHost.Ownership owner=new QuestRuntimeHost.Ownership();owner.reserve("first");owner.enter("first");owner.returned("other");owner.cleaned("first",true);assertFalse(owner.canRetire("first"));
        owner.returned("first");assertTrue(owner.canRetire("first"));assertFalse(owner.canRetire("other"));assertTrue(owner.blocksHome());refuses(()->owner.reserve("second"));
        owner.cleaned("first",false);assertFalse(owner.canRetire("first"));
    }
    @Test public void returnBeforeCleanupDoesNotAuthorizeRetirement()throws Exception {
        QuestRuntimeHost.Ownership owner=new QuestRuntimeHost.Ownership();owner.reserve("first");owner.enter("first");owner.returned("first");assertFalse(owner.canRetire("first"));owner.cleaned("first",true);assertTrue(owner.canRetire("first"));
    }
    @Test public void historicalLauncherPidIsNotAnActiveGame()throws Exception {
        JSONObject old=new JSONObject().put(QuestRuntimeHost.FLAG,true).put(QuestRuntimeHost.PID,android.os.Process.myPid()).put("runtimePid",android.os.Process.myPid()).put("sessionId","old-completed-attempt");
        assertFalse(QuestRuntimeHost.ownsRecordedAttempt(old));assertEquals(QuestProcessLiveness.State.ENDED,QuestProcessLiveness.inspect(context(),android.os.Process.myPid(),old).state);
    }
    @Test public void normalDefaultDoesNotRequireAConfigFile()throws Exception {
        assertTrue(QuestRuntimeHost.resolve(new JSONObject(),true));assertFalse(QuestRuntimeHost.resolve(new JSONObject(),false));
        assertTrue(QuestRuntimeHost.resolve(new JSONObject().put("profile","baseline"),true));
    }
    @Test public void original4065SurfaceSelectionIsPreservedWithNormalLoading()throws Exception {
        JSONObject saved=new JSONObject().put("profile","baseline").put("surfaceLifetimeTest",true);
        assertTrue(QuestRuntimeHost.resolve(saved,true));assertTrue(saved.getBoolean("surfaceLifetimeTest"));
        java.io.File file=new File(context().getFilesDir(),"quest-native-diagnostics.json");RuntimeFiles.write(file,saved);
        byte[] before=java.nio.file.Files.readAllBytes(file.toPath());
        boolean normal=Boolean.getBoolean("spudzware.quest.runtimeHostDefaultExpected");assertEquals(normal,QuestRuntimeHost.requested(context()));
        assertArrayEquals(before,java.nio.file.Files.readAllBytes(file.toPath()));
    }
    @Test public void explicitLegacyRollbackRemainsAvailable()throws Exception {
        JSONObject config=new JSONObject().put("profile","baseline").put(QuestRuntimeHost.FLAG,false).put("surfaceLifetimeTest",true);
        assertFalse(QuestRuntimeHost.resolve(config,true));RuntimeFiles.write(new File(context().getFilesDir(),"quest-native-diagnostics.json"),config);
        assertFalse(QuestRuntimeHost.requested(context()));Intent i=RuntimeGameActivity.intent(context(),"rollback",true);
        assertEquals(RuntimeGameActivity.class.getName(),i.getComponent().getClassName());
    }
    @Test public void normalDefaultRefusesOtherActiveInterventions()throws Exception {
        for(String key:new String[]{"knownColorProjection","copyCompletionAB","eglProviderTest","presentationObserverTest","captureEyeImages"})
            refuses(()->QuestRuntimeHost.resolve(new JSONObject().put("profile","baseline").put(key,true),true));
        refuses(()->QuestRuntimeHost.resolve(new JSONObject().put("surfaceLifetimeTest","true"),true));
        refuses(()->QuestRuntimeHost.resolve(new JSONObject().put("profile","no_exit_hooks"),true));
        refuses(()->QuestRuntimeHost.resolve(new JSONObject().put(QuestRuntimeHost.FLAG,"false"),true));
    }
    @Test public void diagnosticsRecheckUsesRecordedDefaultActivation()throws Exception {
        // A default-selected attempt must stay selected even though no opt-in key exists.
        assertTrue(QuestRuntimeHost.resolve(new JSONObject().put("surfaceLifetimeTest",true),true));
        assertFalse(QuestRuntimeHost.resolve(new JSONObject().put("surfaceLifetimeTest",true),false));
        assertFalse(QuestRuntimeHost.resolve(new JSONObject().put(QuestRuntimeHost.FLAG,false),true));
    }
}
