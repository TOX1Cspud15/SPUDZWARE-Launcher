package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.*;
import org.json.*;
import java.io.*;
import java.util.*;

/** Files are authoritative. Nested libraries are facts about their owning JAR, never removable mods. */
public final class InstanceModInventory {
    private InstanceModInventory() {}
    public static String localFileName(String name)throws IOException {
        if(name==null||name.isEmpty()||name.length()>200||name.equals(".")||name.equals("..")||name.indexOf('/')>=0||name.indexOf('\\')>=0)throw new IOException("Unsafe local mod filename.");
        for(int i=0;i<name.length();i++)if(Character.isISOControl(name.charAt(i)))throw new IOException("Unsafe local mod filename.");return name;
    }
    public static JSONArray scan(NativeInstances instances,JSONObject instance)throws Exception {
        return scan(instances,instance,null);
    }
    public static JSONArray scan(NativeInstances instances,JSONObject instance,QuestModCompatibility policy)throws Exception {
        String id=instance.getString("id");File root=instances.directory(id),mods=new File(instances.gameDirectory(id),"mods");
        Map<String,JSONObject> records=new TreeMap<>();JSONArray stored=instance.optJSONArray("mods");
        if(stored!=null)for(int i=0;i<stored.length();i++){JSONObject row=stored.getJSONObject(i);if(!row.optBoolean("pack"))records.put(row.getString("filename"),new JSONObject(row.toString()));}
        Set<String> required=required(root),optional=optionalRuntimeFiles(root);JSONObject health=runtimeHealth(root,instance);File[] files=mods.listFiles();if(files!=null){if(files.length>2048)throw new IOException("Too many mod files; inventory limit is 2048.");Arrays.sort(files,Comparator.comparing(File::getName));
            for(File f:files)if(f.isFile()&&(f.getName().endsWith(".jar")||f.getName().endsWith(".jar.disabled"))){
                String name=f.getName().replaceFirst("\\.disabled$","");JSONObject row=records.get(name);
                if(row==null){row=new JSONObject().put("projectId","manual:"+name).put("name",name).put("filename",name).put("version","UNKNOWN").put("manual",true).put("sourcePath","game/mods/"+f.getName());records.put(name,row);}
                if(!f.getName().endsWith(".jar")&&row.optString("actualPath").endsWith(".jar"))continue;
                if(optional.contains(name))row.put("autoPerformance",true);row.put("enabled",f.getName().endsWith(".jar")).put("actualPath","game/mods/"+f.getName());
            }
        }
        JSONArray result=new JSONArray();
        for(Map.Entry<String,JSONObject> e:records.entrySet()){
            JSONObject row=e.getValue();String name=e.getKey();boolean active=row.optBoolean("enabled");
            File f=RuntimeFiles.safe(root,row.optString("actualPath",active?"game/mods/"+name:row.optString("sourcePath","content/mods/"+name)));
            boolean protectedMod=required.contains(name);row.put("protected",protectedMod).put("provenance",protectedMod?"Bundled runtime":row.optBoolean("autoPerformance")?"Auto-performance · legacy recipe":row.optBoolean("manual")?"Manual import":row.has("fromPack")?"Modpack":row.optString("provider").equalsIgnoreCase("CurseForge")?"CurseForge (imported)":"Modrinth")
                .put("minecraftVersion",instance.getString("minecraftVersion")).put("loader",instance.optString("loader")).put("present",f.isFile()).put("compatibility","UNKNOWN · Quest gameplay unverified");
            JSONArray nested=new JSONArray();
            if(f.isFile())try{JSONArray facts=ModDependencyGraph.describe(Collections.singletonList(f),instance.optString("loader"));
                if(facts.length()==0)row.put("metadataError","No readable mod manifest; compatibility unknown.");
                for(int i=0;i<facts.length();i++){JSONObject fact=facts.getJSONObject(i);if(fact.optBoolean("nested")){nested.put(new JSONObject().put("id",fact.getString("id")).put("version",fact.optString("version")).put("providedBy",name));continue;}
                    row.put("declaredLoader",fact.optString("_format"));String declared=fact.optString("_format"),selected=instance.optString("loader");if(!protectedMod&&!declared.isEmpty()&&!declared.equals(selected)&&!(selected.equals("quilt")&&declared.equals("fabric")))row.put("compatibility","INCOMPATIBLE · declared loader "+declared);JSONObject deps=fact.optJSONObject("depends");if(!protectedMod&&deps!=null&&deps.has("minecraft")){row.put("minecraftConstraint",deps.get("minecraft"));if(!ModDependencyGraph.compatible(instance.getString("minecraftVersion"),deps.get("minecraft")))row.put("compatibility","INCOMPATIBLE · Minecraft requirement "+deps.get("minecraft"));}
                    row.put("modId",fact.getString("id")).put("name",fact.optString("name",fact.optString("displayName",row.optString("name")))).put("version",fact.optString("version","UNKNOWN")).put("dependencies",fact.optJSONObject("depends")==null?new JSONObject():fact.getJSONObject("depends"));
                }
            }catch(Exception error){row.put("metadataError",error.getMessage()).put("compatibility","UNKNOWN · manifest could not be read");}
            row.put("bundledLibraries",nested).put("installed",active&&f.isFile()&&f.getParentFile().getCanonicalFile().equals(mods.getCanonicalFile()));
            if(protectedMod){row.put("configurationState",active?"ENABLED":"DISABLED").put("installationState",f.isFile()?"PRESENT · file inspected":"MISSING").put("gameplayState","UNVERIFIED");if(row.optString("modId").equals("vivecraft")){row.put("name","Vivecraft (Quest port · VR unverified)").put("attribution","Vivecraft / QuestCraftPlusPlus · LGPL-3.0");for(Iterator<String> keys=health.keys();keys.hasNext();){String key=keys.next();row.put(key,health.get(key));}}}
            if(policy!=null)policy.annotate(instance,row,f);
            result.put(row);
        }
        JSONArray removed=instance.optJSONArray("removedMods");if(removed!=null)for(int i=0;i<removed.length();i++){
            JSONObject row=new JSONObject(removed.getJSONObject(i).toString());
            if(records.containsKey(row.optString("filename")))continue; // The live file wins over a stale tombstone.
            File retained=RuntimeFiles.safe(root,row.optString("sourcePath","content/mods/"+localFileName(row.getString("filename"))));
            row.put("removed",true).put("enabled",false).put("installed",false).put("present",retained.isFile()).put("minecraftVersion",instance.optString("minecraftVersion")).put("loader",instance.optString("loader"))
                .put("provenance",row.optBoolean("autoPerformance")?"Auto-performance · retained":row.optBoolean("manual")?"Manual import · retained":row.has("fromPack")?"Modpack · retained":row.optString("provider").equalsIgnoreCase("CurseForge")?"CurseForge (imported) · retained":"Modrinth · retained");
            if(policy!=null)policy.annotate(instance,row,retained);result.put(row);
        }
        return result;
    }
    public static String stateLabel(JSONObject row){
        if(row.optBoolean("removed"))return row.optBoolean("blocked")?"REMOVED · RESTORE BLOCKED":"REMOVED · HISTORY";
        if(row.optBoolean("quarantined"))return "QUARANTINED · INCOMPATIBLE";
        if(!row.optBoolean("present",true))return "MISSING";
        return row.optBoolean("enabled")?(row.optBoolean("protected")?"REQUIRED · FILE ENABLED":"ACTIVE · ENABLED"):"DISABLED";
    }
    public static String summary(JSONArray rows){
        int active=0,disabled=0,history=0,missing=0,required=0;
        for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row==null)continue;if(row.optBoolean("removed")){history++;continue;}if(row.optBoolean("protected"))required++;if(!row.optBoolean("present",true))missing++;else if(row.optBoolean("enabled"))active++;else disabled++;}
        return active+" active · "+disabled+" disabled · "+history+" history · "+missing+" missing · "+required+" required";
    }
    private static JSONObject runtimeHealth(File root,JSONObject instance)throws Exception {
        JSONObject out=new JSONObject().put("runtimeLoaded","NOT OBSERVED").put("runtimeInitialized","NOT VERIFIED").put("runtimeVrReady","NOT VERIFIED").put("runtimeState","No matching launch evidence for this receipt");
        try {
            String generation=RuntimeFiles.object(new File(root,"runtime4010/current.json")).getString("generation"),id=RuntimeFiles.object(new File(root,"launches/current.json")).getString("sessionId");
            if(!id.matches("[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}"))return out;
            File session=RuntimeFiles.safe(root,"launches/"+id);JSONObject info=RuntimeFiles.object(new File(session,"instance.json"));
            if(!instance.getString("id").equals(info.optString("instanceId"))||!instance.optString("minecraftVersion").equals(info.optString("minecraftVersion"))||!instance.optString("loader").equals(info.optString("loader"))||!instance.optString("loaderVersion").equals(info.optString("loaderVersion"))||!generation.equals(info.optString("receiptGeneration")))return out.put("runtimeState","HISTORICAL · latest attempt belongs to another receipt/selection");
            JSONObject state=RuntimeFiles.object(new File(session,"runtime.json")),facets=state.optJSONObject("facets");if(facets==null)return out;
            out.put("runtimeState","Last matching attempt: "+state.optString("state","UNKNOWN")+" / "+state.optString("classification","not terminal"));
            if(facets.has("Vivecraft"))out.put("runtimeLoaded","Vivecraft initialization output observed").put("runtimeInitialized","START OBSERVED · completion unverified");
            if(facets.optString("GameOpenXRInstance").equals("CREATED"))out.put("runtimeInitialized","OpenXR instance created; gameplay unverified");
            if(state.optBoolean("gameFramesObserved"))out.put("runtimeVrReady","XR FRAMES OBSERVED · headset visibility unverified");
        }catch(IOException|JSONException missing){/* Missing history is unknown, never an ENABLED=>VR-ready inference. */}
        return out;
    }
    public static Set<String> required(File root)throws Exception {
        Set<String> names=new HashSet<>();File pointer=new File(root,"runtime4010/current.json");if(!pointer.isFile())return names;
        String generation=RuntimeFiles.object(pointer).getString("generation");File dir=ManagedRuntimePaths.generation(root,generation);JSONObject receipt=RuntimeFiles.object(new File(dir,"installed.json"));
        JSONObject vr=receipt.optJSONObject("questVrRuntime");if(vr!=null){String name=vr.optString("vivecraftInstalledFile");if(!name.isEmpty())names.add(name);JSONArray required=vr.optJSONArray("requiredMods");if(required!=null)for(int i=0;i<required.length();i++)names.add(required.getJSONObject(i).getString("filename"));}
        JSONObject managed=RuntimeFiles.object(new File(dir,"managed-mods.json"));Set<String> users=new HashSet<>();JSONArray user=receipt.optJSONArray("userModFiles");if(user!=null)for(int i=0;i<user.length();i++)users.add(user.getString(i));
        Set<String> optional=optionalRuntimeFiles(receipt);for(Iterator<String> i=managed.keys();i.hasNext();){String name=i.next();if(!users.contains(name)&&!optional.contains(name))names.add(name);}return names;
    }
    private static Set<String> optionalRuntimeFiles(File root)throws Exception {
        File pointer=new File(root,"runtime4010/current.json");if(!pointer.isFile())return new HashSet<>();String generation=RuntimeFiles.object(pointer).getString("generation");return optionalRuntimeFiles(RuntimeFiles.object(new File(ManagedRuntimePaths.generation(root,generation),"installed.json")));
    }
    public static Set<String> optionalRuntimeFiles(JSONObject receipt)throws Exception {
        Set<String> names=new HashSet<>();JSONObject recipe=receipt.optJSONObject("questRecipe"),vr=receipt.optJSONObject("questVrRuntime");
        JSONArray[] groups={recipe==null?null:recipe.optJSONArray("recommendedMods"),vr==null?null:vr.optJSONArray("optionalMods")};
        for(JSONArray rows:groups)if(rows!=null)for(int i=0;i<rows.length();i++)names.add(localFileName(rows.getJSONObject(i).getString("filename")));return names;
    }
    public static JSONArray filter(JSONArray rows,String query,boolean usersOnly,boolean enabledOnly)throws Exception {
        List<JSONObject> found=new ArrayList<>();String text=query.toLowerCase(Locale.ROOT);
        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(usersOnly&&row.optBoolean("protected")||enabledOnly&&!row.optBoolean("enabled"))continue;if((row.optString("name")+" "+row.optString("filename")+" "+row.optString("modId")).toLowerCase(Locale.ROOT).contains(text))found.add(row);}
        found.sort(Comparator.comparing(r->r.optString("name").toLowerCase(Locale.ROOT)));JSONArray out=new JSONArray();for(JSONObject row:found)out.put(row);return out;
    }
}
