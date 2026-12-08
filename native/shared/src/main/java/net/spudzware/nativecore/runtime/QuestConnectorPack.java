package net.spudzware.nativecore.runtime;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Exact Zombie Invade 100 Days 2.3 composition checked against Quest's pinned Forge bridge. */
final class QuestConnectorPack {
    private static final String ARCHIVE = "08009b835fb731fde69cded2df4e6d75f270e8814315c4fb4471518b64940751c297b7d0180cb9c5d91cf6aaf6f6fbeafdcf0b9dd2bf56b7405b02c66d744f0c";
    private static final String CONNECTOR = "Connector-1.0.0-beta.49+1.20.1.jar";
    private static final String API = "fabric-api-0.92.6+1.11.15+1.20.1.jar";
    private static final String CONNECTOR_HASH = "c6f029b95bbb868a37eb3fe1dc71d696e7016584b10cadec36357b03c710f0f715d57c0bba5c467c0679bc32e6e5d8e366cf4edbb7d7b3edcf47f7794191e626";
    private static final String API_HASH = "da1e59fa754edb24d8a3b6023ef648d6431a8297a9e873d18bfe866aca9384f491af1b438c2c4b75dbf9bd4b9a11daf717a8d1469e9efaed145e5c53f9cbcf37";
    private static final String[][] REPLACED = {
        {"Connector-1.0.0-beta.47+1.20.1.jar","0bccd4f226ee05d8444e92670642de2a28355cf4196fa09593791f613de719cb",CONNECTOR},
        {"fabric-api-0.92.6+1.11.14+1.20.1.jar","9b140af437581d32e5ee17d20f8fe882000e6a34cba85c152ae5bccc9570cc03",API}
    };
    private static final String[][] TRANSLATED = {
        {"advancementinfo-1.20-fabric0.83.0-1.4.jar","cb394550be72cfa2ac1e96031253d8cf3a11a81d5463af2c8ace3bcc5cb5d8d9"},
        {"armorchroma-1.2.6.jar","37b72bbe309f5e0bc9b9050de916eb1d294c30503e43a83a27b258792c705d90"},
        {"better-selection-1.2.jar","a22cd6e0a7540ec24b1ed227e3c4b9eb95c815fde321181dbb314642f0075c6c"},
        {"chatanimation-1.0.5.jar","9d63477c783c41501109d9fe278ee8d3157ca7117346386933f46947089d0c31"},
        {"chattools-1.20.1-v2.3.11.jar","5783f459d6fce4941587a4cfa12a0fe0c90ef194fffb77362c443080a215cb18"},
        {"chunksfadein-1.0.7-1.20.1.jar","beab42628d6c23db0fd54ec94cc2d88e9184b3c85fcbf768a61c111cabab5dab"},
        {"I18nUpdateMod-3.7.0-all.jar","66fc7f6debca5bfe6d7c6aa392f6e23a712dc018ae71cbb6e0b214ff6a28142d"},
        {"movesubtitles-1.1.jar","b70a693518e981f74bfbbbe40c7d14d54a745098d78213c9cbaef8552631b0e8"},
        {"numismatic-overhaul-0.2.18+1.20.jar","0d02c5df1a1b71fcdbb60ff8798a8c26279adf8e8587921d0e621dd8c6566340"},
        {"owo-lib-0.11.2+1.20.jar","1c249c30d3e50bba5cb35e0c3acebf4bd5f969bd33402de2f3a6a619fd688d12"},
        {"smoothscroll-2.1.3.1+1.20.1.jar","2d98e1749d7778d651cfc0bb956a74a9b9b1f871f5d2569c48023092c4bd5d8c"}
    };
    private static final String CONFIG = "config/connector.json";
    private static final String CONFIG_HASH = "060e296a5fddce603e50034e3cdb6059c3a0e122d0aae3d85a0523341c82ea22";

    private QuestConnectorPack() {}

