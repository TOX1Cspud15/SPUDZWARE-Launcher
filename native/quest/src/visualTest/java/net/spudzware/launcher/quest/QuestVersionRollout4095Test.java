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
import static org.junit.Assert.*;
/** Exercises real native/Connector recipes. A missing component remains unavailable, never verified. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestVersionRollout4095Test {
 @Test public void auditEveryRequestedVersionAndLoader()throws Exception {
  File root=new File(System.getProperty("spudzware.project.root")),report=new File(root,"Reports/version-rollout4095"),work=new File(root,"Build/loader-readiness/rollout4095");work.mkdirs();
  File evidence=new File(report,"INPUTS.json");JSONObject inputs=RuntimeFiles.object(evidence.isFile()?evidence:new File(root,"Reports/loader-readiness/RECIPE_INPUTS.json"));
  JSONObject responses=inputs.getJSONObject("responses"),artifacts=inputs.getJSONObject("artifacts");JSONArray rows=new JSONArray(),recipes=new JSONArray();
  RuntimeManifest manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());QuestVersionManifest profiles=QuestVersionManifest.load(RuntimeEnvironment.getApplication());JSONObject components;try(InputStream in=RuntimeEnvironment.getApplication().getAssets().open("quest-vivecraft-components.json")){components=new JSONObject(new String(in.readAllBytes(),"UTF-8"));}
  try(RuntimeFiles files=new RuntimeFiles(new File(work,"artifacts"),null,path->RuntimeEnvironment.getApplication().getAssets().open(path)){
   @Override public byte[] read(String url,int max,long end)throws Exception {
    if(url.startsWith("https://api.github.com/"))throw new IOException("This audit validates retained components, not published replacement discovery");
    if(url.startsWith(ProductionConfig.VIVECRAFT_VERSIONS))return Files.readAllBytes(new File(root,"Reports/loader-catalog4094/official-vivecraft.json").toPath());
    JSONObject record=responses.optJSONObject(url);if(record!=null){File f=new File(record.getString("path"));assertEquals(record.getString("sha256"),RuntimeFiles.sha256(f,end));return Files.readAllBytes(f.toPath());}
    byte[] bytes=super.read(url,max,end);String key=RuntimeFiles.hex(java.security.MessageDigest.getInstance("SHA-256").digest(url.getBytes(java.nio.charset.StandardCharsets.UTF_8)));File f=new File(work,key);Files.write(f.toPath(),bytes);responses.put(url,new JSONObject().put("path",f.getAbsolutePath()).put("sha256",RuntimeFiles.sha256(f,end)).put("bytes",bytes.length));RuntimeFiles.write(evidence,inputs);return bytes;
   }
   @Override public File fetch(JSONObject a,long end)throws Exception {
    String pin=a.getString("checksum"),path=artifacts.optString(pin);File f;
    if(!path.isEmpty()){f=new File(path);assertEquals(pin,RuntimeFiles.hash(f,pin,end));}else f=super.fetch(a,end);
    artifacts.put(pin,f.getAbsolutePath());RuntimeFiles.write(evidence,inputs);return f;
   }
  }){
   JSONArray cases=RuntimeFiles.object(new File(report,"CASES.json")).getJSONArray("cases");
   for(int i=0;i<cases.length();i++){
    JSONObject row=new JSONObject(cases.getJSONObject(i).toString()).put("hardwareVerified",false);rows.put(row);String mc=row.getString("minecraftVersion"),type=row.getString("loader");long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(60);
    try{
     JSONObject minecraft=RuntimeFiles.object(new File(root,"Reports/compatibility-release4091/upstream/mc-"+mc+".json"));LoaderMetadata source=new LoaderMetadata(files,new File(work,"metadata"),end);JSONArray published=new LoaderRegistry().resolver(type).versions(mc,source); row.put("publishedVersionCount",published.length()).put("upstreamAvailable",published.length()>0); ResolvedLoader loader=new LoaderRegistry().resolve(type,mc,row.optString("loaderVersion"),source); row.put("resolvedLoaderVersion",loader.version);
     JSONObject recipe=new VivecraftResolver(components,manifest,profiles).recipe(minecraft,loader,source);QuestRuntimeContract.validate(recipe,manifest,minecraft);QuestHostLoaderContract.validate(type,loader.version,recipe,loader.launch);
     assertEquals("EXPERIMENTAL",recipe.getString("status"));assertFalse(recipe.getJSONObject("validation").getBoolean("headsetPassed"));row.put("status","RECIPE_VALIDATED").put("loaderVersion",loader.version).put("variant",recipe.getString("vivecraftVariant"));recipes.put(recipe);
    }catch(Exception unavailable){row.put("status","UNRESOLVED").put("reason",unavailable.toString());}
    RuntimeFiles.write(new File(report,"MATRIX.json"),new JSONObject().put("rows",rows).put("scope","Recipe and dependency resolution only; not Android processors, game startup, or physical verification"));RuntimeFiles.write(new File(report,"RESOLVED_PROFILES.json"),new JSONObject().put("profiles",recipes));System.out.println("Loader audit "+mc+" "+type+" "+row.getString("status"));
   }
  }
  assertEquals(116,rows.length());assertTrue("No native Forge composition resolved",recipes.toString().contains("FORGE_NATIVE_OPENXR"));
 }
}
