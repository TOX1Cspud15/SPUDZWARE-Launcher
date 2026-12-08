package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.lang.reflect.Method;
import static org.junit.Assert.*;

/** Synthetic static-review fixture only. Cannot establish binary compatibility or device visibility. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
@GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestContinue4046Test {
    final QuestContinue4045Test h=new QuestContinue4045Test();
    @Test public void developerModeDoesNotTurnExperimentalCreationIntoPublicPlay()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();h.draft(a,h.profile("26.2",false));
            ((NativeSettings)h.get(a,"settings")).developerMode(true);
            assertTrue((Boolean)h.call(a,"canContinueDraft"));
            assertFalse(h.publicPlay(a,(JSONObject)h.get(a,"draftRuntimeProfile")));
        }
    }
    @Test public void explicitConsentAllowsExactSyntheticRecipeWithoutCertifyingIt()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject p=h.profile("26.2",false);h.draft(a,p);
            ((NativeSettings)h.get(a,"settings")).developerMode(true);
            QuestExperimentalAccess gate=(QuestExperimentalAccess)h.get(a,"experimentalAccess");
            String id=QuestExperimentalReview.identity(p);gate.reviewed(id);
            assertTrue((Boolean)h.call(a,"canContinueDraft"));assertFalse(h.publicPlay(a,p));assertTrue(gate.confirm(id,true,true));
            assertTrue((Boolean)h.call(a,"canContinueDraft"));
            assertFalse(QuestVRCompatibilityResolver.verified(p));
            h.action(a,78);h.action(a,78);h.action(a,78);
            JSONObject saved=(JSONObject)h.call(a,"selected");
            assertEquals("EXPERIMENTAL",saved.getJSONObject("questStack").getString("status"));
            assertFalse(saved.has("knownGoodStack"));
        }
    }
    @Test public void pinMutationAndRevocationInvalidateConsent()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject p=h.profile("26.2",false);h.draft(a,p);
            ((NativeSettings)h.get(a,"settings")).developerMode(true);
            QuestExperimentalAccess gate=(QuestExperimentalAccess)h.get(a,"experimentalAccess");
            String id=QuestExperimentalReview.identity(p);gate.reviewed(id);assertTrue(gate.confirm(id,true,true));
            p.getJSONObject("questVivecraft").put("checksum","different-pin");assertFalse((Boolean)h.call(a,"canContinueDraft"));
            h.set(a,"questManifest",h.manifest(h.profile("26.2",false).put("status","BROKEN")));
            assertFalse((Boolean)h.call(a,"canContinueDraft"));
        }
    }
    @Test public void applyThenBackRetainsTheReviewedFabricCandidate()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject p=h.profile("26.2",false);h.draft(a,p);
            h.set(a,"loaderOrigin","Create");h.set(a,"loaderVersion","26.2");h.set(a,"loaderSelection","fabric");h.set(a,"loaderCandidateProfile",p);
            Method go=a.getClass().getDeclaredMethod("go",String.class);go.setAccessible(true);go.invoke(a,"Runtime Summary");
            h.action(a,5201);assertEquals("New Instance",h.get(a,"page"));
            h.action(a,0);assertEquals("Runtime Summary",h.get(a,"page"));
            JSONObject reviewed=(JSONObject)h.get(a,"loaderCandidateProfile");assertNotNull(reviewed);
            assertEquals("fabric",reviewed.getString("loaderType"));assertEquals("fabric",h.get(a,"draftLoader"));
        }
    }
    @Test public void identityIgnoresOnlyRefreshFactsAndIncludesComponentPins()throws Exception{
        JSONObject p=h.profile("1.21.11",false);String before=QuestExperimentalReview.identity(p);
        assertFalse(before.isEmpty());p.put("cachedAt",123).put("storageEstimate",new JSONObject().put("availableBytes",5));
        assertEquals(before,QuestExperimentalReview.identity(p));p.getJSONObject("questVivecraft").put("checksum","changed");
        assertNotEquals(before,QuestExperimentalReview.identity(p));
    }
}
