package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestHostAdmission4084Test {
 private JSONObject instance,receipt,metadata;private LaunchSession session;private RuntimeManifest manifest;
 private JSONObject copy(JSONObject v)throws Exception{return new JSONObject(v.toString());}
 private File root(){return new File(System.getProperty("spudzware.project.root"));}
 @Before public void fixture()throws Exception {
  manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());
  JSONObject recipe=RuntimeFiles.object(new File(root(),"Reports/version-support4083/26.3-FABRIC-RESOLVED-PROFILE.json"));
  metadata=RuntimeFiles.object(new File(root(),"Reports/version-support4083/upstream/mc-26.3.json"));
  instance=NativeInstances.create("Separate26.3","26.3",2048).put("loader","fabric").put("loaderVersion",recipe.getString("loaderVersion")).put("questStack",recipe).put("vr",new JSONObject().put("enabled",true));
  File temporary=new File(RuntimeEnvironment.getApplication().getFilesDir(),instance.getString("id"));temporary.mkdirs();File version=new File(temporary,"version.json");RuntimeFiles.write(version,metadata);
  receipt=new JSONObject().put("minecraftVersion","26.3").put("questRecipe",copy(recipe)).put("metadataPath",version.getAbsolutePath()).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance))
   .put("profile",new JSONObject().put("minecraftVersion","26.3").put("javaMajor",25).put("quest",true).put("abi","arm64-v8a").put("windowSystem","SDL3"))
   .put("javaArtifact",manifest.java(25,"arm64-v8a")).put("nativeGeneration","ANDROID_LWJGL34").put("loaderMetadata",copy(recipe.getJSONObject("resolvedLoaderMetadata")));
  session=LaunchSession.create(temporary,instance,Collections.emptyList());session.info.put(QuestRuntimeHost.FLAG,true);
 }
 private void permit()throws Exception{QuestHostVersionAdmission.record(session,instance,true);QuestLaunchIdentity.selected(instance,session);}
 private void verify()throws Exception{QuestRuntimeHost.verifyStack(RuntimeEnvironment.getApplication(),session,instance,receipt);}
 @Test public void measured26_3FailureIsReproducedThenActualHostGateAdmitsTheReviewedReceipt()throws Exception {
  IOException previous=assertThrows(IOException.class,()->QuestRuntimeHost.validateStack(QuestRuntimeHost.profile(RuntimeEnvironment.getApplication()),instance,receipt));assertTrue(previous.getMessage().contains("recorded playable"));
  permit();String before=instance.toString(),installed=receipt.toString();verify();assertEquals(before,instance.toString());assertEquals(installed,receipt.toString());
  String events=new String(java.nio.file.Files.readAllBytes(new File(session.directory,"events.ndjson").toPath()),java.nio.charset.StandardCharsets.UTF_8);
  assertTrue(events.contains("exactExperimentalRecipe=true"));assertTrue(events.contains("physicalVisibilityVerified=false"));assertFalse(events.contains("JLI_ENTERED"));assertFalse(events.contains("GAME_FRAME"));
 }
 @Test public void missingConsentCannotEnterTheExperimentalHost()throws Exception{assertThrows(IOException.class,this::verify);}
 @Test public void normalPlayDoesNotCreateAnExperimentalPermit()throws Exception{String before=session.info.toString();QuestHostVersionAdmission.record(session,instance,false);assertEquals(before,session.info.toString());assertThrows(IOException.class,this::verify);}
 @Test public void authorizationSurvivesOnlyTheSamePersistedLaunchSession()throws Exception{
  permit();session=LaunchSession.open(session.directory.getParentFile().getParentFile(),session.id(),Collections.emptyList());verify();
  String original=session.id();session.info.put("sessionId","a-different-attempt");assertThrows(IOException.class,this::verify);session.info.put("sessionId",original);
  session.info.put("instanceId",UUID.randomUUID().toString());assertThrows(IOException.class,this::verify);
 }
 @Test public void changingMemorySelectionOrRecipeAfterConsentIsRefused()throws Exception{
  permit();instance.put("ramMb",3072);assertThrows(IOException.class,this::verify);instance.put("ramMb",2048);
  instance.getJSONObject("questStack").put("status","BROKEN");assertThrows(IOException.class,this::verify);
 }
 @Test public void staleInstallationReceiptIsRefused()throws Exception{permit();receipt.put("selectionFingerprint","stale");assertThrows(IOException.class,this::verify);}
 @Test public void selectedAndInstalledNativeVrJavaOrControllerPinsCannotDiverge()throws Exception{
  permit();JSONObject original=copy(receipt);
  for(String key:new String[]{"questVivecraft","javaRuntime","questRenderer","nativeLibraries","adapterContract","controllerBindings","launchConfiguration","requiredMods"}){
   receipt=copy(original);receipt.getJSONObject("questRecipe").put(key,new JSONObject().put("tampered",true));assertThrows(key,IOException.class,this::verify);
  }
 }
 @Test public void wrongJavaWindowNativeGenerationAndLoaderReceiptsAreRefused()throws Exception{
  permit();JSONObject original=copy(receipt);
  receipt.getJSONObject("profile").put("javaMajor",21);assertThrows(IOException.class,this::verify);
  receipt=copy(original);receipt.getJSONObject("profile").put("windowSystem","GLFW");assertThrows(IOException.class,this::verify);
  receipt=copy(original);receipt.put("nativeGeneration","ANDROID_GLFW_LWJGL33");assertThrows(IOException.class,this::verify);
  receipt=copy(original);receipt.getJSONObject("loaderMetadata").put("spudzwareLoaderVersion","stale");assertThrows(IOException.class,this::verify);
  receipt=copy(original);receipt.getJSONObject("javaArtifact").put("checksum",String.join("",Collections.nCopies(64,"0")));assertThrows(IOException.class,this::verify);
 }
 @Test public void metadataForAnotherMinecraftVersionCannotEnter()throws Exception{
  permit();metadata.put("id","1.21.11");RuntimeFiles.write(new File(receipt.getString("metadataPath")),metadata);assertThrows(IOException.class,this::verify);
 }
 @Test public void unsupportedLoaderIsNotRelabelledFabric()throws Exception{
  instance.put("loader","neoforge");receipt.put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance));permit();assertThrows(IOException.class,this::verify);
 }
 @Test public void unchangedBaselineStillPassesOriginalValidationWithoutExperimentalConsent()throws Exception{
  JSONObject baseline=QuestVersionManifest.load(RuntimeEnvironment.getApplication()).profile("1.21.11","fabric");instance.put("minecraftVersion","1.21.11").put("loaderVersion","0.19.5").put("questStack",baseline);
  receipt.put("minecraftVersion","1.21.11").put("questRecipe",baseline).put("nativeGeneration","ANDROID_GLFW_LWJGL33").put("loaderMetadata",new JSONObject().put("spudzwareLoaderVersion","0.19.5"))
   .put("profile",new JSONObject().put("javaMajor",21).put("quest",true).put("abi","arm64-v8a").put("windowSystem","GLFW"));verify();
  receipt.getJSONObject("profile").put("javaMajor",25);permit();assertThrows(IOException.class,this::verify);
 }
}
