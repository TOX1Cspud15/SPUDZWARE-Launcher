package net.spudzware.nativecore.runtime;
import org.json.*;
import java.io.*;
/** Rebind only the proven managed SDL Java asset in a disposable, fully revalidated Quest receipt. */
public final class QuestSdlJavaReceipt {
    public static final String ASSET="runtime/lwjgl34/android-lwjgl34.jar";
    private QuestSdlJavaReceipt(){}
    public static boolean bridgeAsset(JSONObject asset){String path=asset.optString("asset");return ASSET.equals(path)||ASSET.equals(asset.optString("replacesAsset"))&&path.startsWith("runtime/lwjgl34/compat/")&&path.endsWith(".jar");}
    public static boolean phoneBridgeAsset(JSONObject asset){return ASSET.equals(asset.optString("asset"))||bridgeAsset(asset)&&asset.optString("asset").startsWith("runtime/lwjgl34/compat/phone-");}
    public static void rebind(JSONObject candidate,JSONObject asset,File replacement,File root,File cache,long deadline)throws Exception{
        if(!candidate.getJSONObject("profile").optBoolean("quest")||!"ANDROID_LWJGL34".equals(candidate.optString("nativeGeneration"))||!bridgeAsset(asset))throw new IOException("SDL Java refresh requires the selected Quest SDL generation");
        if(asset.has("replacesAsset")&&(!asset.getString("minecraftVersion").equals(candidate.getString("minecraftVersion"))||!asset.getString("windowSystem").equals(candidate.getJSONObject("profile").getString("windowSystem"))))throw new IOException("Java compatibility bridge belongs to another Minecraft/window version");
        rebindOwned(candidate,asset,replacement,root,cache,deadline,"questSdlJavaBridge",false);
    }
    /** Phone-only entry: the SDL owner and checksum proof must match before staging. */
    public static void rebindPhone(JSONObject candidate,JSONObject asset,File replacement,File root,File cache,long deadline)throws Exception{
        if(candidate.getJSONObject("profile").optBoolean("quest")||!"ANDROID_LWJGL34".equals(candidate.optString("nativeGeneration"))||!phoneBridgeAsset(asset))throw new IOException("SDL Java refresh requires the selected phone SDL generation");
        if(asset.has("replacesAsset")&&(!asset.getString("minecraftVersion").equals(candidate.getString("minecraftVersion"))||!asset.getString("windowSystem").equals(candidate.getJSONObject("profile").getString("windowSystem"))))throw new IOException("Phone compatibility bridge belongs to another Minecraft/window version");
        rebindOwned(candidate,asset,replacement,root,cache,deadline,"phoneSdlJavaBridge",true);
    }
    public static final String PHONE_LEGACY="runtime/lwjgl-glfw-classes.jar";
    public static void rebindPhoneLegacy(JSONObject candidate,JSONObject asset,File replacement,File root,File cache,long deadline)throws Exception {
        if(candidate.getJSONObject("profile").optBoolean("quest")||!"ANDROID_GLFW_LWJGL33".equals(candidate.optString("nativeGeneration"))||!PHONE_LEGACY.equals(asset.getString("asset")))throw new IOException("Legacy input bridge requires selected phone GLFW generation");
        rebindOwned(candidate,asset,replacement,root,cache,deadline,"phoneTouchJavaBridge",true);
    }
    private static void rebindOwned(JSONObject candidate,JSONObject asset,File replacement,File root,File cache,long deadline,String marker,boolean canonicalAliases)throws Exception{
        String pin=asset.getString("checksum");if(!pin.matches("[a-f0-9]{64}"))throw new IOException("Missing SDL Java pin");
        File directory=RuntimeFiles.safe(cache,"java-assets"),expected=RuntimeFiles.safe(directory,pin+".jar");
        if(!replacement.getCanonicalFile().equals(expected)||!replacement.isFile()||replacement.length()!=asset.getLong("size")||!RuntimeFiles.sha256(replacement,deadline).equals(pin))throw new IOException("Updated SDL Java asset failed validation");
        JSONArray sources=candidate.getJSONArray("repairSources"),files=candidate.getJSONArray("files"),cp=candidate.getJSONArray("classpath");
        String oldPath=null;JSONObject oldArtifact=null;int sourceCount=0;
        for(int i=0;i<sources.length();i++){JSONObject row=sources.getJSONObject(i),a=row.getJSONObject("artifact");if(canonicalAliases?asset.getString("asset").equals(a.optString("asset"))||phoneBridgeAsset(asset)&&phoneBridgeAsset(a):bridgeAsset(a)){sourceCount++;oldPath=row.getString("path");oldArtifact=a;}}
        if(sourceCount!=1||!"BUNDLED_ASSET".equals(oldArtifact.optString("repairType")))throw new IOException("Managed SDL Java ownership proof is ambiguous; previous receipt retained");
        if(canonicalAliases&&phoneBridgeAsset(asset)&&oldArtifact.has("replacesAsset")&&(!oldArtifact.optString("minecraftVersion").equals(candidate.optString("minecraftVersion"))||!oldArtifact.optString("windowSystem").equals(candidate.getJSONObject("profile").optString("windowSystem"))))throw new IOException("Existing phone bridge belongs to another Minecraft/window version");
        String oldPin=oldArtifact.getString("checksum");if(!oldPin.matches("[a-f0-9]{64}"))throw new IOException("Old SDL Java pin missing");
        File old=RuntimeFiles.safe(root,oldPath),oldExpected=RuntimeFiles.safe(directory,oldPin+".jar");
        if(!old.equals(oldExpected))throw new IOException("Old SDL Java path escapes its managed cache");
        int index=-1,proof=0;
        for(int i=0;i<cp.length();i++)if(classpathMatches(cp.getString(i),old,canonicalAliases)){if(index!=-1)throw new IOException("Duplicate SDL Java classpath");index=i;}
        for(int i=0;i<files.length();i++){JSONObject row=files.getJSONObject(i);if(oldPath.equals(row.getString("path"))){if(!oldPin.equals(row.getString("sha256")))throw new IOException("Old SDL Java proof differs");proof++;}}
        if(index<0||proof!=1)throw new IOException("Old SDL Java classpath ownership is unproven");
        if(oldPin.equals(pin))return;
        for(int i=0;i<cp.length();i++)if(classpathMatches(cp.getString(i),expected,canonicalAliases))throw new IOException("Mixed SDL Java classpath; previous receipt retained");
        JSONArray nextSources=new JSONArray(),nextFiles=new JSONArray(),nextClasspath=new JSONArray();
        for(int i=0;i<sources.length();i++)if(!oldPath.equals(sources.getJSONObject(i).getString("path")))nextSources.put(sources.getJSONObject(i));
        for(int i=0;i<files.length();i++)if(!oldPath.equals(files.getJSONObject(i).getString("path")))nextFiles.put(files.getJSONObject(i));
        for(int i=0;i<cp.length();i++)nextClasspath.put(i==index?expected.getAbsolutePath():cp.getString(i));
        String path=RuntimeFiles.relative(root,expected);
        nextSources.put(new JSONObject().put("path",path).put("artifact",new JSONObject(asset.toString()).put("repairType","BUNDLED_ASSET")));
        nextFiles.put(new JSONObject().put("path",path).put("size",expected.length()).put("sha256",pin));
        candidate.put("repairSources",nextSources).put("files",nextFiles).put("classpath",nextClasspath).put(marker,pin);
        // No original receipt or cached file is removed. Caller verifies and commits the new generation.
    }
    private static boolean classpathMatches(String path,File expected,boolean aliases)throws IOException{
        if(expected.getAbsolutePath().equals(path))return true;
        // Phone receipts may name the same OS-managed app directory through /data/data or /data/user/0.
        // Never accept a different target; the candidate always receives the verified canonical cache path.
        return aliases&&new File(path).isAbsolute()&&new File(path).toPath().toRealPath().equals(expected.toPath().toRealPath());
    }
}
