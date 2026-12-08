package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Quest validation retry only. Never downloads, changes selection or accepts new binary hashes. */
final class QuestReceiptRecovery {
    private QuestReceiptRecovery() {}
    private static long deadline(){return System.nanoTime()+TimeUnit.MINUTES.toNanos(2);}
    static void write(File generation,JSONObject receipt)throws Exception {
        // Each file is closed and atomically moved before a reader can see it.
        File proof=new File(generation,"receipt-recovery.json");RuntimeFiles.write(proof,receipt);
        RuntimeFiles.write(new File(generation,"receipt-recovery-pin.json"),new JSONObject().put("sha256",RuntimeFiles.sha256(proof,deadline())));
        RuntimeFiles.write(new File(generation,"installed.json"),receipt);
    }
    static JSONObject load(File generation,JSONObject instance,File filesRoot,File instanceRoot)throws Exception {
        File primary=new File(generation,"installed.json");JSONObject receipt;
        try {receipt=read(primary);}catch(IOException original){
            File proof=new File(generation,"receipt-recovery.json"),pin=new File(generation,"receipt-recovery-pin.json");
            if(!proof.isFile()||!pin.isFile())throw new IOException(original.getMessage()+"; no retained receipt recovery proof. Existing downloads were preserved.",original);
            String expected=read(pin).optString("sha256");
            if(!expected.matches("[a-f0-9]{64}")||!RuntimeFiles.sha256(proof,deadline()).equals(expected))throw new IOException("Receipt recovery checksum mismatch: "+proof,original);
            receipt=read(proof);ManagedRuntimePaths.migrateReceipt(filesRoot,instanceRoot,receipt);validate(receipt,instance,generation.getName());
            RuntimeFiles.write(primary,receipt);
        }
        ManagedRuntimePaths.migrateReceipt(filesRoot,instanceRoot,receipt);validate(receipt,instance,generation.getName());return receipt;
    }
    private static JSONObject read(File file)throws IOException {
        if(!file.isFile())throw new IOException("Receipt missing: "+file.getAbsolutePath());
        if(!file.canRead())throw new IOException("Receipt unreadable (storage permission): "+file.getAbsolutePath());
        try {return RuntimeFiles.object(file);}catch(Exception e){throw new IOException("Receipt unreadable / malformed JSON: "+file.getAbsolutePath()+": "+e.getClass().getSimpleName()+": "+e.getMessage(),e);}
    }
    static void validate(JSONObject receipt,JSONObject instance,String generation)throws Exception {
        if(receipt.optInt("schemaVersion",-1)!=3)throw new IOException("Receipt schema mismatch: expected 3, found "+receipt.opt("schemaVersion"));
        for(String key:new String[]{"generation","selectionFingerprint","metadataPath","files","classpath","mainClass","profile","javaArtifact","javaHome","assetRoot","assetIndex","questRecipe","questVrRuntime"})
            if(!receipt.has(key)||receipt.isNull(key))throw new IOException("Receipt missing required field: "+key);
        if(!generation.matches("[a-f0-9-]{36}")||!generation.equals(receipt.getString("generation")))throw new IOException("Receipt generation mismatch: expected "+generation+", found "+receipt.optString("generation"));
        if(!SpudzwareMinecraftRuntime.selectionFingerprint(instance).equals(receipt.getString("selectionFingerprint")))throw new IOException("Receipt instance selection mismatch; retained files belong to another selection");
        if(receipt.has("minecraftVersion")&&!instance.getString("minecraftVersion").equals(receipt.getString("minecraftVersion")))throw new IOException("Receipt Minecraft version mismatch");
        if(receipt.getJSONArray("files").length()==0||receipt.getJSONArray("files").length()>40000)throw new IOException("Receipt file proof count invalid");
        if(receipt.getJSONArray("classpath").length()==0)throw new IOException("Receipt classpath is empty");
        if(!receipt.getJSONObject("profile").optBoolean("quest")||!receipt.getJSONObject("profile").optBoolean("complete"))throw new IOException("Receipt Quest runtime profile is incomplete");
    }
    static void restore(JSONObject receipt,File filesRoot,File cache,File instance,File generation,RuntimeFiles.Progress progress)throws Exception {
        restore(receipt,filesRoot,cache,instance,generation,progress,null,null);
    }
    static void restore(JSONObject receipt,File filesRoot,File cache,File instance,File generation,RuntimeFiles.Progress progress,QuestModCompatibility policy,JSONObject selection)throws Exception {
        long limit=deadline();Map<String,JSONObject> sources=new HashMap<>();JSONArray declared=receipt.optJSONArray("repairSources");
        if(declared!=null)for(int i=0;i<declared.length();i++){JSONObject row=declared.getJSONObject(i);sources.put(row.getString("path"),row.getJSONObject("artifact"));}
        Set<String> managedMods=new HashSet<>();JSONObject vr=receipt.getJSONObject("questVrRuntime");managedMods.add(vr.getString("vivecraftInstalledFile"));
        for(String group:new String[]{"requiredMods","recommendedMods"}){JSONArray mods=receipt.getJSONObject("questRecipe").optJSONArray(group);if(mods!=null)for(int i=0;i<mods.length();i++)managedMods.add(mods.getJSONObject(i).getString("filename"));}
        String generationRoot=generation.getCanonicalPath()+File.separator,modsRoot=new File(instance,"game/mods").getCanonicalPath()+File.separator;
        JSONArray rows=receipt.getJSONArray("files");
        for(int i=0;i<rows.length();i++){
            if(Thread.currentThread().isInterrupted()||System.nanoTime()>limit)throw new InterruptedIOException("Receipt/config recovery cancelled or timed out");
            JSONObject row=rows.getJSONObject(i);String relative=row.getString("path");File target=RuntimeFiles.safe(filesRoot,relative);
            String path=target.getCanonicalPath();boolean metadata=path.startsWith(generationRoot),mod=path.startsWith(modsRoot)&&managedMods.contains(target.getName());
            JSONObject source=sources.get(relative);
            // Other missing/corrupt components are reported by the full verifier; never restamp them.
            if(source==null||(!metadata&&!mod))continue;
            if(mod&&target.exists())continue; // The full verifier checks existing mod bytes; never overwrite user edits.
            if(metadata&&target.isFile()&&target.length()==row.getLong("size")&&RuntimeFiles.sha256(target,limit).equals(row.getString("sha256")))continue;
            if(progress!=null)progress.update("Recovering receipt/config component from verified local cache: "+target,0,1);
            File replacement=null,temporary=new File(generation,"receipt-repair.partial");
            try {
                String type=source.optString("repairType");
                if(type.equals("INLINE_BYTES")&&metadata){
                    String encoded=source.getString("bytes");if(encoded.length()>3*1024*1024)throw new IOException("Receipt recovery metadata exceeds size limit");
                    byte[] bytes=Base64.getDecoder().decode(encoded);Files.write(temporary.toPath(),bytes);replacement=temporary;
                    if(!RuntimeFiles.hash(replacement,source.getString("checksum"),limit).equals(source.getString("checksum")))throw new IOException("Receipt recovery inline checksum mismatch: "+target);
                } else if(type.equals("VIVECRAFT_PORT")&&mod){
                    JSONObject upstream=source.getJSONObject("upstreamArtifact");String pin=upstream.getString("checksum");
                    if(!pin.matches("[a-f0-9]{40}|[a-f0-9]{64}|[a-f0-9]{128}"))throw new IOException("Invalid cached Vivecraft identity");
                    File port=new File(cache,"vr-ports/"+pin+"-mobile-v1.jar");
                    if(port.isFile()&&RuntimeFiles.sha256(port,limit).equals(row.getString("sha256")))replacement=port;
                    else {File original=RuntimeFiles.safe(new File(cache,"artifacts"),pin);
                        if(original.isFile()&&RuntimeFiles.hash(original,pin,limit).equals(pin))replacement=VrArchivePort.installForRevision(original,new File(cache,"vr-ports"),upstream,source.getJSONObject("contract"),limit,source.optString("questSessionPatch"));}
                } else if(type.isEmpty()){
                    String pin=source.getString("checksum");if(!pin.matches("[a-f0-9]{40}|[a-f0-9]{64}|[a-f0-9]{128}"))throw new IOException("Invalid local cache artifact identity");
                    File cached=RuntimeFiles.safe(new File(cache,"artifacts"),pin);
                    if(cached.isFile()&&RuntimeFiles.hash(cached,pin,limit).equals(pin))replacement=cached;
                }
                if(replacement==null)throw new IOException("No verified local recovery source for "+target+"; downloads were preserved, use component Repair");
                if(replacement.length()!=row.getLong("size")||!RuntimeFiles.sha256(replacement,limit).equals(row.getString("sha256")))throw new IOException("Receipt recovery expected hash/size mismatch: "+target);
                if(mod&&policy!=null)policy.requireAllowed(selection,source,replacement);
                RuntimeFiles.copy(replacement,target);
            } finally {Files.deleteIfExists(temporary.toPath());}
        }
        // This file is user configuration, not an immutable binary. Merge exactly the two required keys.
        File game=new File(instance,"game"),config=new File(game,"config/vivecraft-client-config.json");
        try {File staged=QuestVrValidator.stageConfig(game,generation);RuntimeFiles.copy(staged,config);}
        catch(Exception e){throw new IOException("Instance configuration unreadable / malformed JSON: "+config+": "+e.getMessage(),e);}
    }
}
