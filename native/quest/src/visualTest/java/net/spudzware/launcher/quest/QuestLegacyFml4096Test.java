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

/** Exercise actual production checks; the extra ABI pin exists only in this test's manifest. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestLegacyFml4096Test {
    @Test public void olderNativeFmlArchivesAndExactRecipesUndergoTheRealHostChecks()throws Exception {
        check(false);
    }
    @Test public void bundledSourceBuiltComponentsUndergoTheSameChecksWithoutPhysicalAcceptance()throws Exception {
        check(true);
    }
    private void check(boolean bundled)throws Exception {
        File root=new File(System.getProperty("spudzware.project.root")),report=new File(root,"Reports/legacy-fml4096"),work=new File(root,"Build/loader-readiness/legacy-fml4096");work.mkdirs();
        JSONObject fixture=RuntimeFiles.object(new File(report,"FIXTURE.json"));
        JSONObject inputs=RuntimeFiles.object(new File(root,"Reports/version-rollout4095/INPUTS.json"));
        JSONObject responses=inputs.getJSONObject("responses"),artifacts=inputs.getJSONObject("artifacts"),local=fixture.getJSONObject("artifacts");
        RuntimeManifest original;
        try(ZipFile prior=new ZipFile(new File(root,"Output/SPUDZWARE-QUEST-4095-VERSION-AND-LOADER-CATALOG-SIGNED.apk"));InputStream in=prior.getInputStream(prior.getEntry("assets/spudzware-runtime.json"))){original=new RuntimeManifest(new JSONObject(new String(in.readAllBytes(),"UTF-8")));}
        String unchanged=original.data.toString();
        JSONObject isolated=new JSONObject(unchanged);isolated.getJSONObject("quest").getJSONArray("adapterContracts").put(fixture.getJSONObject("contract"));
        RuntimeManifest manifest=bundled?RuntimeManifest.load(RuntimeEnvironment.getApplication()):new RuntimeManifest(isolated);QuestVersionManifest profiles=QuestVersionManifest.load(RuntimeEnvironment.getApplication());
        JSONObject catalog=new JSONObject().put("schemaVersion",1).put("components",fixture.getJSONArray("components"));
        if(bundled)try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open("quest-vivecraft-components.json")){catalog=new JSONObject(new String(in.readAllBytes(),"UTF-8"));}
        JSONArray rows=new JSONArray(),recipes=new JSONArray();
        try(RuntimeFiles files=new RuntimeFiles(new File(work,"artifacts"),null,path->local.has(path)?new FileInputStream(local.optString(path)):RuntimeEnvironment.getApplication().getAssets().open(path)){
            @Override public byte[] read(String url,int max,long end)throws Exception {
                if(url.startsWith(ProductionConfig.VIVECRAFT_VERSIONS))return Files.readAllBytes(new File(root,"Reports/loader-catalog4094/official-vivecraft.json").toPath());
                JSONObject record=responses.optJSONObject(url);if(record==null)throw new IOException("No recorded publisher input: "+url);
                File f=new File(record.getString("path"));assertEquals(record.getString("sha256"),RuntimeFiles.sha256(f,end));return Files.readAllBytes(f.toPath());
            }
            @Override public File fetch(JSONObject artifact,long end)throws Exception {
                if(artifact.has("asset"))return super.fetch(artifact,end);
                String pin=artifact.getString("checksum"),path=artifacts.optString(pin);if(path.isEmpty())throw new IOException("No recorded publisher artifact: "+pin);
                File f=new File(path);assertEquals(pin,RuntimeFiles.hash(f,pin,end));return f;
            }
        }) {
            JSONArray cases=fixture.getJSONArray("cases");
            for(int i=0;i<cases.length();i++) {
                JSONObject row=new JSONObject(cases.getJSONObject(i).toString()).put("hardwareVerified",false);rows.put(row);String stage="loader metadata";long end=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
                try {
                    String mc=row.getString("minecraftVersion"),type=row.getString("loader");
                    JSONObject minecraft=RuntimeFiles.object(new File(root,"Reports/compatibility-release4091/upstream/mc-"+mc+".json"));
                    LoaderMetadata metadata=new LoaderMetadata(files,new File(work,"metadata"),end);ResolvedLoader loader=new LoaderRegistry().resolve(type,mc,"",metadata);row.put("loaderVersion",loader.version);
                    stage="real VR recipe and loader contract";
                    JSONObject recipe=new VivecraftResolver(catalog,manifest,profiles).recipe(minecraft,loader,metadata);
                    QuestRuntimeContract.validate(recipe,manifest,minecraft);QuestHostLoaderContract.validate(type,loader.version,recipe,loader.launch);
                    assertEquals("EXPERIMENTAL",recipe.getString("status"));assertFalse(recipe.getJSONObject("validation").getBoolean("headsetPassed"));
                    assertFalse(QuestReleasePolicy.acceptedRecipe(RuntimeEnvironment.getApplication(),recipe));assertFalse(QuestVRCompatibilityResolver.verified(recipe));
                    stage="original production ABI rejection";
                    assertThrows(IOException.class,()->QuestRuntimeContract.validate(recipe,original,minecraft));
                    stage="production archive adaptation";
                    File source=files.fetch(recipe.getJSONObject("questVivecraft"),end);long archiveStarted=System.nanoTime();
                    File installed=VrArchivePort.install(source,new File(work,(bundled?"bundled-":"")+type+"-adapted"),recipe.getJSONObject("questVivecraft"),recipe.getJSONObject("adapterContract"),end);
                    MobileModPolicy.inspect(installed);QuestPublicProfileResolver.contract(installed,recipe.getJSONObject("adapterContract"));
                    row.put("adaptedSha256",RuntimeFiles.sha256(installed,end)).put("adaptedBytes",installed.length()).put("archiveElapsedMs",TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-archiveStarted));
                    if(!bundled&&type.equals("forge")) {
                        JSONObject baseline=RuntimeFiles.object(new File(report,"UNBUFFERED_BASELINE.json")).getJSONArray("rows").getJSONObject(0);
                        assertEquals(baseline.getString("sha256"),row.getString("adaptedSha256"));assertEquals(baseline.getLong("bytes"),installed.length());row.put("byteIdenticalToUnbufferedOutput",true);
                    }
                    try(ZipFile jar=new ZipFile(installed)) {
                        assertNull(jar.getEntry("fabric.mod.json"));
                        assertNotNull(jar.getEntry(type.equals("forge")?"META-INF/mods.toml":"META-INF/neoforge.mods.toml"));
                        assertNotNull(jar.getEntry("org/vivecraft/"+type+"/Vivecraft.class"));
                        assertNotNull(jar.getEntry("META-INF/jarjar/metadata.json"));
                    }
                    rows.getJSONObject(i).put("status","HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED");recipes.put(recipe);
                }catch(Exception failure){row.put("status","BLOCKED").put("stage",stage).put("reason",failure.toString());}
                RuntimeFiles.write(new File(report,bundled?"HOST_FINAL_CHECKS.json":"HOST_CHECKS.json"),new JSONObject().put("scope",bundled?"Bundled candidate component and production archive/recipe checks only; no Android installer, game JVM or headset execution":"Isolated ABI fixture and real host archive/recipe checks only; no production approval, Android installer, game JVM or headset execution").put("rows",rows));
                RuntimeFiles.write(new File(report,bundled?"HOST_FINAL_RECIPES.json":"HOST_RECIPES.json"),new JSONObject().put("profiles",recipes));
            }
        }
        assertEquals(unchanged,original.data.toString());assertEquals(3,rows.length());
        for(int i=0;i<rows.length();i++)assertEquals(rows.getJSONObject(i).toString(),"HOST_RECIPE_AND_ARCHIVE_PASSED_NOT_ANDROID_OR_VR_TESTED",rows.getJSONObject(i).getString("status"));
        System.out.println("Older native FML host checks: "+rows);
    }
}
