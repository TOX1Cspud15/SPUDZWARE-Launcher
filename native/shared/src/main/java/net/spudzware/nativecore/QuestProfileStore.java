package net.spudzware.nativecore;

import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

/** Full validated recipes persist independently of the selected instance and network feed. */
public final class QuestProfileStore {
    private final AtomicFile file;private final NativeInstances instances;
    public QuestProfileStore(Context context,NativeInstances instances){this(context.getFilesDir(),instances);}
    public QuestProfileStore(File root,NativeInstances instances){file=new AtomicFile(new File(root,"quest-known-good-profiles.json"));this.instances=instances;}
    private JSONArray read()throws Exception{if(!file.getBaseFile().exists())return new JSONArray();byte[] data=file.readFully();if(data.length>1024*1024)throw new IOException("Quest fallback metadata exceeds limit.");return new JSONArray(new String(data,StandardCharsets.UTF_8));}
    public synchronized void remember(JSONObject profile)throws Exception{
        if(!QuestVRCompatibilityResolver.verified(profile))return;
        JSONArray saved=read(),next=new JSONArray();for(int i=0;i<saved.length();i++){JSONObject p=saved.getJSONObject(i);if(!p.optString("minecraftVersion").equals(profile.optString("minecraftVersion"))||!p.optString("loaderType").equals(profile.optString("loaderType")))next.put(p);}
        next.put(new JSONObject(profile.toString()));byte[] data=next.toString().getBytes(StandardCharsets.UTF_8);if(data.length>1024*1024||next.length()>100)throw new IOException("Quest fallback metadata exceeds limit.");
        FileOutputStream out=file.startWrite();try{out.write(data);file.finishWrite(out);}catch(Exception e){file.failWrite(out);throw e;}
    }
    private static boolean revoked(QuestVersionManifest m,JSONObject p){JSONObject c=m.profile(p.optString("minecraftVersion"),p.optString("loaderType"));return c!=null&&c.optString("status").equals("BROKEN");}
    public synchronized JSONObject latest(JSONArray official,QuestVersionManifest manifest)throws Exception{
        JSONObject best=QuestVRCompatibilityResolver.latest(official,manifest,null);JSONArray saved,all;
        try{saved=read();}catch(Exception unavailable){saved=new JSONArray();}
        try{all=instances.read();}catch(Exception unavailable){all=new JSONArray();}
        for(int i=0;i<all.length();i++){JSONObject p=all.getJSONObject(i).optJSONObject("knownGoodStack");if(p!=null)saved.put(p);}
        for(int i=0;i<saved.length();i++){JSONObject p=saved.optJSONObject(i);if(QuestVRCompatibilityResolver.verified(p)&&!revoked(manifest,p)&&(best==null||QuestVRCompatibilityResolver.compare(p,best,official)>0))best=p;}
        return best==null?null:new JSONObject(best.toString());
    }
    public synchronized JSONObject profile(String minecraft,String loader,QuestVersionManifest manifest)throws Exception{
        JSONObject bundled=manifest.profile(minecraft,loader);if(QuestVRCompatibilityResolver.verified(bundled)||bundled!=null&&bundled.optString("status").equals("BROKEN"))return bundled;
        JSONArray saved=read(),all=instances.read();for(int i=0;i<all.length();i++){JSONObject p=all.getJSONObject(i).optJSONObject("knownGoodStack");if(p!=null)saved.put(p);}
        for(int i=0;i<saved.length();i++){JSONObject p=saved.optJSONObject(i);if(p!=null&&minecraft.equals(p.optString("minecraftVersion"))&&loader.equals(p.optString("loaderType"))&&QuestVRCompatibilityResolver.verified(p))return new JSONObject(p.toString());}return bundled;
    }
    public synchronized QuestVersionManifest overlay(QuestVersionManifest manifest,net.spudzware.nativecore.runtime.RuntimeManifest runtime)throws Exception{
        java.util.LinkedHashMap<String,JSONObject> combined=new java.util.LinkedHashMap<>();JSONArray bundled=manifest.profiles();for(int i=0;i<bundled.length();i++){JSONObject p=bundled.getJSONObject(i);combined.put(p.getString("minecraftVersion")+"/"+p.getString("loaderType"),p);}
        JSONArray saved=read(),all=instances.read();for(int i=0;i<all.length();i++){JSONObject p=all.getJSONObject(i).optJSONObject("knownGoodStack");if(p!=null)saved.put(p);}for(int i=0;i<saved.length();i++){JSONObject p=saved.optJSONObject(i);if(!QuestVRCompatibilityResolver.verified(p))continue;JSONObject policy=manifest.profile(p.optString("minecraftVersion"),p.optString("loaderType"));if(policy!=null&&policy.optString("status").equals("BROKEN"))continue;try{net.spudzware.nativecore.runtime.QuestRuntimeContract.validate(p,runtime,null);combined.put(p.getString("minecraftVersion")+"/"+p.getString("loaderType"),p);}catch(Exception changedAdapter){/* Retained evidence never certifies a different native generation. */}}
        return new QuestVersionManifest(new JSONObject().put("schemaVersion",2).put("revision",manifest.revision).put("profiles",new JSONArray(combined.values())));
    }
}
