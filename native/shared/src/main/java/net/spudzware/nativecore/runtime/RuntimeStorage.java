package net.spudzware.nativecore.runtime;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.json.*;
import net.spudzware.nativecore.NativeInstances;

/** Bounded storage accounting. Cache cleaning only considers unreferenced content-addressed artifacts. */
public final class RuntimeStorage {
    private RuntimeStorage() {}
    public static JSONObject estimate(JSONObject metadata,JSONObject javaArtifact,File volume)throws Exception {
        long bytes=metadata.getJSONObject("downloads").getJSONObject("client").optLong("size",0)+javaArtifact.optLong("size",0);
        JSONArray libs=metadata.getJSONArray("libraries");for(int i=0;i<libs.length();i++){JSONObject downloads=libs.getJSONObject(i).optJSONObject("downloads");JSONObject a=downloads==null?null:downloads.optJSONObject("artifact");if(a!=null)bytes+=a.optLong("size",0);}
        bytes+=metadata.getJSONObject("assetIndex").optLong("totalSize",512L*1024*1024);
        long required=bytes+javaArtifact.optLong("unpackedSize",javaArtifact.optLong("size",0)*5)+256L*1024*1024;
        return new JSONObject().put("downloadBytesUpperBound",bytes).put("requiredBytesUpperBound",required).put("availableBytes",StorageGuard.available(volume)).put("estimate",true).put("note","Conservative estimate before loader/mod resolution; verified cache entries are reused.");
    }
    public static JSONObject estimate(JSONObject metadata,JSONObject javaArtifact,File volume,File cache)throws Exception {
        JSONObject upper=estimate(metadata,javaArtifact,volume);long reused=0;long verifyDeadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);ArrayList<JSONObject> artifacts=new ArrayList<>();artifacts.add(metadata.getJSONObject("downloads").getJSONObject("client"));artifacts.add(javaArtifact);JSONArray libraries=metadata.getJSONArray("libraries");for(int i=0;i<libraries.length();i++){JSONObject d=libraries.getJSONObject(i).optJSONObject("downloads");if(d!=null&&d.optJSONObject("artifact")!=null)artifacts.add(d.getJSONObject("artifact"));}
        for(JSONObject artifact:artifacts){String pin=artifact.optString("sha1",artifact.optString("checksum"));if(pin.matches("[a-f0-9]{40}|[a-f0-9]{64}|[a-f0-9]{128}")){File f=new File(cache,"artifacts/"+pin);if(verifiedCache(f,artifact.optLong("size",-1),pin,verifyDeadline))reused+=f.length();}}
        JSONObject indexInfo=metadata.getJSONObject("assetIndex");File index=new File(cache,"assets/indexes/"+net.spudzware.nativecore.ContentPolicy.fileName(indexInfo.getString("id"))+".json");if(index.isFile())try{JSONObject objects=RuntimeFiles.object(index).getJSONObject("objects");Iterator<String> names=objects.keys();while(names.hasNext()){JSONObject object=objects.getJSONObject(names.next());String hash=object.getString("hash");if(!hash.matches("[a-f0-9]{40}"))continue;File f=new File(cache,"assets/objects/"+hash.substring(0,2)+"/"+hash);if(verifiedCache(f,object.getLong("size"),hash,verifyDeadline))reused+=f.length();}}catch(Exception ignored){}
        long javaExpanded=javaArtifact.optLong("unpackedSize",javaArtifact.optLong("size",0)*5);File javaHome=new File(cache,"java/java"+javaArtifact.getInt("majorVersion")+"-"+javaArtifact.getString("abi")+"-"+javaArtifact.getString("checksum").substring(0,16));boolean javaCached=false;try{SpudzwareJavaRuntimeManager.verify(javaHome,javaArtifact.getInt("majorVersion"),javaArtifact.getString("abi"),javaArtifact.getString("checksum"),verifyDeadline);javaCached=true;}catch(Exception unverified){}long required=Math.max(256L*1024*1024,upper.getLong("requiredBytesUpperBound")-reused-(javaCached?javaExpanded:0));return upper.put("downloadBytesUpperBound",Math.max(0,upper.getLong("downloadBytesUpperBound")-reused)).put("requiredBytesUpperBound",required).put("cachedBytesReusedEstimate",reused).put("note","Estimated additional space; existing components are rechecked and reused. Loader/mod downloads need extra space.");
    }
    public static JSONObject installationEstimate(JSONObject metadata,JSONObject javaArtifact,File volume,File cache,JSONObject recipe)throws Exception {
        JSONObject result=estimate(metadata,javaArtifact,volume,cache);long copies=metadata.getJSONObject("downloads").getJSONObject("client").optLong("size");
        JSONArray libraries=metadata.getJSONArray("libraries");for(int i=0;i<libraries.length();i++){JSONObject downloads=libraries.getJSONObject(i).optJSONObject("downloads"),artifact=downloads==null?null:downloads.optJSONObject("artifact");if(artifact!=null)copies+=Math.max(0,artifact.optLong("size"));}
        long pinned=0;boolean uncertain=false;Set<String> hashes=new HashSet<>();List<JSONObject> additional=new ArrayList<>();
        if(recipe!=null){if(recipe.optJSONObject("questVivecraft")!=null)additional.add(recipe.getJSONObject("questVivecraft"));for(String key:new String[]{"requiredMods","recommendedMods"}){JSONArray rows=recipe.optJSONArray(key);if(rows!=null)for(int i=0;i<rows.length();i++)additional.add(rows.getJSONObject(i));}for(String key:new String[]{"loaderProfile","fabricProfile"})if(recipe.optJSONObject(key)!=null)additional.add(recipe.getJSONObject(key));JSONObject pins=recipe.optJSONObject("loaderChecksums");if(pins!=null){Iterator<String> keys=pins.keys();while(keys.hasNext())additional.add(pins.getJSONObject(keys.next()));}}
        for(JSONObject artifact:additional){String pin=artifact.optString("checksum",artifact.optString("sha256",artifact.optString("sha512",artifact.optString("sha1"))));if(!hashes.add(pin))continue;long size=artifact.optLong("size",-1);if(size<=0){uncertain=true;size=128L*1024*1024;}pinned=Math.addExact(pinned,size);}
        long mobileReserve=recipe==null?0:384L*1024*1024,extra=Math.addExact(copies,Math.addExact(pinned*2,mobileReserve));
        return result.put("requiredBytesUpperBound",Math.addExact(result.getLong("requiredBytesUpperBound"),extra)).put("downloadBytesUpperBound",Math.addExact(result.getLong("downloadBytesUpperBound"),pinned)).put("stagingCopyBytes",copies).put("loaderVrDownloadBytes",pinned).put("mobileAdaptationAndRollbackReserveBytes",mobileReserve).put("uncertainSizes",uncertain).put("note","Conservative additional peak-space estimate: compressed downloads, staged copies, Java expansion, mobile VR adaptation, retained active files and safety reserve. Unknown sizes remain estimates; streams recheck actual target-volume space.");
    }
    private static boolean verifiedCache(File file,long size,String pin,long deadline){if(!file.isFile()||file.length()!=size||System.nanoTime()>deadline)return false;try{return RuntimeFiles.hash(file,pin,deadline).equals(pin);}catch(Exception invalid){return false;}}
    public static long size(File root,long deadline)throws IOException {
        if(!root.exists())return 0;long total=0;int count=0;Deque<File> pending=new ArrayDeque<>();pending.add(root);
        String prefix=root.getCanonicalPath();while(!pending.isEmpty()){
            if(++count>100000||Thread.currentThread().isInterrupted()||System.nanoTime()>deadline)throw new InterruptedIOException("Storage scan reached its limit.");
            File f=pending.removeFirst();if(!f.getCanonicalPath().equals(f.getAbsolutePath())||!f.getCanonicalPath().startsWith(prefix))throw new IOException("Storage scan refuses symbolic links.");
            if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)Collections.addAll(pending,children);}else total+=f.length();
        }return total;
    }
    public static JSONObject unused(File filesRoot,File cache,NativeInstances instances)throws Exception {
        Set<String> used=new HashSet<>();JSONArray all=instances.read();
        for(int i=0;i<all.length();i++) {
            File base=new File(instances.directory(all.getJSONObject(i).getString("id")),"runtime4010");
            File[] generations=new File(base,"generations").listFiles();ArrayList<File> receipts=new ArrayList<>();receipts.add(new File(base,"installed.json"));
            if(generations!=null)for(File g:generations)receipts.add(new File(g,"installed.json"));
            for(File receipt:receipts)if(receipt.isFile())try {JSONArray rows=RuntimeFiles.object(receipt).getJSONArray("files");for(int n=0;n<rows.length();n++){JSONObject r=rows.getJSONObject(n);used.add(RuntimeFiles.safe(filesRoot,r.getString("path")).getCanonicalPath());used.add(r.getString("sha256"));}}catch(Exception bad){throw new IOException("Repair invalid receipts before cleaning cache; active files preserved.",bad);}
        }
        JSONArray candidates=new JSONArray();long bytes=0;File artifacts=new File(cache,"artifacts");File[] cached=artifacts.listFiles();
        if(cached!=null)for(File f:cached){if(!f.isFile()||!f.getName().matches("[a-f0-9]{40}|[a-f0-9]{64}|[a-f0-9]{128}")||used.contains(f.getName())||used.contains(f.getCanonicalPath()))continue;
            // Assets are copied into objects; loaders/libraries may reference artifacts directly.
            candidates.put(new JSONObject().put("name",f.getName()).put("size",f.length()));bytes+=f.length();}
        return new JSONObject().put("recoverableBytes",bytes).put("files",candidates);
    }
    public static long clean(File filesRoot,File cache,NativeInstances instances,JSONObject reviewed)throws Exception {
        JSONObject fresh=unused(filesRoot,cache,instances);Set<String> allowed=new HashSet<>();JSONArray rows=fresh.getJSONArray("files");for(int i=0;i<rows.length();i++)allowed.add(rows.getJSONObject(i).getString("name"));
        long bytes=0;JSONArray selected=reviewed.getJSONArray("files");for(int i=0;i<selected.length();i++){String name=selected.getJSONObject(i).getString("name");if(!allowed.contains(name))continue;File f=RuntimeFiles.safe(new File(cache,"artifacts"),name);bytes+=f.length();Files.deleteIfExists(f.toPath());}return bytes;
    }
    public static void deleteManagedTree(File root,long deadline)throws Exception {
        if(!root.exists())return;String prefix=root.getCanonicalPath();Deque<File> stack=new ArrayDeque<>(),done=new ArrayDeque<>();stack.push(root);int count=0;
        while(!stack.isEmpty()){if(++count>100000||System.nanoTime()>deadline||Thread.currentThread().isInterrupted())throw new InterruptedIOException("Removal reached its time limit.");File f=stack.pop();if(!f.getCanonicalPath().equals(f.getAbsolutePath())||!f.getCanonicalPath().startsWith(prefix))throw new IOException("Unsafe managed directory.");done.push(f);File[] children=f.listFiles();if(children!=null)for(File child:children)stack.push(child);}
        while(!done.isEmpty())Files.deleteIfExists(done.pop().toPath());
    }
    public static String bytes(long value){return value>=1073741824L?String.format(Locale.ROOT,"%.2f GB",value/1073741824d):value>=1048576L?String.format(Locale.ROOT,"%.1f MB",value/1048576d):value+" bytes";}
}
