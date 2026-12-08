package net.spudzware.nativecore;
import android.content.Context;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** App-private instance metadata; worlds are never replaced or deleted here. */
public final class NativeInstances {
    private final AtomicFile file,selection;private final File content;private boolean recoveringDeletion;
    public NativeInstances(Context context){this(context.getFilesDir());}
    public NativeInstances(File root){file=new AtomicFile(new File(root,"native-instances.json"));selection=new AtomicFile(new File(root,"native-selection.json"));content=new File(root,"native-content");}
    public synchronized JSONArray read() throws Exception {
        if(!recoveringDeletion){recoveringDeletion=true;try{net.spudzware.nativecore.runtime.InstanceDeletion.recover(this,content.getParentFile());}finally{recoveringDeletion=false;}}
        if(!file.getBaseFile().exists())return new JSONArray();byte[] data=file.readFully();
        if(data.length>8*1024*1024)throw new IOException("Instance metadata exceeds limit.");
        return new JSONArray(new String(data,StandardCharsets.UTF_8));
    }
    public static JSONObject create(String name,String version,int ramMb) throws Exception {
        if(name==null||name.trim().isEmpty()||name.length()>64||ramMb<256||ramMb>4096)throw new IllegalArgumentException("Invalid instance settings.");try{ContentPolicy.minecraftId(version);}catch(IOException e){throw new IllegalArgumentException("Invalid instance version.",e);}
        return new JSONObject().put("id",UUID.randomUUID().toString()).put("name",name.trim()).put("minecraftVersion",version)
            .put("loader","vanilla").put("loaderVersion","").put("platform","android").put("runtimeProfile",new JSONObject().put("complete",false).put("status","NOT_INSTALLED")).put("renderer",new JSONObject().put("name","MobileGlues").put("version","2.0.0")).put("installState","NOT_INSTALLED").put("validationState",new JSONObject().put("filesVerified",false).put("gameLaunchVerified",false).put("physicalDeviceVerified",false)).put("javaRuntime",JSONObject.NULL).put("mods",new JSONArray())
            .put("ramMb",ramMb).put("performanceProfile","Automatic").put("vr",new JSONObject().put("enabled",false))
            .put("platformCompatibility",new JSONObject().put("windows","Resolve desktop requirements").put("android","Resolve selected Java/native/renderer generation").put("quest","Resolve matching standalone OpenXR VR profile"));
    }
    /** Installed mods plus pack-managed shaders/resources for the content gallery. Runtime mods stay separate. */
    public static JSONArray content(JSONObject instance){JSONArray all=new JSONArray();if(instance==null)return all;for(String key:new String[]{"mods","contentItems"}){JSONArray rows=instance.optJSONArray(key);if(rows!=null)for(int n=0;n<rows.length();n++)all.put(rows.optJSONObject(n));}return all;}
    public synchronized JSONObject get(String id)throws Exception{UUID.fromString(id);JSONArray all=read();for(int i=0;i<all.length();i++)if(id.equals(all.getJSONObject(i).getString("id")))return all.getJSONObject(i);throw new IOException("Selected instance no longer exists.");}
    /** One persistent selection shared by Home, version changes and content reviews. Migrates old UI preferences once. */
    public synchronized JSONObject selected(String legacy)throws Exception{
        JSONArray all=read();if(all.length()==0)return null;String id=legacy;
        if(selection.getBaseFile().exists()){byte[] data=selection.readFully();if(data.length>256)throw new IOException("Invalid selection metadata.");id=new JSONObject(new String(data,StandardCharsets.UTF_8)).getString("id");}
        for(int i=0;i<all.length();i++)if(all.getJSONObject(i).getString("id").equals(id)){if(!selection.getBaseFile().exists())select(id);return all.getJSONObject(i);}
        JSONObject first=all.getJSONObject(0);select(first.getString("id"));return first;
    }
    public synchronized void select(String id)throws Exception{get(id);byte[] data=new JSONObject().put("id",id).toString().getBytes(StandardCharsets.UTF_8);FileOutputStream stream=selection.startWrite();try{stream.write(data);selection.finishWrite(stream);}catch(Exception e){selection.failWrite(stream);throw e;}}
    /** Game, config, worlds, screenshots and runtime settings remain beneath the immutable UUID. */
    public File directory(String id)throws Exception{UUID.fromString(id);File dir=new File(content,id);if(!dir.getCanonicalFile().getParentFile().equals(content.getCanonicalFile()))throw new IOException("Unsafe instance directory.");return dir;}
    public File gameDirectory(String id)throws Exception{File game=new File(directory(id),"game");if(!game.getCanonicalFile().getParentFile().equals(directory(id).getCanonicalFile()))throw new IOException("Unsafe game directory.");return game;}
    public synchronized void add(JSONObject instance) throws Exception {
        UUID.fromString(instance.getString("id"));JSONArray all=read();if(all.length()>=100)throw new IOException("Instance limit reached.");all.put(instance);
        FileOutputStream stream=file.startWrite();try{stream.write(all.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(stream);}catch(Exception error){file.failWrite(stream);throw error;}
    }
    public synchronized void replace(String id,JSONObject instance) throws Exception {
        UUID.fromString(id);if(!id.equals(instance.getString("id")))throw new IOException("Instance identity changed.");
        JSONArray all=read();boolean found=false;for(int i=0;i<all.length();i++)if(id.equals(all.getJSONObject(i).getString("id"))){all.put(i,instance);found=true;break;}
        if(!found)throw new IOException("Selected instance no longer exists.");
        byte[] data=all.toString().getBytes(StandardCharsets.UTF_8);if(data.length>8*1024*1024)throw new IOException("Instance metadata exceeds limit.");
        FileOutputStream stream=file.startWrite();try{stream.write(data);file.finishWrite(stream);}catch(Exception error){file.failWrite(stream);throw error;}
    }
    public synchronized void remove(String id)throws Exception {UUID.fromString(id);JSONArray all=read(),next=new JSONArray();for(int i=0;i<all.length();i++)if(!id.equals(all.getJSONObject(i).getString("id")))next.put(all.getJSONObject(i));FileOutputStream stream=file.startWrite();try{stream.write(next.toString().getBytes(StandardCharsets.UTF_8));file.finishWrite(stream);}catch(Exception error){file.failWrite(stream);throw error;}if(next.length()>0){String selectedId="";try{if(selection.getBaseFile().exists())selectedId=new JSONObject(new String(selection.readFully(),StandardCharsets.UTF_8)).optString("id");}catch(Exception ignored){}boolean retained=false;for(int i=0;i<next.length();i++)retained|=next.getJSONObject(i).getString("id").equals(selectedId);if(!retained)select(next.getJSONObject(0).getString("id"));}else selection.delete();}

}
