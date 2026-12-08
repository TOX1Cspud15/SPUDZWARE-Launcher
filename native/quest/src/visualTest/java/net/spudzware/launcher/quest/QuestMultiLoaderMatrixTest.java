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

/** Real publisher recipes, with unresolvable combinations reported rather than certified. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestMultiLoaderMatrixTest {
    private File root(){return new File(System.getProperty("spudzware.project.root"));}
    private JSONObject object(String path)throws Exception{return RuntimeFiles.object(new File(root(),path));}
    @Test public void reviewedComponentsUseActualQuiltAndNativeFmlRecipes()throws Exception {
        JSONObject inputs=object("Reports/loader-readiness/RECIPE_INPUTS.json"),components=object("native/shared/src/main/assets/quest-vivecraft-components.json");
        RuntimeManifest manifest=RuntimeManifest.load(RuntimeEnvironment.getApplication());QuestVersionManifest profiles=QuestVersionManifest.load(RuntimeEnvironment.getApplication());
        File work=new File(root(),"Build/loader-readiness/matrix");work.mkdirs();JSONArray rows=new JSONArray(),recipes=new JSONArray(),unexpected=new JSONArray();
        try(RuntimeFiles files=new RuntimeFiles(new File(work,"artifacts"),null){
            @Override public byte[] read(String url,int max,long end)throws Exception{JSONObject r=inputs.getJSONObject("responses").optJSONObject(url);if(r==null)throw new IOException("Unrecorded public response: "+url);File f=new File(r.getString("path"));assertEquals(r.getString("sha256"),RuntimeFiles.sha256(f,end));byte[] b=Files.readAllBytes(f.toPath());assertTrue(b.length<=max);return b;}
            @Override public File fetch(JSONObject a,long end)throws Exception{String pin=a.getString("checksum"),path=inputs.getJSONObject("artifacts").optString(pin);if(path.isEmpty())throw new IOException("Unrecorded artifact: "+a.toString());File f=new File(path);assertEquals(pin,RuntimeFiles.hash(f,pin,end));if(a.optLong("size",-1)>0)assertEquals(a.getLong("size"),f.length());return f;}
        }){
            JSONArray cases=inputs.getJSONArray("cases");
            for(int i=0;i<cases.length();i++){
                JSONObject c=cases.getJSONObject(i),row=new JSONObject(c.toString()).put("hardwareVerified",false);rows.put(row);String mc=c.getString("minecraftVersion"),type=c.getString("loader");
                long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(90);LoaderMetadata source=new LoaderMetadata(files,new File(work,"metadata"),end);
                try{
                    JSONObject minecraft=object("Reports/compatibility-release4091/upstream/mc-"+mc+".json");ResolvedLoader loader=new LoaderRegistry().resolve(type,mc,c.getString("loaderVersion"),source);
                    JSONObject recipe=new VivecraftResolver(components,manifest,profiles).recipe(minecraft,loader,source);QuestRuntimeContract.validate(recipe,manifest,minecraft);QuestHostLoaderContract.validate(type,loader.version,recipe,loader.launch);
                    assertEquals("EXPERIMENTAL",recipe.getString("status"));assertFalse(recipe.getJSONObject("validation").getBoolean("headsetPassed"));
                    row.put("status","RECIPE_VALIDATED").put("javaMajor",recipe.getJSONObject("javaRuntime").getInt("majorVersion")).put("variant",recipe.getString("vivecraftVariant"));recipes.put(recipe);
                }catch(VrRuntimeFailure unavailable){row.put("status",unavailable.status).put("stage",unavailable.stage.name()).put("reason",unavailable.getMessage());if(!unavailable.status.equals("UNSUPPORTED")&&!unavailable.status.equals("PENDING"))unexpected.put(row);}
                catch(Exception error){row.put("status","INPUT_OR_IMPLEMENTATION_ERROR").put("reason",error.toString());unexpected.put(row);}
            }
        }
        RuntimeFiles.write(new File(root(),"Reports/loader-readiness/QUEST_RECIPE_MATRIX.json"),new JSONObject().put("rows",rows).put("unexpected",unexpected).put("note","Production recipe and host-loader contract checks only. No game JVM, Android processor or headset visibility validation."));
        RuntimeFiles.write(new File(root(),"Reports/loader-readiness/RESOLVED_PROFILES.json"),new JSONObject().put("profiles",recipes));
        assertEquals(unexpected.toString(2),0,unexpected.length());assertTrue(rows.length()>=21);
    }
}
