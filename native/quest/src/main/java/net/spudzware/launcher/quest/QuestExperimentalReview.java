package net.spudzware.launcher.quest;

import android.content.Context;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.LoaderInstaller;
import net.spudzware.nativecore.runtime.loader.LoaderLibraries;
import net.spudzware.nativecore.runtime.loader.LoaderMetadata;
import org.json.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Worker-only static review. Cache downloads are pinned; no instance or world is written. */
final class QuestExperimentalReview {
    static String identity(JSONObject recipe) {
        if (recipe == null) return "";
        try {
            return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical(recipe).getBytes("UTF-8")));
        } catch (Exception invalid) { return ""; }
    }
    private static String canonical(Object value) throws Exception {
        if (value instanceof JSONObject) {
            JSONObject object = (JSONObject)value;
            TreeSet<String> keys = new TreeSet<>();
            Iterator<String> names = object.keys();
            while (names.hasNext()) keys.add(names.next());
            StringBuilder out = new StringBuilder("{");
            for (String key : keys) {
                // These facts change during refresh without changing executable components.
                if (key.equals("cachedAt") || key.equals("storageEstimate")) continue;
                out.append(JSONObject.quote(key)).append(':').append(canonical(object.get(key))).append(',');
            }
            return out.append('}').toString();
        }
        if (value instanceof JSONArray) {
            JSONArray a = (JSONArray)value; StringBuilder out = new StringBuilder("[");
            for (int i=0;i<a.length();i++) out.append(canonical(a.get(i))).append(',');
            return out.append(']').toString();
        }
        return value instanceof String ? JSONObject.quote((String)value) : String.valueOf(value);
    }
    static void validate(Context context, JSONObject recipe, JSONObject official) throws Exception {
        if (!"EXPERIMENTAL".equals(recipe.optString("status")))
            throw new IOException("Only an exact EXPERIMENTAL recipe can be reviewed here.");
        android.content.pm.ApplicationInfo app=context.getPackageManager().getApplicationInfo(context.getPackageName(),android.content.pm.PackageManager.GET_META_DATA);
        if((app.flags&android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)==0||app.metaData==null||!app.metaData.getBoolean("spudzware.quest.nativeDiagnostics",false))
            throw new IOException("Use the private Quest diagnostic APK for owner testing. This build does not enable the required render diagnostics.");
        RuntimeDevice device = RuntimeDevice.detect(context);
        if (!device.abi.equals("arm64-v8a") || device.api < 29 || device.gles < 0x30000)
            throw new IOException("Developer test requires Android API 29+, ARM64 and GLES 3.");
        RuntimeManifest manifest = RuntimeManifest.load(context);
        File cache = new File(context.getFilesDir(), "minecraft-runtime-cache");
        long deadline = System.nanoTime()+TimeUnit.MINUTES.toNanos(4);
        try (RuntimeFiles files = new RuntimeFiles(new File(cache,"artifacts"), null,
                path -> context.getAssets().open(path))) {
            JSONObject metadata = RuntimeFiles.object(files.fetch(new JSONObject()
                    .put("url",official.getString("url")).put("checksum",official.getString("sha1")), deadline));
            QuestRuntimeContract.validate(recipe, manifest, metadata);
            JSONObject java = recipe.getJSONObject("javaRuntime").getJSONObject("artifact");
            if(java.getInt("majorVersion")!=recipe.getJSONObject("javaRuntime").getInt("majorVersion")||!java.getString("abi").equals("arm64-v8a"))
                throw new IOException("Pinned Java artifact does not match the requested Java major/ARM64 ABI.");
            JSONObject space = RuntimeStorage.installationEstimate(metadata,java,context.getFilesDir(),cache,recipe);
            checkStorage(space.getLong("requiredBytesUpperBound"),space.getLong("availableBytes"));
            File vr = files.fetch(recipe.getJSONObject("questVivecraft"),deadline);
            QuestPublicProfileResolver.contract(vr,recipe.getJSONObject("adapterContract"));
            if (recipe.optString("loaderType").equals("fabric")) {
                JSONObject depends = LoaderInstaller.json(vr,"fabric.mod.json").getJSONObject("depends");
                if (!ModDependencyGraph.compatible(recipe.getString("minecraftVersion"),depends.get("minecraft"))
                        || !ModDependencyGraph.compatible(recipe.getString("loaderVersion"),depends.get("fabricloader"))
                        || !ModDependencyGraph.compatible(Integer.toString(recipe.getJSONObject("javaRuntime").getInt("majorVersion")),depends.get("java")))
                    throw new IOException("Vivecraft binary rejects the selected Minecraft/Fabric/Java combination.");
            }
            files.fetch(java,deadline);
            JSONObject loader=QuestReviewedLoaderMetadata.reviewedSnapshot(recipe);
            if(loader==null) {
                loader=recipe.optJSONObject("resolvedLoaderMetadata");
                for (String key : new String[]{"loaderProfile","fabricProfile"})
                    if (recipe.optJSONObject(key)!=null) loader=RuntimeFiles.object(files.fetch(recipe.getJSONObject(key),deadline));
            }
            for (String key : new String[]{"requiredMods","recommendedMods"}) {
                JSONArray mods=recipe.getJSONArray(key);
                for (int i=0;i<mods.length();i++) MobileModPolicy.inspect(files.fetch(mods.getJSONObject(i),deadline));
            }
            JSONObject pins=recipe.getJSONObject("loaderChecksums");Iterator<String> names=pins.keys();
            LoaderMetadata loaderMetadata=new LoaderMetadata(files,new File(cache,"loader-metadata"),deadline);
            JSONArray libraries=loader==null?null:loader.optJSONArray("libraries");
            while(names.hasNext()) {
                String name=names.next();JSONObject pin=pins.getJSONObject(name),library=null;
                if(libraries!=null)for(int i=0;i<libraries.length();i++)if(name.equals(libraries.getJSONObject(i).optString("name"))){library=libraries.getJSONObject(i);break;}
                if(library==null)throw new IOException("Missing pinned loader library metadata: "+name+". Resolve this exact loader again.");
                // Resolution may cache under upstream SHA-1 while the recipe records SHA-256.
                // Reuse the production artifact resolver, then verify the recipe's independent pin.
                File file=files.fetch(LoaderLibraries.artifact(library,pins,loaderMetadata),deadline);
                if(file.length()!=pin.getLong("size")||!RuntimeFiles.hash(file,pin.getString("checksum"),deadline).equals(pin.getString("checksum")))
                    throw new IOException("Invalid pinned loader binary: "+name+". Resolve this exact loader again.");
            }
            JSONArray natives=recipe.getJSONArray("nativeLibraries");
            for(int i=0;i<natives.length();i++) {
                JSONObject row=natives.getJSONObject(i);String name=ContentPolicy.fileName(row.getString("filename"));
                if(row.optString("location").equals("MANAGED_NATIVE_GENERATION")) {
                    try(InputStream in=context.getAssets().open(row.getString("asset"))) { verify(in,row,name,deadline); }
                } else {
                    File file=new File(context.getApplicationInfo().nativeLibraryDir,name);
                    checkPackagedNative(file,row,deadline);
                }
            }
        }
    }
    static void checkStorage(long required,long available)throws IOException {
        if(available<required)throw new IOException("INSUFFICIENT STORAGE: need "+RuntimeStorage.bytes(required)+"; available "+RuntimeStorage.bytes(available)+". Free space and review again.");
    }
    static void checkPackagedNative(File file,JSONObject row,long deadline)throws Exception {
        String name=ContentPolicy.fileName(row.getString("filename"));
        if(!file.isFile())throw new IOException("Missing ARM64 APK binary: "+name+". Update the launcher; instance repair cannot supply it.");
        if(!QuestRuntimeFiles.arm64(file))throw new IOException("Incompatible or corrupt ARM64 APK binary: "+name+". Update the launcher.");
        if(row.has("checksum"))try(InputStream in=new FileInputStream(file)){verify(in,row,name,deadline);}
    }
    private static void verify(InputStream in,JSONObject pin,String name,long deadline)throws Exception {
        MessageDigest digest=MessageDigest.getInstance(RuntimeFiles.algorithm(pin.getString("checksum")));
        byte[] buffer=new byte[65536];long size=0;int n;
        while((n=in.read(buffer))!=-1){
            if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new IOException("Static binary review timed out.");
            size+=n;if(size>pin.getLong("size"))throw new IOException("Oversized native binary: "+name);
            digest.update(buffer,0,n);
        }
        if(size!=pin.getLong("size")||!RuntimeFiles.hex(digest.digest()).equals(pin.getString("checksum")))
            throw new IOException("Native binary checksum/size mismatch: "+name);
    }
}
