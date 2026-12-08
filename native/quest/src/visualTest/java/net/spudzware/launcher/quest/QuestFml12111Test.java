package net.spudzware.launcher.quest;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.*;
import static org.junit.Assert.*;

/** Real publisher installers plus source-built modules; no game or Android processor execution. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestFml12111Test {
    @Test public void sourceBuiltModulesResolveAndAdaptUnderExistingRuntimeContracts()throws Exception { check(false); }
    @Test public void bundledCandidatePreservesPhysicalAcceptanceAndResolvesBothModules()throws Exception { check(true); }
    private void check(boolean bundled)throws Exception {
        File root=new File(System.getProperty("spudzware.project.root")),report=new File(root,"Reports/fml12111"),work=new File(root,"Build/loader-readiness/fml12111");work.mkdirs();
        JSONObject fixture=RuntimeFiles.object(new File(report,"FIXTURE.json"));
        JSONObject inputs=RuntimeFiles.object(new File(root,"Reports/version-rollout4095/INPUTS.json")),extra=RuntimeFiles.object(new File(report,"PUBLISHER_INPUTS.json"));
        JSONObject responses=inputs.getJSONObject("responses"),artifacts=inputs.getJSONObject("artifacts"),local=fixture.getJSONObject("artifacts");
        RuntimeManifest original;
        try(ZipFile prior=new ZipFile(new File(root,"Output/SPUDZWARE-QUEST-4096-LEGACY-LOADERS-SIGNED.apk"));InputStream in=prior.getInputStream(prior.getEntry("assets/spudzware-runtime.json"))){original=new RuntimeManifest(new JSONObject(new String(in.readAllBytes(),"UTF-8")));}
        String unchanged=original.data.toString();
        RuntimeManifest manifest=bundled?RuntimeManifest.load(RuntimeEnvironment.getApplication()):original;
        JSONObject catalog=new JSONObject().put("schemaVersion",1).put("components",fixture.getJSONArray("components"));
        if(bundled)try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open("quest-vivecraft-components.json")){catalog=new JSONObject(new String(in.readAllBytes(),"UTF-8"));}
        QuestVersionManifest profiles=QuestVersionManifest.load(RuntimeEnvironment.getApplication());
        JSONArray rows=new JSONArray(),recipes=new JSONArray();
        try(RuntimeFiles files=new RuntimeFiles(new File(work,"artifacts"),null,path->local.has(path)?new FileInputStream(local.optString(path)):RuntimeEnvironment.getApplication().getAssets().open(path)){
            @Override public byte[] read(String url,int max,long end)throws Exception {
                if(url.startsWith(ProductionConfig.VIVECRAFT_VERSIONS))return Files.readAllBytes(new File(root,"Reports/loader-catalog4094/official-vivecraft.json").toPath());
                JSONObject record=responses.optJSONObject(url);if(record==null)record=extra.getJSONObject("responses").optJSONObject(url);
                if(record==null)throw new IOException("No recorded publisher response: "+url);
                File f=new File(record.getString("path"));assertEquals(record.getString("sha256"),RuntimeFiles.sha256(f,end));return Files.readAllBytes(f.toPath());
            }
            @Override public File fetch(JSONObject artifact,long end)throws Exception {
                if(artifact.has("asset"))return super.fetch(artifact,end);
                String pin=artifact.getString("checksum"),path=extra.getJSONObject("artifacts").optString(pin,artifacts.optString(pin));
                if(path.isEmpty())throw new IOException("No recorded publisher artifact: "+pin);
                File f=new File(path);assertEquals(pin,RuntimeFiles.hash(f,pin,end));return f;
            }
        }) {
            for(String type:new String[]{"forge","neoforge"}) {
                JSONObject row=new JSONObject().put("minecraftVersion","1.21.11").put("loader",type).put("hardwareVerified",false);rows.put(row);
                String stage="publisher loader";long end=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
                try {
                    JSONObject mc=RuntimeFiles.object(new File(root,"Reports/compatibility-release4091/upstream/mc-1.21.11.json"));
                    LoaderMetadata metadata=new LoaderMetadata(files,new File(work,"metadata"),end);ResolvedLoader loader=new LoaderRegistry().resolve(type,"1.21.11","",metadata);row.put("loaderVersion",loader.version);
                    stage="production runtime and loader contracts";
                    JSONObject recipe=new VivecraftResolver(catalog,manifest,profiles).recipe(mc,loader,metadata);
                    QuestRuntimeContract.validate(recipe,manifest,mc);QuestHostLoaderContract.validate(type,loader.version,recipe,loader.launch);
                    assertEquals("NATIVE_FML",recipe.getJSONObject("compatibilityRuntime").getString("type"));
                    assertEquals("EXPERIMENTAL",recipe.getString("status"));assertFalse(recipe.getJSONObject("validation").getBoolean("headsetPassed"));
                    assertFalse(QuestReleasePolicy.acceptedRecipe(RuntimeEnvironment.getApplication(),recipe));assertFalse(QuestVRCompatibilityResolver.verified(recipe));
                    stage="production archive adaptation";File source=files.fetch(recipe.getJSONObject("questVivecraft"),end);long started=System.nanoTime();
                    File installed=VrArchivePort.install(source,new File(work,(bundled?"bundled-":"")+type),recipe.getJSONObject("questVivecraft"),recipe.getJSONObject("adapterContract"),end);
                    MobileModPolicy.inspect(installed);QuestPublicProfileResolver.contract(installed,recipe.getJSONObject("adapterContract"));
                    row.put("adaptedSha256",RuntimeFiles.sha256(installed,end)).put("archiveElapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started));
                    try(ZipFile jar=new ZipFile(installed)) {
                        assertNull(jar.getEntry("fabric.mod.json"));assertNotNull(jar.getEntry(type.equals("forge")?"META-INF/mods.toml":"META-INF/neoforge.mods.toml"));
                        assertNotNull(jar.getEntry("org/vivecraft/"+type+"/Vivecraft.class"));assertNotNull(jar.getEntry("META-INF/jarjar/metadata.json"));
                    }
                    row.put("status","HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED");recipes.put(recipe);
                } catch(Exception failure){row.put("status","BLOCKED").put("stage",stage).put("reason",failure.toString());}
                RuntimeFiles.write(new File(report,bundled?"HOST_FINAL_CHECKS.json":"HOST_CHECKS.json"),new JSONObject().put("scope","Exact1.21.11 native FML host recipe/archive checks only; no Android processor, game JVM or headset test").put("rows",rows));
                RuntimeFiles.write(new File(report,bundled?"HOST_FINAL_RECIPES.json":"HOST_RECIPES.json"),new JSONObject().put("profiles",recipes));
            }
        }
        assertEquals(unchanged,original.data.toString());assertEquals(2,rows.length());
        for(int i=0;i<rows.length();i++)assertEquals(rows.getJSONObject(i).toString(),"HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED",rows.getJSONObject(i).getString("status"));
    }
}
