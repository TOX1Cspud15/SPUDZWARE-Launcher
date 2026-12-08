package net.spudzware.launcher.quest;

import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.runtime.*;
import org.json.JSONObject;
import java.io.File;
import java.io.IOException;
import java.util.concurrent.TimeUnit;

/** Default to Vivecraft's first-person held-item models. */
public final class QuestItemGrip {
    public static final String UPRIGHT="UPRIGHT", ORIGINAL="VIVECRAFT";
    private static final int REVISION=1;
    private QuestItemGrip() {}
    public static String style(JSONObject instance) {
        JSONObject vr=instance==null?null:instance.optJSONObject("vr");
        return vr==null?ORIGINAL:vr.optString("itemGrip",ORIGINAL);
    }
    public static String label(JSONObject instance) { return ORIGINAL.equals(style(instance))?"Hand-held":"Third-person models"; }
    public static JSONObject merge(JSONObject existing,String style)throws Exception {
        if(!UPRIGHT.equals(style)&&!ORIGINAL.equals(style))throw new IOException("Unknown held-item grip");
        JSONObject result=new JSONObject(existing.toString());
        // Vivecraft stores these option values as strings. Bow drawing keeps its own pose path.
        result.put("thirdPersonItems",Boolean.toString(UPRIGHT.equals(style)));
        return result;
    }
    public static boolean pending(JSONObject instance) {
        JSONObject vr=instance.optJSONObject("vr");
        return vr==null||vr.optInt("itemGripRevision")!=REVISION;
    }
    /** One-time migration only. Later in-game option changes survive subsequent launches. */
    public static void applyDefault(NativeInstances instances,JSONObject instance)throws Exception {
        QuestHotbarLayout.applyDefault(instances,instance);
        if(pending(instance))write(instances,instance,null);
    }
    public static void save(NativeInstances instances,JSONObject instance,String style)throws Exception {
        if(!UPRIGHT.equals(style)&&!ORIGINAL.equals(style))throw new IOException("Unknown held-item grip");
        write(instances,instance,style);
    }
    private static void write(NativeInstances instances,JSONObject instance,String style)throws Exception {
        String id=instance.getString("id");
        try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(id))) {
            JSONObject current=instances.get(id);
            File game=instances.gameDirectory(id),config=new File(game,"config/vivecraft-client-config.json");
            JSONObject original=config.isFile()?RuntimeFiles.object(config):new JSONObject();
            JSONObject vr=current.optJSONObject("vr");if(vr==null)vr=new JSONObject();
            if(style==null){
                if(vr.optInt("itemGripRevision")==REVISION)return;
                String previous=vr.optString("itemGripApplied");
                boolean changedInGame=ORIGINAL.equals(previous)&&original.optBoolean("thirdPersonItems");
                style=changedInGame?UPRIGHT:ORIGINAL;
            }
            JSONObject replacement=merge(original,style);
            File stage=new File(instances.directory(id),"item-grip.tmp.json");
            RuntimeFiles.write(stage,replacement);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
            String before=config.isFile()?RuntimeFiles.sha256(config,deadline):null;
            try(InstanceTransaction transaction=new InstanceTransaction(instances.directory(id),"content",deadline)) {
                transaction.put("game/config/vivecraft-client-config.json",stage,true,before);
                vr.put("itemGrip",style).put("itemGripApplied",style).put("itemGripRevision",REVISION);current.put("vr",vr);
                instances.replace(id,current);transaction.commit();instance.put("vr",vr);
            } finally { java.nio.file.Files.deleteIfExists(stage.toPath()); }
        }
    }
}
