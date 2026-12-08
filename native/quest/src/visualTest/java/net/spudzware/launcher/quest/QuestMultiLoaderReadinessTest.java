package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.QuestHostLoaderContract;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.util.*;
import static org.junit.Assert.*;

/** Reproduce the same-Minecraft/different-loader host gate with the actual reviewed Quilt recipe. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestMultiLoaderReadinessTest {
    @Test public void newBundledLoaderRecipesFitTheBoundedManifestAndPassAdmissionContracts()throws Exception {
        QuestVersionManifest manifest=QuestVersionManifest.load(RuntimeEnvironment.getApplication());JSONArray profiles=manifest.profiles();int quilt=0,neo=0,forge=0;
        for(int i=0;i<profiles.length();i++){
            JSONObject p=profiles.getJSONObject(i);String type=p.getString("loaderType");
            if(type.equals("quilt")||p.optString("vivecraftVariant").equals("NEOFORGE_NATIVE_OPENXR")||p.optString("vivecraftVariant").equals("FORGE_NATIVE_OPENXR")){
                QuestHostLoaderContract.validate(type,p.getString("loaderVersion"),p,p.getJSONObject("resolvedLoaderMetadata"));
                if(type.equals("quilt"))quilt++;else if(type.equals("neoforge"))neo++;else forge++;
                assertEquals("EXPERIMENTAL",p.getString("status"));assertFalse(p.getJSONObject("validation").getBoolean("headsetPassed"));
            }
        }
        assertEquals(23,quilt);assertEquals(5,neo);assertEquals(5,forge);
    }
    @Test public void reviewedQuiltOnTheBaselineMinecraftUsesExactRecipeAdmission()throws Exception {
        android.content.Context context=RuntimeEnvironment.getApplication();
        JSONObject recipe=QuestVersionManifest.load(context).profile("1.21.11","quilt");assertNotNull(recipe);
        JSONObject instance=NativeInstances.create("Quilt host regression","1.21.11",2048).put("loader","quilt").put("loaderVersion",recipe.getString("loaderVersion")).put("questStack",recipe).put("vr",new JSONObject().put("enabled",true));
        File root=new File(context.getFilesDir(),instance.getString("id"));root.mkdirs();File metadataFile=new File(root,"version.json");
        JSONObject metadata=RuntimeFiles.object(new File(System.getProperty("spudzware.project.root"),"Reports/compatibility-release4091/upstream/mc-1.21.11.json"));RuntimeFiles.write(metadataFile,metadata);
        RuntimeManifest manifest=RuntimeManifest.load(context);
        JSONObject receipt=new JSONObject().put("minecraftVersion","1.21.11").put("questRecipe",new JSONObject(recipe.toString())).put("metadataPath",metadataFile.getAbsolutePath()).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance))
            .put("profile",new JSONObject().put("minecraftVersion","1.21.11").put("javaMajor",21).put("quest",true).put("abi","arm64-v8a").put("windowSystem","GLFW"))
            .put("javaArtifact",manifest.java(21,"arm64-v8a")).put("nativeGeneration","ANDROID_GLFW_LWJGL33").put("loaderMetadata",new JSONObject(recipe.getJSONObject("resolvedLoaderMetadata").toString()));
        LaunchSession session=LaunchSession.create(root,instance,Collections.emptyList());session.info.put(QuestRuntimeHost.FLAG,true);
        assertThrows(IOException.class,()->QuestRuntimeHost.validateStack(QuestRuntimeHost.profile(context),instance,receipt));
        assertThrows(IOException.class,()->QuestRuntimeHost.verifyStack(context,session,instance,receipt));
        QuestHostVersionAdmission.record(session,instance,true);QuestLaunchIdentity.selected(instance,session);
        String before=receipt.toString();QuestRuntimeHost.verifyStack(context,session,instance,receipt);assertEquals(before,receipt.toString());
        receipt.getJSONObject("loaderMetadata").put("mainClass","net.fabricmc.loader.impl.launch.knot.KnotClient");
        assertThrows(IOException.class,()->QuestRuntimeHost.verifyStack(context,session,instance,receipt));
        assertEquals("EXPERIMENTAL",recipe.getString("status"));assertFalse(recipe.getJSONObject("validation").getBoolean("headsetPassed"));
    }
}
