package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

/** Actual1.21.9 record pair plus all39 real recipes; no Java/game/native execution. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestReviewedArtifact4110Test {
    File root=new File(System.getProperty("spudzware.project.root"));RuntimeManifest manifest;
    JSONObject object(String path)throws Exception{return new JSONObject(new String(Files.readAllBytes(new File(root,path).toPath()),"UTF-8"));}
    File fixtureFile(String path){String normalized=path.replace('\\','/');String previous="C:/SPUDZWARE/New/";return normalized.startsWith(previous)?new File(root,normalized.substring(previous.length())):new File(path);}
    JSONObject copy(JSONObject value)throws Exception{return new JSONObject(value.toString());}
    @Before public void load()throws Exception{manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());}
    class Attempt {
        JSONObject instance,receipt,metadata;LaunchSession session;
        Attempt(JSONObject selected,JSONObject installed,JSONObject mc)throws Exception {
            String game=selected.getString("minecraftVersion"),loader=selected.getString("loaderType"),version=selected.getString("loaderVersion");metadata=mc;
            instance=NativeInstances.create("Reviewed "+game,game,2048).put("loader",loader).put("loaderVersion",version).put("questStack",copy(selected)).put("vr",new JSONObject().put("enabled",true));
            receipt=new JSONObject().put("minecraftVersion",game).put("questRecipe",copy(installed)).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance))
                .put("profile",new JSONObject().put("minecraftVersion",game).put("javaMajor",installed.getJSONObject("javaRuntime").getInt("majorVersion")).put("quest",true).put("abi","arm64-v8a").put("windowSystem",installed.getJSONObject("questRenderer").getString("windowSystem")))
                .put("javaArtifact",installed.getJSONObject("javaRuntime").getJSONObject("artifact")).put("nativeGeneration",installed.getJSONObject("questRenderer").getString("nativeGeneration")).put("loaderMetadata",copy(installed.getJSONObject("resolvedLoaderMetadata")));
            File folder=new File(RuntimeEnvironment.getApplication().getFilesDir(),instance.getString("id"));folder.mkdirs();session=LaunchSession.create(folder,instance,Collections.emptyList());QuestHostVersionAdmission.record(session,instance,true);
        }
        void validate()throws Exception{QuestHostVersionAdmission.validate(session.info,instance,receipt,manifest,metadata);}
    }
    Attempt actual()throws Exception {
        return new Attempt(object("Reports/quest-review4110/SELECTED_INSTANCE.json").getJSONObject("questStack"),object("Reports/quest-review4110/INSTALLED_RECEIPT.json").getJSONObject("questRecipe"),object("Reports/quest-review4110/MINECRAFT_METADATA.json"));
    }
    @Test public void exactDeviceMismatchIsDescriptiveAndNowPassesTheRealAdmissionGate()throws Exception {
        Attempt attempt=actual();JSONObject selected=attempt.instance.getJSONObject("questStack").getJSONObject("questVivecraft"),installed=attempt.receipt.getJSONObject("questRecipe").getJSONObject("questVivecraft");
        assertEquals(selected.getString("checksum"),installed.getString("checksum"));assertEquals(selected.getLong("size"),installed.getLong("size"));assertEquals(selected.getString("sourceRevision"),installed.getString("sourceRevision"));assertNotEquals(selected.getString("filename"),installed.getString("filename"));
        Method canonical=QuestHostVersionAdmission.class.getDeclaredMethod("canonical",Object.class,int.class);canonical.setAccessible(true);assertNotEquals(canonical.invoke(null,selected,0),canonical.invoke(null,installed,0));
        String before=attempt.instance.toString(),receiptBefore=attempt.receipt.toString(),proof=attempt.session.info.toString();attempt.validate();assertEquals(before,attempt.instance.toString());assertEquals(receiptBefore,attempt.receipt.toString());assertEquals(proof,attempt.session.info.toString());
    }
    @Test public void sameBinaryPresentationChangesPassForAll39PublishedLoaderPairs()throws Exception {
        JSONArray recipes=object("Reports/quest-legacy4108/RESOLVED_PROFILES.json").getJSONArray("profiles"),audit=new JSONArray();
        for(int i=0;i<recipes.length();i++){
            JSONObject selected=recipes.getJSONObject(i),installed=copy(selected),artifact=installed.getJSONObject("questVivecraft");artifact.put("filename","Vivecraft-alias.jar").put("releaseTag","descriptive-tag").put("published","2026-10-25T00:00:00Z").put("sourceReferenceNote","Attribution note only").put("sourceReferenceVerification","TAG_REFERENCE_ONLY");artifact.remove("name");if(artifact.optString("adaptation").equals("STRIP_DESKTOP_NATIVE_PAYLOADS_V1"))artifact.remove("adaptation");
            Attempt attempt=new Attempt(selected,installed,object("Reports/quest-legacy4108/MC_"+selected.getString("minecraftVersion")+".json"));attempt.validate();audit.put(new JSONObject().put("minecraftVersion",selected.getString("minecraftVersion")).put("loader",selected.getString("loaderType")).put("passed",true));
        }
        assertEquals(39,audit.length());RuntimeFiles.write(new File(root,"Reports/quest-review4110/REVIEW_MATRIX.json"),new JSONObject().put("scope","Real metadata host-admission checks only; no game/VR acceptance").put("rows",audit));
    }
    @Test public void executableArtifactIdentitiesAndUnknownFieldsCannotBorrowApproval()throws Exception {
        for(String key:new String[]{"checksum","size","version","sourceRevision","source","url","asset","license","provider","bindings","unexpectedExecutableSetting"}){
            Attempt attempt=actual();JSONObject artifact=attempt.receipt.getJSONObject("questRecipe").getJSONObject("questVivecraft");artifact.put(key,key.equals("size")?artifact.getLong("size")+1:"tampered");assertThrows(key,IOException.class,attempt::validate);
        }
    }
    @Test public void unknownAdaptationAndUnsafeFilenameAliasesAreStillRejected()throws Exception {
        Attempt attempt=actual();attempt.receipt.getJSONObject("questRecipe").getJSONObject("questVivecraft").put("adaptation","DO_NOT_APPLY_REQUIRED_PORT");assertThrows(IOException.class,attempt::validate);
        for(String value:new String[]{"../other.jar","/outside.jar","C:\\outside.jar","file.exe"}){Attempt unsafe=actual();unsafe.receipt.getJSONObject("questRecipe").getJSONObject("questVivecraft").put("filename",value);assertThrows(value,IOException.class,unsafe::validate);}
        Attempt object=actual();object.receipt.getJSONObject("questRecipe").getJSONObject("questVivecraft").put("sourceReferenceNote",new JSONObject().put("nested","unexpected"));assertThrows(IOException.class,object::validate);
    }
    @Test public void changedJavaRendererNativesControllersAndLoaderContractsStayExact()throws Exception {
        for(String key:new String[]{"javaRuntime","questRenderer","nativeLibraries","adapterContract","controllerBindings","launchConfiguration","compatibilityRuntime","requiredMods"}){Attempt attempt=actual();attempt.receipt.getJSONObject("questRecipe").put(key,new JSONObject().put("tampered",true));assertThrows(key,Exception.class,attempt::validate);}
        Attempt loader=actual();loader.receipt.getJSONObject("loaderMetadata").put("mainClass","tampered.Main");assertThrows(IOException.class,loader::validate);
    }
    @Test public void sameAttemptFullConsentCannotBeCachedOrReusedAfterDescriptionChanges()throws Exception {
        Attempt attempt=actual();attempt.instance.getJSONObject("questStack").getJSONObject("questVivecraft").put("name","Changed after consent");assertThrows(IOException.class,attempt::validate);
        attempt=actual();attempt.session.info.put("sessionId","different-attempt");assertThrows(IOException.class,attempt::validate);
        attempt=actual();attempt.receipt.put("selectionFingerprint","stale");assertThrows(IOException.class,attempt::validate);
    }
    @Test public void revocationOrDifferentMinecraftSelectionStillBlocksAdmission()throws Exception {
        Attempt revoked=actual();revoked.receipt.getJSONObject("questRecipe").put("status","BROKEN");assertThrows(IOException.class,revoked::validate);
        Attempt disabled=actual();disabled.instance.getJSONObject("vr").put("enabled",false);assertThrows(IOException.class,disabled::validate);
        Attempt other=actual();other.metadata.put("id","1.21.8");assertThrows(IOException.class,other::validate);
    }
    @Test public void allSixPreviouslyConfirmedIdenticalArtifactsRemainAdmittedUnchanged()throws Exception {
        JSONArray pins=object("native/quest/src/main/assets/quest-confirmed-play.json").getJSONArray("profiles");JSONObject witnesses=object("Reports/quest-classpath4109/FIXTURE_INPUTS.json").getJSONObject("witnesses");assertEquals(6,pins.length());
        for(int n=0;n<pins.length();n++){JSONObject pin=pins.getJSONObject(n),recipe=pin.getJSONObject("recipe");JSONObject mc=new JSONObject(new String(Files.readAllBytes(fixtureFile(witnesses.getJSONObject(pin.getString("minecraftVersion")).getString("path")).toPath()),"UTF-8"));Attempt attempt=new Attempt(recipe,recipe,mc);String before=attempt.instance.toString(),installed=attempt.receipt.toString();attempt.validate();assertEquals(before,attempt.instance.toString());assertEquals(installed,attempt.receipt.toString());}
    }
}
