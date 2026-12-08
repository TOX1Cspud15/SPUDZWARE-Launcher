package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.lang.reflect.Method;
import java.util.List;
import static org.junit.Assert.*;

/** Real bundled recipe and production action/layout routes; not physical controller or gameplay proof. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
@GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED)
public class QuestCreation4047Test {
    final QuestContinue4045Test h=new QuestContinue4045Test();
    JSONObject recipe(QuestActivity a)throws Exception{return QuestVersionManifest.load(a).profile("1.21.11","fabric");}
    Object invoke(QuestActivity a,String name,JSONObject p)throws Exception{Method m=a.getClass().getDeclaredMethod(name,JSONObject.class);m.setAccessible(true);return m.invoke(a,p);}
    void click(QuestActivity a,int id)throws Exception{h.call(a,"draw");assertTrue("Controller action must be registered: "+id,((List<?>)h.get(a,"buttons")).contains(id));h.action(a,id);}
    void apply(QuestActivity a,JSONObject p)throws Exception{
        h.action(a,20);h.set(a,"draftVersion","1.21.11");h.set(a,"loaderOrigin","Create");h.set(a,"loaderVersion","1.21.11");h.set(a,"loaderSelection","fabric");h.set(a,"loaderCandidateProfile",p);
        h.set(a,"questManifest",h.manifest(p));h.set(a,"page","Runtime Summary");click(a,5201);
        assertEquals("New Instance",h.get(a,"page"));assertEquals(2,h.get(a,"createStep"));
    }
    JSONObject save(QuestActivity a)throws Exception{click(a,78);click(a,78);click(a,78);assertEquals("Home",h.get(a,"page"));return (JSONObject)h.call(a,"selected");}
    @Test public void exactVideoTupleCanFinishWizardAndRestartWithoutPublicPlay()throws Exception{
        String id,pin;
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject p=recipe(a);pin=p.getJSONObject("questVivecraft").getString("checksum");
            assertEquals("0.19.5",p.getString("loaderVersion"));assertEquals(21,p.getJSONObject("javaRuntime").getInt("majorVersion"));assertEquals("1.21.11-1.3.7",p.getJSONObject("questVivecraft").getString("version"));
            apply(a,p);assertTrue((Boolean)h.call(a,"canContinueDraft"));assertEquals("MANUAL",h.get(a,"draftLoaderMode"));
            h.capture(a,"4047-12111-continue-enabled.png");JSONObject saved=save(a);id=saved.getString("id");
            assertEquals("1.21.11",saved.getString("minecraftVersion"));assertEquals("0.19.5",saved.getString("loaderVersion"));assertEquals("EXPERIMENTAL",saved.getJSONObject("questStack").getString("status"));
            assertFalse(saved.has("knownGoodStack"));assertFalse(h.publicPlay(a,saved.getJSONObject("questStack")));
        }
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject saved=((NativeInstances)h.get(a,"instances")).get(id);
            assertEquals(pin,saved.getJSONObject("questStack").getJSONObject("questVivecraft").getString("checksum"));
            assertFalse((Boolean)invoke(a,"publicPlayAllowed",saved));assertFalse((Boolean)invoke(a,"allowedQuestProfile",saved.getJSONObject("questStack")));
        }
    }
    @Test public void staleOrOfflineDiscoveryDoesNotInvalidatePinnedCreation()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();apply(a,recipe(a));h.set(a,"discoveryRows",new JSONArray());h.set(a,"versions",new JSONArray());
            assertTrue((Boolean)h.call(a,"canContinueDraft"));assertFalse((Boolean)((JSONObject)h.call(a,"draftCompatibility")).getBoolean("headsetVerified"));
            h.set(a,"draftRuntimeProfile",null);assertFalse((Boolean)h.call(a,"canContinueDraft"));assertTrue(((String)h.call(a,"draftBlockReason")).contains("metadata is unavailable"));
        }
    }
    @Test public void requiredStructureRevocationStorageAndTupleChangesCannotBeBypassed()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject p=recipe(a);apply(a,p);
            h.set(a,"availableStorage",0L);assertFalse((Boolean)h.call(a,"canContinueDraft"));assertTrue(((String)h.call(a,"draftBlockReason")).contains("INSUFFICIENT STORAGE"));h.set(a,"availableStorage",100000000000L);
            JSONObject bad=new JSONObject(p.toString());bad.getJSONObject("javaRuntime").getJSONObject("artifact").put("abi","x86_64");h.set(a,"draftRuntimeProfile",bad);assertFalse((Boolean)h.call(a,"canContinueDraft"));
            bad=new JSONObject(p.toString()).put("nativeLibraries",new JSONArray());h.set(a,"draftRuntimeProfile",bad);assertTrue(((String)h.call(a,"draftBlockReason")).contains("missing lib"));
            bad=new JSONObject(p.toString());bad.getJSONObject("questRenderer").put("integrated",false);h.set(a,"draftRuntimeProfile",bad);assertFalse((Boolean)h.call(a,"canContinueDraft"));
            bad=new JSONObject(p.toString());bad.getJSONArray("nativeLibraries").put(new JSONObject().put("filename","../../../evil.so"));h.set(a,"draftRuntimeProfile",bad);assertFalse((Boolean)h.call(a,"canContinueDraft"));
            h.set(a,"draftRuntimeProfile",p);h.set(a,"draftResolvedLoaderVersion","0.19.4");assertFalse((Boolean)h.call(a,"canContinueDraft"));h.set(a,"draftResolvedLoaderVersion","0.19.5");
            h.set(a,"draftLoader","quilt");assertTrue(((String)h.call(a,"draftBlockReason")).contains("different version or loader"));h.set(a,"draftLoader","fabric");
            h.set(a,"draftVersion","1.20.1");assertFalse((Boolean)h.call(a,"canContinueDraft"));h.set(a,"draftVersion","1.21.11");
            h.set(a,"questManifest",h.manifest(new JSONObject(p.toString()).put("status","BROKEN")));assertTrue(((String)h.call(a,"draftBlockReason")).contains("revoked"));
        }
    }
    @Test public void explicitTestActionIsSeparateAndStillRequiresEntitlement()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject p=recipe(a);apply(a,p);JSONObject saved=save(a);
            ((NativeSettings)h.get(a,"settings")).developerMode(true);h.set(a,"page","Ready Details");h.call(a,"draw");
            assertTrue(((List<?>)h.get(a,"buttons")).contains(5710));assertFalse(((List<?>)h.get(a,"buttons")).contains(5712));
            // Model a completed binary review only to test authorization routing. This is NOT an actual binary-review pass.
            QuestExperimentalAccess gate=(QuestExperimentalAccess)h.get(a,"experimentalAccess");String identity=QuestExperimentalReview.identity(p);gate.reviewed(identity);assertTrue(gate.confirm(identity,true,true));h.set(a,"experimentalConsentedInstanceId",saved.getString("id"));
            assertTrue((Boolean)invoke(a,"allowedQuestProfile",p));assertFalse((Boolean)invoke(a,"publicPlayAllowed",saved));
            h.capture(a,"4047-explicit-test-action.png");click(a,5712);assertEquals("Microsoft",h.get(a,"page"));assertFalse((Boolean)h.get(a,"gameLaunching"));
            assertTrue(((String)h.get(a,"notice")).contains("entitlement"));
        }
    }
    @Test public void consentCannotCrossInstancesOrSurviveDeveloperModeExit()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();JSONObject p=recipe(a);apply(a,p);JSONObject first=save(a);
            NativeInstances store=(NativeInstances)h.get(a,"instances");JSONObject second=QuestVRCompatibilityResolver.select(NativeInstances.create("Other","1.21.11",1536).put("loader","fabric").put("loaderMode","MANUAL"),p,"MANUAL");store.add(second);
            ((NativeSettings)h.get(a,"settings")).developerMode(true);QuestExperimentalAccess gate=(QuestExperimentalAccess)h.get(a,"experimentalAccess");String identity=QuestExperimentalReview.identity(p);gate.reviewed(identity);assertTrue(gate.confirm(identity,true,true));h.set(a,"experimentalConsentedInstanceId",first.getString("id"));
            assertTrue((Boolean)invoke(a,"allowedQuestProfile",p));store.select(second.getString("id"));assertFalse((Boolean)invoke(a,"allowedQuestProfile",p));store.select(first.getString("id"));
            ((NativeSettings)h.get(a,"settings")).developerMode(false);assertFalse((Boolean)invoke(a,"allowedQuestProfile",p));assertEquals(2,store.read().length());
        }
    }
    @Test public void cancelAndBackDoNotCreateOrDuplicateAnInstance()throws Exception{
        try(ActivityController<QuestActivity> c=h.open()){
            QuestActivity a=c.get();apply(a,recipe(a));h.action(a,0);assertEquals(0,((NativeInstances)h.get(a,"instances")).read().length());
            apply(a,recipe(a));save(a);h.action(a,78);assertEquals(1,((NativeInstances)h.get(a,"instances")).read().length());
        }
    }
    @Test public void realReviewRejectsMissingWrongAbiAndCorruptNativeFilesAndStorage()throws Exception{
        java.io.File root=java.nio.file.Files.createTempDirectory("quest4047-native").toFile(),file=new java.io.File(root,"libtest.so");
        JSONObject pin=new JSONObject().put("filename","libtest.so");long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        try{QuestExperimentalReview.checkPackagedNative(file,pin,deadline);fail("missing native accepted");}catch(java.io.IOException e){assertTrue(e.getMessage(),e.getMessage().contains("Missing ARM64"));}
        byte[] elf=new byte[64];elf[0]=0x7f;elf[1]='E';elf[2]='L';elf[3]='F';elf[4]=2;elf[5]=1;elf[18]=62;java.nio.file.Files.write(file.toPath(),elf);
        try{QuestExperimentalReview.checkPackagedNative(file,pin,deadline);fail("x86_64 native accepted");}catch(java.io.IOException e){assertTrue(e.getMessage(),e.getMessage().contains("Incompatible or corrupt"));}
        elf[18]=(byte)183;java.nio.file.Files.write(file.toPath(),elf);pin.put("size",64).put("checksum","0".repeat(64));
        try{QuestExperimentalReview.checkPackagedNative(file,pin,deadline);fail("bad checksum accepted");}catch(java.io.IOException e){assertTrue(e.getMessage(),e.getMessage().contains("checksum/size mismatch"));}
        try{QuestExperimentalReview.checkStorage(1024,0);fail("full storage accepted");}catch(java.io.IOException e){assertTrue(e.getMessage().contains("INSUFFICIENT STORAGE"));}
    }

}
