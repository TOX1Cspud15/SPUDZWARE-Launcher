package net.spudzware.nativecore.update;
import java.io.*;import java.util.*;import java.util.zip.*;import org.json.*;import org.junit.*;import org.junit.rules.TemporaryFolder;import static org.junit.Assert.*;
public final class UpdatePolicyTest {
 @Rule public TemporaryFolder temp=new TemporaryFolder();
 private JSONObject metadata()throws Exception{return new JSONObject().put("pubDate","2026-10-13T20:00:00Z").put("platform","android").put("channel","stable").put("version","0.9.0").put("packageId","net.spudzware.launcher.mobile").put("sha256","a".repeat(64)).put("signerSha256","b".repeat(64)).put("size",100).put("versionCode",4100).put("url","https://api.spudzware.net/api/launcher/update/files/update.apk").put("notes","Release").put("required",false);}
 private interface Work{void run()throws Exception;}
 private void rejected(Work work)throws Exception{try{work.run();fail("Invalid release must be rejected");}catch(IOException|IllegalArgumentException expected){}}
 @Test public void semanticVersionsFollowPrereleaseAndBuildPrecedence()throws Exception {String[] sequence={"1.0.0-alpha","1.0.0-alpha.1","1.0.0-alpha.beta","1.0.0-beta","1.0.0-beta.2","1.0.0-beta.11","1.0.0-rc.1","1.0.0"};for(int n=1;n<sequence.length;n++)assertTrue(UpdatePolicy.compare(sequence[n],sequence[n-1])>0);assertEquals(0,UpdatePolicy.compare("1.0.0+build.2","1.0.0+build.1"));rejected(()->UpdatePolicy.compare("01.2.3","1.2.3"));rejected(()->UpdatePolicy.compare("1.2.3-beta.01","1.2.3"));}
 @Test public void platformChannelPackageHashAndSizeAreBoundToThisInstall()throws Exception {new UpdatePolicy.Release(metadata(),"android","stable","0.8.0");for(String field:new String[]{"platform","channel","packageId","sha256","signerSha256"})rejected(()->new UpdatePolicy.Release(metadata().put(field,"wrong"),"android","stable","0.8.0"));rejected(()->new UpdatePolicy.Release(metadata().put("size",UpdatePolicy.MAX_APK+1),"android","stable","0.8.0"));rejected(()->new UpdatePolicy.Release(metadata().put("version","0.9.0-beta.1"),"android","stable","0.8.0"));rejected(()->new UpdatePolicy.Release(metadata(),"android","stable","1.0.0"));}
 @Test public void missingOrExplicitNullMinimumDoesNotInvalidateTheRelease()throws Exception {
  assertFalse(new UpdatePolicy.Release(metadata(),"android","stable","0.8.0").required);
  // The host-side org.json differs from Android's optString when a value is explicitly null.
  JSONObject androidJson=new JSONObject(metadata().toString()) {
   @Override public String optString(String key,String fallback){return opt(key)==JSONObject.NULL?"null":super.optString(key,fallback);}
  };
  androidJson.put("minimumVersion",JSONObject.NULL).put("required",true);
  assertTrue(new UpdatePolicy.Release(androidJson,"android","stable","0.8.0").required);
 }
 @Test public void validMinimumDoesNotChangeTheServerUpdatePolicy()throws Exception {
  assertFalse(new UpdatePolicy.Release(metadata().put("minimumVersion","0.0.0"),"android","stable","0.8.0").required);
  assertTrue(new UpdatePolicy.Release(metadata().put("minimumVersion","0.9.0").put("required",true),"android","stable","0.8.0").required);
  for(Object bad:new Object[]{"0.9.1","null","not-a-version",9,true})
   rejected(()->new UpdatePolicy.Release(metadata().put("minimumVersion",bad),"android","stable","0.8.0"));
 }
 @Test public void onlyTheProductionHttpsArtifactPathIsAccepted()throws Exception {for(String url:new String[]{"http://api.spudzware.net/api/launcher/update/files/a.apk","https://evil.example/api/launcher/update/files/a.apk","https://api.spudzware.net:443/api/launcher/update/files/a.apk","https://api.spudzware.net/api/launcher/update/files/../a.apk","https://api.spudzware.net/api/launcher/update/files/a.apk?token=x","https://api.spudzware.net/api/launcher/update/files/%2e%2e"})rejected(()->UpdatePolicy.url(url));}
 @Test public void catalogUsesTheQuestBuildAndTrustsOnlyTheInstalledSigner()throws Exception {
  JSONObject quest=new JSONObject().put("platform","quest").put("buildId","quest-4132").put("version","0.7.20")
      .put("channel","stable").put("publishedAt","2026-11-08T09:00:00Z").put("filename","quest.apk")
      .put("downloadUrl","/api/launcher/releases/quest/quest-4132/download").put("sha256","a".repeat(64))
      .put("sizeBytes",100).put("releaseNotes","Quest update");
  JSONObject android=new JSONObject().put("platform","android").put("version","9.0.0");
  JSONObject catalog=new JSONObject().put("ok",true).put("schema_version",1).put("releases",new JSONArray().put(android).put(quest));
  UpdatePolicy.Release release=UpdatePolicy.approvedRelease(catalog,"quest-arm64","stable","0.7.19");
  assertTrue(release.required);
  String app=release.packageId;
  Set<String> original=Set.of("b".repeat(64)), wrong=Set.of("c".repeat(64));
  UpdatePolicy.installedPackage(release,app,4131,original,app,"0.7.20",4132,original);
  rejected(()->UpdatePolicy.installedPackage(release,app,4131,original,app,"0.7.20",4131,original));
  rejected(()->UpdatePolicy.installedPackage(release,app,4131,original,app,"0.7.20",4132,wrong));
  assertNull(UpdatePolicy.approvedRelease(catalog,"quest-arm64","stable","0.7.20"));
  quest.put("downloadUrl","/api/launcher/releases/android/quest-4132/download");
  rejected(()->UpdatePolicy.approvedRelease(catalog,"quest-arm64","stable","0.7.19"));
 }
 @Test public void PublishedSignerCannotReplaceTheInstalledTrustAnchor()throws Exception {UpdatePolicy.Release r=new UpdatePolicy.Release(metadata(),"android","stable","0.8.0");String id=r.packageId;Set<String> good=Set.of("b".repeat(64)),wrong=Set.of("c".repeat(64));UpdatePolicy.installedPackage(r,id,4000,good,id,"0.9.0",4100,good);rejected(()->UpdatePolicy.installedPackage(r,id,4000,wrong,id,"0.9.0",4100,good));rejected(()->UpdatePolicy.installedPackage(r,id,4000,good,id,"0.9.0",4100,wrong));rejected(()->UpdatePolicy.installedPackage(r,id,4100,good,id,"0.9.0",4100,good));rejected(()->UpdatePolicy.installedPackage(r,id,4000,good,id,"0.9.1",4100,good));rejected(()->UpdatePolicy.installedPackage(r,id,4000,good,"net.spudzware.launcher.quest","0.9.0",4100,good));}
 private File zip(String...names)throws Exception{File f=temp.newFile();try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(f))){for(String name:names){out.putNextEntry(new ZipEntry(name));out.write(new byte[]{1,2});out.closeEntry();}}return f;}
 @Test public void QuestRequiresItsArm64RuntimeAndAndroidRequiresACompatibleAbi()throws Exception {File good=zip("lib/arm64-v8a/libspudzware_quest.so");UpdatePolicy.nativeArchive(good,"quest-arm64",new String[]{"arm64-v8a"});rejected(()->UpdatePolicy.nativeArchive(zip("lib/x86_64/libspudzware_quest.so"),"quest-arm64",new String[]{"arm64-v8a"}));rejected(()->UpdatePolicy.nativeArchive(zip("lib/arm64-v8a/libspudzware_quest.so","lib/x86_64/other.so"),"quest-arm64",new String[]{"arm64-v8a"}));rejected(()->UpdatePolicy.nativeArchive(good,"android",new String[]{"x86_64"}));}
}
