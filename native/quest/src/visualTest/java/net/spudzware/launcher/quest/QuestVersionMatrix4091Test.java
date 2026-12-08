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
import java.nio.file.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Full production recipe resolution against recorded real publisher files; no game installation. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestVersionMatrix4091Test {
 private Path root(){return Paths.get(System.getProperty("spudzware.project.root"));}
 private Path reports(){return root().resolve("Reports/compatibility-release4091");}
 private JSONObject object(Path p)throws Exception{return new JSONObject(new String(Files.readAllBytes(p),java.nio.charset.StandardCharsets.UTF_8));}
 private final class RecordedFiles extends RuntimeFiles {
  final JSONObject inputs;
  RecordedFiles(File cache,JSONObject inputs){super(cache,null);this.inputs=inputs;}
  @Override public byte[] read(String url,int max,long deadline)throws Exception{
   check(deadline);JSONObject row=inputs.getJSONObject("responses").optJSONObject(url);
   if(row==null)throw new IOException("Unrecorded publisher discovery intentionally unavailable: "+url);
   File file=new File(row.getString("path"));assertEquals(row.getString("sha256"),RuntimeFiles.sha256(file,deadline));byte[] bytes=Files.readAllBytes(file.toPath());assertTrue(bytes.length<=max);return bytes;
  }
  @Override public File fetch(JSONObject artifact,long deadline)throws Exception{
   check(deadline);String pin=artifact.getString("checksum"),path=inputs.getJSONObject("artifacts").optString(pin);if(path.isEmpty()){JSONObject recorded=inputs.getJSONObject("responses").optJSONObject(artifact.optString("url"));if(recorded!=null)path=recorded.optString("path");}if(path.isEmpty())throw new IOException("Unrecorded executable artifact "+pin);
   File file=new File(path);assertEquals(pin,RuntimeFiles.hash(file,pin,deadline));if(artifact.optLong("size",-1)>0)assertEquals(artifact.getLong("size"),file.length());return file;
  }
 }
 @Test public void everyReviewedFabricVersionResolvesRealPinnedJavaLoaderVivecraftAndNativeRecipe()throws Exception{
  JSONObject inputs=object(reports().resolve("RECIPE_INPUTS.json")),components=object(root().resolve("native/shared/src/main/assets/quest-vivecraft-components.json"));
  RuntimeManifest manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());QuestVersionManifest profiles=QuestVersionManifest.load(RuntimeEnvironment.getApplication());
  Path temporary=root().resolve("Build/compatibility-release4091/matrix-recipe-run");Files.createDirectories(temporary);JSONArray results=new JSONArray(),resolved=new JSONArray();
  try(RecordedFiles files=new RecordedFiles(temporary.resolve("cache").toFile(),inputs)){
   JSONArray versions=inputs.getJSONArray("versions");
   for(int i=0;i<versions.length();i++){
    String mc=versions.getString(i);long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(90);
    JSONObject metadata=object(reports().resolve("upstream/mc-"+mc+".json"));MinecraftVersionFamily family=new MinecraftVersionFamily(metadata);assertTrue(mc,family.implemented);
    LoaderMetadata source=new LoaderMetadata(files,temporary.resolve("metadata").toFile(),deadline);
    ResolvedLoader loader=new LoaderRegistry().resolve("fabric",mc,inputs.getString("loaderVersion"),source);
    JSONObject recipe=new VivecraftResolver(components,manifest,profiles).recipe(metadata,loader,source);
    QuestRuntimeContract.validate(recipe,manifest,metadata);QuestVrRuntimeProfile composed=new QuestVrRuntimeProfile(metadata,recipe,loader,manifest);
    assertEquals(mc,recipe.getString("minecraftVersion"));assertEquals("fabric",recipe.getString("loaderType"));assertEquals(inputs.getString("loaderVersion"),recipe.getString("loaderVersion"));
    assertEquals(family.windowSystem,recipe.getJSONObject("questRenderer").getString("windowSystem"));assertEquals(NativeRuntimeSelection.identity(family),recipe.getJSONObject("questRenderer").getString("nativeGeneration"));
    assertEquals("EXPERIMENTAL",recipe.getString("status"));assertFalse(recipe.getJSONObject("validation").getBoolean("headsetPassed"));assertFalse(composed.value.getJSONObject("validationResults").getBoolean("vrGameplayVerified"));
    assertEquals(composed.value.getInt("javaVersion"),recipe.getJSONObject("javaRuntime").getInt("majorVersion"));
    resolved.put(recipe);results.put(new JSONObject().put("minecraftVersion",mc).put("loader","fabric").put("loaderVersion",loader.version).put("javaMajor",composed.value.getInt("javaVersion")).put("windowSystem",family.windowSystem).put("nativeGeneration",NativeRuntimeSelection.identity(family)).put("vivecraft",recipe.getJSONObject("questVivecraft").getString("version")).put("recipeValidated",true).put("hardwareVerified",false));
   }
   assertEquals(versions.length(),results.length());assertTrue(results.length()>=21);
  }
  RuntimeFiles.write(reports().resolve("RESOLVED_FABRIC_PROFILES.json").toFile(),new JSONObject().put("schemaVersion",2).put("revision","4091-batch-reviewed-pins").put("profiles",resolved));
  RuntimeFiles.write(reports().resolve("PRODUCTION_RECIPE_MATRIX.json").toFile(),new JSONObject().put("count",results.length()).put("rows",results).put("note","Real production loader/Vivecraft/native/Java recipe composition only; no game JVM or device launch; hardware acceptance remains separate"));
 }
}
