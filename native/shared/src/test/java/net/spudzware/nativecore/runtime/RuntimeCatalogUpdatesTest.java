package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.QuestVersionManifest;
import org.json.*;
import org.junit.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import static org.junit.Assert.*;

/** Signed metadata is eligible for installation, never physical Quest acceptance. */
public class RuntimeCatalogUpdatesTest {
    private static KeyPair keys;
    private static String publicKey;
    @BeforeClass public static void signingKey()throws Exception {KeyPairGenerator g=KeyPairGenerator.getInstance("RSA");g.initialize(2048);keys=g.generateKeyPair();publicKey=Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());}
    private static JSONObject asset(String name)throws Exception {return RuntimeFiles.object(new File(System.getProperty("spudzware.project.root"),"native/shared/src/main/assets/"+name));}
    private static JSONObject data()throws Exception {return new JSONObject().put("schemaVersion",1).put("sequence",4017).put("runtimeManifest",asset("spudzware-runtime.json")).put("questProfiles",asset("quest-vr-profiles.json"));}
    private static JSONObject recipe(JSONObject data,String mc,String loader)throws Exception {JSONArray rows=data.getJSONObject("questProfiles").getJSONArray("profiles");for(int i=0;i<rows.length();i++){JSONObject p=rows.getJSONObject(i);if(mc.equals(p.getString("minecraftVersion"))&&loader.equals(p.getString("loaderType")))return p;}throw new AssertionError("Missing test recipe "+mc+"/"+loader);}
    private static JSONObject signed(JSONObject data)throws Exception {byte[] bytes=data.toString().getBytes(StandardCharsets.UTF_8);Signature s=Signature.getInstance("SHA256withRSA");s.initSign(keys.getPrivate());s.update(bytes);return new JSONObject().put("payload",Base64.getEncoder().encodeToString(bytes)).put("signature",Base64.getEncoder().encodeToString(s.sign()));}
    private static JSONObject verify(JSONObject data)throws Exception {return RuntimeCatalogUpdates.verify(signed(data),publicKey,new RuntimeManifest(asset("spudzware-runtime.json")),new QuestVersionManifest(asset("quest-vr-profiles.json")),4017);}
    private static void rejected(JSONObject data,String reason)throws Exception {try{verify(data);fail("Signed catalogue unexpectedly accepted");}catch(IOException e){assertTrue(e.getMessage(),e.getMessage().contains(reason));}}

    @Test public void currentMixedRecipeSchemasAndApprovedBindingsAreAccepted()throws Exception {JSONObject current=data();assertTrue(recipe(current,"1.21.8","fabric").has("fabricProfile"));assertTrue(recipe(current,"1.21.11","quilt").has("loaderProfile"));JSONObject fml=recipe(current,"1.20.1","forge");assertFalse(fml.has("fabricProfile"));assertFalse(fml.has("loaderProfile"));assertTrue(fml.has("resolvedLoaderMetadata"));assertEquals(4017,verify(current).getInt("sequence"));}

    @Test public void compiledBundledVivecraftArtifactUsesApkSource()throws Exception {JSONObject current=data(),p=new JSONObject(recipe(current,"1.21.11","fabric").toString());JSONArray components=asset("quest-vivecraft-components.json").getJSONArray("components");JSONObject compiled=null;for(int i=0;i<components.length();i++){JSONObject c=components.getJSONObject(i);if(c.getJSONObject("artifact").optString("asset").equals("runtime/vivecraft/26.3/vivecraft-26.3-1.3.17-spudzware-android1-fabric.jar"))compiled=c;}assertNotNull(compiled);JSONObject artifact=compiled.getJSONObject("artifact");p.put("minecraftVersion","26.3").put("questVivecraft",artifact).put("adapterContract",compiled.getJSONObject("adapterContract")).put("javaRuntime",new JSONObject().put("majorVersion",25).put("artifact",new RuntimeManifest(asset("spudzware-runtime.json")).java(25,"arm64-v8a")));p.getJSONObject("controllerBindings").put("sourceRevision",artifact.getString("sourceRevision"));current.getJSONObject("questProfiles").getJSONArray("profiles").put(p);assertTrue(RuntimeFiles.artifactSource(artifact).startsWith("apk:runtime/vivecraft/26.3/"));assertEquals(4017,verify(current).getInt("sequence"));artifact.put("url","https://libraries.minecraft.net/conflicting.jar");rejected(current,"Untrusted bundled runtime artifact");}

    @Test public void nativeGenerationCannotBeChangedRemovedOrAdded()throws Exception {JSONObject modified=data();modified.getJSONObject("runtimeManifest").getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34").getJSONArray("nativeAssets").getJSONObject(0).put("checksum","0".repeat(64));rejected(modified,"new APK");modified=data();modified.getJSONObject("runtimeManifest").remove("nativeGenerations");rejected(modified,"new APK");modified=data();modified.getJSONObject("runtimeManifest").getJSONObject("nativeGenerations").put("UNREVIEWED",new JSONObject());rejected(modified,"new APK");}

    @Test public void nativeGenerationObjectOrderDoesNotRequireAnotherApk()throws Exception {JSONObject current=data(),runtime=current.getJSONObject("runtimeManifest"),generation=runtime.getJSONObject("nativeGenerations").getJSONObject("ANDROID_LWJGL34"),reordered=new JSONObject();List<String> names=new ArrayList<>();Iterator<String> iterator=generation.keys();while(iterator.hasNext())names.add(iterator.next());Collections.reverse(names);for(String name:names)reordered.put(name,generation.get(name));runtime.getJSONObject("nativeGenerations").put("ANDROID_LWJGL34",reordered);assertEquals(4017,verify(current).getInt("sequence"));}

    @Test public void resolvedFmlDownloadsCannotBypassHostOrPinChecks()throws Exception {JSONObject current=data();JSONObject a=recipe(current,"1.20.1","forge").getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").getJSONObject(0).getJSONObject("downloads").getJSONObject("artifact");a.put("url","https://unreviewed.example/loader.jar");rejected(current,"Untrusted runtime host");current=data();a=recipe(current,"1.20.1","forge").getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").getJSONObject(0).getJSONObject("downloads").getJSONObject("artifact");a.remove("sha1");rejected(current,"checksum");current=data();a=recipe(current,"1.20.1","forge").getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").getJSONObject(0).getJSONObject("downloads").getJSONObject("artifact");a.put("size",0);rejected(current,"Unpinned");}

    @Test public void resolvedRepositoryLibrariesStillNeedExactPins()throws Exception {JSONObject current=data(),p=recipe(current,"1.21.11","fabric"),library=p.getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").getJSONObject(0);p.getJSONObject("loaderChecksums").remove(library.getString("name"));rejected(current,"library pin missing");current=data();library=recipe(current,"1.21.11","fabric").getJSONObject("resolvedLoaderMetadata").getJSONArray("libraries").getJSONObject(0);library.put("url","https://unreviewed.example/");rejected(current,"Untrusted runtime host");}

    @Test public void missingLoaderSchemaCannotBecomeAnEligibleRecipe()throws Exception {JSONObject current=data(),p=recipe(current,"1.21.11","fabric");p.remove("loaderProfile");p.remove("resolvedLoaderMetadata");rejected(current,"Resolved loader metadata missing");}

    @Test public void compatibilityDownloadsAreChecked()throws Exception {JSONObject current=data();recipe(current,"1.20.1","forge").getJSONObject("compatibilityRuntime").getJSONArray("artifacts").getJSONObject(0).put("url","https://unreviewed.example/connector.jar");rejected(current,"Untrusted runtime host");}

    @Test public void changedAdapterBindingsCannotBypassAcceptedSource()throws Exception {JSONObject current=data(),p=recipe(current,"1.21.11","fabric");assertTrue(current.getJSONObject("runtimeManifest").getJSONObject("quest").getJSONArray("acceptedSourceRevisions").toString().contains(p.getJSONObject("questVivecraft").getString("sourceRevision")));p.getJSONObject("adapterContract").put("openxrBindingSha256","0".repeat(64));rejected(current,"ABI");}

    @Test public void signedUpdatesCannotClaimAcceptanceOrRemoveRecipes()throws Exception {JSONObject current=data();recipe(current,"1.21.11","fabric").getJSONObject("validation").put("headsetPassed",true);rejected(current,"headset acceptance");current=data();current.getJSONObject("questProfiles").getJSONArray("profiles").remove(0);rejected(current,"remove a retained");}
    @Test public void signedExactReviewNeedsValidityAndCanRevoke()throws Exception {
        JSONObject current=data(),p=recipe(current,"1.21.11","fabric");long now=System.currentTimeMillis();p.put("status","VERIFIED").put("complete",true).put("validation",new JSONObject().put("headsetPassed",true).put("reviewType","DEVICE_TESTED").put("runtimeManifestRevision",4016).put("evidence","https://api.spudzware.net/test-evidence/FIXTURE-ONLY").put("stereoGameplayPassed",true).put("trackedControllersPassed",true));current.put("issuedAt",now).put("expiresAt",now+86400000);assertEquals(4017,verify(current).getInt("sequence"));current.put("expiresAt",now-1);rejected(current,"expired");current.put("expiresAt",now+86400000);p.getJSONObject("validation").put("trackedControllersPassed",false);rejected(current,"device-test evidence");p.put("status","BROKEN").put("validation",new JSONObject().put("headsetPassed",false));assertEquals("BROKEN",recipe(verify(current),"1.21.11","fabric").getString("status"));
    }

}