    static boolean matches(JSONObject instance,JSONObject plan) {
        if(!"1.20.1".equals(instance.optString("minecraftVersion"))||!"forge".equals(instance.optString("loader"))
            ||!"47.4.10".equals(instance.optString("loaderVersion"))||!"l9m9tuPN".equals(instance.optString("modpackProjectId")))return false;
        if(plan!=null&&(!plan.optBoolean("pack")||!plan.optBoolean("quest")||!plan.optBoolean("enableVr")))return false;
        JSONObject stack=instance.optJSONObject("questStack");
        JSONObject bridge=stack==null?null:stack.optJSONObject("compatibilityRuntime");
        if(bridge==null||!"SINYTRA_CONNECTOR".equals(bridge.optString("type"))||!"0.19.3".equals(bridge.optString("fabricLoaderVersion"))
            ||!hasPin(stack.optJSONArray("requiredMods"),CONNECTOR,CONNECTOR_HASH)||!hasPin(stack.optJSONArray("requiredMods"),API,API_HASH))return false;
        JSONArray content=plan==null?instance.optJSONArray("mods"):plan.optJSONArray("files");
        if(content!=null)for(int i=0;i<content.length();i++){
            JSONObject row=content.optJSONObject(i);
            if(row!=null&&row.optBoolean("pack")&&"l9m9tuPN".equals(row.optString("projectId"))
                &&"M8j2mfGj".equals(row.optString("versionId"))&&ARCHIVE.equals(row.optString("sha512")))return true;
        }
        return false;
    }

    private static boolean hasPin(JSONArray artifacts,String name,String hash) {
        if(artifacts==null)return false;
        for(int i=0;i<artifacts.length();i++){
            JSONObject row=artifacts.optJSONObject(i);
            if(row!=null&&name.equals(row.optString("filename"))&&hash.equals(row.optString("checksum")))return true;
        }
        return false;
    }

    static void replacements(Map<String,File> files,Map<String,String> reasons,long deadline)throws Exception {
        for(String[] replacement:REPLACED){
            String name=replacement[0];
            File file=files.get(name);
            if(file==null)continue;
            if(!replacement[1].equals(RuntimeFiles.sha256(file,deadline)))
                throw new IOException("The pack's "+name+" has changed. Review the replacement again.");
            reasons.put(name,"Quest supplies "+replacement[2]+". Skip the older pack copy.");
        }
    }

    static void validate(Collection<File> mods,JSONObject instance,int javaMajor,JSONObject plan,File artifacts,
                         File config,JSONArray runtimeTranslations)throws Exception {
        if(!matches(instance,plan)){
            ModDependencyGraph.validate(mods,instance,javaMajor,runtimeTranslations);
            return;
        }
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
        if(config==null||!config.isFile()||!CONFIG_HASH.equals(RuntimeFiles.sha256(config,deadline)))
            throw new IOException("Zombie Invade's reviewed Connector config is missing or changed.");
        Map<String,File> names=new LinkedHashMap<>();
        for(File file:mods)names.put(file.getName(),file);
        for(String[] entry:REPLACED)if(names.containsKey(entry[0]))
            throw new ModDependencyGraph.Conflict("Quest supplies "+entry[2]+". Skip "+entry[0]+" in the pack review.",entry[0]);
        List<File> complete=new ArrayList<>(mods);
        addBridge(complete,names,artifacts,CONNECTOR,CONNECTOR_HASH,deadline);
        addBridge(complete,names,artifacts,API,API_HASH,deadline);
        JSONArray translated=new JSONArray(runtimeTranslations.toString());
        for(String[] entry:TRANSLATED)translated.put(new JSONObject().put("filename",entry[0]).put("sha256",entry[1]));
        Map<String,String> aliases=new LinkedHashMap<>();
        aliases.put("cloth_config","cloth-config2");
        aliases.put("playeranimator","player-animator");
        JSONObject context=new JSONObject(instance.toString()).put("fabricCompatibilityVersion","0.19.3");
        ModDependencyGraph.validate(complete,context,javaMajor,translated,aliases);
    }

    private static void addBridge(List<File> complete,Map<String,File> names,File artifacts,String name,String hash,long deadline)throws Exception {
        File file=names.get(name);
        boolean installed=file!=null;
        if(!installed&&artifacts!=null)file=RuntimeFiles.safe(artifacts,hash);
        if(file==null||!file.isFile()||!hash.equals(RuntimeFiles.digest(file,"SHA-512",deadline)))
            throw new IOException("The verified Quest bridge component needs setup: "+name);
        if(!installed)complete.add(file);
    }

    static String configPath(){return CONFIG;}
}
