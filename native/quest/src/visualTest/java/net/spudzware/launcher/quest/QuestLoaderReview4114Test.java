package net.spudzware.launcher.quest;

import android.content.Context;
import android.os.Looper;
import android.graphics.Bitmap;
import java.io.File;
import java.io.FileOutputStream;
import net.spudzware.nativecore.NativeInstances;
import net.spudzware.nativecore.NativeStartup;
import net.spudzware.nativecore.QuestVRCompatibilityResolver;
import net.spudzware.nativecore.QuestVersionManifest;
import net.spudzware.nativecore.runtime.RuntimeManifest;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=29)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class QuestLoaderReview4114Test {
    private static final List<String> RELEASES=List.of("26.3","26.2","26.1.2","26.1.1","26.1","1.21.11","1.21.10","1.21.9");

    @Test public void eachConfirmedReleasePrefersFabricAndHasThreeUnverifiedAlternatives()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        RuntimeManifest runtime=RuntimeManifest.load(context);
        QuestVersionManifest manifest=QuestReleasePolicy.annotate(context,QuestVersionManifest.load(context));
        for(String version:RELEASES){
            JSONObject fabric=manifest.profile(version);
            assertEquals(version,"fabric",fabric.getString("loaderType"));
            assertTrue(version,QuestReleasePolicy.acceptedRecipe(context,fabric));
            assertTrue(version,QuestVRCompatibilityResolver.verified(fabric));
            JSONArray choices=QuestVersionBrowser.withoutVanilla(manifest.loaders(version));
            assertEquals(version,4,choices.length());
            for(String type:List.of("forge","neoforge","quilt")){
                JSONObject profile=manifest.profile(version,type);
                assertNotNull(version+" "+type,profile);
                assertEquals(version+" "+type,"",QuestCreationPolicy.problem(profile,runtime));
                assertFalse(version+" "+type,QuestReleasePolicy.acceptedRecipe(context,profile));
                assertFalse(version+" "+type,QuestVRCompatibilityResolver.verified(profile));
            }
        }
        assertTrue(QuestCreationPolicy.problem(manifest.profile("1.21.11","vanilla"),runtime).contains("Vanilla is unavailable"));
    }

    @Test public void refreshedFabricMetadataKeepsTheConfirmedDefaultAndHonorsRevocation()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        JSONArray rows=QuestVersionManifest.load(context).profiles();
        JSONObject changed=null;
        for(int i=0;i<rows.length();i++){
            JSONObject profile=rows.getJSONObject(i);
            if("1.21.9".equals(profile.getString("minecraftVersion"))&&"fabric".equals(profile.getString("loaderType"))){
                changed=profile.put("loaderVersion","0.20.1");
                break;
            }
        }
        assertNotNull(changed);
        JSONObject catalog=new JSONObject().put("schemaVersion",2).put("revision","refresh-fixture").put("profiles",rows);
        QuestVersionManifest restored=QuestReleasePolicy.annotate(context,new QuestVersionManifest(catalog));
        assertEquals("0.19.5",restored.profile("1.21.9","fabric").getString("loaderVersion"));
        changed.put("status","BROKEN");
        QuestVersionManifest revoked=QuestReleasePolicy.annotate(context,new QuestVersionManifest(catalog));
        assertEquals("BROKEN",revoked.profile("1.21.9","fabric").getString("status"));
    }

    @Test public void reviewOffersBothActionsAndSwitchKeepsTheOriginalInstance()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        context.getApplicationInfo().nativeLibraryDir=context.getCacheDir().toString();
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity activity=controller.get();
            ((NativeStartup)field(activity,"startup").get(activity)).close();
            field(activity,"startupVisible").set(activity,false);
            ((QuestRuntimeOwnership)field(activity,"gameOwner").get(activity)).rejected();
            QuestVersionManifest manifest=QuestReleasePolicy.annotate(context,QuestVersionManifest.load(context));
            field(activity,"questManifest").set(activity,manifest);
            NativeInstances instances=(NativeInstances)field(activity,"instances").get(activity);
            JSONObject recipe=manifest.profile("1.21.11","forge");
            JSONObject base=NativeInstances.create("Forge world","1.21.11",2048).put("loader","forge");
            JSONObject original=QuestVRCompatibilityResolver.select(base,recipe,"MANUAL");
            instances.add(original);
            instances.select(original.getString("id"));
            String before=instances.get(original.getString("id")).toString();
            field(activity,"playReviewInstance").set(activity,original.getString("id"));
            field(activity,"playReviewProfile").set(activity,recipe);
            field(activity,"playReviewIdentity").set(activity,QuestExperimentalReview.identity(recipe));
            field(activity,"page").set(activity,"Play Review");
            call(activity,"draw");
            List<?> buttons=(List<?>)field(activity,"buttons").get(activity);
            assertTrue(buttons.contains(5713));
            assertTrue(buttons.contains(5714));
            File screenshot=new File(System.getProperty("spudzware.evidence.dir"),"quest-loader-review.png");
            try(FileOutputStream out=new FileOutputStream(screenshot)){
                assertTrue(((Bitmap)field(activity,"panelBitmap").get(activity)).compress(Bitmap.CompressFormat.PNG,100,out));
            }
            call(activity,"switchPlayReviewToFabric");
            JSONObject selected=(JSONObject)call(activity,"selected");
            assertEquals("fabric",selected.getString("loader"));
            assertEquals("1.21.11",selected.getString("minecraftVersion"));
            assertNotEquals(original.getString("id"),selected.getString("id"));
            assertEquals(before,instances.get(original.getString("id")).toString());
            assertFalse((Boolean)field(activity,"gameLaunching").get(activity));
        }
    }

    @Test public void pinnedOneTwentyFabricProfilesStayExperimentalAndCanOfferAConfirmedVersion()throws Exception{
        Context context=RuntimeEnvironment.getApplication();
        RuntimeManifest runtime=RuntimeManifest.load(context);
        QuestVersionManifest manifest=QuestReleasePolicy.annotate(context,QuestVersionManifest.load(context));
        for(String version:List.of("1.20","1.20.1","1.20.3","1.20.4","1.20.5","1.20.6")){
            JSONObject recipe=manifest.profile(version,"fabric");
            assertEquals(version,"",QuestCreationPolicy.problem(recipe,runtime));
            assertFalse(version,QuestVRCompatibilityResolver.verified(recipe));
            File official=new File(new File(System.getProperty("spudzware.evidence.dir")).getParentFile(),
                "compatibility-release4091/upstream/mc-"+version+".json");
            net.spudzware.nativecore.runtime.QuestRuntimeContract.validate(recipe,runtime,
                net.spudzware.nativecore.runtime.RuntimeFiles.object(official));
        }
        assertFalse(QuestVRCompatibilityResolver.selectable(manifest.profile("1.20.2","fabric")));

        context.getApplicationInfo().nativeLibraryDir=context.getCacheDir().toString();
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity activity=controller.get();
            ((NativeStartup)field(activity,"startup").get(activity)).close();
            field(activity,"startupVisible").set(activity,false);
            ((QuestRuntimeOwnership)field(activity,"gameOwner").get(activity)).rejected();
            field(activity,"questManifest").set(activity,manifest);
            field(activity,"versions").set(activity,new JSONArray().put(new JSONObject().put("id","26.3")));
            NativeInstances instances=(NativeInstances)field(activity,"instances").get(activity);
            JSONObject recipe=manifest.profile("1.20.1","fabric");
            JSONObject original=QuestVRCompatibilityResolver.select(NativeInstances.create("Old world","1.20.1",2048).put("loader","fabric"),recipe,"MANUAL");
            instances.add(original);instances.select(original.getString("id"));
            String before=instances.get(original.getString("id")).toString();
            field(activity,"playReviewInstance").set(activity,original.getString("id"));
            field(activity,"playReviewProfile").set(activity,recipe);
            field(activity,"playReviewIdentity").set(activity,QuestExperimentalReview.identity(recipe));
            field(activity,"page").set(activity,"Play Review");
            call(activity,"draw");
            List<?> buttons=(List<?>)field(activity,"buttons").get(activity);
            assertTrue(buttons.contains(5713));assertTrue(buttons.contains(5714));
            try(FileOutputStream out=new FileOutputStream(new File(System.getProperty("spudzware.evidence.dir"),"quest-120-play-review.png"))){
                assertTrue(((Bitmap)field(activity,"panelBitmap").get(activity)).compress(Bitmap.CompressFormat.PNG,100,out));
            }
            call(activity,"switchPlayReviewToFabric");
            JSONObject selected=(JSONObject)call(activity,"selected");
            assertEquals("26.3",selected.getString("minecraftVersion"));
            assertNotEquals(original.getString("id"),selected.getString("id"));
            assertEquals(before,instances.get(original.getString("id")).toString());
        }
    }

    private static Field field(QuestActivity activity,String name)throws Exception{
        Class<?> owner=activity.getClass();
        while(owner!=null){
            try{Field field=owner.getDeclaredField(name);field.setAccessible(true);return field;}
            catch(NoSuchFieldException ignored){owner=owner.getSuperclass();}
        }
        throw new NoSuchFieldException(name);
    }

    private static Object call(QuestActivity activity,String name)throws Exception{
        Method method=activity.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        return method.invoke(activity);
    }
}
