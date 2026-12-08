package net.spudzware.nativecore.runtime;
import android.content.Context;import net.spudzware.nativecore.*;import org.json.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.security.*;import java.security.spec.X509EncodedKeySpec;import java.util.*;import java.util.concurrent.TimeUnit;
/** Optional publisher-signed compatibility updates. The distributed build has no invented update endpoint. */
public final class RuntimeCatalogUpdates {
    private static File cache(Context c){return new File(c.getFilesDir(),"minecraft-runtime-catalogue.json");}
    public static boolean configured(){return !BuildConfig.RUNTIME_CATALOG_URL.isEmpty()&&!BuildConfig.RUNTIME_CATALOG_RSA_KEY.isEmpty();}
    public static JSONObject verify(JSONObject envelope,String encodedKey,RuntimeManifest bundled,QuestVersionManifest original,long minimum)throws Exception {
        byte[] payload=Base64.getDecoder().decode(envelope.getString("payload")),signature=Base64.getDecoder().decode(envelope.getString("signature"));if(payload.length>2*1024*1024||signature.length>1024)throw new IOException("Signed catalogue exceeds limit.");PublicKey key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encodedKey)));if(((java.security.interfaces.RSAPublicKey)key).getModulus().bitLength()<2048)throw new IOException("Catalogue signing key is too small.");Signature verifier=Signature.getInstance("SHA256withRSA");verifier.initVerify(key);verifier.update(payload);if(!verifier.verify(signature))throw new IOException("Runtime catalogue signature is invalid.");JSONObject data=new JSONObject(new String(payload,StandardCharsets.UTF_8));if(data.getInt("schemaVersion")!=1||data.getLong("sequence")<minimum)throw new IOException("Runtime catalogue rollback rejected.");RuntimeManifest runtime=new RuntimeManifest(data.getJSONObject("runtimeManifest"));
        for(String immutable:new String[]{"nativeLibraries","javaAssets","quest","nativeGenerations"})if(bundled.data.has(immutable)!=runtime.data.has(immutable)||!sameValue(bundled.data.opt(immutable),runtime.data.opt(immutable)))throw new IOException("A native adapter update requires a new APK.");
        QuestVersionManifest profiles=new QuestVersionManifest(data.getJSONObject("questProfiles"));JSONArray recipes=profiles.profiles();for(int i=0;i<recipes.length();i++){JSONObject p=recipes.getJSONObject(i),validation=p.optJSONObject("validation");if(p.optString("status").equals("VERIFIED")||validation!=null&&validation.optBoolean("headsetPassed")){if(validation==null||!validation.optString("reviewType").equals("DEVICE_TESTED")||validation.optInt("runtimeManifestRevision",-1)!=bundled.data.getInt("revision")||!validation.optString("evidence").startsWith("https://")||!validation.optBoolean("stereoGameplayPassed")||!validation.optBoolean("trackedControllersPassed"))throw new IOException("Signed verified recipe lacks exact runtime/device-test evidence for headset acceptance.");if(data.optLong("expiresAt")<=System.currentTimeMillis()||data.optLong("issuedAt")>System.currentTimeMillis()+300000||data.optLong("expiresAt")-data.optLong("issuedAt")>31L*24*60*60*1000)throw new IOException("Signed headset acceptance review is expired or has invalid validity dates.");}QuestRuntimeContract.validate(p,bundled,null);for(JSONObject a:artifacts(p)){RuntimeFiles.artifactSource(a);RuntimeFiles.algorithm(a.optString("checksum",a.optString("sha256",a.optString("sha1"))));if(a.getLong("size")<=0)throw new IOException("Unpinned Quest runtime component.");}}
        JSONArray old=original.profiles();for(int i=0;i<old.length();i++){JSONObject p=old.getJSONObject(i);if(profiles.profile(p.getString("minecraftVersion"),p.getString("loaderType"))==null)throw new IOException("Runtime catalogue cannot remove a retained Quest recipe.");}return data;
    }
    // Object key order is irrelevant, but native generation content and array order are immutable.
    private static boolean sameValue(Object a,Object b)throws Exception {
        if(a==b)return true;if(a==null||b==null)return false;
        if(a instanceof JSONObject&&b instanceof JSONObject){JSONObject x=(JSONObject)a,y=(JSONObject)b;if(x.length()!=y.length())return false;Iterator<String> keys=x.keys();while(keys.hasNext()){String key=keys.next();if(!y.has(key)||!sameValue(x.get(key),y.get(key)))return false;}return true;}
        if(a instanceof JSONArray&&b instanceof JSONArray){JSONArray x=(JSONArray)a,y=(JSONArray)b;if(x.length()!=y.length())return false;for(int i=0;i<x.length();i++)if(!sameValue(x.get(i),y.get(i)))return false;return true;}
        return a.equals(b);
    }
    private static List<JSONObject> artifacts(JSONObject p)throws Exception {
        List<JSONObject> out=new ArrayList<>();out.add(p.getJSONObject("javaRuntime").getJSONObject("artifact"));
        if(p.has("loaderProfile"))out.add(p.getJSONObject("loaderProfile"));
        else if(p.has("fabricProfile"))out.add(p.getJSONObject("fabricProfile"));
        else if(p.optJSONObject("resolvedLoaderMetadata")==null)throw new IOException("Resolved loader metadata missing.");
        resolvedArtifacts(p.optJSONObject("resolvedLoaderMetadata"),p.optJSONObject("loaderChecksums"),out);
        out.add(p.getJSONObject("questVivecraft"));for(String name:new String[]{"requiredMods","recommendedMods"}){JSONArray a=p.getJSONArray(name);for(int i=0;i<a.length();i++)out.add(a.getJSONObject(i));}
        JSONObject compatibility=p.optJSONObject("compatibilityRuntime");if(compatibility!=null){if(compatibility.has("artifact"))out.add(compatibility.getJSONObject("artifact"));JSONArray a=compatibility.optJSONArray("artifacts");if(a!=null)for(int i=0;i<a.length();i++)out.add(a.getJSONObject(i));resolvedArtifacts(compatibility.optJSONObject("launchMetadata"),p.optJSONObject("loaderChecksums"),out);}
        return out;
    }
    private static void resolvedArtifacts(JSONObject metadata,JSONObject pins,List<JSONObject> out)throws Exception {
        if(metadata==null)return;JSONArray libraries=metadata.optJSONArray("libraries");if(libraries==null)return;
        for(int i=0;i<libraries.length();i++){
            JSONObject library=libraries.getJSONObject(i),downloads=library.optJSONObject("downloads"),artifact=downloads==null?null:downloads.optJSONObject("artifact");
            if(artifact!=null){
                // Empty installer URLs represent generated processor output, never a remote download.
                if(!artifact.optString("url").isEmpty())out.add(artifact);
            }else{
                String coordinate=library.getString("name");JSONObject pin=pins==null?null:pins.optJSONObject(coordinate);
                if(pin==null)throw new IOException("Resolved loader library pin missing: "+coordinate);
                String address=net.spudzware.nativecore.runtime.loader.LoaderLibraries.join(library.optString("url","https://repo.maven.apache.org/maven2/"),net.spudzware.nativecore.runtime.loader.LoaderLibraries.path(coordinate));
                out.add(new JSONObject(pin.toString()).put("url",address));
            }
        }
    }
    public static JSONObject saved(Context c,RuntimeManifest bundled,QuestVersionManifest profiles){if(!configured())return null;try{return verify(RuntimeFiles.object(cache(c)),BuildConfig.RUNTIME_CATALOG_RSA_KEY,bundled,profiles,bundled.data.getInt("revision"));}catch(Exception e){return null;}}
    public static void refresh(Context c)throws Exception {if(!configured())throw new IOException("Publisher-signed runtime updates are not configured in this build.");RuntimeManifest bundled=RuntimeManifest.load(c);QuestVersionManifest profiles=QuestVersionManifest.load(c);JSONObject previous=saved(c,bundled,profiles);long minimum=previous==null?bundled.data.getInt("revision")+1:previous.getLong("sequence")+1;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(45);try(RuntimeFiles files=new RuntimeFiles(new File(c.getCacheDir(),"catalogue-refresh"),null)){JSONObject envelope=files.json(BuildConfig.RUNTIME_CATALOG_URL,deadline);verify(envelope,BuildConfig.RUNTIME_CATALOG_RSA_KEY,bundled,profiles,minimum);RuntimeFiles.write(cache(c),envelope);}}
}
