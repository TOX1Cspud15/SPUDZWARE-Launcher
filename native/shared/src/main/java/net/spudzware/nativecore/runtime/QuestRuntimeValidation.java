package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.*;
import org.json.*;
import java.io.*;
import java.util.concurrent.TimeUnit;

/** A generic mirror swap cannot certify VR. Promotion requires real XR evidence plus user acceptance. */
public final class QuestRuntimeValidation {
    private QuestRuntimeValidation() {}
    public static boolean ready(JSONObject run){return run!=null&&(run.optInt("openxrFlags")&31)==31&&run.optInt("stereoFrames")>=30&&run.optBoolean("firstFrame")&&!run.optBoolean("signal")&&run.optInt("exitCode",0)==0;}
    public static JSONObject confirm(android.content.Context context,NativeInstances instances,SpudzwareMinecraftRuntime runtime,JSONObject instance)throws Exception {
        runtime.verifyLocal(instance,null);JSONObject receipt=runtime.installed(instance);if(receipt==null)throw new IOException("Verify the installed runtime first.");
        File file=new File(runtime.runtimeDirectory(instance),"last-run.json");JSONObject run=RuntimeFiles.object(file);
        if(!ready(run))throw new IOException("No successful standalone stereo/controller run has been recorded for this runtime.");
        JSONObject recipe=receipt.optJSONObject("questRecipe");if(recipe==null)recipe=QuestVersionManifest.current(context).profile(instance.getString("minecraftVersion"),instance.getString("loader"));
        recipe=new JSONObject(recipe.toString());QuestRuntimeContract.validate(recipe,RuntimeManifest.load(context),RuntimeFiles.object(new File(receipt.getString("metadataPath"))));
        recipe.put("status","VERIFIED").put("complete",true).put("validation",new JSONObject().put("headsetPassed",true).put("userConfirmed",true).put("evidence","local-openxr-run-sha256:"+RuntimeFiles.sha256(file,System.nanoTime()+TimeUnit.SECONDS.toNanos(15))).put("stereoFrames",run.getInt("stereoFrames")).put("openxrFlags",run.getInt("openxrFlags")).put("confirmedAt",System.currentTimeMillis()));
        JSONObject saved=instances.get(instance.getString("id"));saved.put("questStack",recipe).put("knownGoodStack",recipe);instances.replace(saved.getString("id"),saved);new QuestProfileStore(context,instances).remember(recipe);return recipe;
    }
}
