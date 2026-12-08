package net.spudzware.launcher.quest;
import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.runtime.*;
import org.json.JSONObject;
import java.io.*;
import java.util.concurrent.TimeUnit;

/** Use Vivecraft's in-game Wrist, Head and Hand HUD anchors. */
final class QuestHotbarLayout {
    static final String CLEAR="HEAD",WRIST="WRIST";
    private static final String HAND="HAND";
    private static final int REVISION=1;
    static String style(JSONObject i){JSONObject vr=i==null?null:i.optJSONObject("vr");return vr==null?WRIST:vr.optString("hotbarLayout",WRIST);}
    static String label(JSONObject i){String layout=style(i);return WRIST.equals(layout)?"On wrist":HAND.equals(layout)?"On hand":"In front of view";}
    static void applyDefault(NativeInstances instances,JSONObject i)throws Exception {
        JSONObject vr=i.optJSONObject("vr");if(vr==null||vr.optInt("hotbarLayoutRevision")!=REVISION)write(instances,i,null,null);
    }
    static JSONObject merge(JSONObject old,String layout)throws Exception {
        if(!known(layout))throw new IOException("Unknown hotbar position");
        return new JSONObject(old.toString()).put("vrHudLockMode",layout);
    }
    private static boolean known(String layout){return WRIST.equals(layout)||CLEAR.equals(layout)||HAND.equals(layout);}
    static void save(NativeInstances instances,JSONObject i,String layout)throws Exception {
        if(!known(layout))throw new IOException("Unknown hotbar position");
        write(instances,i,layout,null);
    }
    static void handedPreset(NativeInstances instances,JSONObject instance,boolean left)throws Exception {
        write(instances,instance,WRIST,new JSONObject().put("reverseHands",left));
    }

    static void comfort(NativeInstances instances,JSONObject instance,boolean seated,int snap,boolean vignette)throws Exception {
        if(snap!=0 && snap!=30 && snap!=45)throw new IOException("Unknown snap turn angle.");
        write(instances,instance,null,new JSONObject().put("seated",seated)
            .put("worldRotationIncrement",snap).put("useFOVReduction",vignette));
    }

    private static void write(NativeInstances instances,JSONObject i,String layout,JSONObject settings)throws Exception {
        String id=i.getString("id");
        try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(id))){
            JSONObject current=instances.get(id);File config=new File(instances.gameDirectory(id),"config/vivecraft-client-config.json");
            JSONObject vr=current.optJSONObject("vr");if(vr==null)vr=new JSONObject();
            JSONObject original=config.isFile()?RuntimeFiles.object(config):new JSONObject();
            if(layout==null && settings==null){
                if(vr.optInt("hotbarLayoutRevision")==REVISION)return;
                String actual=original.optString("vrHudLockMode");
                String previous=vr.optString("hotbarLayoutApplied");
                layout=known(actual)&&!actual.equals(previous)?actual:WRIST;
            }
            JSONObject replacement=layout==null?new JSONObject(original.toString()):merge(original,layout);
            if(settings!=null)for(java.util.Iterator<String> keys=settings.keys();keys.hasNext();){
                String key=keys.next();
                replacement.put(key,settings.get(key));
            }
            File stage=new File(instances.directory(id),"hotbar-layout.tmp.json");RuntimeFiles.write(stage,replacement);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);String before=config.isFile()?RuntimeFiles.sha256(config,deadline):null;
            try(InstanceTransaction tx=new InstanceTransaction(instances.directory(id),"content",deadline)){
                tx.put("game/config/vivecraft-client-config.json",stage,true,before);
                if(layout!=null)vr.put("hotbarLayout",layout).put("hotbarLayoutApplied",layout).put("hotbarLayoutRevision",REVISION);
                if(settings!=null && settings.has("seated")){
                    int snap=settings.getInt("worldRotationIncrement");
                    vr.put("seated",settings.getBoolean("seated")).put("turn",snap==0?"Smooth":"Snap")
                        .put("vignette",settings.getBoolean("useFOVReduction"));
                    if(snap!=0)vr.put("snap",snap);
                }
                current.put("vr",vr);
                instances.replace(id,current);tx.commit();i.put("vr",vr);
            }finally{java.nio.file.Files.deleteIfExists(stage.toPath());}
        }
    }
}
