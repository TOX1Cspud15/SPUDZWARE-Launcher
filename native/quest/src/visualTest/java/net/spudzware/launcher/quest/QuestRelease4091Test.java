package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.nio.file.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestRelease4091Test {
 private JSONObject catalog()throws Exception{try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open("quest-confirmed-play.json")){return new JSONObject(new String(in.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));}}
 private RuntimeManifest manifest()throws Exception{return RuntimeManifest.load(RuntimeEnvironment.getApplication());}
 private JSONObject profile(String mc)throws Exception{JSONArray pins=catalog().getJSONArray("profiles");for(int i=0;i<pins.length();i++)if(pins.getJSONObject(i).getString("minecraftVersion").equals(mc))return new JSONObject(pins.getJSONObject(i).getJSONObject("recipe").toString());throw new AssertionError(mc);}
 private JSONObject instance(String mc)throws Exception{return NativeInstances.create("Preserve existing "+mc,mc,2048).put("loader","fabric").put("loaderVersion","0.19.5").put("questStack",profile(mc)).put("vr",new JSONObject().put("enabled",true));}
 @After public void cleanup(){new File(RuntimeEnvironment.getApplication().getFilesDir(),"quest-native-diagnostics.json").delete();}
 @Test public void bothExactUserConfirmedCombinationsGainPublicPlayWithoutMutatingInstances()throws Exception{
  for(String mc:new String[]{"1.21.11","26.3","26.2","26.1.2"}){JSONObject i=instance(mc);String before=i.toString();assertTrue(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),i));assertEquals(before,i.toString());}
 }
 @Test public void untestedVersionsLoadersPinsJavaAndRendererCannotBorrowAcceptance()throws Exception{
  JSONObject c=catalog();RuntimeManifest m=manifest();
  for(String key:new String[]{"minecraftVersion","loaderVersion","loader"}){JSONObject i=instance("26.3");i.put(key,"changed");assertFalse(key,QuestReleasePolicy.accepted(i,c,m));}
  for(String key:new String[]{"version","checksum","sourceRevision"}){JSONObject i=instance("26.3");i.getJSONObject("questStack").getJSONObject("questVivecraft").put(key,"changed");assertFalse(key,QuestReleasePolicy.accepted(i,c,m));}
  for(String key:new String[]{"name","version","windowSystem","nativeGeneration"}){JSONObject i=instance("26.3");i.getJSONObject("questStack").getJSONObject("questRenderer").put(key,"changed");assertFalse(key,QuestReleasePolicy.accepted(i,c,m));}
  JSONObject i=instance("26.3");i.getJSONObject("questStack").getJSONObject("javaRuntime").getJSONObject("artifact").put("checksum","changed");assertFalse(QuestReleasePolicy.accepted(i,c,m));
  for(String status:new String[]{"BROKEN","UNSUPPORTED","PENDING"}){i=instance("26.3");i.getJSONObject("questStack").put("status",status);assertFalse(QuestReleasePolicy.accepted(i,c,m));}
 }
 @Test public void acceptanceRequiresTheExactWorkingModernJavaAndGraphicsPins()throws Exception{
  JSONObject c=catalog(),i=instance("26.3"),raw=new JSONObject(manifest().data.toString());
  raw.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34").getJSONArray("javaAssets").getJSONObject(0).put("checksum","changed");assertFalse(QuestReleasePolicy.accepted(i,c,new RuntimeManifest(raw)));
  raw=new JSONObject(manifest().data.toString());raw.getJSONObject("quest").getJSONObject("sdlShaderCompilerFix").put("checksum","changed");assertFalse(QuestReleasePolicy.accepted(i,c,new RuntimeManifest(raw)));
 }
 @Test public void catalogCopiesPromoteOnlyTheTwoConfirmedFabricCombinationsAndPreserveRevocation()throws Exception{
  QuestVersionManifest base=QuestVersionManifest.load(RuntimeEnvironment.getApplication()),accepted=QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),base);int count=0;
  JSONArray rows=accepted.profiles();for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(QuestVRCompatibilityResolver.verified(row)){assertTrue(Arrays.asList("1.21.11","26.3","26.2","26.1.2","26.1.1","26.1").contains(row.getString("minecraftVersion")));assertEquals("fabric",row.getString("loaderType"));count++;}}
  assertEquals(6,count);assertEquals("EXPERIMENTAL",base.profile("1.21.11","fabric").getString("status"));
  JSONObject revoked=profile("26.3");revoked.put("status","BROKEN");QuestVersionManifest deny=new QuestVersionManifest(new JSONObject().put("schemaVersion",2).put("revision","revoked").put("profiles",new JSONArray().put(revoked)));
  assertEquals("BROKEN",QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),deny).profile("26.3","fabric").getString("status"));
 }
 @Test public void actualActivityNormalPlayGateAdmits26_3WithoutDeveloperModeOrExperimentalButton()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();
  try{Method gate=QuestActivity.class.getDeclaredMethod("publicPlayAllowed",JSONObject.class);gate.setAccessible(true);assertEquals(true,gate.invoke(a,instance("26.3")));}
  finally{Field f=QuestActivity.class.getDeclaredField("worker");f.setAccessible(true);((java.util.concurrent.ExecutorService)f.get(a)).shutdownNow();}
 }
 @Test public void explicitHostRollbackStillBlocksBothAnnotatedConfirmedRecipes()throws Exception{
  File config=new File(RuntimeEnvironment.getApplication().getFilesDir(),"quest-native-diagnostics.json");RuntimeFiles.write(config,new JSONObject().put("profile","baseline").put(QuestRuntimeHost.FLAG,false));
  QuestVersionManifest accepted=QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),QuestVersionManifest.load(RuntimeEnvironment.getApplication()));
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();
  try{Method gate=QuestActivity.class.getDeclaredMethod("publicPlayAllowed",JSONObject.class);gate.setAccessible(true);
   for(String mc:new String[]{"1.21.11","26.3","26.2","26.1.2"}){JSONObject i=instance(mc);i.put("questStack",accepted.profile(mc,"fabric"));assertTrue(QuestVRCompatibilityResolver.verified(i.getJSONObject("questStack")));assertEquals(false,gate.invoke(a,i));}
  }finally{Field f=QuestActivity.class.getDeclaredField("worker");f.setAccessible(true);((java.util.concurrent.ExecutorService)f.get(a)).shutdownNow();}
 }
 @Test public void questOverlayPreservesOutsideBatchAndAdmitsOnlyAuditedRecipeUpdates()throws Exception{
  QuestVersionManifest overlay=QuestVersionManifest.load(RuntimeEnvironment.getApplication());
  Path original=Paths.get(System.getProperty("spudzware.project.root"),"native/shared/src/main/assets/quest-vr-profiles.json");
  QuestVersionManifest base=new QuestVersionManifest(new JSONObject(new String(Files.readAllBytes(original),java.nio.charset.StandardCharsets.UTF_8)));JSONArray originals=base.profiles();
  Path audit=Paths.get(System.getProperty("spudzware.project.root"),"Reports/quest-legacy4108/RESOLVED_PROFILES.json");
  QuestVersionManifest resolved=new QuestVersionManifest(new JSONObject(new String(Files.readAllBytes(audit),java.nio.charset.StandardCharsets.UTF_8)).put("schemaVersion",2).put("revision","resolver-audit4108"));
  assertEquals(19,originals.length());assertEquals(85,overlay.profiles().length());assertEquals(39,resolved.profiles().length());
  for(int n=0;n<originals.length();n++){JSONObject p=originals.getJSONObject(n),current=overlay.profile(p.getString("minecraftVersion"),p.getString("loaderType"));
   JSONObject reviewed=resolved.profile(p.getString("minecraftVersion"),p.getString("loaderType"));
   if(reviewed==null)assertEquals(p.toString(),current.toString());
   else assertEquals(QuestExperimentalReview.identity(reviewed),QuestExperimentalReview.identity(current));}
  JSONArray audited=resolved.profiles();for(int n=0;n<audited.length();n++){JSONObject p=audited.getJSONObject(n);assertEquals(QuestExperimentalReview.identity(p),QuestExperimentalReview.identity(overlay.profile(p.getString("minecraftVersion"),p.getString("loaderType"))));}
  int fabric=0;JSONArray rows=overlay.profiles();for(int n=0;n<rows.length();n++){JSONObject p=rows.getJSONObject(n);assertFalse(QuestVRCompatibilityResolver.verified(p));if(p.optString("loaderType").equals("fabric"))fabric++;}assertEquals(25,fabric);
 }
 @Test public void normalPublicPlayStillRecordsTheSameExactAttemptProofRequiredByTheWorkingHost()throws Exception{
  for(boolean annotated:new boolean[]{false,true}){
  JSONObject i=instance("26.3");if(annotated)i.put("questStack",QuestReleasePolicy.annotate(RuntimeEnvironment.getApplication(),QuestVersionManifest.load(RuntimeEnvironment.getApplication())).profile("26.3","fabric"));
  JSONObject recipe=i.getJSONObject("questStack"),metadata=new JSONObject(new String(Files.readAllBytes(Paths.get(System.getProperty("spudzware.project.root"),"Reports/version-support4083/upstream/mc-26.3.json")),java.nio.charset.StandardCharsets.UTF_8));
  File dir=new File(RuntimeEnvironment.getApplication().getFilesDir(),i.getString("id"));dir.mkdirs();File version=new File(dir,"version.json");RuntimeFiles.write(version,metadata);
  JSONObject receipt=new JSONObject().put("minecraftVersion","26.3").put("questRecipe",new JSONObject(recipe.toString())).put("metadataPath",version.getAbsolutePath()).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(i)).put("profile",new JSONObject().put("minecraftVersion","26.3").put("javaMajor",25).put("quest",true).put("abi","arm64-v8a").put("windowSystem","SDL3")).put("javaArtifact",manifest().java(25,"arm64-v8a")).put("nativeGeneration","ANDROID_LWJGL34").put("loaderMetadata",recipe.getJSONObject("resolvedLoaderMetadata"));
  LaunchSession session=LaunchSession.create(dir,i,Collections.emptyList());session.info.put(QuestRuntimeHost.FLAG,true);
  assertThrows(IOException.class,()->QuestRuntimeHost.verifyStack(RuntimeEnvironment.getApplication(),session,i,receipt));String original=i.toString(),oldReceipt=receipt.toString();
  QuestReleasePolicy.recordPublic(RuntimeEnvironment.getApplication(),session,i);QuestLaunchIdentity.selected(i,session);QuestRuntimeHost.verifyStack(RuntimeEnvironment.getApplication(),session,i,receipt);
  assertEquals(original,i.toString());assertEquals(oldReceipt,receipt.toString());
  session.info.put("instanceId","changed");assertThrows(IOException.class,()->QuestRuntimeHost.verifyStack(RuntimeEnvironment.getApplication(),session,i,receipt));
  }
 }
 @Test public void confirmedProfileCannotGenerateAPermitAfterRevocation()throws Exception{
  JSONObject i=instance("26.3");i.getJSONObject("questStack").put("status","BROKEN");File dir=new File(RuntimeEnvironment.getApplication().getFilesDir(),i.getString("id"));dir.mkdirs();LaunchSession session=LaunchSession.create(dir,i,Collections.emptyList());
  assertThrows(IOException.class,()->QuestReleasePolicy.recordPublic(RuntimeEnvironment.getApplication(),session,i));assertFalse(session.info.has("questHostExperimentalRecipe"));
 }
 @Test public void preservedSurfaceLifetimeSettingDoesNotBlockPublicAdmissionOrGetRewritten()throws Exception{
  File config=new File(RuntimeEnvironment.getApplication().getFilesDir(),"quest-native-diagnostics.json");JSONObject saved=new JSONObject().put("profile","baseline").put("surfaceLifetimeTest",true);RuntimeFiles.write(config,saved);
  assertTrue(QuestRuntimeHost.requested(RuntimeEnvironment.getApplication()));assertTrue(QuestReleasePolicy.accepted(RuntimeEnvironment.getApplication(),instance("26.3")));assertEquals(saved.toString(),RuntimeFiles.object(config).toString());
 }
}
