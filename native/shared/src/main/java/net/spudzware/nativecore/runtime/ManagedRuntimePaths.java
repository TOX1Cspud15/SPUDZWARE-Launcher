package net.spudzware.nativecore.runtime;

import org.json.*;
import java.io.*;
import java.util.*;

/** Shared by all Minecraft versions/loaders, phone and Quest. No package path is hardcoded. */
public final class ManagedRuntimePaths {
    private ManagedRuntimePaths() {}
    static File nativeCacheRoot(File cache)throws IOException {
        File canonical=cache.getCanonicalFile(),expected=new File(cache.getAbsoluteFile().getParentFile().getCanonicalFile(),cache.getName());
        if(!canonical.equals(expected))throw new IOException("Native cache root is a symbolic link outside its declared location: "+cache);
        File root=new File(canonical,"native-generations");if(!root.getCanonicalFile().equals(root))throw new IOException("Native generation root is a symbolic link: "+root);return root;
    }
    public static File runtimeBase(File instance)throws IOException{return new File(instance.getCanonicalFile(),"runtime4010");}
    public static File generation(File instance,String id)throws IOException {
        if(!id.matches("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}"))throw new IOException("Invalid runtime generation ID: "+id);
        return RuntimeFiles.safe(new File(runtimeBase(instance),"generations"),id);
    }
    /** version.json is Mojang client metadata, not a native-bundle receipt. */
    public static File metadata(File filesRoot,File instance,JSONObject receipt)throws Exception {
        File candidate=new File(receipt.getString("metadataPath")).getCanonicalFile();String relative=RuntimeFiles.relative(filesRoot,candidate),owner=RuntimeFiles.relative(filesRoot,instance);
        if(!owned(relative,owner)||!relative.startsWith(owner+"/runtime4010/generations/")||!candidate.getName().equals("version.json"))throw new IOException("Minecraft metadata is outside this instance's managed runtime generations: "+candidate);
        return candidate;
    }
    /** Normalize legacy receipt rows only; proof hashes/sizes and selections are never regenerated. */
    public static int migrateReceipt(File filesRoot,File instance,JSONObject receipt)throws Exception {
        String instancePath=RuntimeFiles.relative(filesRoot,instance);int changed=0;long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(2);
        // Build a complete plan before mutating any rows, so one unsafe path rejects the migration.
        Map<JSONObject,String> updates=new IdentityHashMap<>();
        for(String key:new String[]{"files","repairSources"}){
            JSONArray rows=receipt.optJSONArray(key);if(rows==null)continue;
            if(rows.length()>40000)throw new IOException("Receipt path migration exceeds file budget");
            for(int i=0;i<rows.length();i++){
                if(Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Receipt path migration cancelled or timed out");
                JSONObject row=rows.getJSONObject(i);String old=row.getString("path");
                // New relative rows already resolve safely. Never rewrite unrelated metadata strings/URLs.
                if(!old.startsWith("../")&&!new File(old).isAbsolute()){RuntimeFiles.safe(filesRoot,old);continue;}
                if(old.indexOf('\\')>=0||old.indexOf('\0')>=0)throw escape(old);
                File candidate=(new File(old).isAbsolute()?new File(old).toPath():filesRoot.toPath().resolve(old)).normalize().toFile();
                String relative;
                try {relative=RuntimeFiles.relative(filesRoot,candidate);}catch(IOException outside){throw escape(old);}
                if(!owned(relative,instancePath))throw escape(old);
                // Canonical containment proves an actual alias of this app, not a guessed package suffix.
                // Missing files may be restored from retained pins after path normalization.
                // Full validation still requires their original size/hash; no proof is manufactured.
                updates.put(row,relative);
            }
        }
        for(Map.Entry<JSONObject,String> update:updates.entrySet()){update.getKey().put("path",update.getValue());changed++;}
        if(changed>0)receipt.put("pathFormat","APP_FILES_CANONICAL_RELATIVE_V1").put("pathMigration",new JSONObject().put("rows",changed).put("time",System.currentTimeMillis()));
        return changed;
    }
    private static boolean owned(String path,String instance){
        String generations=instance+"/runtime4010/generations/";
        if(path.startsWith(generations)){String tail=path.substring(generations.length());int slash=tail.indexOf('/');return slash==36&&tail.substring(0,slash).matches("[a-f0-9-]{36}");}
        if(path.startsWith(instance+"/game/mods/")||path.startsWith(instance+"/game/config/"))return true;
        for(String cache:new String[]{"assets/","artifacts/","java/","native-generations/","java-assets/","vr-ports/"})if(path.startsWith("minecraft-runtime-cache/"+cache))return true;
        return false;
    }
    private static IOException escape(String path){return new IOException("Runtime path escape: unapproved legacy receipt path "+path);}
}
