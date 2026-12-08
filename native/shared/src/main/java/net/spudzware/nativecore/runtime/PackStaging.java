package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** A reviewed pack's unactivated files. Proposals never edit a game/world or the input archive. */
public final class PackStaging {
    private PackStaging() {}
    public static final class Attention extends IOException {public Attention(String detail){super("MODPACK NEEDS ATTENTION: "+RuntimeLog.safe(detail));}}
    private static File journal(NativeInstances store,String id)throws Exception{return new File(store.directory(id),"pack-import-state.json");}
    private static JSONObject load(NativeInstances store,String id)throws Exception {
        JSONObject state=RuntimeFiles.object(journal(store,id));if(!id.equals(state.getString("instanceId")))throw new IOException("Saved import identity changed.");stage(store,id,state);return state;
    }
    private static File stage(NativeInstances store,String id,JSONObject state)throws Exception {
        String name=state.getString("stage");if(!name.matches("content-staging/[a-f0-9-]{36}"))throw new IOException("Unsafe saved pack staging.");File result=RuntimeFiles.safe(store.directory(id),name);
        if(Files.isSymbolicLink(result.toPath())||!result.getCanonicalFile().getParentFile().equals(new File(store.directory(id),"content-staging").getCanonicalFile()))throw new IOException("Unsafe saved pack staging.");return result;
    }
    private static File source(NativeInstances store,String id,JSONObject state,String path)throws Exception {
        File root=store.directory(id),f=RuntimeFiles.safe(root,path),owned=stage(store,id,state);
        if(Files.isSymbolicLink(f.toPath())||!(f.getCanonicalPath().startsWith(owned.getCanonicalPath()+File.separator)||f.getCanonicalPath().startsWith(new File(root,"game/mods").getCanonicalPath()+File.separator)))throw new IOException("Saved import file escaped its owner.");return f;
    }
    private static String relative(File root,File file)throws Exception {String base=root.getCanonicalPath()+File.separator,path=file.getCanonicalPath();if(!path.startsWith(base))throw new IOException("Pack source is outside its instance.");return path.substring(base.length()).replace(File.separatorChar,'/');}
    private static long deadline(){return System.nanoTime()+TimeUnit.SECONDS.toNanos(35);}
    public static synchronized void retain(NativeInstances store,String id,File directory,Map<String,File> prepared,Map<String,File> desired,JSONObject plan,JSONObject original,int javaMajor,Exception failure)throws Exception {
        retain(store,id,directory,prepared,desired,plan,original,javaMajor,failure,Collections.emptyMap());
    }
    static synchronized void retain(NativeInstances store,String id,File directory,Map<String,File> prepared,Map<String,File> desired,JSONObject plan,JSONObject original,int javaMajor,Exception failure,Map<String,String> nativeBlockers)throws Exception {
        File root=store.directory(id);JSONObject files=new JSONObject(),mods=new JSONObject();for(Map.Entry<String,File> row:prepared.entrySet())files.put(row.getKey(),relative(root,row.getValue()));for(Map.Entry<String,File> row:desired.entrySet())mods.put(row.getKey(),relative(root,row.getValue()));
        JSONObject state=new JSONObject().put("instanceId",id).put("stage",relative(root,directory)).put("prepared",files).put("desired",mods).put("selection",SpudzwareMinecraftRuntime.selectionFingerprint(original)).put("minecraftVersion",original.getString("minecraftVersion")).put("loader",original.getString("loader")).put("loaderVersion",original.optString("loaderVersion")).put("javaMajor",javaMajor).put("plan",new JSONObject(plan.toString())).put("status","NEEDS ATTENTION").put("technicalError",RuntimeLog.safe(failure.getMessage()));
        if(!nativeBlockers.isEmpty()){
            JSONObject reasons=new JSONObject();
            for(Map.Entry<String,String> blocker:nativeBlockers.entrySet())reasons.put(blocker.getKey().substring(5),RuntimeLog.safe(blocker.getValue()));
            state.put("nativeBlockers",reasons);
        }
        state.put("inventory",inventory(store,id,state));RuntimeFiles.write(journal(store,id),state);
    }
    private static String inventory(NativeInstances store,String id,JSONObject state)throws Exception {
        SortedSet<String> paths=new TreeSet<>();for(String key:new String[]{"prepared","desired"}){JSONObject files=state.getJSONObject(key);for(Iterator<String> it=files.keys();it.hasNext();)paths.add(files.getString(it.next()));}
        MessageDigest hash=MessageDigest.getInstance("SHA-256");long until=deadline();for(String path:paths){File file=source(store,id,state,path);hash.update(path.getBytes(StandardCharsets.UTF_8));hash.update((byte)0);hash.update(RuntimeFiles.sha256(file,until).getBytes(StandardCharsets.US_ASCII));hash.update((byte)0);}return RuntimeFiles.hex(hash.digest());
    }
    private static JSONObject verified(NativeInstances store,String id)throws Exception {
        JSONObject state=load(store,id);if(!state.getString("selection").equals(SpudzwareMinecraftRuntime.selectionFingerprint(store.get(id)))||!state.getString("inventory").equals(inventory(store,id,state)))throw new IOException("Staged files or runtime selection changed. Review the import again.");return state;
    }
    private static LinkedHashMap<String,File> desired(NativeInstances store,String id,JSONObject state,Set<String> removed)throws Exception {
        LinkedHashMap<String,File> files=new LinkedHashMap<>();JSONObject rows=state.getJSONObject("desired");List<String> names=new ArrayList<>();for(Iterator<String> it=rows.keys();it.hasNext();)names.add(it.next());Collections.sort(names);for(String name:names)if(!removed.contains(name))files.put(name,source(store,id,state,rows.getString(name)));return files;
    }
    public static synchronized JSONObject review(NativeInstances store,String id)throws Exception {
        JSONObject state=load(store,id),result=new JSONObject().put("status",state.optString("status")).put("technicalError",state.optString("technicalError")).put("minecraftVersion",state.optString("minecraftVersion")).put("loader",state.optString("loader"));
        if(state.has("proposal"))result.put("proposal",state.getJSONObject("proposal"));return result;
    }
    public static synchronized JSONObject resolve(NativeInstances store,String id)throws Exception {
        JSONObject state=verified(store,id),instance=store.get(id);LinkedHashMap<String,File> all=desired(store,id,state,Collections.emptySet());
        JSONObject blockers=state.optJSONObject("nativeBlockers");
        if(blockers==null)blockers=new JSONObject();
        if(QuestConnectorPack.matches(instance,state.getJSONObject("plan"))){
            Map<String,String> replacements=new LinkedHashMap<>();
            QuestConnectorPack.replacements(all,replacements,deadline());
            for(Map.Entry<String,String> entry:replacements.entrySet())blockers.put(entry.getKey(),entry.getValue());
        }
        LinkedHashSet<String> requiredExclusions=new LinkedHashSet<>();
        for(Iterator<String> keys=blockers.keys();keys.hasNext();)requiredExclusions.add(keys.next());
        JSONArray facts=ModDependencyGraph.describe(desired(store,id,state,requiredExclusions).values(),instance.optString("loader"));
        Set<String> removable=new HashSet<>();File owned=stage(store,id,state);for(Map.Entry<String,File> entry:all.entrySet())if(entry.getValue().getCanonicalPath().startsWith(owned.getCanonicalPath()+File.separator))removable.add(entry.getKey());
        ArrayDeque<LinkedHashSet<String>> queue=new ArrayDeque<>();if(removable.containsAll(requiredExclusions))queue.add(requiredExclusions);Set<String> visited=new HashSet<>();LinkedHashSet<String> chosen=null;String detail=state.optString("technicalError");int examined=0;long until=deadline();
        while(!queue.isEmpty()&&examined++<128&&System.nanoTime()<until){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Resolution cancelled.");LinkedHashSet<String> removed=queue.removeFirst();if(removed.size()>8)continue;String token=new TreeSet<>(removed).toString();if(!visited.add(token))continue;
            try{validate(store,id,state,instance,removed);chosen=removed;break;}
            catch(ModDependencyGraph.Conflict issue){detail=issue.getMessage();for(String file:new TreeSet<>(issue.roots))if(removable.contains(file)&&!removed.contains(file)){LinkedHashSet<String> next=new LinkedHashSet<>(removed);next.add(file);queue.addLast(next);}}
            catch(Exception unsupported){detail=unsupported.getMessage();}
        }
        JSONArray removals=new JSONArray();boolean safe=chosen!=null;String reason=chosen==null?"This conflict needs manual review.":"Only the listed staged files will be removed.";
        if(chosen!=null){if(chosen.size()>8||chosen.size()>1&&chosen.size()*2>=Math.max(1,removable.size())||!chosen.isEmpty()&&chosen.size()==removable.size()){safe=false;reason="This would remove a large part of the pack. Choose another pack release or review manually.";}
            for(String file:chosen){File source=all.get(file);String modId="",version="";for(int n=0;n<facts.length();n++){JSONObject fact=facts.getJSONObject(n);if(file.equals(fact.optString("file"))&&!fact.optBoolean("nested")){modId=fact.optString("id");version=fact.optString("version");if(Arrays.asList("fabric-api","quilted_fabric_api","minecraft","forge","neoforge","fabricloader","quilt_loader").contains(modId)){safe=false;reason="A core loader/API component would be removed. Manual review is required.";}}}
                removals.put(new JSONObject().put("filename",file).put("path","mods/"+file).put("modId",modId).put("version",version).put("sha256",RuntimeFiles.sha256(source,until)).put("reason",RuntimeLog.safe(blockers.optString(file,detail))));
            }
        }
        JSONObject proposal=new JSONObject().put("instanceId",id).put("inventory",state.getString("inventory")).put("minecraftVersion",state.getString("minecraftVersion")).put("loader",state.getString("loader")).put("loaderVersion",state.optString("loaderVersion")).put("recommended",safe).put("summary",reason).put("removals",removals).put("facts",facts).put("examined",examined);
        proposal.put("id",RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(proposal.toString().getBytes(StandardCharsets.UTF_8))));state.put("proposal",proposal);RuntimeFiles.write(journal(store,id),state);return proposal;
    }
    public static synchronized void apply(NativeInstances store,String id,String proposalId)throws Exception {
        JSONObject state=verified(store,id),proposal=state.optJSONObject("proposal");if(proposal==null||!proposalId.equals(proposal.optString("id"))||!proposal.optBoolean("recommended")||!proposal.getString("inventory").equals(state.getString("inventory")))throw new IOException("Review a current safe proposal before Apply.");
        JSONObject proof=new JSONObject(proposal.toString());proof.remove("id");if(!proposalId.equals(RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(proof.toString().getBytes(StandardCharsets.UTF_8)))))throw new IOException("The saved proposal changed. Resolve again.");
        JSONObject instance=store.get(id);JSONArray removals=proposal.getJSONArray("removals");LinkedHashMap<File,File> moved=new LinkedHashMap<>();JSONObject originalState=new JSONObject(state.toString());JSONArray history=instance.optJSONArray("modpackResolutions");if(history==null)history=new JSONArray();else history=new JSONArray(history.toString());
        try{for(int n=0;n<removals.length();n++){JSONObject row=removals.getJSONObject(n);String file=ContentPolicy.fileName(row.getString("filename")),path="mods/"+file;String relative=state.getJSONObject("prepared").getString(path);File from=source(store,id,state,relative),owned=stage(store,id,state);if(!from.getCanonicalPath().startsWith(owned.getCanonicalPath()+File.separator)||!row.getString("sha256").equals(RuntimeFiles.sha256(from,deadline())))throw new IOException("Staged mod changed. Resolve again.");File quarantine=new File(owned,"removed");if(Files.isSymbolicLink(quarantine.toPath()))throw new IOException("Unsafe resolution quarantine.");File to=RuntimeFiles.safe(owned,"removed/"+file);if(to.exists()||Files.isSymbolicLink(to.toPath()))throw new IOException("Resolution quarantine already contains this file.");to.getParentFile().mkdirs();RuntimeFiles.move(from,to);moved.put(from,to);state.getJSONObject("prepared").remove(path);state.getJSONObject("desired").remove(file);history.put(new JSONObject(row.toString()).put("removedAt",System.currentTimeMillis()));}
            JSONObject blockers=state.optJSONObject("nativeBlockers");
            if(blockers!=null)for(Iterator<String> keys=blockers.keys();keys.hasNext();)if(state.getJSONObject("desired").has(keys.next()))throw new IOException("An unsupported native mod remains in the staged installation.");
            validate(store,id,state,instance,Collections.emptySet());state.put("inventory",inventory(store,id,state)).put("status","READY TO CONTINUE");state.remove("proposal");state.remove("nativeBlockers");RuntimeFiles.write(journal(store,id),state);instance.put("modpackResolutions",history).put("modpackInstallState","PAUSED");store.replace(id,instance);
        }catch(Exception failure){for(Map.Entry<File,File> row:moved.entrySet())if(row.getValue().isFile())RuntimeFiles.move(row.getValue(),row.getKey());RuntimeFiles.write(journal(store,id),originalState);throw failure;}
    }
    private static void validate(NativeInstances store,String id,JSONObject state,JSONObject instance,Set<String> excluded)throws Exception {
        JSONObject plan=state.getJSONObject("plan");
        File config=null,artifacts=null;
        if(QuestConnectorPack.matches(instance,plan)){
            String stagedConfig=state.getJSONObject("prepared").getString(QuestConnectorPack.configPath());
            config=source(store,id,state,stagedConfig);
            artifacts=new File(store.directory(id).getParentFile().getParentFile(),"minecraft-runtime-cache/artifacts");
        }
        QuestConnectorPack.validate(desired(store,id,state,excluded).values(),instance,state.getInt("javaMajor"),
            plan,artifacts,config,new JSONArray());
    }
    /** Apply decisions only when the pack supplies the exact same bytes; changed releases get a fresh review. */
    public static void filterApproved(JSONObject instance,Map<String,File> prepared,long deadline)throws Exception {
        JSONArray history=instance.optJSONArray("modpackResolutions");if(history==null)return;for(int n=0;n<history.length();n++){JSONObject row=history.getJSONObject(n);String path=row.optString("path");if(!path.startsWith("mods/"))continue;File file=prepared.get(path);if(file!=null&&row.optString("sha256").equals(RuntimeFiles.sha256(file,deadline)))prepared.remove(path);}
    }
    public static synchronized void discard(NativeInstances store,String id)throws Exception {
        File pointer=journal(store,id);if(!pointer.exists())return;JSONObject state=load(store,id);File owned=stage(store,id,state);RuntimeStorage.deleteManagedTree(owned,deadline());Files.deleteIfExists(pointer.toPath());
    }
}
