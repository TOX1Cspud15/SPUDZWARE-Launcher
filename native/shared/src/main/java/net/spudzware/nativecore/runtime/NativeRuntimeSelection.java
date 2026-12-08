package net.spudzware.nativecore.runtime;
import java.io.*;
import org.json.*;
/** Isolated pinned JNI generation. The shared Activity/JLI bridge stays in the APK. */
public final class NativeRuntimeSelection {
    public interface Assets {InputStream open(String path)throws IOException;}
    private NativeRuntimeSelection() {}
    public static boolean modern(MinecraftVersionFamily family){return family.lwjgl.equals("3.4.1")||family.lwjgl.equals("3.4.3");}
    public static JSONObject generation(RuntimeManifest manifest,MinecraftVersionFamily family,String abi)throws Exception {
        if(!modern(family))return null;
        JSONObject table=manifest.data.optJSONObject("nativeGenerations"),g=table==null?null:table.optJSONObject("ANDROID_LWJGL34");
        if(g==null||!abi.equals(g.getString("abi")))throw new IOException("LWJGL 3.4 native generation is unavailable for "+abi);
        boolean supported=false;JSONArray versions=g.getJSONArray("clientLwjglVersions");for(int i=0;i<versions.length();i++)supported|=family.lwjgl.equals(versions.getString(i));
        if(!supported||g.getJSONArray("javaAssets").length()==0||g.getJSONArray("nativeAssets").length()==0)throw new IOException("Unimplemented client/native ABI generation");return g;
    }
    public static JSONArray javaAssets(RuntimeManifest manifest,MinecraftVersionFamily family,String abi)throws Exception {
        JSONObject g=generation(manifest,family,abi);if(g==null)return manifest.data.getJSONArray("javaAssets");
        JSONArray output=new JSONArray(),common=manifest.data.getJSONArray("javaAssets");for(int i=0;i<common.length();i++){JSONObject a=common.getJSONObject(i);if(!a.getString("asset").contains("lwjgl"))output.put(a);}
        JSONArray selected=g.getJSONArray("javaAssets");JSONObject overrides=g.optJSONObject("javaAssetsByMinecraft");
        if(overrides!=null&&overrides.has(family.minecraftVersion)){selected=overrides.getJSONArray(family.minecraftVersion);if(selected.length()!=1)throw new IOException("Ambiguous version-scoped Java bridge");JSONObject a=selected.getJSONObject(0);if(!family.minecraftVersion.equals(a.getString("minecraftVersion"))||!family.windowSystem.equals(a.getString("windowSystem"))||!QuestSdlJavaReceipt.bridgeAsset(a)||!a.getString("replacesAsset").equals(QuestSdlJavaReceipt.ASSET))throw new IOException("Version-scoped Java bridge mismatch");}
        for(int i=0;i<selected.length();i++)output.put(selected.getJSONObject(i));return output;
    }
    public static String identity(MinecraftVersionFamily family){return modern(family)?"ANDROID_LWJGL34":"ANDROID_GLFW_LWJGL33";}
    /** The only directory constructor for both APK JNI and pinned cache JNI. */
    public static File directory(RuntimeManifest manifest,MinecraftVersionFamily family,String abi,File packaged,File cache)throws Exception {
        if(!family.implemented)throw new IOException("Unknown/unimplemented native family: "+family.id+"; LWJGL="+family.lwjgl);
        JSONObject g=generation(manifest,family,abi);if(g==null)return packaged.getCanonicalFile();
        String pin=g.getString("bundleSha256");if(!pin.matches("[a-f0-9]{64}"))throw new IOException("Invalid native bundle pin");
        File root=ManagedRuntimePaths.nativeCacheRoot(cache),expected=new File(root,"lwjgl34-"+abi+"-"+pin.substring(0,16)),canonical=RuntimeFiles.safe(root,expected.getName());
        if(!canonical.equals(expected))throw new IOException("Pinned native generation directory is a symbolic link: "+expected);return canonical;
    }
    public static final class Selection {
        public final File directory;public final String generation;private final JSONObject binding;private final boolean modern;
        private Selection(File directory,String generation,JSONObject binding,boolean modern){this.directory=directory;this.generation=generation;this.binding=binding;this.modern=modern;}
        /** Apply only after all checks succeed. This changes receipt metadata, never binaries. */
        public void record(JSONObject receipt)throws Exception {
            String before=bindingState(receipt);receipt.put("nativeGeneration",generation).put("nativeBinding",binding);
            if(modern)receipt.put("lwjglNativeDirectory",directory.getCanonicalPath());else receipt.remove("lwjglNativeDirectory");
            if(!before.equals(bindingState(receipt)))receipt.put("nativePathMigration",new JSONObject().put("format","NATIVE_BINDING_V1").put("time",System.currentTimeMillis()));
        }
    }
    public static String bindingState(JSONObject receipt){return receipt.optString("nativeGeneration")+"\n"+receipt.optString("lwjglNativeDirectory")+"\n"+String.valueOf(receipt.opt("nativeBinding"));}
    /** Resolve a receipt without trusting or loading its old absolute directory. */
    public static Selection resolveReceipt(RuntimeManifest manifest,MinecraftVersionFamily family,String abi,File packaged,File cache,String packageName,JSONObject receipt)throws Exception {
        File expected=directory(manifest,family,abi,packaged,cache);String id=identity(family);boolean modern=modern(family);
        String declared=receipt.optString("nativeGeneration");
        if(!declared.isEmpty()&&!declared.equals(id))throw rejected("native generation does not match version.json",family,abi,receipt,expected);
        JSONObject binding=new JSONObject().put("schemaVersion",1).put("kind",modern?"MANAGED_CACHE":"APK_NATIVE").put("abi",abi).put("generation",id);
        if(modern){JSONObject g=generation(manifest,family,abi);binding.put("cachePath",RuntimeFiles.relative(cache,expected)).put("bundleSha256",g.getString("bundleSha256"));}
        JSONObject saved=receipt.optJSONObject("nativeBinding");
        if(receipt.has("nativeBinding")&&(saved==null||saved.optInt("schemaVersion")!=1||!binding.getString("kind").equals(saved.optString("kind"))||!abi.equals(saved.optString("abi"))||!id.equals(saved.optString("generation"))))throw rejected("native binding schema/kind/ABI/generation mismatch",family,abi,receipt,expected);
        if(saved!=null&&modern&&(!binding.getString("cachePath").equals(saved.optString("cachePath"))||!binding.getString("bundleSha256").equals(saved.optString("bundleSha256"))))throw rejected("wrong pinned native cache generation",family,abi,receipt,expected);
        String old=receipt.optString("lwjglNativeDirectory");
        if(!old.isEmpty()){
            File recorded=new File(old);if(!recorded.isAbsolute()||old.indexOf('\\')>=0||old.indexOf('\0')>=0)throw rejected("unsafe native directory",family,abi,receipt,expected);
            for(String part:old.split("/",-1))if(part.equals("..")||part.equals("."))throw rejected("native directory traversal",family,abi,receipt,expected);
            File canonical=recorded.getCanonicalFile();
            if(!canonical.equals(expected)&&!( !modern&&priorApkDirectory(recorded,canonical,packageName,abi)))throw rejected(modern?"native cache directory is outside the selected pinned generation":"unrecognized old APK native directory",family,abi,receipt,expected);
        }
        return new Selection(expected,id,binding,modern);
    }
    private static boolean priorApkDirectory(File raw,File canonical,String packageName,String abi){
        // /data/app is OS-managed, not writable app data. Never accept similarly named
        // folders in /sdcard, /data/local/tmp, another package, or symlink targets.
        if(packageName==null||!packageName.matches("[A-Za-z0-9_.]+")||!raw.getAbsoluteFile().equals(canonical))return false;
        String path=canonical.getPath();if(!path.startsWith("/data/app/"))return false;
        String[] pieces=path.substring("/data/app/".length()).split("/",-1);int offset=pieces.length==4&&pieces[0].startsWith("~~")?1:0;
        if(pieces.length!=offset+3)return false;String owner=pieces[offset],arch=abi.equals("arm64-v8a")?"arm64":abi;
        return owner.startsWith(packageName+"-")&&owner.length()>packageName.length()+1&&owner.matches("[A-Za-z0-9_.=+~-]+")&&pieces[offset+1].equals("lib")&&pieces[offset+2].equals(arch);
    }
    private static IOException rejected(String reason,MinecraftVersionFamily family,String abi,JSONObject receipt,File expected){
        return new IOException("Native path validation failed: "+reason+"; LWJGL="+family.lwjgl+"; family="+family.id+"; ABI="+abi+"; receipt generation="+receipt.optString("nativeGeneration","<missing>")+"; recorded="+receipt.optString("lwjglNativeDirectory","<binding/default>")+"; expected="+expected);
    }
    public static File install(RuntimeManifest manifest,MinecraftVersionFamily family,String abi,File packaged,File cache,RuntimeFiles files,Assets assets,long deadline)throws Exception {
        JSONObject g=generation(manifest,family,abi);File directory=directory(manifest,family,abi,packaged,cache);if(g==null)return directory;
        directory.mkdirs();JSONArray rows=g.getJSONArray("nativeAssets");
        for(int i=0;i<rows.length();i++){
            JSONObject a=rows.getJSONObject(i);File target=RuntimeFiles.safe(directory,a.getString("filename"));
            if(target.isFile()&&target.length()==a.getLong("size")&&RuntimeFiles.sha256(target,deadline).equals(a.getString("checksum")))continue;
            File part=new File(target+".partial");
            try{
                try(InputStream in=assets.open(a.getString("asset"));OutputStream out=new FileOutputStream(part)){byte[] buffer=new byte[65536];int n;long count=0;while((n=in.read(buffer))!=-1){files.check(deadline);count+=n;if(count>a.getLong("size"))throw new IOException("Native asset exceeds declared size");out.write(buffer,0,n);}}
                if(part.length()!=a.getLong("size")||!RuntimeFiles.sha256(part,deadline).equals(a.getString("checksum"))||!SpudzwareJavaRuntimeManager.elf(part,abi))throw new IOException("Modern Android native asset integrity mismatch");RuntimeFiles.move(part,target);
            }finally{part.delete();}
        }
        verify(manifest,family,abi,directory,packaged,deadline);return directory;
    }
    public static void verify(RuntimeManifest manifest,MinecraftVersionFamily family,String abi,File directory,File packaged,long deadline)throws Exception {
        JSONObject g=generation(manifest,family,abi);if(g==null){if(!directory.getCanonicalFile().equals(packaged.getCanonicalFile()))throw new IOException("Native APK directory mismatch: recorded="+directory+"; current APK="+packaged+"; LWJGL="+family.lwjgl);return;}
        File dispatch=new File(packaged,"libspudzware_lwjgl34.so");if(!dispatch.isFile()||!SpudzwareJavaRuntimeManager.elf(dispatch,abi))throw new IOException("Packaged LWJGL 3.4 JNI extension is unavailable for "+abi+" (libspudzware_lwjgl34.so). Update or reinstall the launcher APK; instance REPAIR cannot replace packaged libraries.");
        JSONArray rows=g.getJSONArray("nativeAssets");for(int i=0;i<rows.length();i++){JSONObject a=rows.getJSONObject(i);File f=RuntimeFiles.safe(directory,a.getString("filename"));if(!f.isFile()||f.length()!=a.getLong("size")||!SpudzwareJavaRuntimeManager.elf(f,abi)||!RuntimeFiles.sha256(f,deadline).equals(a.getString("checksum")))throw new IOException("Modern ARM64 native component needs repair: "+f.getName());}
    }
}
