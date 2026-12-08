package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.Test;
import java.util.*;
import java.nio.file.*;
import static org.junit.Assert.*;

public class QuestVersionBrowserTest {
 private JSONObject row(String id,String type)throws Exception{return new JSONObject().put("minecraftVersion",id).put("type",type);}
 @Test public void latestStableLeadsEvenWhenCompatibilityRecipesWereFirst()throws Exception {
  JSONArray official=new JSONArray().put(new JSONObject().put("id","future-snapshot").put("type","snapshot").put("releaseTime","2030-01-01T00:00:00Z"))
   .put(new JSONObject().put("id","new-stable").put("type","release").put("releaseTime","2029-01-01T00:00:00Z"))
   .put(new JSONObject().put("id","accepted").put("type","release").put("releaseTime","2025-01-01T00:00:00Z"));
  JSONArray choices=new JSONArray().put(row("accepted","release")).put(row("saved-only","release")).put(row("future-snapshot","snapshot")).put(row("new-stable","release"));String before=choices.toString();
  JSONArray sorted=QuestVersionBrowser.ordered(official,choices,"new-stable");assertEquals("new-stable",sorted.getJSONObject(0).getString("minecraftVersion"));assertEquals("saved-only",sorted.getJSONObject(3).getString("minecraftVersion"));assertEquals(before,choices.toString());
 }
 @Test public void timestampOffsetsUseActualInstantsInsteadOfStringOrder()throws Exception {
  JSONArray official=new JSONArray().put(new JSONObject().put("id","a").put("type","release").put("releaseTime","2025-01-01T02:00:00+03:00"))
   .put(new JSONObject().put("id","b").put("type","release").put("releaseTime","2025-01-01T00:00:00Z"));
  JSONArray sorted=QuestVersionBrowser.ordered(official,new JSONArray().put(row("a","release")).put(row("b","release")),"");assertEquals("b",sorted.getJSONObject(0).getString("minecraftVersion"));
 }
 @Test public void searchAndIndependentHistoricalFiltersRetainOfficialTypes()throws Exception {
  JSONArray rows=new JSONArray().put(row("1.0","release")).put(row("b1.7.3","old_beta")).put(row("a1.2.6","old_alpha")).put(row("26.3-pre-1","snapshot")).put(row("26w14a","snapshot"));
  assertEquals(1,QuestVersionBrowser.filter(rows,"RELEASES",false,Collections.emptySet(),"1.0").length());
  assertEquals(1,QuestVersionBrowser.filter(rows,"BETA",false,Collections.emptySet(),"").length());
  assertEquals(1,QuestVersionBrowser.filter(rows,"ALPHA",false,Collections.emptySet(),"").length());
  assertEquals(1,QuestVersionBrowser.filter(rows,"PRERELEASES",true,Collections.emptySet(),"").length());
  assertEquals(1,QuestVersionBrowser.filter(rows,"SNAPSHOTS",true,Collections.emptySet(),"").length());
  assertEquals(0,QuestVersionBrowser.filter(rows,"PRERELEASES",false,Collections.emptySet(),"").length());
  assertEquals(1,QuestVersionBrowser.filter(rows,"INSTALLED",false,Collections.singleton("1.0"),"").length());
  assertEquals(1,QuestVersionBrowser.filter(rows,"ALL",true,Collections.emptySet()," B1.7 ").length());
 }
 @Test public void prereleaseConventionsCoverOldAndNewReleaseMetadata() {
  for(String id:new String[]{"26.3-pre-1","1.21-pre1","26.3-rc-3","1.9 Pre-Release 2","1.16 Release Candidate 1"})assertTrue(id,QuestVersionBrowser.prerelease(id));
  assertFalse(QuestVersionBrowser.prerelease("26w14a"));assertFalse(QuestVersionBrowser.prerelease("26.3"));
 }
 @Test public void metadataOrInstallationDoesNotInventHeadsetAcceptance()throws Exception {
  assertEquals("UNTESTED",QuestVersionBrowser.compatibility(null));
  JSONObject p=new JSONObject().put("status","EXPERIMENTAL").put("complete",true).put("integrationImplemented",true);
  assertEquals("INSTALLATION REQUIRED",QuestVersionBrowser.compatibility(p));assertFalse(QuestVRCompatibilityResolver.verified(p));
  p.put("status","VERIFIED");assertEquals("UNTESTED",QuestVersionBrowser.compatibility(p));
  p.put("validation",new JSONObject().put("headsetPassed",true).put("evidence","exact-test-record"));assertEquals("VR VERIFIED",QuestVersionBrowser.compatibility(p));
  p.put("status","BROKEN");assertEquals("UNSUPPORTED",QuestVersionBrowser.compatibility(p));
 }
 @Test public void everyLiveOfficialVersionSurvivesDiscoveryAndTheCatalogueIsNotHardcoded()throws Exception {
  Path root=Paths.get(System.getProperty("spudzware.project.root"));JSONObject feed=new JSONObject(new String(Files.readAllBytes(root.resolve("Reports/version-support4083/upstream/mojang.json")),java.nio.charset.StandardCharsets.UTF_8));
  MinecraftVersions v=new MinecraftVersions(feed);JSONArray choices=new QuestVersionManifest(new JSONObject(new String(Files.readAllBytes(root.resolve("native/shared/src/main/assets/quest-vr-profiles.json")),java.nio.charset.StandardCharsets.UTF_8))).choices(v.all);
  JSONArray result=QuestVersionBrowser.ordered(v.all,choices,v.latestRelease);Set<String> ids=new HashSet<>();for(int i=0;i<result.length();i++)ids.add(result.getJSONObject(i).getString("minecraftVersion"));
  for(int i=0;i<v.all.length();i++)assertTrue(ids.contains(v.all.getJSONObject(i).getString("id")));assertTrue(ids.contains("1.0"));assertTrue(ids.contains("26.3"));
  assertEquals(v.latestRelease,result.getJSONObject(0).getString("minecraftVersion"));assertEquals(v.releases.length(),QuestVersionBrowser.filter(result,"RELEASES",false,Collections.emptySet(),"").length());
 }
 @Test public void optionalReviewNeverExposesTestsForTheWorkingAcceptedRecipe()throws Exception {
  Path root=Paths.get(System.getProperty("spudzware.project.root"));
  JSONObject pin=new JSONObject(new String(Files.readAllBytes(root.resolve("native/quest/src/main/assets/quest-runtime-host-profile.json")),java.nio.charset.StandardCharsets.UTF_8));
  QuestVersionManifest profiles=new QuestVersionManifest(new JSONObject(new String(Files.readAllBytes(root.resolve("native/shared/src/main/assets/quest-vr-profiles.json")),java.nio.charset.StandardCharsets.UTF_8)));
  JSONObject i=new JSONObject().put("minecraftVersion","1.21.11").put("loader","fabric").put("loaderVersion","0.19.5").put("questStack",profiles.profile("1.21.11","fabric"));String before=i.toString();
  assertTrue(QuestReleasePolicy.matches(i,pin));assertFalse(QuestVersionBrowser.optionalTesting(i,pin,true));assertEquals(before,i.toString());
  i.put("minecraftVersion","26.3");assertFalse(QuestVersionBrowser.optionalTesting(i,pin,false));
  assertFalse(QuestVersionBrowser.optionalTesting(i,pin,true));
  i.getJSONObject("questStack").put("minecraftVersion","26.3");assertTrue(QuestVersionBrowser.optionalTesting(i,pin,true));
  i.getJSONObject("questStack").put("status","BROKEN");assertFalse(QuestVersionBrowser.optionalTesting(i,pin,true));
  i.getJSONObject("questStack").put("status","EXPERIMENTAL").put("complete",false);assertFalse(QuestVersionBrowser.optionalTesting(i,pin,true));
 }
 @Test public void changingVersionsRequiresANewInstanceAndNeverMutatesWorldOrRuntimeConfiguration()throws Exception {
  JSONObject before=new JSONObject().put("minecraftVersion","accepted").put("world","keep").put("ramMb",2048),next=new JSONObject().put("minecraftVersion","new");String saved=before.toString();
  java.io.IOException error=assertThrows(java.io.IOException.class,()->QuestVersionBrowser.requireSeparateInstance(before,next,false));assertTrue(error.getMessage().contains("World save formats"));assertEquals(saved,before.toString());
  QuestVersionBrowser.requireSeparateInstance(before,next,true);QuestVersionBrowser.requireSeparateInstance(before,new JSONObject().put("minecraftVersion","accepted"),false);assertEquals(saved,before.toString());
 }
}
