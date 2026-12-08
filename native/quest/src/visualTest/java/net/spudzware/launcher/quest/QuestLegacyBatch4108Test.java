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
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Real production loader, recipe, ABI and archive paths; never an Android/game/VR execution claim. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestLegacyBatch4108Test {
    @Test public void requestedLoaderPairsUseGenuineComponentsAndPreservePhysicalAcceptance()throws Exception {
        File root=new File(System.getProperty("spudzware.project.root")),report=new File(root,"Reports/quest-legacy4108"),work=new File(root,"Build/quest-legacy4108/matrix");work.mkdirs();
        JSONObject fixture=new JSONObject(new String(Files.readAllBytes(new File(report,"MATRIX_FIXTURE.json").toPath()),"UTF-8"));
        RuntimeManifest manifest=new RuntimeManifest(fixture.getJSONObject("runtimeManifest"));QuestVersionManifest profiles=new QuestVersionManifest(fixture.getJSONObject("profiles"));JSONObject components=fixture.getJSONObject("componentCatalog"),local=fixture.getJSONObject("artifacts");
        JSONObject recorded=RuntimeFiles.object(new File(report,"LOADER_INPUTS.json")).getJSONObject("responses");JSONArray cases=fixture.getJSONArray("pairs"),rows=new JSONArray(),recipes=new JSONArray();int available=0,unpublished=0,passed=0;
        try(RuntimeFiles files=new RuntimeFiles(new File(work,"artifacts"),null,path->local.has(path)?new FileInputStream(local.optString(path)):RuntimeEnvironment.getApplication().getAssets().open(path)) {
            @Override public byte[] read(String url,int max,long end)throws Exception {
                if(url.startsWith("https://api.github.com/"))throw new IOException("This check retains exact source-built/pinned components; no opportunistic substitution");
                JSONObject witness=recorded.optJSONObject(url);if(witness!=null){File source=new File(witness.getString("path"));assertEquals(witness.getString("sha256"),RuntimeFiles.sha256(source,end));return Files.readAllBytes(source.toPath());}
                byte[] bytes=super.read(url,max,end);File save=new File(work,"responses/"+RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(url.getBytes("UTF-8"))));save.getParentFile().mkdirs();Files.write(save.toPath(),bytes);return bytes;
            }
        }) {
            for(int n=0;n<cases.length();n++) {
                JSONObject item=cases.getJSONObject(n),row=new JSONObject(item.toString()).put("hardwareVerified",false);rows.put(row);String game=item.getString("minecraftVersion"),kind=item.getString("loader"),stage="loader";long end=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);
                try {
                    LoaderMetadata metadata=new LoaderMetadata(files,new File(work,"metadata"),end);LoaderRegistry registry=new LoaderRegistry();
                    if(!item.getBoolean("published")){assertEquals("1.21.2",game);assertEquals("forge",kind);assertEquals(0,registry.resolver(kind).versions(game,metadata).length());row.put("status","NOT_PUBLISHED");unpublished++;continue;}
                    available++;ResolvedLoader loader=registry.resolve(kind,game,item.getString("loaderVersion"),metadata);JSONObject minecraft=RuntimeFiles.object(new File(report,"MC_"+game+".json"));
                    stage="recipe/loader/ABI";JSONObject recipe=new VivecraftResolver(components,manifest,profiles).recipe(minecraft,loader,metadata);QuestRuntimeContract.validate(recipe,manifest,minecraft);QuestHostLoaderContract.validate(kind,loader.version,recipe,loader.launch);
                    assertEquals("EXPERIMENTAL",recipe.getString("status"));assertFalse(recipe.getJSONObject("validation").getBoolean("headsetPassed"));assertFalse(QuestVRCompatibilityResolver.verified(recipe));assertFalse(QuestReleasePolicy.acceptedRecipe(RuntimeEnvironment.getApplication(),recipe));
                    stage="production archive";JSONObject artifact=recipe.getJSONObject("questVivecraft");File source=files.fetch(artifact,end),adapted=VrArchivePort.install(source,new File(work,"adapted"),artifact,recipe.getJSONObject("adapterContract"),end);MobileModPolicy.inspect(adapted);QuestPublicProfileResolver.contract(adapted,recipe.getJSONObject("adapterContract"));
                    if(kind.equals("forge")||kind.equals("neoforge")){assertEquals("NATIVE_FML",recipe.getJSONObject("compatibilityRuntime").getString("type"));try(java.util.zip.ZipFile jar=new java.util.zip.ZipFile(adapted)){assertNull(jar.getEntry("fabric.mod.json"));assertNotNull(jar.getEntry("org/vivecraft/"+kind+"/Vivecraft.class"));}}
                    row.put("status","HOST_COMPOSITION_AND_ARCHIVE_PASSED").put("loaderVersion",loader.version).put("adaptedSha256",RuntimeFiles.sha256(adapted,end));recipes.put(recipe);passed++;
                } catch(Exception|AssertionError failure){row.put("status","BLOCKED").put("stage",stage).put("reason",RuntimeLog.safe(failure.toString()));}
                RuntimeFiles.write(new File(report,"MATRIX.json"),new JSONObject().put("scope","Production host composition/archive checks only; no JVM/VR acceptance").put("rows",rows));RuntimeFiles.write(new File(report,"RESOLVED_PROFILES.json"),new JSONObject().put("profiles",recipes));
            }
        }
        assertEquals(40,cases.length());assertEquals(1,unpublished);assertEquals(39,available);assertEquals("See MATRIX.json for exact component/dependency blockers",available,passed);
    }
}
