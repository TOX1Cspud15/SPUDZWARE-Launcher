package net.spudzware.nativecore.runtime;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.json.*;
import net.spudzware.nativecore.*;

/** Shared actual game/mods installer. A reviewed manifest commits metadata only after every file validates. */
public final class InstanceContentInstaller {
    public interface ReceiptCommit {void stage(JSONObject next,InstanceTransaction transaction)throws Exception;}
    private final NativeInstances instances;private final File cache;private final ReceiptCommit receiptCommit;private final QuestModCompatibility questPolicy;
    public InstanceContentInstaller(NativeInstances instances,File filesRoot){this(instances,filesRoot,null);}
    public InstanceContentInstaller(NativeInstances instances,File filesRoot,ReceiptCommit commit){this(instances,filesRoot,commit,null);}
    public InstanceContentInstaller(NativeInstances instances,File filesRoot,ReceiptCommit commit,QuestModCompatibility policy){this.instances=instances;cache=new File(filesRoot,"minecraft-runtime-cache");receiptCommit=commit;questPolicy=policy;}
    private void commit(JSONObject original,JSONObject next,InstanceTransaction transaction)throws Exception {
        String id=original.getString("id");
        if(!SpudzwareMinecraftRuntime.selectionFingerprint(original).equals(SpudzwareMinecraftRuntime.selectionFingerprint(instances.get(id))))throw new IOException("Instance changed; mod transaction rolled back.");
        File snapshot=new File(instances.directory(id),"content-staging/metadata-"+transaction.token+".json");
        try{RuntimeFiles.write(snapshot,original);transaction.put("content/history/"+transaction.token+"-instance.json",snapshot,false,null);}finally{Files.deleteIfExists(snapshot.toPath());}
        next.put("contentRevision",transaction.token);
        if(receiptCommit!=null)receiptCommit.stage(next,transaction);
        instances.replace(id,next);
        try{if(receiptCommit!=null){File pointer=new File(instances.directory(id),"runtime4010/current.json");if(pointer.isFile()){
            File generation=ManagedRuntimePaths.generation(instances.directory(id),RuntimeFiles.object(pointer).getString("generation"));
            QuestReceiptRecovery.load(generation,instances.get(id),cache.getParentFile(),instances.directory(id));
            String pin=RuntimeFiles.object(new File(generation,"receipt-recovery-pin.json")).getString("sha256");
            if(!RuntimeFiles.sha256(new File(generation,"installed.json"),System.nanoTime()+TimeUnit.SECONDS.toNanos(30)).equals(pin))throw new IOException("Committed receipt proof mismatch; mod changes rolled back.");
        }}}catch(Exception failure){instances.replace(id,original);throw failure;}
        transaction.commit();
    }
    public JSONObject install(JSONObject plan,RuntimeFiles files)throws Exception {
        String id=plan.getString("instanceId");JSONObject original=instances.get(id);QuestVRCompatibilityResolver.requireReviewTarget(plan,original);
        if(!plan.optBoolean("acceptUnknownCompatibility"))throw new IOException("Review unknown mobile/VR compatibility before installing.");
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(12);File root=instances.directory(id);File stage=new File(root,"content-staging/"+UUID.randomUUID());stage.mkdirs();boolean stageRetained=false; Map<String,String> nativeBlockers=new LinkedHashMap<>();
        try(RuntimeLease instanceLease=RuntimeLease.acquire(root);RuntimeLease cacheLease=RuntimeLease.acquire(cache)){
            recover(root,original);JSONArray rows=plan.getJSONArray("files");if(rows.length()==0||rows.length()>32)throw new IOException("Invalid content plan.");LinkedHashMap<String,File> prepared=new LinkedHashMap<>(),archives=new LinkedHashMap<>();JSONArray records=new JSONArray(),contentItems=new JSONArray();JSONObject next=new JSONObject(original.toString());JSONArray old=original.optJSONArray("mods");if(old==null)old=new JSONArray();
            for(int i=0;i<rows.length();i++){
                files.check(deadline);JSONObject item=rows.getJSONObject(i);if(questPolicy!=null)questPolicy.requireAllowed(original,item,null);String compatibility=MobileModPolicy.compatibility(item,plan.optBoolean("quest"));if(compatibility.startsWith("INCOMPATIBLE"))throw new IOException(compatibility);
                files.stage("Downloading "+item.getString("name"),0,1);File source=files.fetch(new JSONObject().put("url",item.getString("url")).put("checksum",item.getString("sha512")).put("size",item.optLong("size",-1)),deadline);
                if(item.optBoolean("pack")){
                    JSONObject info=ModpackImport.review(source);if(!info.getString("minecraftVersion").equals(original.getString("minecraftVersion"))||!info.getString("loader").equals(original.optString("loader"))||!info.getString("loaderVersion").equals(original.optString("loaderVersion")))throw new IOException("Modpack requires Minecraft "+info.getString("minecraftVersion")+" / "+info.getString("loader")+" "+info.getString("loaderVersion")+". Choose a compatible instance explicitly.");
                    for(int n=0;n<old.length();n++)if(old.getJSONObject(n).optBoolean("pack")&&!old.getJSONObject(n).optString("projectId").equals(item.getString("projectId")))throw new IOException("Use a new instance for another modpack; existing configs are preserved.");
                    Map<String,String> packBlockers=plan.optBoolean("quest")?new LinkedHashMap<>():null;LinkedHashMap<String,File> packFiles=ModpackImport.stage(source,info,new File(stage,"pack"),files,plan.optBoolean("includeOptionalFiles"),deadline,packBlockers);PackStaging.filterApproved(original,packFiles,deadline);if(packBlockers!=null){packBlockers.keySet().retainAll(packFiles.keySet());nativeBlockers.putAll(packBlockers);}prepared.putAll(packFiles);JSONObject packRecord=new JSONObject(item.toString()).put("enabled",true).put("imported",true).put("status","Imported client modpack · mobile/VR gameplay unverified").put("includeOptionalFiles",plan.optBoolean("includeOptionalFiles")).put("packFiles",new JSONObject()).put("sourcePath","content/packs/"+ContentPolicy.fileName(item.getString("filename")));archives.put("packs/"+ContentPolicy.fileName(item.getString("filename")),source);
                    for(Map.Entry<String,File> entry:packFiles.entrySet()){String path=entry.getKey();if(path.equals(ModpackImport.EMI_STATE))continue;packRecord.getJSONObject("packFiles").put(path,RuntimeFiles.sha256(entry.getValue(),deadline));if(path.startsWith("mods/")){String name=path.substring(5),pin=RuntimeFiles.digest(entry.getValue(),"SHA-512",deadline);JSONObject m=new JSONObject().put("projectId","pack-"+RuntimeFiles.sha256(entry.getValue(),deadline).substring(0,24)).put("versionId","pack-file").put("name",name).put("version",item.optString("version")).put("filename",name).put("sha512",pin).put("pack",false).put("enabled",true).put("minecraftVersion",original.getString("minecraftVersion")).put("loader",original.optString("loader")).put("fromPack",item.getString("projectId")).put("sourcePath","content/mods/"+name).put("status","Installed · UNKNOWN mobile/VR compatibility");records.put(m);}}
                    for(Map.Entry<String,File> entry:packFiles.entrySet()){String path=entry.getKey();if((path.startsWith("resourcepacks/")||path.startsWith("shaderpacks/"))&&path.endsWith(".zip")){String name=path.substring(path.indexOf('/')+1);if(name.contains("/"))continue;contentItems.put(new JSONObject().put("projectId","pack-"+RuntimeFiles.sha256(entry.getValue(),deadline).substring(0,24)).put("name",name).put("filename",name).put("contentKind",path.startsWith("shaderpacks/")?"Shader pack":"Resource pack").put("sha512",RuntimeFiles.digest(entry.getValue(),"SHA-512",deadline)).put("sourcePath","game/"+path).put("fromPack",item.getString("projectId")).put("enabled",true).put("status","Included in this modpack"));}}
                    records.put(packRecord);
                }else {String name=ContentPolicy.fileName(item.getString("filename"));MobileModPolicy.inspectContent(source,name,deadline);if(prepared.containsKey("mods/"+name))throw new IOException("Duplicate managed mod filename.");prepared.put("mods/"+name,source);records.put(new JSONObject(item.toString()).put("enabled",true).put("sourcePath","content/mods/"+name).put("status","Installed · "+compatibility));}
            }
            // Keep an explicitly disabled managed mod disabled during updates/repairs.
            for(int n=0;n<records.length();n++){JSONObject record=records.getJSONObject(n);if(record.optBoolean("pack"))continue;for(int k=0;k<old.length();k++)if(record.optString("projectId").equals(old.getJSONObject(k).optString("projectId")))record.put("enabled",old.getJSONObject(k).optBoolean("enabled"));}
            LinkedHashMap<String,File> contentSources=new LinkedHashMap<>(prepared);for(int n=0;n<records.length();n++){JSONObject record=records.getJSONObject(n);if(!record.optBoolean("pack")&&!record.optBoolean("enabled"))prepared.remove("mods/"+record.getString("filename"));}
            JSONArray merged=new JSONArray();Set<String> changed=new HashSet<>();for(int n=0;n<records.length();n++)changed.add(records.getJSONObject(n).getString("projectId"));String packId=plan.optBoolean("pack")?rows.getJSONObject(rows.length()-1).getString("projectId"):"";
            for(int n=0;n<old.length();n++){JSONObject m=old.getJSONObject(n);if(!changed.contains(m.optString("projectId"))&&(packId.isEmpty()||!packId.equals(m.optString("fromPack"))))merged.put(m);}
            for(int n=0;n<records.length();n++)merged.put(records.getJSONObject(n));
            // Validate the desired set, including user mods and existing Quest-required components.
            LinkedHashMap<String,File> desired=new LinkedHashMap<>();Set<String> oldNames=new HashSet<>(),keptNames=new HashSet<>();for(int n=0;n<old.length();n++)if(!old.getJSONObject(n).optBoolean("pack"))oldNames.add(old.getJSONObject(n).optString("filename"));for(int n=0;n<merged.length();n++)if(!merged.getJSONObject(n).optBoolean("pack")&&merged.getJSONObject(n).optBoolean("enabled"))keptNames.add(merged.getJSONObject(n).optString("filename"));File[] currentMods=new File(instances.gameDirectory(id),"mods").listFiles();if(currentMods!=null)for(File f:currentMods)if(f.isFile()&&f.getName().endsWith(".jar")&&(!oldNames.contains(f.getName())||keptNames.contains(f.getName())))desired.put(f.getName(),f);for(Map.Entry<String,File> entry:prepared.entrySet())if(entry.getKey().startsWith("mods/"))desired.put(entry.getKey().substring(5),entry.getValue());
            if(!nativeBlockers.isEmpty()){
                for(String path:nativeBlockers.keySet())desired.put(path.substring(5),contentSources.get(path));
                String detail=nativeBlockers.values().iterator().next();
                PackStaging.retain(instances,id,stage,contentSources,desired,plan,original,plan.getInt("requiredJava"),new IOException(detail),nativeBlockers);
                stageRetained=true;
                throw new PackStaging.Attention(detail);
            }
            if(questPolicy!=null)for(File file:desired.values())questPolicy.requireAllowed(original,new JSONObject(),file);
            try{QuestConnectorPack.validate(desired.values(),original,plan.getInt("requiredJava"),plan,new File(cache,"artifacts"),prepared.get(QuestConnectorPack.configPath()),new JSONArray());}catch(Exception conflict){if(plan.optBoolean("pack")){PackStaging.retain(instances,id,stage,prepared,desired,plan,original,plan.getInt("requiredJava"),conflict);stageRetained=true;throw new PackStaging.Attention(conflict.getMessage());}throw conflict;}
            try(InstanceTransaction transaction=new InstanceTransaction(root,"content",deadline)){
                for(Map.Entry<String,File> entry:prepared.entrySet()){
                    String relative=entry.getKey();
                    if(relative.equals(ModpackImport.EMI_STATE)){
                        // Seed EMI defaults once. Favorites and other live EMI data belong to the player.
                        File existing=new File(instances.gameDirectory(id),relative);
                        if(!java.nio.file.Files.exists(existing.toPath(),java.nio.file.LinkOption.NOFOLLOW_LINKS))
                            transaction.put("game/"+relative,entry.getValue(),false,null);
                        continue;
                    }
                    String previous=previousHash(old,relative,root,deadline);
                    transaction.put("game/"+relative,entry.getValue(),plan.optBoolean("allowConfigOverwrite")&&!relative.startsWith("mods/"),previous);

                }
                for(Map.Entry<String,File> entry:contentSources.entrySet())if(entry.getKey().startsWith("mods/")){String relative=entry.getKey();String previous=null;for(int n=0;n<old.length();n++){JSONObject m=old.getJSONObject(n);if(!m.optBoolean("pack")&&relative.equals("mods/"+m.optString("filename"))){File source=RuntimeFiles.safe(root,m.optString("sourcePath",m.getString("filename")));if(source.isFile()&&RuntimeFiles.hash(source,m.getString("sha512"),deadline).equals(m.getString("sha512")))previous=RuntimeFiles.sha256(source,deadline);}}transaction.put("content/"+relative,entry.getValue(),false,previous);}
                for(int n=0;n<old.length();n++){JSONObject m=old.getJSONObject(n);if(m.optBoolean("pack")||!m.optBoolean("enabled"))continue;String name=m.getString("filename");boolean retained=false;for(int k=0;k<merged.length();k++)if(!merged.getJSONObject(k).optBoolean("pack")&&merged.getJSONObject(k).optBoolean("enabled")&&name.equals(merged.getJSONObject(k).optString("filename")))retained=true;if(!retained)transaction.remove("game/mods/"+name,previousHash(old,"mods/"+name,root,deadline));}
                if(!SpudzwareMinecraftRuntime.selectionFingerprint(instances.get(id)).equals(SpudzwareMinecraftRuntime.selectionFingerprint(original)))throw new IOException("Instance changed during content installation; changes rolled back.");
                for(Map.Entry<String,File> archive:archives.entrySet())transaction.put("content/"+archive.getKey(),archive.getValue(),false,null);
                JSONArray previousItems=original.optJSONArray("contentItems");if(previousItems!=null)for(int n=0;n<previousItems.length();n++){JSONObject item=previousItems.getJSONObject(n);if(packId.isEmpty()||!packId.equals(item.optString("fromPack")))contentItems.put(item);}
                next.put("contentItems",contentItems);if(plan.optBoolean("pack"))next.put("modpackContentReady",true);
                next.put("mods",merged);commit(original,next,transaction);files.stage("Installed into selected instance",1,1);return next;
            }
        }finally{if(!stageRetained)try{RuntimeStorage.deleteManagedTree(stage,System.nanoTime()+TimeUnit.SECONDS.toNanos(30));}catch(Exception preserved){/* Cancellation retains staging; only app-managed staging is eligible for later cleanup. */}}
    }
    private static String previousHash(JSONArray mods,String relative,File root,long deadline)throws Exception {
        for(int i=0;i<mods.length();i++){JSONObject m=mods.getJSONObject(i);if(m.optBoolean("pack")){JSONObject files=m.optJSONObject("packFiles");if(files!=null&&files.has(relative))return files.getString(relative);}else if(relative.equals("mods/"+m.optString("filename"))){File f=RuntimeFiles.safe(root,"game/"+relative);if(f.isFile()&&RuntimeFiles.hash(f,m.getString("sha512"),deadline).equals(m.getString("sha512")))return RuntimeFiles.sha256(f,deadline);}}
        return null;
    }
    private void recover(File root,JSONObject instance)throws Exception {String kind=InstanceTransaction.pendingKind(root);if(kind.equals("runtime")){File pointer=new File(root,"runtime4010/current.json");InstanceTransaction.recover(root,pointer.exists()?RuntimeFiles.object(pointer).optString("transactionToken"):"");}else InstanceTransaction.recover(root,instance.optString("contentRevision"));}
    /** Upgrade only the instance being launched. Preserve bytes/history; never silently restore a rejected mod. */
    public int quarantineIncompatible(String id)throws Exception {
        if(questPolicy==null)return 0;
        File root=instances.directory(id);long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
        try(RuntimeLease lease=RuntimeLease.acquire(root)){
            JSONObject original=instances.get(id);recover(root,original);JSONArray inventory=InstanceModInventory.scan(instances,original,questPolicy),blocked=new JSONArray();
            Set<String> names=new HashSet<>();
            for(int i=0;i<inventory.length();i++){
                JSONObject row=inventory.getJSONObject(i);
                if(row.optBoolean("removed")||!row.optBoolean("enabled")||!row.optBoolean("present")||!row.optBoolean("blocked"))continue;
                if(row.optBoolean("protected"))throw new IOException("A required runtime component is incompatible; Repair Instance is required. No mod files changed.");
                blocked.put(row);names.add(row.getString("filename"));
            }
            if(blocked.length()==0)return 0;
            ArrayList<File> desired=new ArrayList<>();File[] live=new File(instances.gameDirectory(id),"mods").listFiles();if(live!=null)for(File f:live)if(f.isFile()&&f.getName().endsWith(".jar")&&!names.contains(f.getName()))desired.add(f);
            try{ModDependencyGraph.validate(desired,original,21);}catch(IOException conflict){throw new IOException("Known incompatible Quest mod cannot be safely deactivated until its dependents are managed: "+conflict.getMessage()+". No files changed; open Installed Mods.",conflict);}
            JSONObject next=new JSONObject(original.toString());JSONArray mods=new JSONArray(),events=next.optJSONArray("compatibilityActions");if(events==null)events=new JSONArray();
            JSONArray old=original.optJSONArray("mods");if(old!=null)for(int i=0;i<old.length();i++)if(!names.contains(old.getJSONObject(i).optString("filename")))mods.put(old.getJSONObject(i));
            try(InstanceTransaction transaction=new InstanceTransaction(root,"content",deadline)){
                for(int i=0;i<blocked.length();i++){
                    JSONObject row=new JSONObject(blocked.getJSONObject(i).toString());String name=InstanceModInventory.localFileName(row.getString("filename"));File active=RuntimeFiles.safe(root,"game/mods/"+name);
                    JSONObject rule=questPolicy.inspect(original,active,row);if(rule==null)throw new IOException("Compatibility selection changed; files preserved.");
                    String sha256=RuntimeFiles.sha256(active,deadline),sha512=RuntimeFiles.digest(active,"SHA-512",deadline),retained="content/quarantine/"+sha256+"/"+name;
                    transaction.put(retained,active,false,null);transaction.remove("game/mods/"+name,sha256);
                    row.put("enabled",false).put("quarantined",true).put("quarantinedAt",System.currentTimeMillis()).put("sha512",sha512).put("sourcePath",retained).put("status","Quarantined · "+rule.getString("reason"));
                    row.remove("actualPath");row.remove("installed");mods.put(row);
                    events.put(new JSONObject().put("time",row.getLong("quarantinedAt")).put("action","QUARANTINE").put("filename",name).put("sha256",sha256).put("rule",rule.getString("id")).put("reason",rule.getString("reason")).put("retainedPath",retained).put("transaction",transaction.token));
                }
                while(events.length()>128)events.remove(0);
                next.put("mods",mods).put("compatibilityActions",events);commit(original,next,transaction);
            }
            return blocked.length();
        }
    }
    public void toggle(String id,String project,boolean remove)throws Exception {
        File root=instances.directory(id);long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);try(RuntimeLease lease=RuntimeLease.acquire(root)){JSONObject original=instances.get(id);recover(root,original);JSONObject p=new JSONObject(original.toString());JSONArray old=p.getJSONArray("mods"),next=new JSONArray(),removed=new JSONArray();JSONObject chosen=null;
            JSONArray history=p.optJSONArray("removedMods");if(history==null)history=new JSONArray();
            for(int i=0;i<old.length();i++)if(project.equals(old.getJSONObject(i).optString("projectId")))chosen=old.getJSONObject(i);
            if(chosen==null)for(int i=0;i<history.length();i++)if(project.equals(history.getJSONObject(i).optString("projectId"))){chosen=new JSONObject(history.getJSONObject(i).toString()).put("enabled",false);chosen.remove("removed");old.put(chosen);}
            if(chosen==null){JSONArray inventory=InstanceModInventory.scan(instances,p);for(int i=0;i<inventory.length();i++)if(project.equals(inventory.getJSONObject(i).optString("projectId"))){chosen=new JSONObject(inventory.getJSONObject(i).toString());old.put(chosen);break;}}
            if(chosen==null)throw new IOException("Mod file/record no longer exists.");
            Set<String> required=InstanceModInventory.required(root);if(required.contains(chosen.optString("filename")))throw new IOException("Required Quest/Vivecraft runtime component is protected.");
            if(chosen.optBoolean("pack")&&!remove)throw new IOException("Imported pack is managed as a whole; disable individual mods instead.");
            String chosenName=chosen.optString("filename");boolean enabling=!remove&&!chosen.optBoolean("enabled");
            File source=RuntimeFiles.safe(root,chosen.optString("sourcePath","content/mods/"+chosenName));
            if(chosen.optBoolean("manual")){File actual=RuntimeFiles.safe(root,chosen.optString("actualPath",chosen.optString("sourcePath")));if(actual.isFile())source=actual;if(!source.isFile())throw new IOException("Manual mod source is missing; files preserved.");String pin=RuntimeFiles.digest(source,"SHA-512",deadline);if(chosen.has("sha512")&&!pin.equals(chosen.getString("sha512")))throw new IOException("Manual mod changed after review; preserved for inspection.");chosen.put("sha512",pin);}
            Set<String> removeIds=new HashSet<>();removeIds.add(project);if(chosen.optBoolean("pack"))for(int i=0;i<old.length();i++)if(project.equals(old.getJSONObject(i).optString("fromPack"))){JSONObject item=old.getJSONObject(i);if(required.contains(item.optString("filename")))throw new IOException("Pack includes a protected runtime component.");removeIds.add(item.getString("projectId"));}
            LinkedHashMap<String,File> desired=new LinkedHashMap<>();File[] live=new File(instances.gameDirectory(id),"mods").listFiles();Set<String> excluded=new HashSet<>();for(int i=0;i<old.length();i++)if(removeIds.contains(old.getJSONObject(i).optString("projectId")))excluded.add(old.getJSONObject(i).optString("filename"));
            if(live!=null)for(File f:live)if(f.isFile()&&f.getName().endsWith(".jar")&&!excluded.contains(f.getName()))desired.put(f.getName(),f);
            if(enabling){if(questPolicy!=null)questPolicy.requireAllowed(p,chosen,source.isFile()?source:null);if(!source.isFile()||!RuntimeFiles.hash(source,chosen.getString("sha512"),deadline).equals(chosen.getString("sha512")))throw new IOException("Retained mod source needs repair; modified files preserved.");MobileModPolicy.inspectContent(source,chosenName,deadline);desired.put(chosenName,source);}
            int javaMajor=21;File pointer=new File(root,"runtime4010/current.json");if(pointer.isFile()){JSONObject r=RuntimeFiles.object(new File(ManagedRuntimePaths.generation(root,RuntimeFiles.object(pointer).getString("generation")),"installed.json"));javaMajor=r.getJSONObject("profile").getInt("javaMajor");}
            if(remove&&chosen.optBoolean("pack"))ModDependencyGraph.validate(desired.values(),p,javaMajor); else QuestConnectorPack.validate(desired.values(),p,javaMajor,null,new File(cache,"artifacts"),new File(instances.gameDirectory(id),QuestConnectorPack.configPath()),new JSONArray());
            try(InstanceTransaction transaction=new InstanceTransaction(root,"content",deadline)){
                if(chosen.optBoolean("manual")){String retained="content/mods/manual-"+RuntimeFiles.sha256(source,deadline)+".jar";transaction.put(retained,source,false,null);chosen.put("sourcePath",retained);if(!source.getName().endsWith(".jar"))transaction.remove(RuntimeFiles.relative(root,source),RuntimeFiles.sha256(source,deadline));}
                for(int i=0;i<old.length();i++){JSONObject m=old.getJSONObject(i);if(!removeIds.contains(m.optString("projectId"))){next.put(m);continue;}if(m.optBoolean("pack")){JSONObject packFiles=m.optJSONObject("packFiles");if(packFiles!=null){Iterator<String> names=packFiles.keys();while(names.hasNext()){String name=names.next();if(!name.startsWith("mods/"))transaction.remove("game/"+ModpackImport.path(name),packFiles.getString(name));}}continue;}
                    String name=InstanceModInventory.localFileName(m.getString("filename")),relative="mods/"+name;
                    if(remove||m.optBoolean("enabled"))transaction.remove("game/"+relative,previousHash(old,relative,root,deadline));
                    else{File retainedSource=RuntimeFiles.safe(root,m.optString("sourcePath",name));if(!retainedSource.isFile()){retainedSource=RuntimeFiles.safe(root,name+".disabled");}if(!retainedSource.isFile()||!RuntimeFiles.hash(retainedSource,m.getString("sha512"),deadline).equals(m.getString("sha512")))throw new IOException("Managed retainedSource needs repair; modified files preserved.");MobileModPolicy.inspectContent(retainedSource,name,deadline);transaction.put("game/"+relative,retainedSource,false,null);}
                    if(!remove){m.put("enabled",!m.optBoolean("enabled")).put("status",m.optBoolean("enabled")?"Installed · compatibility unverified":"Disabled");next.put(m);}else removed.put(new JSONObject(m.toString()).put("enabled",false).put("removed",true));
                }
                for(int i=0;i<history.length();i++)if(!removeIds.contains(history.getJSONObject(i).optString("projectId")))removed.put(history.getJSONObject(i));
                if(removed.length()>512)throw new IOException("Retained mod history is full; no files were changed.");
                p.put("mods",next).put("removedMods",removed);commit(original,p,transaction);
            }
        }
    }
}
