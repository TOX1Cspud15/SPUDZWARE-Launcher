package net.spudzware.nativecore.runtime;

import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.loader.*;
import net.spudzware.nativecore.runtime.vr.*;
import org.json.*;
import org.junit.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Opt-in upstream composition probe. Generation success is separate from installation. */
public final class QuestRuntimeMatrixTest {
    private static final List<String> LOADERS=Arrays.asList("vanilla","fabric","quilt","forge","neoforge");
    /** Catalogue declarations and retained exact recipes determine expected successes before the probe. */
    static Set<String> expectedCombinations(JSONObject catalog,QuestVersionManifest recipes)throws Exception {
        Set<String> expected=new LinkedHashSet<>();JSONArray components=catalog.getJSONArray("components");
        for(int i=0;i<components.length();i++){
            JSONObject component=components.getJSONObject(i);JSONArray versions=component.getJSONArray("minecraftVersions");
            for(int j=0;j<versions.length();j++){
                String version=versions.getString(j);if(component.has("nativeLoader"))expected.add(version+"/"+component.getString("nativeLoader"));
                else for(String loader:Arrays.asList("vanilla","fabric","quilt"))expected.add(version+"/"+loader);
            }
        }
        JSONArray retained=recipes.profiles();for(int i=0;i<retained.length();i++){JSONObject p=retained.getJSONObject(i);expected.add(p.getString("minecraftVersion")+"/"+p.getString("loaderType"));}
        return expected;
    }
    static void assertCombinationResults(JSONArray results,Collection<String> versions,Set<String> expected)throws Exception {
        Map<String,JSONObject> byCombination=new LinkedHashMap<>();
        for(int i=0;i<results.length();i++){
            JSONObject row=results.getJSONObject(i);String key=row.getString("minecraftVersion")+"/"+row.getString("loader");assertNull("Duplicate combination "+key,byCombination.put(key,row));
            assertFalse(key+" is metadata generation only",row.optBoolean("installPassed"));assertFalse(row.optBoolean("validationPassed"));assertFalse(row.optBoolean("physicalQuestVerified"));
            if(!row.optBoolean("runtimeGenerated"))assertFalse(key+" must retain its exact unavailable reason",row.optString("reason").trim().isEmpty());
        }
        for(String version:versions)for(String loader:LOADERS){
            String key=version+"/"+loader;JSONObject row=byCombination.get(key);assertNotNull("Missing combination "+key,row);
            if(expected.contains(key)&&(row.optBoolean("metadataResolved")||row.optBoolean("officialVersionListed")))assertTrue("Expected current composition "+key+": "+row.optString("reason"),row.getBoolean("runtimeGenerated"));
            if(row.optBoolean("runtimeGenerated")){assertEquals("GENERATED",row.getString("status"));assertTrue(row.getInt("java")>=8);assertFalse(row.getString("variant").isEmpty());assertNotNull(row.getJSONObject("renderer"));}
        }
    }
    @Test(timeout=720000) public void exactVersionLoaderRecipesResolveFromPublisherInputs() throws Exception {
        Assume.assumeTrue(Boolean.getBoolean("spudzware.quest.matrix"));
        File root=new File(System.getProperty("spudzware.project.root"));
        File assets=new File(root,"native/shared/src/main/assets");
        RuntimeManifest manifest=new RuntimeManifest(RuntimeFiles.object(new File(assets,"spudzware-runtime.json")));
        QuestVersionManifest recipes=new QuestVersionManifest(RuntimeFiles.object(new File(assets,"quest-vr-profiles.json")));
        JSONObject catalog=RuntimeFiles.object(new File(assets,"quest-vivecraft-components.json"));
        JSONArray results=new JSONArray(),generated=new JSONArray();LinkedHashSet<String> versions=new LinkedHashSet<>();Set<String> expected=expectedCombinations(catalog,recipes);
        JSONArray components=catalog.getJSONArray("components");
        for(int i=0;i<components.length();i++){JSONArray games=components.getJSONObject(i).getJSONArray("minecraftVersions");for(int j=0;j<games.length();j++)versions.add(games.getString(j));}
        versions.clear();versions.addAll(Arrays.asList("26.3","26.2","26.1.2","1.21.11","1.21.10","1.21.9","1.21.8","1.21.1","1.20.1","1.19.2"));
        String requested=System.getProperty("spudzware.quest.matrix.versions");if(requested!=null){versions.clear();versions.addAll(Arrays.asList(requested.split(",")));}
        String suffix=requested==null?"":"-"+requested.replaceAll("[^A-Za-z0-9._-]","_");
        File output=new File(root,"tests/runtime-4016");output.mkdirs();
        long overall=System.nanoTime()+TimeUnit.MINUTES.toNanos(11);
        try(RuntimeFiles files=new RuntimeFiles(new File(output,"matrix-download-cache"),null,path->new FileInputStream(RuntimeFiles.safe(assets,path)))){
            JSONObject index=RuntimeFiles.object(new File(root,"docs/evidence/4011/mojang-version-manifest.json"));
            JSONArray official=index.getJSONArray("versions");
            for(String mc:versions){
                JSONObject entry=null;for(int i=0;i<official.length();i++)if(mc.equals(official.getJSONObject(i).getString("id"))){entry=official.getJSONObject(i);break;}
                if(entry==null){for(String type:LOADERS)results.put(new JSONObject().put("minecraftVersion",mc).put("loader",type).put("status","UNSUPPORTED").put("metadataResolved",false).put("runtimeGenerated",false).put("installPassed",false).put("validationPassed",false).put("physicalQuestVerified",false).put("reason","No exact official Minecraft metadata"));continue;}
                JSONObject metadata;
                try{metadata=RuntimeFiles.object(files.fetch(new JSONObject().put("url",entry.getString("url")).put("checksum",entry.getString("sha1")),overall));}
                catch(Exception unavailable){for(String type:LOADERS)results.put(new JSONObject().put("minecraftVersion",mc).put("loader",type).put("status","BROKEN").put("officialVersionListed",true).put("metadataResolved",false).put("runtimeGenerated",false).put("installPassed",false).put("validationPassed",false).put("physicalQuestVerified",false).put("reason","Exact publisher metadata input unavailable: "+unavailable.getMessage()));continue;}
                for(String type:LOADERS){
                    long deadline=Math.min(overall,System.nanoTime()+TimeUnit.SECONDS.toNanos(70));
                    JSONObject result=new JSONObject().put("minecraftVersion",mc).put("loader",type).put("metadataResolved",true)
                        .put("runtimeGenerated",false).put("installPassed",false).put("validationPassed",false).put("physicalQuestVerified",false);
                    try{
                        MinecraftVersionFamily family=new MinecraftVersionFamily(metadata);result.put("runtimeFamily",family.id).put("clientLwjgl",family.lwjgl);
                        LoaderMetadata loaderMetadata=new LoaderMetadata(files,new File(output,"matrix-metadata"),deadline);
                        LoaderRegistry registry=new LoaderRegistry();String requestedLoader="";
                        JSONArray available=registry.resolver(type).versions(mc,loaderMetadata);boolean stable=false;
                        for(int i=0;i<available.length();i++)stable|=available.getJSONObject(i).optBoolean("stable");
                        if(available.length()>0&&!stable){requestedLoader=available.getJSONObject(0).getString("version");result.put("explicitPrereleaseProbe",true);}
                        ResolvedLoader loader=registry.resolve(type,mc,requestedLoader,loaderMetadata);
                        result.put("loaderVersion",loader.version).put("loaderMetadataResolved",true);
                        JSONObject target=new JSONObject().put("minecraftVersion",mc).put("loader",type).put("loaderVersion",loader.version);
                        QuestVrRuntimeProfile composed=new SpudzwareVrRuntime(manifest,recipes,catalog).resolve(target,metadata,loader,loaderMetadata);
                        QuestRuntimeContract.validate(composed.recipe,manifest,metadata);
                        result.put("runtimeGenerated",true).put("status","GENERATED")
                            .put("java",composed.value.getInt("javaVersion")).put("vivecraft",composed.value.getString("vivecraftVersion"))
                            .put("renderer",composed.value.getJSONObject("renderer")).put("variant",composed.value.getString("vivecraftVariant"));
                        generated.put(composed.recipe);
                    }catch(Exception failure){
                        result.put("status",failure instanceof UpstreamLoaderUnavailableException?"UPSTREAM UNAVAILABLE":failure instanceof VrRuntimeFailure?((VrRuntimeFailure)failure).status:"BROKEN")
                            .put("reason",failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage());
                    }
                    results.put(result);
                    RuntimeFiles.write(new File(output,"runtime-matrix"+suffix+".json"),new JSONObject().put("scope","Actual publisher metadata and artifact resolution; no full install, ARM64 execution or physical VR claim.").put("results",results));
                    RuntimeFiles.write(new File(output,"generated-recipes"+suffix+".json"),new JSONObject().put("schemaVersion",2).put("revision","4016-generated").put("profiles",generated));
                }
            }
        }
        RuntimeFiles.write(new File(output,"runtime-matrix"+suffix+".json"),new JSONObject().put("scope","Actual publisher metadata and artifact resolution; no full install, ARM64 execution or physical VR claim.").put("results",results));
        assertCombinationResults(results,versions,expected);
    }
}
