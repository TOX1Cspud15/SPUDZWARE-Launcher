package net.spudzware.nativecore;

import android.content.Context;
import org.json.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.runtime.loader.*;
import net.spudzware.nativecore.runtime.vr.*;
import java.io.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Native adapter for the desktop provider's exact Mojang/Modrinth APIs/facets. */
public class NativeCatalog implements AutoCloseable {
    private final File filesRoot;private final Context context;private final boolean quest;private volatile RuntimeFiles contentDownload;private final File root;private final NativeInstances instances;private volatile CatalogHttp active;private final PublicMetadataCache cache;
    private volatile boolean cancelled;private volatile String metadataStatus="Official metadata not requested",latestRelease="",latestSnapshot="";
    public NativeCatalog(Context context,NativeInstances instances){this.context=context;filesRoot=context.getFilesDir();quest=context.getPackageName()!=null&&context.getPackageName().contains("quest");root=new File(context.getFilesDir(),"native-content");this.instances=instances;cache=new PublicMetadataCache(new File(context.getFilesDir(),"public-metadata-cache"));recoverPackWork();}
    private void recoverPackWork(){NativeOperations.list(filesRoot);try{JSONArray all=instances.read();for(int n=0;n<all.length();n++){JSONObject item=all.getJSONObject(n);if(!NativeOperations.activeInstance(item.optString("id"))&&Arrays.asList("SETTING UP","INSTALLING","VALIDATING").contains(item.optString("modpackInstallState"))){item.put("modpackInstallState","INTERRUPTED");instances.replace(item.getString("id"),item);}}}catch(Exception ignored){}}
    private CatalogHttp begin(){cancelled=false;CatalogHttp http=new CatalogHttp();active=http;return http;}
    public String metadataStatus(){return metadataStatus;}
    public String latestRelease(){return latestRelease;}public String latestSnapshot(){return latestSnapshot;}
    private Object publicMetadata(CatalogHttp http,String url) throws Exception {return publicMetadata(http,url,false);}
    private Object publicMetadata(CatalogHttp http,String url,boolean force) throws Exception {
        long now=System.currentTimeMillis();byte[] fresh=null;try{fresh=cache.read(url,now,600000);}catch(Exception ignored){}
        if(cancelled||Thread.currentThread().isInterrupted())throw new IOException("Metadata request cancelled.");
        if(fresh!=null&&!force){try{Object value=parsePublic(fresh);validateMetadata(url,value);metadataStatus="Cached official metadata (under 10 minutes)";return value;}catch(Exception ignored){}}
        try{if(cache.retryAt(url)>now)throw new IOException("Metadata retry backoff active; retry shortly.");Object value=http.json(url);validateMetadata(url,value);cache.succeeded(url);if(cancelled||Thread.currentThread().isInterrupted())throw new IOException("Metadata request cancelled.");try{cache.write(url,value.toString().getBytes(StandardCharsets.UTF_8),now);}catch(Exception ignored){}metadataStatus="Live official metadata";return value;}
        catch(Exception failure){if(cancelled||Thread.currentThread().isInterrupted())throw new IOException("Metadata request cancelled.");if(cache.retryAt(url)<=now)cache.failed(url,now,failure instanceof CatalogHttp.HttpFailure?((CatalogHttp.HttpFailure)failure).retryAfterMillis:0);byte[] stale=null;try{stale=cache.read(url,now,url.contains("/project/wGoQDPN5/version")?86400000L:Long.MAX_VALUE);}catch(Exception ignored){}if(stale==null)throw failure;Object value=parsePublic(stale);validateMetadata(url,value);metadataStatus="Version data may be outdated — offline cached metadata";return value;}
    }
    private static Object parsePublic(byte[] bytes) throws Exception {Object value=new JSONTokener(new String(bytes,StandardCharsets.UTF_8)).nextValue();if(!(value instanceof JSONObject)&&!(value instanceof JSONArray))throw new IOException("Invalid metadata cache.");return value;}
    public static String query(String value) throws Exception{return URLEncoder.encode(value,"UTF-8");}
    private static void validateMetadata(String url,Object value)throws Exception {
        if(url.equals(ProductionConfig.MINECRAFT_MANIFEST)){new MinecraftVersions((JSONObject)value);return;}
        if(url.startsWith("https://piston-meta.mojang.com/")||url.startsWith("https://launchermeta.mojang.com/")){JSONObject data=(JSONObject)value;ContentPolicy.minecraftId(data.getString("id"));if(data.has("javaVersion"))ContentPolicy.javaMajor(data.getJSONObject("javaVersion").getInt("majorVersion"));return;}
        if(url.contains("/project/wGoQDPN5/version")){JSONArray rows=(JSONArray)value;for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(!row.getString("project_id").equals("wGoQDPN5"))throw new IOException("VR provider identity mismatch.");row.getJSONArray("game_versions");row.getJSONArray("loaders");}QuestDiscovery.validateFeed(rows);return;}
        if(!(value instanceof JSONObject)&&!(value instanceof JSONArray))throw new IOException("Invalid public metadata.");
    }
    public JSONArray minecraft() throws Exception {return minecraft(false);}
    public MinecraftVersions versionIndex(boolean force)throws Exception{
        try(CatalogHttp http=begin()){
            JSONObject data;
            try{data=(JSONObject)publicMetadata(http,ProductionConfig.MINECRAFT_MANIFEST,force);}
            catch(Exception failure){if(cancelled||Thread.currentThread().isInterrupted())throw failure;try(InputStream in=context.getAssets().open("runtime/mojang-version-manifest.json")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>4*1024*1024)throw new IOException("Bundled official index too large");out.write(b,0,n);}data=new JSONObject(out.toString("UTF-8"));metadataStatus="Bundled official index · may be outdated";}}
            MinecraftVersions manifest=new MinecraftVersions(data);latestRelease=manifest.latestRelease;latestSnapshot=manifest.latestSnapshot;return manifest;
        }
    }
    public JSONArray officialVersions(boolean force,boolean snapshotsEnabled)throws Exception{return versionIndex(force).visible(snapshotsEnabled);}
    public JSONArray questDiscovery(JSONArray official,QuestVersionManifest profiles,boolean force)throws Exception {return questDiscovery(official,profiles,force,"fabric");}
    public JSONArray questDiscovery(JSONArray official,QuestVersionManifest profiles,boolean force,String loader)throws Exception {
        String minecraftSource=metadataStatus;JSONArray feed=new JSONArray();boolean online=false;
        try(CatalogHttp http=begin()){feed=(JSONArray)publicMetadata(http,ProductionConfig.VIVECRAFT_VERSIONS+"?include_changelog=false",force);online=!minecraftSource.contains("outdated")&&!metadataStatus.contains("outdated")&&!minecraftSource.contains("Bundled");}catch(Exception unavailable){if(cancelled||Thread.currentThread().isInterrupted())throw unavailable;}
        JSONArray result=new JSONArray();for(int i=0;i<official.length();i++){JSONObject v=official.getJSONObject(i);JSONObject mobile=profiles.profile(v.getString("id"),loader);JSONObject row=QuestDiscovery.status(v.getString("id"),loader,feed,mobile,online,QuestVRCompatibilityResolver.verified(mobile)&&!mobile.optString("loaderVersion").isEmpty()?Boolean.TRUE:null,true);row.put("type",v.getString("type")).put("releaseTime",v.optString("releaseTime"));result.put(row);}return result;
    }
    /** Called on the worker, only for the selected version; no synchronous catalogue sweep. */
    public JSONArray loaderAvailability(String mc)throws Exception{
        RuntimeManifest selectedManifest=RuntimeManifest.load(context);QuestVersionManifest questProfiles=quest?QuestVersionManifest.current(context):null;
        String questRevision=questProfiles==null?"":questProfiles.revision;
        File cachedIndex=new File(filesRoot,"runtime-compatibility-index/"+Integer.toHexString(mc.hashCode())+".json");
        try{JSONObject cached=RuntimeFiles.object(cachedIndex);long age=System.currentTimeMillis()-cached.getLong("updatedAt");if(age>=0&&age<600000&&mc.equals(cached.optString("minecraftVersion"))&&cached.optInt("catalogueRevision")==selectedManifest.data.optInt("revision")&&cached.optString("platform").equals(quest?"quest":"android")&&cached.optString("questProfilesRevision").equals(questRevision))return cached.getJSONArray("loaders");}catch(Exception stale){}
        JSONObject entry=findOfficial(versionIndex(false).all,mc);if(entry==null)throw new IOException("Official Minecraft version not found");
        try(RuntimeFiles files=new RuntimeFiles(new File(filesRoot,"minecraft-runtime-cache/artifacts"),null,path->context.getAssets().open(path))){
            contentDownload=files;long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(80);
            File file=files.fetch(new JSONObject().put("url",entry.getString("url")).put("checksum",entry.getString("sha1")),deadline);JSONObject meta=RuntimeFiles.object(file);
            RuntimeDevice device=RuntimeDevice.detect(context);JSONObject instance=NativeInstances.create("Compatibility check",mc,(int)Math.max(1536,Math.min(3072,device.ramMb-768))).put("loader","vanilla");
            JSONObject runtime=new MinecraftRuntimeProfile(instance,meta,device,RuntimeManifest.load(context),false,null).value;
            net.spudzware.nativecore.runtime.loader.LoaderMetadata metadata=new net.spudzware.nativecore.runtime.loader.LoaderMetadata(files,new File(filesRoot,"public-loader-metadata"),deadline);
            JSONArray rows=new net.spudzware.nativecore.runtime.loader.LoaderRegistry().availability(mc,"android",runtime,metadata);
            if(quest){if(!new MinecraftVersionFamily(meta).implemented)for(int i=0;i<rows.length();i++)rows.getJSONObject(i).put("vrReason",new MinecraftVersionFamily(meta).pendingReason());/* Discovery never fetches or executes unreviewed mobile JARs. */rows=questProfiles.loaders(mc,rows);}
            JSONObject index=new JSONObject().put("minecraftVersion",mc).put("updatedAt",System.currentTimeMillis()).put("platform",quest?"quest":"android").put("catalogueRevision",selectedManifest.data.optInt("revision")).put("questProfilesRevision",questRevision).put("runtime",runtime).put("loaders",rows);
            RuntimeFiles.write(new File(filesRoot,"runtime-compatibility-index/"+Integer.toHexString(mc.hashCode())+".json"),index);return rows;
        }finally{contentDownload=null;}
    }
    public JSONArray minecraft(boolean force) throws Exception {
        return versionIndex(force).releases;
    }
    public JSONArray snapshots(boolean force)throws Exception {
        return versionIndex(force).snapshots;
    }
    public JSONObject requirements(JSONObject entry) throws Exception {
        try(CatalogHttp http=begin()){String url=entry.getString("url");ContentPolicy.url(url,false);JSONObject metadata=(JSONObject)publicMetadata(http,url);if(!entry.getString("id").equals(metadata.getString("id")))throw new IOException("Minecraft metadata identity mismatch.");int major=ContentPolicy.javaMajor(metadata.has("javaVersion")?metadata.getJSONObject("javaVersion").getInt("majorVersion"):8);return new JSONObject().put("minecraftVersion",metadata.getString("id")).put("javaMajor",major);}
    }
    public JSONObject vrMetadata(JSONObject instance) throws Exception {
        String mc=ContentPolicy.minecraftId(instance.getString("minecraftVersion")),loader=instance.getString("loader");if(!Arrays.asList(ContentPolicy.LOADERS).contains(loader))throw new IOException("Unsupported loader.");
        String url="https://api.modrinth.com/v2/project/wGoQDPN5/version?game_versions="+query(new JSONArray().put(mc).toString())+"&loaders="+query((loader.equals("quilt")?new JSONArray().put("quilt").put("fabric"):new JSONArray().put(loader)).toString());
        try(CatalogHttp http=begin()){JSONArray feed=(JSONArray)publicMetadata(http,url),matches=new JSONArray();for(int i=0;i<feed.length();i++){JSONObject v=feed.getJSONObject(i);if(v.getString("project_id").equals("wGoQDPN5")&&v.optString("version_type").equals("release")&&contains(v.getJSONArray("game_versions"),mc)&&(contains(v.getJSONArray("loaders"),loader)||loader.equals("quilt")&&contains(v.getJSONArray("loaders"),"fabric")))matches.put(v);}
            JSONObject info=new JSONObject().put("minecraftVersion",mc).put("loader",loader).put("matchingPcRelease",matches.length()>0).put("source",metadataStatus()).put("questNativeSupported",false);
            if(matches.length()>0){JSONObject v=release(matches);info.put("version",v.getString("version_number")).put("published",v.getString("date_published")).put("versionId",v.getString("id"));}return info;}
    }
    public JSONObject questVersions(String loader,String model,String abi,boolean openxr,boolean gameJvm,boolean certifiedBridge) throws Exception {return questVersions(loader,model,abi,openxr,gameJvm,certifiedBridge,false);}
    public JSONObject questVersions(String loader,String model,String abi,boolean openxr,boolean gameJvm,boolean certifiedBridge,boolean force) throws Exception {
        JSONArray releases=minecraft(force),compatible=new JSONArray();String manifestSource=metadataStatus();String newestPc=null;int matching=0;
        try(CatalogHttp http=begin()){JSONArray feed=(JSONArray)publicMetadata(http,ProductionConfig.VIVECRAFT_VERSIONS,force);String source=manifestSource.contains("may be outdated")||metadataStatus().contains("may be outdated")?"Version data may be outdated — offline cached Minecraft/Vivecraft metadata":"Current official Minecraft / Vivecraft metadata";
            for(int i=0;i<releases.length();i++){if(cancelled||Thread.currentThread().isInterrupted())throw new IOException("Version request cancelled.");JSONObject entry=releases.getJSONObject(i);String mc=entry.getString("id");JSONArray matches=new JSONArray();
                for(int j=0;j<feed.length();j++){JSONObject v=feed.getJSONObject(j);if(v.optString("project_id").equals("wGoQDPN5")&&v.optString("version_type").equals("release")&&contains(v.getJSONArray("game_versions"),mc)&&(contains(v.getJSONArray("loaders"),loader)||loader.equals("quilt")&&contains(v.getJSONArray("loaders"),"fabric")))matches.put(v);}
                if(matches.length()==0)continue;matching++;if(newestPc==null)newestPc=mc;
                // A desktop release cannot supply the missing native game bridge.
                // Fetch per-version Java requirements only for an actual bridge.
                if(!gameJvm||!certifiedBridge)continue;
                JSONObject req=requirements(entry);VRCompatibilityResolver.Result result=VRCompatibilityResolver.resolve("quest",mc,loader,model,abi,req.getInt("javaMajor"),768,true,openxr,gameJvm,certifiedBridge);
                if(QuestVersionPolicy.usable(result)){JSONObject v=release(matches);compatible.put(new JSONObject().put("minecraftVersion",mc).put("loader",loader).put("javaMajor",req.getInt("javaMajor")).put("vivecraftVersion",v.getString("version_number")).put("vrResult",result.name()));}
                if(compatible.length()>=24)break;
            }
            return new JSONObject().put("compatible",compatible).put("matchingPcVersions",matching).put("latestPcMinecraft",newestPc==null?JSONObject.NULL:newestPc).put("source",source).put("runtimeAvailable",gameJvm&&certifiedBridge&&openxr).put("latestOfficialRelease",latestRelease).put("latestSnapshot",latestSnapshot).put("latestOfficialHasVivecraft",latestRelease.equals(newestPc)).put("officialReleases",releases);
        }
    }
    public JSONObject search(String text,String type,String minecraft,String loader,int offset) throws Exception {
        if(text.length()>120||offset<0||offset>10000||!Arrays.asList("mod","modpack").contains(type)||!Arrays.asList(ContentPolicy.LOADERS).contains(loader))throw new IOException("Invalid search filters.");
        JSONArray facets=new JSONArray().put(new JSONArray().put("project_type:"+type));if(!minecraft.isEmpty())facets.put(new JSONArray().put("versions:"+minecraft));
        if(!loader.equals("vanilla"))facets.put(loader.equals("quilt")?new JSONArray().put("categories:quilt").put("categories:fabric"):new JSONArray().put("categories:"+loader));
        try(CatalogHttp http=begin()){return (JSONObject)http.json("https://api.modrinth.com/v2/search?query="+query(text)+"&facets="+query(facets.toString())+"&limit=12&offset="+offset+"&index=relevance");}
    }
    private JSONArray versions(CatalogHttp http,String project,String mc,String loader) throws Exception {
        return (JSONArray)http.json("https://api.modrinth.com/v2/project/"+ContentPolicy.id(project)+"/version?game_versions="+query(new JSONArray().put(mc).toString())+"&loaders="+query((loader.equals("quilt")?new JSONArray().put("quilt").put("fabric"):new JSONArray().put(loader)).toString()));
    }
    private static JSONObject release(JSONArray versions) throws Exception {
        if(versions.length()==0)throw new IOException("No release matches this Minecraft version and loader.");
        JSONObject best=null;for(int i=0;i<versions.length();i++){JSONObject candidate=versions.getJSONObject(i);boolean stable=candidate.optString("version_type").equals("release"),oldStable=best!=null&&best.optString("version_type").equals("release");if(best==null||stable&&!oldStable||stable==oldStable&&candidate.optString("date_published").compareTo(best.optString("date_published"))>0)best=candidate;}return best;
    }
    public JSONObject plan(JSONObject instance,String project,boolean pack) throws Exception {
        if(pack)return packPlan(instance,project);try(CatalogHttp http=begin()){JSONArray files=new JSONArray();Map<String,String> visited=new HashMap<>();resolve(http,instance,project,null,pack,visited,files,System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(3));return new JSONObject().put("instanceId",instance.getString("id")).put("minecraftVersion",instance.getString("minecraftVersion")).put("loader",instance.getString("loader")).put("pack",pack).put("quest",quest).put("loaderVersion",instance.optString("loaderVersion")).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance)).put("files",files);}
    }
    private void resolve(CatalogHttp http,JSONObject instance,String project,String versionId,boolean pack,Map<String,String> visited,JSONArray plan,long deadline) throws Exception {
        if(System.nanoTime()>deadline||Thread.currentThread().isInterrupted())throw new IOException("Dependency review timed out or cancelled.");
        String mc=instance.getString("minecraftVersion"),loader=instance.getString("loader");
        JSONArray candidates=versionId==null?versions(http,project,mc,loader):new JSONArray().put((JSONObject)http.json("https://api.modrinth.com/v2/version/"+ContentPolicy.id(versionId)));
        JSONObject version=quest?QuestModCompatibility.load(context).installCandidate(instance,candidates,versionId!=null):versionId==null?release(candidates):candidates.getJSONObject(0);
        String id=version.getString("project_id");ContentPolicy.id(id);if(project!=null&&!project.equals(id))throw new IOException("Dependency identity mismatch.");if(visited.containsKey(id)){if(!visited.get(id).equals(version.getString("id")))throw new IOException("Required dependencies select incompatible versions of the same project.");return;}if(visited.size()>=32)throw new IOException("Dependency plan exceeds 32 projects.");visited.put(id,version.getString("id"));
        if(!contains(version.getJSONArray("game_versions"),mc)||!(contains(version.getJSONArray("loaders"),loader)||loader.equals("quilt")&&contains(version.getJSONArray("loaders"),"fabric")))throw new IOException("Dependency has a different version or loader.");
        JSONObject details=(JSONObject)http.json("https://api.modrinth.com/v2/project/"+id);
        if(!details.getString("project_type").equals(pack?"modpack":"mod")||details.optString("client_side").equals("unsupported"))throw new IOException("Project is not usable on the client side.");
        JSONArray dependencies=version.optJSONArray("dependencies");if(dependencies!=null)for(int i=0;i<dependencies.length();i++){
            JSONObject dependency=dependencies.getJSONObject(i);String kind=dependency.getString("dependency_type");
            if(kind.equals("incompatible")){JSONArray installed=instance.optJSONArray("mods");if(installed!=null)for(int j=0;j<installed.length();j++)if(installed.getJSONObject(j).optBoolean("enabled",true)&&(installed.getJSONObject(j).optString("projectId").equals(dependency.optString("project_id"))||installed.getJSONObject(j).optString("versionId").equals(dependency.optString("version_id"))))throw new IOException("Known conflict with an installed mod; disable it before staging.");}
            if(kind.equals("required")){String depProject=dependency.optString("project_id",null),depVersion=dependency.optString("version_id",null);if(dependency.isNull("project_id"))depProject=null;if(dependency.isNull("version_id"))depVersion=null;
                if(depProject==null&&depVersion==null)throw new IOException("Required dependency cannot be resolved automatically.");resolve(http,instance,depProject,depVersion,false,visited,plan,deadline);}
        }
        JSONArray downloads=version.getJSONArray("files");JSONObject file=null;for(int i=0;i<downloads.length();i++){JSONObject f=downloads.getJSONObject(i);if(file==null||f.optBoolean("primary"))file=f;if(f.optBoolean("primary"))break;}
        if(file==null)throw new IOException("Project has no download.");String name=ContentPolicy.fileName(file.getString("filename"));if(!(pack?name.endsWith(".mrpack"):name.endsWith(".jar")))throw new IOException("Unsupported project file type.");
        String sha=file.getJSONObject("hashes").getString("sha512");if(!sha.matches("[a-f0-9]{128}"))throw new IOException("SHA-512 is missing.");ContentPolicy.url(file.getString("url"),true);
        plan.put(new JSONObject().put("projectId",id).put("versionId",version.getString("id")).put("name",details.getString("title")).put("version",version.getString("version_number")).put("filename",id+"-"+name).put("url",file.getString("url")).put("sha512",sha).put("pack",pack).put("iconUrl",ContentArtwork.icon(details)).put("bannerUrl",ContentArtwork.image(details,pack)).put("description",details.optString("description")).put("minecraftVersion",mc).put("loader",loader).put("size",file.optLong("size",-1)).put("clientSide",details.optString("client_side","unknown")).put("provider","Modrinth").put("releaseChannel",version.optString("version_type")).put("published",version.optString("date_published")).put("questCompatibility",quest?QuestModCompatibility.load(context).installationStatus(instance,version):"UNVERIFIED").put("dependencies",version.optJSONArray("dependencies")==null?new JSONArray():version.getJSONArray("dependencies")));
    }
    private static boolean contains(JSONArray values,String value){for(int i=0;i<values.length();i++)if(value.equals(values.optString(i)))return true;return false;}
    private File directory(String id) throws Exception {UUID.fromString(id);File folder=new File(root,id);if(!folder.isDirectory()&&!folder.mkdirs())throw new IOException("Content storage unavailable.");return folder;}
    private JSONObject current(String id) throws Exception {JSONArray all=instances.read();for(int i=0;i<all.length();i++)if(id.equals(all.getJSONObject(i).getString("id")))return all.getJSONObject(i);throw new IOException("Instance no longer exists.");}
    /** Installs actual client files in this immutable instance; selection is checked again before commit. */
    public synchronized void install(JSONObject plan)throws Exception {install(plan,null);}
    public synchronized void install(JSONObject plan,RuntimeFiles.Progress progress)throws Exception {
        NativeOperations.run(filesRoot,plan,progress,this::cancel,p->{installOperation(plan,p);return null;});
    }
    private void installOperation(JSONObject plan,RuntimeFiles.Progress progress)throws Exception {
        long contentBytes=0;JSONArray contentFiles=plan.getJSONArray("files");for(int i=0;i<contentFiles.length();i++){long size=contentFiles.getJSONObject(i).optLong("size",-1);contentBytes=Math.addExact(contentBytes,size>0?size:128L*1024*1024);}StorageGuard.require(filesRoot,Math.multiplyExact(contentBytes,3));
        JSONObject target=instances.get(plan.getString("instanceId"));if(quest){QuestModCompatibility policy=QuestModCompatibility.load(context);JSONArray items=plan.getJSONArray("files");for(int i=0;i<items.length();i++)policy.requireAllowed(target,items.getJSONObject(i),null);}File saved=new File(instances.directory(target.getString("id")),"runtime4010/available/version.json");if(saved.isFile()&&RuntimeFiles.object(saved).optString("id").equals(target.getString("minecraftVersion")))plan.put("requiredJava",MinecraftMetadata.javaMajor(RuntimeFiles.object(saved)));else{JSONArray releases=minecraft();JSONObject entry=null;for(int n=0;n<releases.length();n++)if(target.getString("minecraftVersion").equals(releases.getJSONObject(n).optString("id")))entry=releases.getJSONObject(n);if(entry==null)throw new IOException("Official Java requirements unavailable; existing content preserved.");plan.put("requiredJava",requirements(entry).getInt("javaMajor"));}
        try(RuntimeFiles files=new RuntimeFiles(new File(filesRoot,"minecraft-runtime-cache/artifacts"),progress,path->context.getAssets().open(path))){contentDownload=files;contentInstaller().install(plan,files);}finally{contentDownload=null;}
    }
    private InstanceContentInstaller contentInstaller()throws Exception{return new InstanceContentInstaller(instances,filesRoot,!quest?null:(next,transaction)->{try(SpudzwareMinecraftRuntime runtime=new SpudzwareMinecraftRuntime(context,instances,true)){runtime.stageContentChange(next,transaction);}},quest?QuestModCompatibility.load(context):null);}
    public synchronized void toggle(String instanceId,String project)throws Exception {contentInstaller().toggle(instanceId,project,false);}
    public synchronized void uninstall(String instanceId,String project)throws Exception {contentInstaller().toggle(instanceId,project,true);}
    private JSONObject packPlan(JSONObject instance,String project)throws Exception {return planPack(instance,project,false);}
    public JSONObject planPack(JSONObject instance,String project,boolean prereleases)throws Exception {
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(3);
        try(CatalogHttp http=begin();RuntimeFiles files=new RuntimeFiles(new File(filesRoot,"minecraft-runtime-cache/artifacts"),null,path->context.getAssets().open(path))){
            contentDownload=files;JSONObject details=(JSONObject)http.json("https://api.modrinth.com/v2/project/"+ContentPolicy.id(project));if(!details.getString("project_type").equals("modpack")||details.optString("client_side").equals("unsupported"))throw new IOException("Not a client modpack project.");
            JSONArray feed=(JSONArray)http.json("https://api.modrinth.com/v2/project/"+ContentPolicy.id(project)+"/version");List<JSONObject> candidates=ModpackReleasePolicy.candidates(feed,prereleases);JSONArray official=minecraft();RuntimeDevice device=RuntimeDevice.detect(context);String unavailable=quest
                ?"No eligible pack release declares a supported Minecraft version and Quest loader."
                :"No stable release has a compatible Android runtime.";int archives=0;
            for(JSONObject version:candidates){files.check(deadline);if(!version.getString("project_id").equals(details.getString("id")))throw new IOException("Modpack release identity mismatch.");
                // Skip unavailable runtime generations before downloading a potentially large archive.
                boolean potential=false;JSONArray gameVersions=version.getJSONArray("game_versions"),loaders=version.getJSONArray("loaders");
                for(int g=0;g<gameVersions.length()&&!potential;g++)for(int l=0;l<loaders.length()&&!potential;l++){
                    String mc=gameVersions.getString(g),type=loaders.getString(l);if(!Arrays.asList(ContentPolicy.LOADERS).contains(type))continue;
                    JSONObject entry=findOfficial(official,mc);
                    if(entry!=null&&(!quest||ModpackReleasePolicy.questLoader(type)))
                        potential=new MinecraftVersionFamily(packMetadata(entry,files,deadline)).implemented;
                }
                if(!potential)continue;if(++archives>4)break;
                JSONObject download=ModpackReleasePolicy.archive(version);String sha=download.getJSONObject("hashes").getString("sha512");RuntimeFiles.algorithm(sha);String questFilename=quest?ModpackReleasePolicy.questArchiveStorageName(sha):null;File archive=files.fetch(new JSONObject().put("url",download.getString("url")).put("checksum",sha).put("size",download.getLong("size")),deadline);JSONObject req;
                try{
                    req=ModpackImport.review(archive);
                    if(quest&&!ModpackReleasePolicy.matchesReleaseRequirements(version,req))
                        throw new IOException("The pack archive declares Minecraft "+req.getString("minecraftVersion")+" / "+req.getString("loader")+" but its release listing disagrees.");
                    req.put("name",details.getString("title"));
                    packRuntimeProfile(req,official,files,deadline,quest,device);
                }
                catch(IOException unsupported){files.check(deadline);unavailable=unsupported.getMessage();continue;}
                String filename=quest?questFilename:ContentPolicy.fileName(details.getString("id")+"-"+download.getString("filename"));
                JSONObject item=new JSONObject().put("projectId",version.getString("project_id")).put("versionId",version.getString("id")).put("name",details.getString("title")).put("version",version.getString("version_number")).put("filename",filename).put("url",download.getString("url")).put("sha512",sha).put("size",download.getLong("size")).put("pack",true).put("minecraftVersion",req.getString("minecraftVersion")).put("loader",req.getString("loader")).put("iconUrl",ContentArtwork.icon(details)).put("bannerUrl",ContentArtwork.image(details,true)).put("description",details.optString("description"));
                JSONArray existing=packInstances(details.getString("id"));return new JSONObject().put("instanceId",instance==null?"":instance.getString("id")).put("minecraftVersion",instance==null?req.getString("minecraftVersion"):instance.getString("minecraftVersion")).put("loader",instance==null?req.getString("loader"):instance.optString("loader")).put("files",new JSONArray().put(item)).put("pack",true).put("quest",quest).put("autoInstance",true).put("prereleasesEnabled",prereleases).put("existingPackInstances",existing).put("packRequirements",req).put("performanceReview",PackPerformanceReview.inspect(req,false));
            }
            throw new IOException(quest?"Modpack could not be prepared for Quest: "+unavailable:unavailable);
        }finally{contentDownload=null;}
    }
    public JSONObject questRuntimeRecipe(String mc,String type,String version)throws Exception{
        if(!quest)throw new IOException("Standalone VR runtime resolution requires Quest");
        try(RuntimeFiles files=new RuntimeFiles(new File(filesRoot,"minecraft-runtime-cache/artifacts"),null,path->context.getAssets().open(path))){
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(90);JSONObject entry=findOfficial(versionIndex(false).all,mc);if(entry==null)throw new IOException("Selected Minecraft version is absent from the saved official index");JSONObject minecraft=packMetadata(entry,files,deadline);RuntimeManifest manifest=RuntimeManifest.load(context);JSONObject cached=SpudzwareVrRuntime.cachedRecipe(context,mc,type,version,manifest,minecraft);if(cached!=null){cached.put("storageEstimate",RuntimeStorage.estimate(minecraft,manifest.java(cached.getJSONObject("javaRuntime").getInt("majorVersion"),"arm64-v8a"),filesRoot,new File(filesRoot,"minecraft-runtime-cache")));return cached;}LoaderMetadata metadata=new LoaderMetadata(files,new File(filesRoot,"minecraft-runtime-cache/loader-metadata"),deadline);ResolvedLoader loader=new LoaderRegistry().resolve(type,mc,version,metadata);cached=SpudzwareVrRuntime.cachedRecipe(context,mc,type,loader.version,manifest,minecraft);if(cached!=null){cached.put("storageEstimate",RuntimeStorage.estimate(minecraft,manifest.java(cached.getJSONObject("javaRuntime").getInt("majorVersion"),"arm64-v8a"),filesRoot,new File(filesRoot,"minecraft-runtime-cache")));return cached;}JSONObject target=NativeInstances.create("Exact Quest VR composition",mc,2048).put("loader",type).put("loaderVersion",loader.version);QuestVrRuntimeProfile profile=new SpudzwareVrRuntime(context,RuntimeManifest.load(context),QuestVersionManifest.current(context)).resolve(target,minecraft,loader,metadata);profile.recipe.put("storageEstimate",RuntimeStorage.estimate(minecraft,manifest.java(profile.value.getInt("javaVersion"),"arm64-v8a"),filesRoot,new File(filesRoot,"minecraft-runtime-cache")));SpudzwareVrRuntime.cacheRecipe(context,profile);return profile.recipe;
        }
    }
    private static JSONObject findOfficial(JSONArray versions,String mc)throws Exception {for(int i=0;i<versions.length();i++)if(mc.equals(versions.getJSONObject(i).optString("id")))return versions.getJSONObject(i);return null;}
    private JSONObject packMetadata(JSONObject entry,RuntimeFiles files,long deadline)throws Exception {String sha=entry.getString("sha1");if(!RuntimeFiles.algorithm(sha).equals("SHA-1"))throw new IOException("Official Minecraft metadata pin missing.");JSONObject data=RuntimeFiles.object(files.fetch(new JSONObject().put("url",entry.getString("url")).put("checksum",sha),deadline));if(!entry.getString("id").equals(data.getString("id")))throw new IOException("Minecraft metadata identity mismatch.");return data;}
    private JSONObject packRuntimeProfile(JSONObject req,JSONArray official,RuntimeFiles files,long deadline,boolean enableVr,RuntimeDevice device)throws Exception {
        if(quest&&enableVr&&!ModpackReleasePolicy.questLoader(req.getString("loader")))
            throw new IOException("This pack requires "+req.getString("loader")+". Quest VR supports Fabric, Forge, NeoForge and Quilt where a compatible runtime is available.");
        JSONObject entry=findOfficial(official,req.getString("minecraftVersion"));if(entry==null)throw new IOException("The pack's exact Minecraft release is absent from the official release list.");JSONObject metadata=packMetadata(entry,files,deadline);JSONObject target=NativeInstances.create("Modpack compatibility review",req.getString("minecraftVersion"),device.ramMb>=6144?2048:1536).put("loader",req.getString("loader")).put("loaderVersion",req.optString("loaderVersion"));JSONObject recipe=null;
        if(quest&&enableVr){recipe=new QuestProfileStore(context,instances).profile(req.getString("minecraftVersion"),req.getString("loader"),QuestVersionManifest.current(context));if(recipe!=null&&"BROKEN".equals(recipe.optString("status")))throw new IOException("This Minecraft and loader recipe was revoked on Quest.");if(!QuestVRCompatibilityResolver.selectable(recipe)||!recipe.optString("loaderVersion").equals(req.optString("loaderVersion"))){JSONObject cached=SpudzwareVrRuntime.cachedRecipe(context,req.getString("minecraftVersion"),req.getString("loader"),req.optString("loaderVersion"),RuntimeManifest.load(context),metadata);if(QuestVRCompatibilityResolver.selectable(cached))recipe=cached;}if(!QuestVRCompatibilityResolver.selectable(recipe)||!recipe.optString("loaderVersion").equals(req.optString("loaderVersion"))){LoaderMetadata loaderMetadata=new LoaderMetadata(files,new File(context.getFilesDir(),"minecraft-runtime-cache/loader-metadata"),deadline);ResolvedLoader resolved=new LoaderRegistry().resolve(req.getString("loader"),req.getString("minecraftVersion"),req.optString("loaderVersion"),loaderMetadata);QuestVrRuntimeProfile composed=new SpudzwareVrRuntime(context,RuntimeManifest.load(context),QuestVersionManifest.current(context)).resolve(target,metadata,resolved,loaderMetadata);recipe=composed.recipe;SpudzwareVrRuntime.cacheRecipe(context,composed);}if(!QuestVRCompatibilityResolver.selectable(recipe))throw new IOException("Quest VR runtime is "+recipe.optString("status")+": "+recipe.optString("failureReason"));target=QuestVRCompatibilityResolver.select(target,recipe,"MANUAL");}
        MinecraftRuntimeProfile profile=new MinecraftRuntimeProfile(target,metadata,device,RuntimeManifest.load(context),quest&&enableVr,recipe);if(!profile.complete)throw new IOException("Modpack runtime unavailable: "+profile.value.getJSONArray("missingComponents"));return recipe;
    }
    public JSONArray packInstances(String project)throws Exception {JSONArray out=new JSONArray(),all=instances.read();for(int i=0;i<all.length();i++){JSONObject p=all.getJSONObject(i);boolean found=project.equals(p.optString("modpackProjectId"));JSONArray mods=p.optJSONArray("mods");if(mods!=null)for(int j=0;j<mods.length();j++){JSONObject m=mods.getJSONObject(j);found|=m.optBoolean("pack")&&project.equals(m.optString("projectId"));}if(found)out.put(new JSONObject().put("id",p.getString("id")).put("name",p.getString("name")).put("minecraftVersion",p.getString("minecraftVersion")).put("loader",p.getString("loader")).put("loaderVersion",p.optString("loaderVersion")));}return out;}
    private volatile SpudzwareMinecraftRuntime packRuntime;
    protected SpudzwareMinecraftRuntime packRuntimeEngine()throws Exception {return new SpudzwareMinecraftRuntime(context,instances,quest);}
    /** New dedicated instance by default. Failed/cancelled work is retained for resume, never selected as READY. */
    public synchronized JSONObject installPackRuntime(JSONObject reviewed,boolean owned,RuntimeFiles.Progress progress)throws Exception {
        return NativeOperations.run(filesRoot,reviewed,progress,this::cancel,p->installPackRuntimeOperation(reviewed,owned,p));
    }
    public synchronized JSONObject registerPack(JSONObject reviewed)throws Exception {return PackInstanceRegistration.register(instances,reviewed,quest?net.spudzware.nativecore.runtime.QuestMemoryLimit.DEFAULT_MB:(RuntimeDevice.detect(context).ramMb>=6144?2048:1536));}
    private JSONObject installPackRuntimeOperation(JSONObject reviewed,boolean owned,RuntimeFiles.Progress progress)throws Exception {
        JSONObject target=registerPack(reviewed);String id=target.getString("id");JSONObject plan=new JSONObject(reviewed.toString()),req=plan.getJSONObject("packRequirements"),item=plan.getJSONArray("files").getJSONObject(0);boolean useVr=quest&&plan.optBoolean("enableVr",false),reviewedFml=useVr&&PackInstanceRegistration.reviewedFml(plan);JSONObject recipe=null;
        try{
            if(!owned)throw new IOException("Java ownership required: Microsoft can remain connected. Verify Java Edition ownership before installing the complete runtime.");
            target.put("modpackInstallState","INSTALLING");instances.replace(id,target);
            if(!quest||useVr)try(RuntimeFiles files=new RuntimeFiles(new File(filesRoot,"minecraft-runtime-cache/artifacts"),progress,path->context.getAssets().open(path))){contentDownload=files;recipe=packRuntimeProfile(req,minecraft(),files,System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(2),useVr,RuntimeDevice.detect(context));}finally{contentDownload=null;}
            if(useVr&&recipe!=null){if(recipe.optString("status").equals("EXPERIMENTAL")&&!plan.optBoolean("acceptExperimentalVr"))throw new IOException("This exact modpack VR runtime is EXPERIMENTAL; review and accept it before installing.");target=QuestVRCompatibilityResolver.select(instances.get(id),recipe,"MANUAL");target.put("modpackInstallState","INSTALLING");instances.replace(id,target);}
            // Recheck the committed archive on a runtime-only retry; preserve player-edited content.
            if(reviewedFml&&verifiedPackContent(target,plan)){
                if(progress!=null)progress.update("Installed modpack files retained · setting up the VR runtime",1,1);
            }else{
                if(target.optBoolean("modpackContentReady")){
                    target.put("modpackContentReady",false);
                    instances.replace(id,target);
                }
                PackStaging.discard(instances,id);
                install(plan,progress);
                target=instances.get(id);
            }
            if(quest&&!useVr){target.put("modpackInstallState","CONTENT READY").put("modpackReleaseId",item.getString("versionId"));instances.replace(id,target);return target;}
            try(SpudzwareMinecraftRuntime runtime=packRuntimeEngine()){packRuntime=runtime;JSONObject official=findOfficial(minecraft(),target.getString("minecraftVersion"));if(official==null)throw new IOException("Exact official Minecraft release unavailable.");
                boolean existingRuntime=false;try{runtime.verifyLocal(target,progress);existingRuntime=true;}catch(Exception needsInstall){if(Thread.currentThread().isInterrupted())throw needsInstall;}
                if(!existingRuntime){if(reviewedFml)runtime.prepareReviewedPack(target,official,true,progress,recipe);else{runtime.preflight(target,official,progress);runtime.prepare(target,official,true,progress);}}JSONObject installed=instances.get(id);runtime.verifyLocal(installed,progress);installed.put("modpackInstallState","READY").put("modpackReleaseId",item.getString("versionId"));instances.replace(id,installed);return installed;
            }finally{packRuntime=null;}
        }catch(Exception failure){JSONObject partial=instances.get(id);partial.put("modpackInstallState",failure instanceof PackStaging.Attention?"NEEDS ATTENTION":NativeOperations.stopState());instances.replace(id,partial);throw failure;}
    }
    private boolean verifiedPackContent(JSONObject instance,JSONObject plan)throws Exception {
        JSONObject record=PackInstanceRegistration.committedPack(instance,plan);
        if(record==null)return false;
        String id=instance.getString("id");
        File root=instances.directory(id);
        if("content".equals(InstanceTransaction.pendingKind(root)))return false;
        String relative=record.optString("sourcePath");
        if(!relative.startsWith("content/packs/"))return false;
        File archive=RuntimeFiles.safe(root,relative);
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(2);
        if(!archive.isFile()||!record.getString("sha512").equals(RuntimeFiles.digest(archive,"SHA-512",deadline)))return false;
        File game=instances.gameDirectory(id);
        JSONObject installed=record.getJSONObject("packFiles");
        for(Iterator<String> it=installed.keys();it.hasNext();){
            String path=ModpackImport.path(it.next());
            if(!path.startsWith("mods/")&&!RuntimeFiles.safe(game,path).isFile())return false;
        }
        return true;
    }

    public static boolean packMatches(JSONObject plan,JSONObject instance){JSONObject requirements=plan.optJSONObject("packRequirements");return requirements==null||instance!=null&&requirements.optString("minecraftVersion").equals(instance.optString("minecraftVersion"))&&requirements.optString("loader").equals(instance.optString("loader"))&&requirements.optString("loaderVersion").equals(instance.optString("loaderVersion"));}
    /** Called only after the UI explicitly chooses a new instance or consents to changing the current one. */
    public synchronized JSONObject retargetPack(JSONObject plan,boolean createNew)throws Exception {
        JSONObject old=instances.get(plan.getString("instanceId"));QuestVRCompatibilityResolver.requireReviewTarget(plan,old);JSONObject req=plan.getJSONObject("packRequirements");String loader=req.getString("loader");if(!Arrays.asList(ContentPolicy.LOADERS).contains(loader))throw new IOException("This pack requires "+loader+"; its Android/Quest runtime adapter is pending. Existing instances preserved.");
        JSONObject target=createNew?NativeInstances.create(req.optString("name","Modpack").substring(0,Math.min(64,req.optString("name","Modpack").length())),req.getString("minecraftVersion"),Math.max(2048,old.optInt("ramMb",2048))):new JSONObject(old.toString());
        try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(old.getString("id")))){
            target.put("minecraftVersion",req.getString("minecraftVersion")).put("loader",loader).put("loaderVersion",req.optString("loaderVersion")).put("versionMode","MANUAL").put("loaderMode","MANUAL");
            if(!createNew){JSONArray mods=target.optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++){JSONObject m=mods.getJSONObject(i);if(!target.getString("minecraftVersion").equals(m.optString("minecraftVersion"))||!loader.equals(m.optString("loader")))m.put("enabled",false);}}
            if(quest){target.put("vr",new JSONObject().put("enabled",true));JSONObject recipe=QuestVersionManifest.load(context).profile(req.getString("minecraftVersion"),loader);if(recipe!=null&&recipe.optString("loaderVersion").equals(req.optString("loaderVersion")))target=QuestVRCompatibilityResolver.select(target,recipe,"MANUAL");else{target.remove("questStack");target.getJSONObject("platformCompatibility").put("quest","SUPPORT PENDING: no matching verified VR recipe");}}
            if(createNew)instances.add(target);else instances.replace(target.getString("id"),target);instances.select(target.getString("id"));
        }
        JSONObject retargeted=new JSONObject(plan.toString());return retargeted.put("instanceId",target.getString("id")).put("minecraftVersion",target.getString("minecraftVersion")).put("loader",target.getString("loader"));
    }
    public void repairContent(String id,RuntimeFiles.Progress progress)throws Exception {JSONObject instance=instances.get(id);JSONArray stored=instance.optJSONArray("mods"),files=new JSONArray();boolean pack=false;if(stored!=null)for(int i=0;i<stored.length();i++){JSONObject m=stored.getJSONObject(i);if(m.has("fromPack")||!m.has("url"))continue;if(m.optBoolean("pack")||m.optBoolean("enabled")){files.put(new JSONObject(m.toString()));pack|=m.optBoolean("pack");}}if(files.length()==0)throw new IOException("No managed downloadable content to repair.");JSONObject plan=new JSONObject().put("instanceId",id).put("minecraftVersion",instance.getString("minecraftVersion")).put("loader",instance.getString("loader")).put("files",files).put("pack",pack).put("quest",quest).put("acceptUnknownCompatibility",true);if(stored!=null)for(int i=0;i<stored.length();i++)if(stored.getJSONObject(i).optBoolean("pack"))plan.put("includeOptionalFiles",stored.getJSONObject(i).optBoolean("includeOptionalFiles"));install(plan,progress);}
    public JSONObject updatePlan(JSONObject instance) throws Exception {
        JSONArray all=new JSONArray(),mods=instance.optJSONArray("mods");Map<String,JSONObject> unique=new LinkedHashMap<>();JSONObject packReview=null;int reviewedCount=0;long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(3);
        // A pack update may need a different instance. Keep individual mod updates out of that pack's plan.
        if(quest&&mods!=null)for(int i=0;i<mods.length();i++){
            JSONObject installed=mods.getJSONObject(i);
            if(!installed.optBoolean("pack")||!installed.has("url")||installed.optString("provider").equalsIgnoreCase("CurseForge"))continue;
            JSONObject latest=plan(instance,installed.getString("projectId"),true);
            if(!latest.getJSONArray("files").getJSONObject(0).getString("versionId").equals(installed.getString("versionId")))return latest;
        }
        if(mods!=null)for(int i=0;i<mods.length();i++){if(System.nanoTime()>deadline||Thread.currentThread().isInterrupted() )throw new IOException("Update review timed out.");JSONObject installed=mods.getJSONObject(i);if(quest&&installed.optBoolean("pack")||installed.has("fromPack")||installed.optBoolean("manual")||installed.optString("provider").equalsIgnoreCase("CurseForge")||!installed.has("url"))continue;if(++reviewedCount>64)throw new IOException("Update review exceeds 64 catalog projects.");JSONObject next=plan(instance,installed.getString("projectId"),installed.optBoolean("pack"));JSONArray files=next.getJSONArray("files");if(!files.getJSONObject(files.length()-1).getString("versionId").equals(installed.getString("versionId"))){if(next.optBoolean("pack"))packReview=next;for(int j=0;j<files.length();j++){JSONObject item=files.getJSONObject(j),old=unique.get(item.getString("projectId"));if(old!=null&&!old.getString("versionId").equals(item.getString("versionId")))throw new IOException("Updates contain a dependency version conflict.");unique.put(item.getString("projectId"),item);}}}
        for(JSONObject item:unique.values())all.put(item);JSONObject result=new JSONObject().put("instanceId",instance.getString("id")).put("minecraftVersion",instance.getString("minecraftVersion")).put("loader",instance.getString("loader")).put("files",all).put("pack",packReview!=null).put("quest",quest);
        if(packReview!=null)result.put("packRequirements",packReview.getJSONObject("packRequirements"));return result;
    }
    public void cancel(){SpudzwareMinecraftRuntime pack=packRuntime;if(pack!=null)pack.cancel();cancelled=true;RuntimeFiles download=contentDownload;if(download!=null)download.cancel();CatalogHttp http=active;if(http!=null)http.cancel();}
    @Override public void close(){cancel();}
}
