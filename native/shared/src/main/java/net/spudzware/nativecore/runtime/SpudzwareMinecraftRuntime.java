package net.spudzware.nativecore.runtime;

import android.content.Context;
import net.spudzware.nativecore.*;
import org.json.*;
import net.spudzware.nativecore.runtime.loader.*;
import net.spudzware.nativecore.runtime.vr.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipFile;

/** One app-managed Java/client/assets/loader/renderer pipeline used by phone and standalone Quest. */
public class SpudzwareMinecraftRuntime implements AutoCloseable {
    protected final Context context;protected final NativeInstances instances;public final boolean quest;
    protected final RuntimeDevice device;protected final RuntimeManifest manifest;protected final File cache,nativeDir,filesRoot;
    private volatile RuntimeFiles active;
    private volatile InstallProgress installProgress;private volatile Thread installThread;private volatile String stopRequest="";
    public static String activePhase(String id){SpudzwareMinecraftRuntime owner=INSTALLS.get(id);return owner==null||owner.installProgress==null?"":owner.stopRequest.isEmpty()?owner.installProgress.phase():owner.stopRequest.equals("PAUSED")?"PAUSING":"CANCELLING";}
    private static final java.util.concurrent.ConcurrentMap<String,SpudzwareMinecraftRuntime> INSTALLS=new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<String,String> verified=new java.util.concurrent.ConcurrentHashMap<>();
    private volatile String installing="";private final java.util.concurrent.ConcurrentHashMap<String,JSONObject> receiptCache=new java.util.concurrent.ConcurrentHashMap<>();private final java.util.concurrent.ConcurrentHashMap<String,String> receiptKeys=new java.util.concurrent.ConcurrentHashMap<>();
    public SpudzwareMinecraftRuntime(Context c,NativeInstances instances,boolean quest)throws Exception {this(c,instances,quest,RuntimeDevice.detect(c),catalogue(c),new File(c.getApplicationInfo().nativeLibraryDir));}
    private static RuntimeManifest catalogue(Context c)throws Exception {RuntimeManifest bundled=RuntimeManifest.load(c);JSONObject update=RuntimeCatalogUpdates.saved(c,bundled,QuestVersionManifest.load(c));return update==null?bundled:new RuntimeManifest(update.getJSONObject("runtimeManifest"));}
    protected SpudzwareMinecraftRuntime(Context c,NativeInstances instances,boolean quest,RuntimeDevice device,RuntimeManifest manifest,File nativeDir){this.context=c;this.instances=instances;this.quest=quest;this.device=device;this.manifest=manifest;this.nativeDir=nativeDir;filesRoot=c.getFilesDir();cache=new File(filesRoot,"minecraft-runtime-cache");}
    protected RuntimeFiles downloader(RuntimeFiles.Progress p){return new RuntimeFiles(new File(cache,"artifacts"),p,path->context.getAssets().open(path));}
    private RuntimeFiles.Progress tracked(RuntimeFiles.Progress p){final InstallProgress journal=installProgress;return new RuntimeFiles.Progress(){public void update(String stage,long done,long total){if(journal!=null&&journal.finished())return;if(journal!=null)journal.update(stage,done,total);if(p!=null)p.update(stage,done,total);}public void wire(long bytes){if(journal!=null&&journal.finished())return;if(journal!=null)journal.wire(bytes);if(p!=null)p.wire(bytes);}public void transfer(String id,long network,long size,boolean reused,boolean complete){if(journal!=null&&journal.finished())return;if(journal!=null)journal.transfer(id,network,size,reused,complete);if(p!=null)p.transfer(id,network,size,reused,complete);}};}
    private RuntimeFiles beginDownload(RuntimeFiles.Progress p,JSONObject instance,String generation)throws Exception{if(INSTALLS.putIfAbsent(instance.getString("id"),this)!=null)throw new IOException("This instance already has active installation work.");installThread=Thread.currentThread();stopRequest="";installProgress=new InstallProgress(new File(runtimeBase(instance),"install-progress.json"),instance,quest,generation);return downloader(tracked(p));}

    protected InputStream asset(String path)throws IOException {return context.getAssets().open(path);}
    public File cacheDirectory(){return cache;}
    protected JSONObject recipe(JSONObject instance)throws Exception {if(!quest)return null;QuestVersionManifest current=QuestVersionManifest.current(context);JSONObject retained=instance.optJSONObject("knownGoodStack");if(QuestVRCompatibilityResolver.verified(retained)&&instance.getString("minecraftVersion").equals(retained.optString("minecraftVersion"))&&instance.optString("loader").equals(retained.optString("loaderType"))){QuestRuntimeContract.validate(retained,manifest,null);return new JSONObject(retained.toString());}return current.profile(instance.getString("minecraftVersion"),instance.optString("loader","vanilla"));}
    public File runtimeBase(JSONObject instance)throws Exception {return ManagedRuntimePaths.runtimeBase(instances.directory(instance.getString("id")));}
    public File runtimeDirectory(JSONObject instance)throws Exception {
        File base=runtimeBase(instance),pointer=new File(base,"current.json");if(!pointer.exists())return base;
        String generation=RuntimeFiles.object(pointer).getString("generation");if(!generation.matches("[a-f0-9-]{36}"))throw new IOException("Invalid runtime generation.");return ManagedRuntimePaths.generation(instances.directory(instance.getString("id")),generation);
    }
    public JSONObject savedReceipt(JSONObject instance){try{String id=instance.getString("id");File file=new File(runtimeDirectory(instance),"installed.json");String key=file.getAbsolutePath()+":"+file.lastModified()+":"+file.length();if(key.equals(receiptKeys.get(id)))return receiptCache.get(id);JSONObject receipt=RuntimeFiles.object(file);receiptCache.put(id,receipt);receiptKeys.put(id,key);return receipt;}catch(Exception e){return null;}}
    private String ticket(JSONObject instance,JSONObject receipt)throws Exception {return selectionFingerprint(instance)+":"+receipt.optString("generation","legacy")+":"+new File(runtimeDirectory(instance),"installed.json").lastModified();}
    public JSONObject installed(JSONObject instance){try{if(incompletePack(instance))return null;JSONObject r=savedReceipt(instance);return r!=null&&ticket(instance,r).equals(verified.get(instance.getString("id")))&&selectionFingerprint(instance).equals(r.optString("selectionFingerprint"))?r:null;}catch(Exception e){return null;}}
    private static boolean incompletePack(JSONObject instance){return !instance.optString("modpackProjectId").isEmpty()&&!instance.optString("modpackInstallState").equals("READY");}
    private static void requirePackStageReady(JSONObject instance)throws IOException {if(incompletePack(instance)&&!instance.optBoolean("modpackContentReady"))throw new IOException("Required modpack content is still pending. Resume the pack job before runtime installation or final validation.");}
    public static void requireCompleteContent(JSONObject instance)throws IOException {if(incompletePack(instance))throw new IOException("Resume the modpack installation before PLAY.");}
    public InstanceInstallState state(JSONObject instance){if(instance==null)return InstanceInstallState.NOT_INSTALLED;try{
        if(INSTALLS.containsKey(instance.getString("id"))||NativeOperations.activeInstance(instance.getString("id")))return InstanceInstallState.INSTALLING;
        if(incompletePack(instance))return InstanceInstallState.NOT_INSTALLED;
        JSONObject r=savedReceipt(instance);
        if(r!=null){if(!coreFingerprint(instance).equals(r.optString("coreFingerprint")))return InstanceInstallState.UPDATE_AVAILABLE;if(installed(instance)==null)return InstanceInstallState.REPAIR_REQUIRED;if(r.optInt("schemaVersion")<3||r.optInt("revision")<4014||r.getJSONObject("profile").optInt("catalogueRevision")!=manifest.data.optInt("revision"))return InstanceInstallState.UPDATE_AVAILABLE;return InstanceInstallState.INSTALLED;}
        File base=runtimeBase(instance);if(new File(base,"current.json").exists())return InstanceInstallState.BROKEN;
        File profileFile=new File(base,"available/profile.json");if(profileFile.isFile()){JSONObject profile=RuntimeFiles.object(profileFile);if(selectionFingerprint(instance).equals(profile.optString("selectionFingerprint"))&&!profile.optBoolean("complete")&&profile.optInt("catalogueRevision")==manifest.data.optInt("revision"))return InstanceInstallState.UNSUPPORTED;}
        return InstanceInstallState.NOT_INSTALLED;
    }catch(Exception e){return InstanceInstallState.BROKEN;}}
    public boolean resumable(JSONObject instance){if(instance!=null&&incompletePack(instance))return true;try{JSONObject s=RuntimeFiles.object(new File(runtimeBase(instance),"install-state.json"));return selectionFingerprint(instance).equals(s.optString("selectionFingerprint"))&&s.optBoolean("resumable");}catch(Exception e){return false;}}
    public JSONObject progressSnapshot(JSONObject instance){try{SpudzwareMinecraftRuntime owner=INSTALLS.get(instance.getString("id"));if(owner!=null&&owner.installProgress!=null)return owner.installProgress.snapshot(true);return InstallProgress.read(new File(runtimeBase(instance),"install-progress.json"),instance,false);}catch(Exception e){return null;}}
    public static boolean controlInstallation(String id,boolean pause){SpudzwareMinecraftRuntime owner=INSTALLS.get(id);if(owner==null)return false;owner.stopRequest=pause?"PAUSED":"CANCELLED";if(owner.installProgress!=null)owner.installProgress.stopping(pause);RuntimeFiles files=owner.active;if(files!=null)files.cancel();Thread thread=owner.installThread;if(thread!=null)thread.interrupt();return true;}
    public static String progressLabel(JSONObject journal){return journal==null?"SYNCING PROGRESS":journal.optString("controlRequested",journal.optString("status","PREPARING"));}
    /** Discard only the unactivated generation. Shared verified downloads and all game/user folders are kept. */
    public void startOver(JSONObject instance)throws Exception{
        try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(instance.getString("id")))){
            recover(instance);File base=runtimeBase(instance);JSONObject journal;
            try{journal=RuntimeFiles.object(new File(base,"install-state.json"));}catch(Exception absent){journal=new JSONObject();}
            String generation=journal.optString("generation"),current="",previous="";
            File pointerFile=new File(base,"current.json");if(pointerFile.exists()){JSONObject pointer=RuntimeFiles.object(pointerFile);current=pointer.getString("generation");previous=pointer.optString("previous");if(!current.matches("[a-f0-9-]{36}"))throw new IOException("Active runtime record needs repair; staged data was preserved.");}
            if(generation.matches("[a-f0-9-]{36}")&&!generation.equals(current)&&!generation.equals(previous))RuntimeStorage.deleteManagedTree(RuntimeFiles.safe(new File(base,"generations"),generation),System.nanoTime()+TimeUnit.MINUTES.toNanos(1));
            for(String name:new String[]{"install-state.json","install-progress.json"}){File file=new File(base,name);if(file.exists()&&!file.delete())throw new IOException("Cannot clear staged installation status.");}
        }
    }
    public String action(JSONObject instance){return state(instance).action(resumable(instance));}
    public String status(JSONObject instance){if(instance==null)return "Select an instance";InstanceInstallState state=state(instance);if(state==InstanceInstallState.INSTALLED)return "READY · files verified · experimental gameplay";if(state==InstanceInstallState.UNSUPPORTED)return quest?"QUEST VR SUPPORT PENDING":"SUPPORT PENDING";if(state==InstanceInstallState.REPAIR_REQUIRED)return "REPAIR REQUIRED · verify local files";return state.name().replace('_',' ');}
    public JSONObject components(JSONObject instance){JSONObject receipt=installed(instance);try{JSONObject profile=receipt!=null?receipt.getJSONObject("profile"):RuntimeFiles.object(new File(runtimeBase(instance),"available/profile.json"));JSONObject parts=new JSONObject(profile.getJSONObject("runtimeComponents").toString());if(receipt!=null){Iterator<String> names=parts.keys();while(names.hasNext()){String n=names.next();if(!parts.optString(n).equals("NOT_REQUIRED"))parts.put(n,n.equals("VR")?"INSTALLED · "+profile.optString("status"):"VERIFIED_FILES");}}return parts;}catch(Exception e){return new JSONObject();}}
    private void recover(JSONObject instance)throws Exception {File root=instances.directory(instance.getString("id"));String kind=InstanceTransaction.pendingKind(root),token="";if(kind.equals("runtime")){File pointer=new File(runtimeBase(instance),"current.json");if(pointer.isFile())token=RuntimeFiles.object(pointer).optString("transactionToken");}else if(kind.equals("content"))token=instances.get(instance.getString("id")).optString("contentRevision");if(quest&&kind.equals("runtime")&&InstanceTransaction.awaitingValidation(root)&&!token.equals(InstanceTransaction.pendingToken(root))&&canRetryValidation(instance))return;InstanceTransaction.recover(root,token);}
    private JSONObject metadata(JSONObject instance,JSONObject official,RuntimeFiles files,File dir,long deadline)throws Exception {
        if(!instance.getString("minecraftVersion").equals(official.getString("id")))throw new IOException("Official version changed; select it again.");String sha=official.getString("sha1");if(!RuntimeFiles.algorithm(sha).equals("SHA-1"))throw new IOException("Official metadata SHA-1 missing.");
        File path=new File(dir,"version.json");files.install(new JSONObject().put("url",official.getString("url")).put("checksum",sha),path,deadline);JSONObject meta=RuntimeFiles.object(path);if(!meta.getString("id").equals(official.getString("id")))throw new IOException("Official metadata identity mismatch.");
        // Validate required pins before a profile is eligible for installation.
        artifact(meta.getJSONObject("downloads").getJSONObject("client"));artifact(meta.getJSONObject("assetIndex"));meta.getJSONArray("libraries");if(!meta.getString("mainClass").matches("[A-Za-z_$][A-Za-z0-9_.$]+"))throw new IOException("Invalid Minecraft main class.");return meta;
    }
    public MinecraftRuntimeProfile resolve(JSONObject instance,JSONObject official,RuntimeFiles.Progress p)throws Exception {
        try(RuntimeLease instanceLease=RuntimeLease.acquire(instances.directory(instance.getString("id")));RuntimeFiles files=downloader(p)){active=files;long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(90);files.stage("Resolving official version requirements",0,1);File dir=new File(runtimeBase(instance),"available");JSONObject meta=metadata(instance,official,files,dir,deadline);JSONObject stack=recipe(instance);ResolvedLoader selectedLoader=resolveLoader(instance,stack,files,dir,deadline);QuestVrRuntimeProfile vrProfile=quest?resolveVr(instance,meta,selectedLoader,files,deadline):null;if(vrProfile!=null){stack=vrProfile.recipe;selectedLoader=QuestVrBootstrap.effective(selectedLoader,stack);}MinecraftRuntimeProfile profile=runtimeProfile(instance,meta,stack,selectedLoader);profile.value.put("selectionFingerprint",selectionFingerprint(instance));RuntimeFiles.write(new File(dir,"profile.json"),profile.value);return profile;}finally{active=null;}
    }
    public JSONObject prepare(JSONObject selected,JSONObject official,boolean owned,RuntimeFiles.Progress p)throws Exception {
        return prepare(selected,official,owned,p,null);
    }
    public JSONObject prepareReviewedPack(JSONObject selected,JSONObject official,boolean owned,RuntimeFiles.Progress p,JSONObject reviewed)throws Exception {
        String loader=selected.optString("loader");
        if(!quest||reviewed==null||selected.optString("modpackProjectId").isEmpty()||!selected.optBoolean("modpackContentReady")
            ||(!loader.equals("forge")&&!loader.equals("neoforge")))throw new IOException("Reviewed Forge/NeoForge pack installation is not ready.");
        return prepare(selected,official,owned,p,reviewed);
    }
    private JSONObject prepare(JSONObject selected,JSONObject official,boolean owned,RuntimeFiles.Progress p,JSONObject reviewed)throws Exception {
        requirePackStageReady(selected);
        if(!owned)throw new IOException("Connect Microsoft and verify Minecraft Java ownership first.");JSONObject instance=new JSONObject(selected.toString());String id=instance.getString("id");String generation=UUID.randomUUID().toString();File base=runtimeBase(instance),dir=RuntimeFiles.safe(new File(base,"generations"),generation),game=instances.gameDirectory(id);long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(15);
        try(RuntimeLease instanceLease=RuntimeLease.acquire(instances.directory(id));RuntimeLease cacheLease=RuntimeLease.acquire(cache);RuntimeFiles files=beginDownload(p,instance,generation)){active=files;installing=id;recover(instance);dir.mkdirs();game.mkdirs();
            JSONObject journal=new JSONObject().put("state","INSTALLING").put("selectionFingerprint",selectionFingerprint(selected)).put("generation",generation).put("resumable",true);RuntimeFiles.write(new File(base,"install-state.json"),journal);
            installProgress.begin("prepare");files.stage("Resolving Minecraft and Java requirements",0,1);JSONObject meta=metadata(instance,official,files,dir,deadline),stack=recipe(instance);ResolvedLoader selectedLoader=resolveLoader(instance,stack,files,dir,deadline);QuestVrRuntimeProfile vrProfile=reviewed!=null?SpudzwareVrRuntime.reviewedPack(instance,meta,selectedLoader,manifest,reviewed):quest?resolveVr(instance,meta,selectedLoader,files,deadline):null;if(vrProfile!=null){stack=vrProfile.recipe;selectedLoader=QuestVrBootstrap.effective(selectedLoader,stack);}MinecraftRuntimeProfile profile=runtimeProfile(instance,meta,stack,selectedLoader);profile.value.put("selectionFingerprint",selectionFingerprint(selected));RuntimeFiles.write(new File(base,"available/profile.json"),profile.value);RuntimeFiles.copy(new File(dir,"version.json"),new File(base,"available/version.json"));RuntimeFiles.write(new File(base,"available/official.json"),official);RuntimeFiles.write(new File(dir,"profile.json"),profile.value);if(!profile.complete)throw new IOException("Runtime profile pending: "+profile.value.getJSONArray("missingComponents"));
            JSONObject space=RuntimeStorage.installationEstimate(meta,manifest.java(profile.value.getInt("javaMajor"),device.abi),filesRoot,cache,stack);if(space.getLong("availableBytes")<space.getLong("requiredBytesUpperBound"))throw new IOException("Insufficient storage. Estimated additional space "+RuntimeStorage.bytes(space.getLong("requiredBytesUpperBound"))+"; available "+RuntimeStorage.bytes(space.getLong("availableBytes"))+". Clean unused cache or free space first.");
            files.stage("Preparation verified",1,1);installProgress.complete("prepare",false);installProgress.begin("java");
            JSONArray stamps=new JSONArray(),classpath=new JSONArray();stamp(stamps,new File(dir,"version.json"),deadline);stamp(stamps,new File(dir,"profile.json"),deadline);
            SpudzwareJavaRuntimeManager javaManager;files.stage("Installing managed Android Java "+profile.value.getInt("javaMajor"),0,1);JSONObject javaArtifact=manifest.java(profile.value.getInt("javaMajor"),device.abi);File javaHome=(javaManager=new SpudzwareJavaRuntimeManager(new File(cache,"java"))).install(javaArtifact,files,deadline);files.stage("Java runtime verified",1,1);installProgress.complete("java",javaManager.reused);installProgress.begin("natives");
            MinecraftVersionFamily family=new MinecraftVersionFamily(meta);File lwjglNatives=NativeRuntimeSelection.install(manifest,family,device.abi,nativeDir,cache,files,this::asset,deadline);JSONArray jars=new JSONArray(NativeRuntimeSelection.javaAssets(manifest,family,device.abi).toString());JSONArray mappings=questMappings();for(int i=0;i<mappings.length();i++)jars.put(mappings.getJSONObject(i));for(int i=0;i<jars.length();i++){JSONObject a=jars.getJSONObject(i);File f=bundled(a,files,deadline);files.recordRepairSource(f,new JSONObject(a.toString()).put("repairType","BUNDLED_ASSET"));classpath.put(f.getAbsolutePath());stamp(stamps,f,deadline);}
            files.stage("Native libraries verified",1,1);installProgress.complete("natives",false);installProgress.begin("minecraft");files.stage("Installing Minecraft client",0,1);File client=new File(dir,"client.jar");files.install(artifact(meta.getJSONObject("downloads").getJSONObject("client")),client,deadline);stamp(stamps,client,deadline);
            files.stage("Minecraft client verified",1,1);installProgress.complete("minecraft",false);installProgress.begin("libraries");files.stage("Installing Minecraft libraries",0,1);JSONArray libraries=meta.getJSONArray("libraries");for(int i=0;i<libraries.length();i++){files.check(deadline);JSONObject library=libraries.getJSONObject(i);String coordinate=library.getString("name");if(!MinecraftMetadata.allowed(library,device.abi)||MinecraftMetadata.replacement(coordinate)||MinecraftMetadata.desktopNative(coordinate))continue;JSONObject downloads=library.optJSONObject("downloads");JSONObject a=downloads==null?null:downloads.optJSONObject("artifact");if(a==null)throw new IOException("Unpinned legacy Minecraft library; this version needs another adapter.");File f=files.fetch(artifact(a),deadline);files.recordRepairSource(f,artifact(a));classpath.put(f.getAbsolutePath());stamp(stamps,f,deadline);}
            files.stage("Minecraft libraries verified",1,1);installProgress.complete("libraries",false);installProgress.begin("assets");files.stage("Installing version-specific game assets",0,1);JSONObject indexInfo=meta.getJSONObject("assetIndex");String indexId=ContentPolicy.fileName(indexInfo.getString("id"));File assets=new File(cache,"assets"),indexPath=new File(assets,"indexes/"+indexId+".json");files.install(artifact(indexInfo),indexPath,deadline);stamp(stamps,indexPath,deadline);JSONObject assetIndex=RuntimeFiles.object(indexPath),objects=assetIndex.getJSONObject("objects");if(objects.length()>30000)throw new IOException("Minecraft asset count exceeds budget.");MinecraftAssetInstaller.download(assetIndex,assets,files,deadline);if(!quest)files.stage("Finalizing asset integrity records",0,objects.length());Iterator<String> names=objects.keys();int assetDone=0;
            while(names.hasNext()){files.check(deadline);String name=names.next();JSONObject a=objects.getJSONObject(name);String sha=a.getString("hash");if(!sha.matches("[a-f0-9]{40}"))throw new IOException("Invalid Minecraft asset pin.");File object=RuntimeFiles.safe(assets,"objects/"+sha.substring(0,2)+"/"+sha);stamp(stamps,object,deadline);
                if(assetIndex.optBoolean("virtual"))RuntimeFiles.copy(object,RuntimeFiles.safe(assets,"virtual/"+indexId+"/"+name));if(assetIndex.optBoolean("map_to_resources"))RuntimeFiles.copy(object,RuntimeFiles.safe(game,"resources/"+name));files.stage(quest?"Minecraft assets":"Finalizing asset integrity records",++assetDone,objects.length());}
            files.stage("Minecraft assets verified",1,1);installProgress.complete("assets",false);installProgress.begin("loader");String logging="";JSONObject logs=meta.optJSONObject("logging"),logClient=logs==null?null:logs.optJSONObject("client");if(logClient!=null){File xml=new File(dir,"logging.xml");files.install(artifact(logClient.getJSONObject("file")),xml,deadline);stamp(stamps,xml,deadline);logging=xml.getAbsolutePath();}
            files.stage("Preparing "+instance.optString("loader")+" loader",0,1);JSONObject loader=LoaderInstaller.install(selectedLoader,stack,dir,client,javaHome,new LoaderMetadata(files,new File(cache,"loader-metadata"),deadline),classpath,f->stamp(stamps,f,deadline),(job,home,m)->runLoaderProcessors(job,home,m),device.abi,meta);classpath.put(client.getAbsolutePath());String main=loader==null?meta.getString("mainClass"):loader.getString("mainClass");validateMain(main,classpath);files.stage("Loader verified",1,1);installProgress.complete("loader",false);if(quest)installProgress.begin("vr");
            files.stage(quest?"Preparing Quest Vivecraft and OpenXR":"Preparing this instance's mods",0,1);JSONArray activeMods=new JSONArray(),approvedRecommended=new JSONArray();JSONObject installedVr=null;QuestModCompatibility modPolicy=quest?QuestModCompatibility.load(context):null;
            if(quest){if(instance.optBoolean("recommendedMods"))approvedRecommended=modPolicy.reviewedRecommendations(instance,stack.optJSONArray("recommendedMods"));vrProfile.value.put("optionalMods",approvedRecommended);installedVr=SpudzwareVrRuntime.install(vrProfile,files,cache,dir,activeMods,deadline);stamp(stamps,new File(installedVr.getString("controllerConfig")),deadline);stamp(stamps,new File(installedVr.getString("runtimeConfig")),deadline);if(instance.optBoolean("recommendedMods")){JSONArray r=approvedRecommended;for(int i=0;i<r.length();i++)addMod(r.getJSONObject(i),files,activeMods,deadline);}}

            JSONArray mods=instance.optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++){JSONObject m=mods.getJSONObject(i);if(!m.optBoolean("enabled"))continue;if(modPolicy!=null)modPolicy.requireAllowed(instance,m,null);if(m.optBoolean("pack")){if(!m.optBoolean("imported"))throw new IOException("Import the reviewed modpack before launch; archive staging is incomplete.");continue;}if(!m.optString("minecraftVersion").equals(instance.getString("minecraftVersion"))||!m.optString("loader").equals(instance.optString("loader")))throw new IOException("Enabled mod targets another version/loader.");File f=RuntimeFiles.safe(instances.directory(id),m.optString("sourcePath",InstanceModInventory.localFileName(m.getString("filename"))));if(!f.isFile()||!RuntimeFiles.hash(f,m.getString("sha512"),deadline).equals(m.getString("sha512"))){if(!m.has("url"))throw new IOException("An imported mod needs repair in Mods; worlds are preserved.");files.install(new JSONObject().put("url",m.getString("url")).put("checksum",m.getString("sha512")).put("size",m.optLong("size",-1)),f,deadline);MobileModPolicy.inspectContent(f,m.getString("filename"),deadline);}activeMods.put(new JSONObject().put("filename",m.getString("filename")).put("source",f.getAbsolutePath()));}
            files.stage("Checking packaged renderer and native components",0,1);checkNatives(deadline);files.stage("Renderer and native components verified",1,1);if(quest)files.stage("OpenXR packaged libraries verified",1,1);
            JSONObject now=instances.get(id);if(!selectionFingerprint(now).equals(selectionFingerprint(selected)))throw new IOException("Instance settings changed during installation. The active generation was preserved.");
            try(InstanceTransaction transaction=new InstanceTransaction(instances.directory(id),"runtime",deadline)) {
                syncMods(instance,game,dir,activeMods,stamps,deadline,transaction,savedReceipt(instance));java.util.ArrayList<File> modJars=new java.util.ArrayList<>();File[] listed=new File(game,"mods").listFiles();if(listed!=null)for(File mod:listed)if(mod.isFile()&&mod.getName().endsWith(".jar"))modJars.add(mod);JSONObject modContext=loader==null?instance:new JSONObject(instance.toString()).put("loaderVersion",loader.getString("spudzwareLoaderVersion"));if(loader!=null&&Arrays.asList("fabric","quilt").contains(instance.optString("loader"))){JSONArray librariesForLoader=loader.getJSONArray("libraries");for(int i=0;i<librariesForLoader.length();i++){String name=librariesForLoader.getJSONObject(i).getString("name");if(name.startsWith("net.fabricmc:fabric-loader:")||name.startsWith("org.quiltmc:quilt-loader:"))modContext.put("runtimeLoaderJar",new File(dir,"libraries/"+LoaderLibraries.path(name)).getAbsolutePath());}}if(installedVr!=null&&stack.has("fabricCompatibilityVersion"))modContext.put("fabricCompatibilityVersion",stack.getString("fabricCompatibilityVersion"));if(installedVr!=null&&stack.optString("vivecraftVariant").equals("VANILLA_INTERNAL_FABRIC_OPENXR")){modContext.put("loader","fabric").put("loaderVersion",stack.getJSONObject("compatibilityRuntime").getString("loaderVersion"));JSONArray bootstrapLibraries=loader.getJSONArray("libraries");for(int i=0;i<bootstrapLibraries.length();i++){String name=bootstrapLibraries.getJSONObject(i).getString("name");if(name.startsWith("net.fabricmc:fabric-loader:"))modContext.put("runtimeLoaderJar",new File(dir,"libraries/"+LoaderLibraries.path(name)).getAbsolutePath());}}if(installedVr==null)ModDependencyGraph.validate(modJars,modContext,profile.value.getInt("javaMajor"));else QuestConnectorPack.validate(modJars,modContext,profile.value.getInt("javaMajor"),null,null,new File(game,QuestConnectorPack.configPath()),SpudzwareVrRuntime.translatedArtifacts(installedVr));files.stage("Selected mods verified",1,1);if(quest)files.stage("Quest VR component verified",1,1);
                if(quest){File config=new File(game,"config/vivecraft-client-config.json"),staged=QuestVrValidator.stageConfig(game,dir);String before=config.isFile()?RuntimeFiles.sha256(config,deadline):null;transaction.put("game/config/vivecraft-client-config.json",staged,false,before);}
                JSONObject receipt=new JSONObject().put("schemaVersion",3).put("revision",4016).put("generation",generation).put("metadataPath",new File(dir,"version.json").getAbsolutePath()).put("minecraftVersion",meta.getString("id")).put("selectionFingerprint",selectionFingerprint(now)).put("coreFingerprint",coreFingerprint(now)).put("userModFiles",userModFiles(now)).put("profile",profile.value).put("javaHome",javaHome.getAbsolutePath()).put("javaArtifact",javaArtifact).put("classpath",classpath).put("mainClass",main).put("assetRoot",assets.getAbsolutePath()).put("assetIndex",indexId).put("loggingFile",logging).put("lwjglNativeDirectory",lwjglNatives.getAbsolutePath()).put("nativeGeneration",NativeRuntimeSelection.modern(family)?"ANDROID_LWJGL34":"ANDROID_GLFW_LWJGL33").put("files",stamps).put("gameStartupVerified",false).put("installedAt",System.currentTimeMillis());
                if(quest){NativeRuntimeSelection.resolveReceipt(manifest,family,device.abi,nativeDir,cache,context.getPackageName(),receipt).record(receipt);receipt.put("questRecipe",stack).put("questVrRuntime",installedVr);files.recordRepairSource(new File(game,"mods/"+installedVr.getString("vivecraftInstalledFile")),new JSONObject().put("repairType","VIVECRAFT_PORT").put("questSessionPatch",VrArchivePort.revision(stack.getJSONObject("questVivecraft"))).put("upstreamArtifact",stack.getJSONObject("questVivecraft")).put("contract",stack.getJSONObject("adapterContract")));JSONArray required=stack.getJSONArray("requiredMods");for(int i=0;i<required.length();i++)files.recordRepairSource(new File(game,"mods/"+required.getJSONObject(i).getString("filename")),required.getJSONObject(i));if(instance.optBoolean("recommendedMods")){JSONArray optional=approvedRecommended;for(int i=0;i<optional.length();i++)files.recordRepairSource(new File(game,"mods/"+optional.getJSONObject(i).getString("filename")),optional.getJSONObject(i));}VrRepairPlanner.inline(files,new File(installedVr.getString("controllerConfig")),deadline);VrRepairPlanner.inline(files,new File(installedVr.getString("runtimeConfig")),deadline);}VrRepairPlanner.inline(files,new File(dir,"profile.json"),deadline);VrRepairPlanner.inline(files,new File(dir,"managed-mods.json"),deadline);receipt.put("repairSources",files.repairSources(filesRoot));if(loader!=null)receipt.put("loaderMetadata",loader);if(selectedLoader.archive!=null)receipt.put("loaderArchiveSha256",RuntimeFiles.sha256(selectedLoader.archive,deadline));if(quest){QuestReceiptRecovery.write(dir,receipt);transaction.retainForValidation();}else RuntimeFiles.write(new File(dir,"installed.json"),receipt);
                if(quest)installProgress.complete("vr",false);installProgress.begin("renderer");installProgress.complete("renderer",false);if(quest){installProgress.begin("openxr");installProgress.complete("openxr",false);}installProgress.begin("validate");files.stage("Verifying all installed components",0,1);verifyReceipt(instance,receipt,files::stage);files.stage("Mobile renderer verified",1,1);if(quest)files.stage("OpenXR and controller configuration verified",1,1);RuntimeFiles.write(new File(dir,"installed.json"),receipt);
                files.check(deadline);if(!selectionFingerprint(instances.get(id)).equals(selectionFingerprint(now)))throw new IOException("Instance changed before activation; active runtime preserved.");
                RuntimeFiles.write(new File(base,"current.json"),new JSONObject().put("generation",generation).put("previous",savedReceipt(instance)==null?"":savedReceipt(instance).optString("generation","legacy")).put("transactionToken",transaction.token));
                transaction.commit();verified.put(id,ticket(now,receipt));journal.put("state","INSTALLED").put("resumable",false);RuntimeFiles.write(new File(base,"install-state.json"),journal);JSONObject integrated=instances.get(id);integrated.put("platform",quest?"quest":"android").put("runtimeProfile",profile.value).put("javaRuntime",new JSONObject().put("majorVersion",profile.value.getInt("javaMajor")).put("artifact",javaArtifact)).put("renderer",stack==null?new JSONObject().put("name","MobileGlues").put("version","2.0.0").put("integrated",true):stack.getJSONObject("questRenderer")).put("resolvedLoaderVersion",loader==null?"":loader.getString("spudzwareLoaderVersion")).put("installState","READY").put("validationState",new JSONObject().put("filesVerified",true).put("gameLaunchVerified",false).put("physicalDeviceVerified",false));instances.replace(id,integrated);installProgress.complete("validate",false);installProgress.ready();files.stage("READY · files verified · experimental gameplay",1,1);return receipt;
            }
        }catch(Exception failure){if(installProgress!=null)installProgress.failed(failure,stopRequest);try{JSONObject journal=RuntimeFiles.object(new File(base,"install-state.json"));journal.put("state",savedReceipt(instance)==null?"NOT_INSTALLED":"REPAIR_REQUIRED").put("resumable",true).put("message",RuntimeLog.safe(failure.getMessage()));RuntimeFiles.write(new File(base,"install-state.json"),journal);}catch(Exception ignored){}throw failure;
        }finally{INSTALLS.remove(id,this);active=null;installing="";installProgress=null;installThread=null;stopRequest="";}
    }
    private File bundled(JSONObject a,RuntimeFiles files,long deadline)throws Exception {String pin=a.getString("checksum");File f=RuntimeFiles.safe(new File(cache,"java-assets"),pin+".jar");if(!f.isFile()||!RuntimeFiles.sha256(f,deadline).equals(pin)){f.getParentFile().mkdirs();File partial=new File(f+".partial");try(InputStream in=asset(a.getString("asset"));OutputStream out=new FileOutputStream(partial)){byte[] b=new byte[32768];int n,total=0;while((n=in.read(b))!=-1){files.check(deadline);total+=n;if(total>16*1024*1024)throw new IOException("Bundled runtime jar exceeds limit.");out.write(b,0,n);}}if(!RuntimeFiles.sha256(partial,deadline).equals(pin)){partial.delete();throw new IOException("Packaged Java bridge integrity mismatch.");}RuntimeFiles.move(partial,f);}return f;}
    protected void runLoaderProcessors(File job,File javaHome,LoaderMetadata metadata)throws Exception {LoaderProcessorService.run(context,job,javaHome,metadata);}
    private ResolvedLoader resolveLoader(JSONObject instance,JSONObject stack,RuntimeFiles files,File dir,long deadline)throws Exception {
        String type=instance.optString("loader","vanilla"),version=instance.optString("loaderVersion");
        LoaderRegistry registry=new LoaderRegistry();registry.resolver(type);
        files.stage("Resolving "+type+" upstream metadata",0,1);
        return registry.resolve(type,instance.getString("minecraftVersion"),version,new LoaderMetadata(files,new File(cache,"loader-metadata"),deadline));
    }
    private QuestVrRuntimeProfile resolveVr(JSONObject instance,JSONObject meta,ResolvedLoader loader,RuntimeFiles files,long deadline)throws Exception {
        try {
            QuestVrRuntimeProfile p=new SpudzwareVrRuntime(context,manifest,QuestVersionManifest.current(context)).resolve(instance,meta,loader,new LoaderMetadata(files,new File(cache,"loader-metadata"),deadline));
            SpudzwareVrRuntime.cacheRecipe(context,p);return p;
        } catch(Exception failure) {
            MinecraftRuntimeProfile pending=new MinecraftRuntimeProfile(instance,meta,device,manifest,true,null);
            String status=failure instanceof VrRuntimeFailure?((VrRuntimeFailure)failure).status:"BROKEN";
            String stage=failure instanceof VrRuntimeFailure?((VrRuntimeFailure)failure).stage.name():"VALIDATION";
            pending.value.put("status",status).put("failureStage",stage).put("failureReason",RuntimeLog.safe(failure.getMessage())).put("loaderVersion",loader.version).put("selectionFingerprint",selectionFingerprint(instance));
            pending.value.getJSONArray("missingComponents").put(stage+": "+RuntimeLog.safe(failure.getMessage()));
            RuntimeFiles.write(new File(runtimeBase(instance),"available/profile.json"),pending.value);
            throw failure;
        }
    }
    private MinecraftRuntimeProfile runtimeProfile(JSONObject instance,JSONObject meta,JSONObject stack,ResolvedLoader loader)throws Exception {
        int required=loader.javaRequired(MinecraftMetadata.javaMajor(meta));if(stack!=null)required=Math.max(required,stack.getJSONObject("javaRuntime").getInt("majorVersion"));JSONObject requirements=new JSONObject(meta.toString());
        requirements.put("javaVersion",new JSONObject().put("majorVersion",required));
        MinecraftRuntimeProfile profile=new MinecraftRuntimeProfile(instance,requirements,device,manifest,quest,stack);
        profile.value.put("minecraftJavaRequired",MinecraftMetadata.javaMajor(meta)).put("loaderVersion",loader.version).put("loaderResolver",loader.type).put("loaderSourceImplemented",true);
        return profile;
    }
    private void addMod(JSONObject artifact,RuntimeFiles files,JSONArray mods,long deadline)throws Exception {File f=files.fetch(artifact,deadline);mods.put(new JSONObject().put("filename",ContentPolicy.fileName(artifact.getString("filename"))).put("source",f.getAbsolutePath()));}
    private void syncMods(JSONObject instance,File game,File dir,JSONArray mods,JSONArray stamps,long deadline,InstanceTransaction transaction,JSONObject oldReceipt)throws Exception {
        if(quest){QuestModCompatibility policy=QuestModCompatibility.load(context);for(int i=0;i<mods.length();i++)policy.requireAllowed(instance,new JSONObject(),new File(mods.getJSONObject(i).getString("source")));}
        File record=new File(dir,"managed-mods.json"),modDir=new File(game,"mods");JSONObject previous=new JSONObject(),next=new JSONObject();
        // The old generation record contains only files managed by this launcher.
        File parent=dir.getParentFile().getParentFile();try{JSONObject pointer=RuntimeFiles.object(new File(parent,"current.json"));previous=RuntimeFiles.object(RuntimeFiles.safe(new File(parent,"generations"),pointer.getString("generation")+"/managed-mods.json"));}catch(Exception absent){try{previous=RuntimeFiles.object(new File(parent,"managed-mods.json"));}catch(Exception ignored){}}
        Set<String> wanted=new HashSet<>();for(int i=0;i<mods.length();i++){JSONObject m=mods.getJSONObject(i);String name=InstanceModInventory.localFileName(m.getString("filename"));if(!wanted.add(name))throw new IOException("Duplicate managed mod filename.");File source=new File(m.getString("source")),target=RuntimeFiles.safe(modDir,name);String pin=RuntimeFiles.sha256(source,deadline);transaction.put("game/mods/"+name,source,false,previous.optString(name,null));next.put(name,pin);stamp(stamps,target,deadline);}
        Set<String> optionalOwned=oldReceipt==null?new HashSet<>():InstanceModInventory.optionalRuntimeFiles(oldReceipt),userNames=new HashSet<>();JSONArray userMods=instance.optJSONArray("mods");if(userMods!=null)for(int i=0;i<userMods.length();i++)userNames.add(userMods.getJSONObject(i).optString("filename"));
        Iterator<String> old=previous.keys();while(old.hasNext()){String name=old.next();if(!wanted.contains(name)){
            File retained=RuntimeFiles.safe(modDir,name);
            if(quest&&instance.optBoolean("recommendedMods")&&optionalOwned.contains(name)&&!userNames.contains(name)&&retained.isFile()&&RuntimeFiles.sha256(retained,deadline).equals(previous.getString(name))){QuestModCompatibility.load(context).requireAllowed(instance,new JSONObject(),retained);next.put(name,previous.getString(name));stamp(stamps,retained,deadline);continue;}
            transaction.remove("game/mods/"+name,previous.getString(name));
        }}
        RuntimeFiles.write(record,next);stamp(stamps,record,deadline);
    }
    private static JSONObject artifact(JSONObject a)throws Exception {String pin=a.optString("sha1",a.optString("checksum"));RuntimeFiles.algorithm(pin);RuntimeFiles.url(a.getString("url"));JSONObject out=new JSONObject().put("url",a.getString("url")).put("checksum",pin);if(a.has("size"))out.put("size",a.getLong("size"));return out;}
    private void stamp(JSONArray stamps,File f,long deadline)throws Exception {stamps.put(new JSONObject().put("path",RuntimeFiles.relative(filesRoot,f)).put("size",f.length()).put("sha256",RuntimeFiles.sha256(f,deadline)));}
    public void checkNatives(long deadline)throws Exception {NativeRuntimeResolver.verify(manifest,device.abi,nativeDir,quest,deadline);}
    private static void validateMain(String main,JSONArray cp)throws Exception {if(!main.matches("[A-Za-z_$][A-Za-z0-9_.$]+"))throw new IOException("Invalid loader entry point.");String entry=main.replace('.','/')+".class";for(int i=0;i<cp.length();i++){RuntimeValidation.at("Minecraft / loader entrypoint",new File(cp.getString(i)));try(ZipFile jar=new ZipFile(cp.getString(i))){if(jar.getEntry(entry)!=null)return;}}throw new IOException("Minecraft/loader entry point missing from managed classpath.");}
    public JSONObject verify(JSONObject instance,RuntimeFiles.Progress p)throws Exception {
        recover(instance);JSONObject receipt=savedReceipt(instance);if(receipt==null)throw new IOException("Install the selected instance first.");if(quest&&!runtimeDirectory(instance).getName().equals(receipt.optString("generation")))throw new IOException("Receipt generation does not match its active generation directory: expected "+runtimeDirectory(instance).getName()+", found "+receipt.optString("generation"));
        if(!selectionFingerprint(instance).equals(receipt.optString("selectionFingerprint")))receipt=refreshContentReceipt(instance,receipt);
        try{verifyReceipt(instance,receipt,p);verified.put(instance.getString("id"),ticket(instance,receipt));return receipt;}catch(Exception failure){verified.remove(instance.getString("id"));throw failure;}
    }
    protected JSONObject verifyReceipt(JSONObject instance,JSONObject receipt,RuntimeFiles.Progress p)throws Exception {
        return verifyReceipt(instance,receipt,p,true);
    }
    private JSONObject verifyReceipt(JSONObject instance,JSONObject receipt,RuntimeFiles.Progress p,boolean persist)throws Exception {
        boolean migrated=ManagedRuntimePaths.migrateReceipt(filesRoot,instances.directory(instance.getString("id")),receipt)>0;String nativeBefore=NativeRuntimeSelection.bindingState(receipt);
        if(!quest){JSONObject checked=verifyReceiptFiles(instance,receipt,p);if(migrated)RuntimeFiles.write(new File(RuntimeFiles.safe(new File(runtimeBase(instance),"generations"),receipt.getString("generation")),"installed.json"),receipt);return checked;}
        JSONObject result=RuntimeValidation.run(runtimeBase(instance),p,()->verifyReceiptFiles(instance,receipt,p));
        if(result!=receipt&&result.has("vrValidation"))receipt.put("vrValidation",result.getJSONObject("vrValidation"));
        if(persist&&(migrated||!nativeBefore.equals(NativeRuntimeSelection.bindingState(receipt))))QuestReceiptRecovery.write(RuntimeFiles.safe(new File(runtimeBase(instance),"generations"),receipt.getString("generation")),receipt);
        return receipt;
    }
    private JSONObject verifyReceiptFiles(JSONObject instance,JSONObject receipt,RuntimeFiles.Progress p)throws Exception {
        if(quest){QuestModCompatibility policy=QuestModCompatibility.load(context);File[] mods=new File(instances.gameDirectory(instance.getString("id")),"mods").listFiles();if(mods!=null)for(File mod:mods)if(mod.isFile()&&mod.getName().endsWith(".jar"))policy.requireAllowed(instance,new JSONObject(),mod);}
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(quest?8:4);RuntimeValidation.at("Receipt / instance configuration",runtimeBase(instance));if(quest)QuestReceiptRecovery.validate(receipt,instance,receipt.optString("generation"));JSONArray rows=receipt.getJSONArray("files");Set<String> checked=new HashSet<>();Map<String,String> verifiedRows=new HashMap<>();String cachePrefix=cache.getCanonicalPath()+File.separator,instancePrefix=instances.directory(instance.getString("id")).getCanonicalPath()+File.separator;if(rows.length()>40000)throw new IOException("Invalid runtime receipt.");
        for(int i=0;i<rows.length();i++){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException("Integrity check cancelled.");JSONObject a=rows.getJSONObject(i);RuntimeValidation.at("Managed component "+(i+1)+" / "+rows.length(),new File(filesRoot,a.getString("path")));File f=RuntimeFiles.safe(filesRoot,a.getString("path"));if(!f.getPath().startsWith(cachePrefix)&&!f.getPath().startsWith(instancePrefix))throw new IOException("Runtime receipt belongs to another instance.");String pin=a.getString("sha256"),expected=a.getLong("size")+":"+pin,previous=quest?verifiedRows.putIfAbsent(f.getPath(),expected):null;if(previous!=null&&!previous.equals(expected))throw new IOException("Conflicting receipt checksums: "+f.getAbsolutePath());if(previous==null){if(!f.isFile())throw new IOException("Missing managed component: "+f.getAbsolutePath());if(f.length()!=a.getLong("size"))throw new IOException("Managed component size mismatch: "+f.getAbsolutePath());if(!RuntimeFiles.sha256(f,deadline).equals(pin))throw new IOException("Managed component checksum mismatch: "+f.getAbsolutePath());}checked.add(f.getPath());if(p!=null&&i%64==0)p.update("Checking managed files",i,rows.length());}
        RuntimeValidation.at("Classpath / loader / Java selection",runtimeBase(instance));if(receipt.has("metadataPath")&&!checked.contains(new File(receipt.getString("metadataPath")).getCanonicalPath()))throw new IOException("Unmanaged Minecraft launch metadata.");JSONArray cp=receipt.getJSONArray("classpath");for(int i=0;i<cp.length();i++)if(!checked.contains(new File(cp.getString(i)).getCanonicalPath()))throw new IOException("Unmanaged game classpath.");JSONObject java=receipt.getJSONObject("javaArtifact");JSONObject approved=manifest.java(receipt.getJSONObject("profile").getInt("javaMajor"),device.abi);if(!approved.getString("checksum").equals(java.getString("checksum")))throw new IOException("Java pin changed; repair this runtime.");if(!new File(receipt.getString("assetRoot")).getCanonicalFile().equals(new File(cache,"assets").getCanonicalFile()))throw new IOException("Unmanaged asset directory.");if(!receipt.optString("loggingFile").isEmpty()&&!checked.contains(new File(receipt.getString("loggingFile")).getCanonicalPath()))throw new IOException("Unmanaged logging configuration.");File home=new File(receipt.getString("javaHome")).getCanonicalFile();if(!home.getPath().startsWith(new File(cache,"java").getCanonicalPath()+File.separator))throw new IOException("Unmanaged Java home.");RuntimeValidation.at("Managed Android ARM64 Java runtime",home);SpudzwareJavaRuntimeManager.verify(home,java.getInt("majorVersion"),device.abi,java.getString("checksum"),deadline);RuntimeValidation.at("APK native libraries / OpenXR / mobile renderer",nativeDir);checkNatives(deadline);File metadataFile=quest?ManagedRuntimePaths.metadata(filesRoot,instances.directory(instance.getString("id")),receipt):new File(receipt.getString("metadataPath"));JSONObject nativeMetadata=RuntimeFiles.object(metadataFile);MinecraftVersionFamily nativeFamily=new MinecraftVersionFamily(nativeMetadata);NativeRuntimeSelection.Selection selectedNative=null;if(quest){if(!instance.getString("minecraftVersion").equals(nativeMetadata.optString("id")))throw new IOException("Minecraft metadata version mismatch: expected "+instance.getString("minecraftVersion")+", found "+nativeMetadata.optString("id")+" at "+metadataFile);if(!device.abi.equals(receipt.getJSONObject("profile").getString("abi")))throw new IOException("Receipt native ABI mismatch: expected "+device.abi);RuntimeValidation.at("Resolve native binding: "+nativeFamily.id+" / "+device.abi+"; recorded="+receipt.optString("lwjglNativeDirectory","<binding/default>"),nativeDir);selectedNative=NativeRuntimeSelection.resolveReceipt(manifest,nativeFamily,device.abi,nativeDir,cache,context.getPackageName(),receipt);}File selectedNatives=quest?selectedNative.directory:new File(receipt.optString("lwjglNativeDirectory",nativeDir.getAbsolutePath()));if(!quest&&NativeRuntimeSelection.modern(nativeFamily)&&!selectedNatives.getCanonicalFile().equals(NativeRuntimeSelection.directory(manifest,nativeFamily,device.abi,nativeDir,cache)))throw new IOException("Unmanaged native generation directory");RuntimeValidation.at("Native selection: "+nativeFamily.id+" / "+device.abi+"; recorded="+receipt.optString("lwjglNativeDirectory","<binding/default>"),selectedNatives);NativeRuntimeSelection.verify(manifest,nativeFamily,device.abi,selectedNatives,nativeDir,deadline);validateMain(receipt.getString("mainClass"),cp);if(receipt.getJSONObject("profile").getBoolean("quest")!=quest||!receipt.getJSONObject("profile").optBoolean("complete"))throw new IOException("Runtime profile is pending.");if(quest&&receipt.has("questVrRuntime")){JSONObject vrCheck=QuestVrValidator.validateAfterCoreChecks(instance,receipt,instances.gameDirectory(instance.getString("id")),nativeDir,manifest,deadline);selectedNative.record(receipt);return new JSONObject().put("vrValidation",vrCheck);}if(quest)selectedNative.record(receipt);return receipt;
    }
    /** Phone game Activity calls this once while holding its instance/cache leases. No install journal on Play. */
    public JSONObject verifyPhoneLaunch(JSONObject instance,RuntimeFiles.Progress progress)throws Exception {
        if(quest)throw new IOException("Phone launch verifier cannot own Quest");
        JSONObject receipt=verify(instance,progress);
        if(missingQuestMappings(receipt))receipt=refreshContentReceipt(instance,receipt);
        PhoneModPreflight.check(instances.gameDirectory(instance.getString("id")),receipt);
        return receipt;
    }
    public JSONObject verifyLocal(JSONObject instance,RuntimeFiles.Progress p)throws Exception {
        requirePackStageReady(instance);
        String id=instance.getString("id");try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(id))){JSONObject saved=InstallProgress.read(new File(runtimeBase(instance),"install-progress.json"),instance,false);boolean proof=saved!=null;JSONArray rows=proof?saved.optJSONArray("steps"):null;if(rows!=null)for(int n=0;n<rows.length();n++)if(!rows.getJSONObject(n).getString("id").equals("validate")&&!rows.getJSONObject(n).optString("status").equals("COMPLETE"))proof=false;
            if(!proof)return verify(instance,p);if(INSTALLS.putIfAbsent(id,this)!=null)throw new IOException("An installation is already active.");
            installThread=Thread.currentThread();stopRequest="";installProgress=new InstallProgress(new File(runtimeBase(instance),"install-progress.json"),saved);try{installProgress.validationPlan();JSONObject receipt=verify(instance,tracked(p));installProgress.complete("validate",false);installProgress.ready();return receipt;}catch(Exception e){installProgress.failed(e,stopRequest);throw e;}finally{INSTALLS.remove(id,this);installProgress=null;installThread=null;stopRequest="";}
        }
    }
    public boolean canRetryValidation(JSONObject instance) {
        try {JSONObject saved=InstallProgress.read(new File(runtimeBase(instance),"install-progress.json"),instance,false);
            if(saved==null||!saved.optString("generation").matches("[a-f0-9-]{36}"))return false;
            JSONArray steps=saved.getJSONArray("steps");for(int n=0;n<steps.length();n++){JSONObject s=steps.getJSONObject(n);if(!s.getString("id").equals("validate")&&!s.optString("status").equals("COMPLETE"))return false;}
            return quest||new File(RuntimeFiles.safe(new File(runtimeBase(instance),"generations"),saved.getString("generation")),"installed.json").isFile();
        }catch(Exception unavailable){return false;}
    }
    public boolean interruptedValidation(JSONObject instance) {
        try {JSONObject saved=InstallProgress.read(new File(runtimeBase(instance),"install-progress.json"),instance,false);
            return saved!=null&&saved.optString("status").equals("INTERRUPTED")&&canRetryValidation(instance);
        }catch(Exception unavailable){return false;}
    }
    public JSONObject retryValidation(JSONObject instance,RuntimeFiles.Progress p)throws Exception {
        String id=instance.getString("id");try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(id))){JSONObject saved=InstallProgress.read(new File(runtimeBase(instance),"install-progress.json"),instance,false);if(saved==null||!canRetryValidation(instance))throw new IOException("No completed installation proof. Choose Repair.");
            if(INSTALLS.putIfAbsent(id,this)!=null)throw new IOException("An installation is already active.");
            installThread=Thread.currentThread();stopRequest="";installProgress=new InstallProgress(new File(runtimeBase(instance),"install-progress.json"),saved);try{installProgress.validationPlan();String generation=saved.getString("generation");File dir=RuntimeFiles.safe(new File(runtimeBase(instance),"generations"),generation);JSONObject receipt=quest?QuestReceiptRecovery.load(dir,instance,filesRoot,instances.directory(id)):RuntimeFiles.object(new File(dir,"installed.json"));if(!selectionFingerprint(instance).equals(receipt.optString("selectionFingerprint")))throw new IOException("Staged validation belongs to another instance selection.");if(quest)QuestReceiptRecovery.restore(receipt,filesRoot,cache,instances.directory(id),dir,tracked(p),QuestModCompatibility.load(context),instance);verifyReceipt(instance,receipt,tracked(p));File root=instances.directory(id);String token=InstanceTransaction.pendingKind(root).equals("runtime")?InstanceTransaction.pendingToken(root):"";if(!InstanceTransaction.pendingKind(root).isEmpty()&&token.isEmpty())throw new IOException("A content transaction needs recovery before runtime activation.");if(quest)QuestReceiptRecovery.write(dir,receipt);else RuntimeFiles.write(new File(dir,"installed.json"),receipt);RuntimeFiles.write(new File(runtimeBase(instance),"current.json"),new JSONObject().put("generation",generation).put("previous",savedReceipt(instance)==null?"":savedReceipt(instance).optString("generation")).put("transactionToken",token));if(!token.isEmpty())InstanceTransaction.recover(root,token);RuntimeFiles.write(new File(runtimeBase(instance),"install-state.json"),new JSONObject().put("state","INSTALLED").put("generation",generation).put("selectionFingerprint",selectionFingerprint(instance)).put("resumable",false));verified.put(id,ticket(instance,receipt));JSONObject integrated=instances.get(id);integrated.put("installState","READY").put("runtimeProfile",receipt.getJSONObject("profile")).put("validationState",new JSONObject().put("filesVerified",true).put("gameLaunchVerified",false).put("physicalDeviceVerified",false));instances.replace(id,integrated);installProgress.complete("validate",false);installProgress.ready();return receipt;}catch(Exception e){installProgress.failed(e,stopRequest);throw e;}finally{INSTALLS.remove(id,this);installProgress=null;installThread=null;stopRequest="";}
        }
    }
    /** Repair the active immutable composition without reinstalling user content or changing selection. */
    /** PLAY uses the existing managed verifier/repairer; no replacement instance or installer. */
    public interface LaunchMetadata { JSONObject get() throws Exception; }
    public JSONObject prepareForLaunch(JSONObject selected, boolean owned, LaunchMetadata metadata, RuntimeFiles.Progress progress) throws Exception {
        String id = selected.getString("id"), fingerprint = selectionFingerprint(selected);
        JSONObject current = instances.get(id);
        if (!fingerprint.equals(selectionFingerprint(current))) throw new IOException("Selected runtime changed before PLAY");
        if(quest){
            int count=new InstanceContentInstaller(instances,filesRoot,this::stageContentChange,QuestModCompatibility.load(context)).quarantineIncompatible(id);
            if(count>0){current=instances.get(id);fingerprint=selectionFingerprint(current);if(progress!=null)progress.update("Quarantined "+count+" known incompatible mod(s). Original files/history kept; open Installed Mods for details.",count,count);}
        }
        if (progress != null) progress.update("Checking instance and required files", 0, 1);
        if (savedReceipt(current) == null) return prepare(current, metadata.get(), owned, progress);
        try { return upgradeQuestMappings(current,upgradeQuestSession(current, verifyLocal(current, progress), progress)); }
        catch (IOException integrity) {
            JSONObject receipt = savedReceipt(current);
            if (receipt == null || !fingerprint.equals(receipt.optString("selectionFingerprint"))) {
                if (progress != null) progress.update("Repair Instance: rebuilding this selection from verified cached files; missing components may download", 0, 1);
                return upgradeQuestSession(current, repair(current, metadata.get(), owned, progress), progress);
            }
            long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
            JSONArray missing = VrRepairPlanner.missing(receipt, filesRoot, cache, instances.directory(id), deadline);
            boolean brokenJava=false,brokenNatives=false;
            JSONObject java=receipt.getJSONObject("javaArtifact");File home=new File(receipt.getString("javaHome")).getCanonicalFile();
            if(!home.getPath().startsWith(new File(cache,"java").getCanonicalPath()+File.separator)||!manifest.java(receipt.getJSONObject("profile").getInt("javaMajor"),device.abi).getString("checksum").equals(java.getString("checksum")))throw integrity;
            try{SpudzwareJavaRuntimeManager.verify(home,java.getInt("majorVersion"),device.abi,java.getString("checksum"),deadline);}catch(IOException damaged){brokenJava=true;}
            checkNatives(deadline); // APK-owned libraries require an APK update, never an instance wipe.
            MinecraftVersionFamily family=new MinecraftVersionFamily(RuntimeFiles.object(ManagedRuntimePaths.metadata(filesRoot,instances.directory(id),receipt)));
            NativeRuntimeSelection.Selection nativeSelection=NativeRuntimeSelection.resolveReceipt(manifest,family,device.abi,nativeDir,cache,context.getPackageName(),receipt);
            try{NativeRuntimeSelection.verify(manifest,family,device.abi,nativeSelection.directory,nativeDir,deadline);}catch(IOException damaged){brokenNatives=true;}
            if (missing.length() == 0&&!brokenJava&&!brokenNatives) throw integrity; // No file evidence: do not repair an XR/auth/configuration failure.
            if (progress != null) progress.update("Repairing " + missing.length() + " required managed components", 0, missing.length());
            return upgradeQuestSession(current, repair(current, null, owned, progress), progress);
        }
    }
    private JSONObject upgradeQuestSession(JSONObject instance, JSONObject verifiedReceipt, RuntimeFiles.Progress progress) throws Exception {
        if (!quest || !verifiedReceipt.has("questVrRuntime")) return verifiedReceipt;
        JSONObject recipe=verifiedReceipt.getJSONObject("questRecipe");
        JSONObject artifact=recipe.getJSONObject("questVivecraft");
        String revision=VrArchivePort.revision(artifact);
        if(revision.equals(verifiedReceipt.getJSONObject("questVrRuntime").optString("questSessionPatch")))return verifiedReceipt;
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(3);
        String id=instance.getString("id");
        try(RuntimeLease owner=RuntimeLease.acquire(instances.directory(id));RuntimeLease cached=RuntimeLease.acquire(cache);RuntimeFiles files=downloader(progress)) {
            if(progress!=null)progress.update("Updating the managed Quest VR component",0,1);
            File original=files.fetch(artifact,deadline);
            File mobile=VrArchivePort.install(original,new File(cache,"vr-ports"),artifact,recipe.getJSONObject("adapterContract"),deadline);
            JSONObject receipt=QuestRuntimeComponentUpgrade.install(filesRoot,instances.directory(id),verifiedReceipt,mobile,revision,deadline,
                candidate->verifyReceipt(instance,candidate,progress,false));
            receiptCache.remove(id);receiptKeys.remove(id);verified.put(id,ticket(instance,receipt));
            if(progress!=null)progress.update("Quest VR component verified; same instance retained",1,1);
            return receipt;
        }
    }
    public JSONObject repair(JSONObject instance,JSONObject official,boolean owned,RuntimeFiles.Progress progress)throws Exception {
        if(!owned)throw new VrRuntimeFailure(VrRuntimeFailure.Stage.AUTHENTICATION,"BROKEN","Minecraft ownership is required");
        JSONObject old=savedReceipt(instance);if(old==null||old.optInt("revision")<4014||!selectionFingerprint(instance).equals(old.optString("selectionFingerprint")))return prepare(instance,official,owned,progress);
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(6);String id=instance.getString("id");
        try(RuntimeLease instanceLease=RuntimeLease.acquire(instances.directory(id));RuntimeLease cacheLease=RuntimeLease.acquire(cache);RuntimeFiles files=beginDownload(progress,instance,old.optString("generation","legacy"))){
            installProgress.repairPlan();installProgress.begin("prepare");active=files;installing=id;recover(instance);verified.remove(id);installProgress.complete("prepare",false);installProgress.begin("repair");
            JSONArray repairs=VrRepairPlanner.missing(old,filesRoot,cache,instances.directory(id),deadline);files.stage("Repairing "+repairs.length()+" missing/corrupt managed components",0,repairs.length());
            new SpudzwareJavaRuntimeManager(new File(cache,"java")).install(old.getJSONObject("javaArtifact"),files,deadline);
            boolean generated=false;for(int i=0;i<repairs.length();i++){JSONObject row=repairs.getJSONObject(i),source=row.getJSONObject("artifact");File target=RuntimeFiles.safe(filesRoot,row.getString("path"));if(source.optString("repairType").equals("FML_GENERATED")){generated=true;continue;}if(quest&&target.getParentFile().getCanonicalFile().equals(new File(instances.gameDirectory(id),"mods").getCanonicalFile())){QuestModCompatibility policy=QuestModCompatibility.load(context);policy.requireAllowed(instance,source,null);if(source.optString("repairType").isEmpty())policy.requireAllowed(instance,source,files.fetch(source,deadline));}if(source.optString("repairType").equals("BUNDLED_ASSET"))bundled(source,files,deadline);else VrRepairPlanner.restore(source,target,files,cache,deadline);if(!RuntimeFiles.sha256(target,deadline).equals(row.getString("sha256")))throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VALIDATION,"BROKEN","Repaired component differs from the selected immutable profile: "+target.getName());files.stage("Managed component repaired",i+1,repairs.length());}
            if(generated){
                if(!Arrays.asList("forge","neoforge").contains(instance.optString("loader")))throw new VrRuntimeFailure(VrRuntimeFailure.Stage.VALIDATION,"BROKEN","An unrecognized generated component is missing; update this runtime explicitly");
                File dir=new File(old.getString("metadataPath")).getParentFile();LoaderMetadata metadata=new LoaderMetadata(files,new File(cache,"loader-metadata"),deadline);ResolvedLoader resolved=new LoaderRegistry().resolve(instance.optString("loader"),instance.getString("minecraftVersion"),old.getJSONObject("questVrRuntime").getString("loaderVersion"),metadata);
                if(resolved.archive==null||!RuntimeFiles.sha256(resolved.archive,deadline).equals(old.getString("loaderArchiveSha256")))throw new VrRuntimeFailure(VrRuntimeFailure.Stage.LOADER,"BROKEN","The selected client installer pin changed; active instance preserved");
                final Map<String,JSONObject> regenerated=new HashMap<>();LoaderInstaller.install(resolved,old.getJSONObject("questRecipe"),dir,new File(dir,"client.jar"),new File(old.getString("javaHome")),metadata,new JSONArray(),f->{String path=RuntimeFiles.relative(filesRoot,f);regenerated.put(path,new JSONObject().put("path",path).put("size",f.length()).put("sha256",RuntimeFiles.sha256(f,deadline)));},(job,home,m)->runLoaderProcessors(job,home,m),device.abi,RuntimeFiles.object(new File(old.getString("metadataPath"))));
                JSONArray rows=old.getJSONArray("files"),updated=new JSONArray();for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);updated.put(regenerated.getOrDefault(row.getString("path"),row));}old.put("files",updated);
            }
            MinecraftVersionFamily nativeFamily=new MinecraftVersionFamily(RuntimeFiles.object(new File(old.getString("metadataPath"))));NativeRuntimeSelection.install(manifest,nativeFamily,device.abi,nativeDir,cache,files,this::asset,deadline);
            installProgress.complete("repair",false);installProgress.begin("validate");
            if(quest){File dir=runtimeDirectory(instance),config=new File(instances.gameDirectory(id),"config/vivecraft-client-config.json"),staged=QuestVrValidator.stageConfig(instances.gameDirectory(id),dir);String before=config.isFile()?RuntimeFiles.sha256(config,deadline):null;try(InstanceTransaction tx=new InstanceTransaction(instances.directory(id),"runtime",deadline)){tx.put("game/config/vivecraft-client-config.json",staged,false,before);verifyReceipt(instance,old,progress);RuntimeFiles.write(new File(dir,"installed.json"),old);JSONObject pointer=RuntimeFiles.object(new File(runtimeBase(instance),"current.json"));pointer.put("transactionToken",tx.token);RuntimeFiles.write(new File(runtimeBase(instance),"current.json"),pointer);tx.commit();}}
            else{verifyReceipt(instance,old,progress);RuntimeFiles.write(new File(runtimeDirectory(instance),"installed.json"),old);}
            verified.put(id,ticket(instance,old));installProgress.complete("validate",false);installProgress.ready();files.stage("READY · repaired managed components only",1,1);return old;
        }catch(Exception e){if(installProgress!=null)installProgress.failed(e,stopRequest);throw e;}finally{INSTALLS.remove(id,this);active=null;installing="";installProgress=null;installThread=null;stopRequest="";}
    }
    public JSONObject officialCached(JSONObject instance)throws Exception {return RuntimeFiles.object(new File(runtimeBase(instance),"available/official.json"));}
    public JSONObject preflight(JSONObject instance,JSONObject official,RuntimeFiles.Progress p)throws Exception {
        MinecraftRuntimeProfile profile=resolve(instance,official,p);RuntimeFiles.write(new File(runtimeBase(instance),"available/official.json"),official);
        if(!profile.complete)throw new IOException("Support pending: "+profile.value.getJSONArray("missingComponents"));
        JSONObject metadata=RuntimeFiles.object(new File(runtimeBase(instance),"available/version.json"));JSONObject space=RuntimeStorage.installationEstimate(metadata,manifest.java(profile.value.getInt("javaMajor"),device.abi),filesRoot,cache,recipe(instance));if(space.getLong("availableBytes")<space.getLong("requiredBytesUpperBound"))throw new StorageGuard.InsufficientStorage(space.getLong("requiredBytesUpperBound"),space.getLong("availableBytes"));return space;
    }
    private JSONObject refreshContentReceipt(JSONObject instance,JSONObject old)throws Exception {
        JSONObject next=stageContentReceipt(instance,old);
        if(!selectionFingerprint(instance).equals(selectionFingerprint(instances.get(instance.getString("id")))))throw new IOException("Instance changed during receipt reconciliation; previous generation retained.");
        RuntimeFiles.write(new File(runtimeBase(instance),"current.json"),new JSONObject().put("generation",next.getString("generation")).put("previous",old.getString("generation")));
        return next;
    }
    // Both new installs and normal-Play receipt refresh need the platform's JNA mappings.
    // Phone mappings are explicitly declared by its APK, independently of Quest assets.
    private JSONArray questMappings(){JSONArray rows=manifest.data.optJSONArray(quest?"questJavaAssets":"phoneJavaAssets");return rows!=null?rows:new JSONArray();}
    private JSONArray questMappingsForReceipt(JSONObject receipt)throws Exception {
        JSONArray mappings=new JSONArray(questMappings().toString());
        if("ANDROID_LWJGL34".equals(receipt.optString("nativeGeneration"))){
            JSONObject metadata=RuntimeFiles.object(new File(receipt.getString("metadataPath")));
            JSONArray selected=NativeRuntimeSelection.javaAssets(manifest,new MinecraftVersionFamily(metadata),device.abi);
            for(int i=0;i<selected.length();i++)if(QuestSdlJavaReceipt.bridgeAsset(selected.getJSONObject(i)))mappings.put(selected.getJSONObject(i));
        }
        if(!quest&&!"ANDROID_LWJGL34".equals(receipt.optString("nativeGeneration"))){
            JSONArray java=manifest.data.getJSONArray("javaAssets");for(int n=0;n<java.length();n++)if(QuestSdlJavaReceipt.PHONE_LEGACY.equals(java.getJSONObject(n).optString("asset")))mappings.put(java.getJSONObject(n));
        }
        return mappings;
    }
    private boolean missingQuestMappings(JSONObject receipt)throws Exception {
        JSONArray mappings=questMappingsForReceipt(receipt),cp=receipt.getJSONArray("classpath");
        for(int i=0;i<mappings.length();i++){String path=new File(cache,"java-assets/"+mappings.getJSONObject(i).getString("checksum")+".jar").getAbsolutePath();boolean present=false;for(int n=0;n<cp.length();n++)if(path.equals(cp.getString(n)))present=true;if(!present)return true;}return false;
    }
    private JSONObject upgradeQuestMappings(JSONObject instance,JSONObject receipt)throws Exception {
        if(!missingQuestMappings(receipt))return receipt;
        try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(instance.getString("id")))){return refreshContentReceipt(instance,receipt);}
    }
    /** Caller holds the instance lease. Only a fully verified disposable generation can be activated. */
    private JSONObject stageContentReceipt(JSONObject instance,JSONObject old)throws Exception {
        if(!coreFingerprint(instance).equals(old.optString("coreFingerprint")))throw new IOException("Runtime settings changed; repair / update the runtime first.");
        long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(4);JSONObject next=new JSONObject(old.toString());JSONArray kept=new JSONArray();String gamePrefix=RuntimeFiles.relative(filesRoot,instances.gameDirectory(instance.getString("id")))+"/mods/";
        ManagedRuntimePaths.migrateReceipt(filesRoot,instances.directory(instance.getString("id")),next);
        File record=new File(runtimeDirectory(instance),"managed-mods.json");boolean recordVerified=false;
        JSONArray rows=next.getJSONArray("files");for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);String path=row.getString("path");if(!path.startsWith(gamePrefix)&&!path.endsWith("/managed-mods.json"))kept.put(row);}
        for(int i=0;i<rows.length();i++){JSONObject row=rows.getJSONObject(i);if(RuntimeFiles.safe(filesRoot,row.getString("path")).equals(record.getCanonicalFile()))recordVerified=record.isFile()&&record.length()==row.getLong("size")&&RuntimeFiles.sha256(record,deadline).equals(row.getString("sha256"));}
        if(!recordVerified)throw new IOException("Managed mod ownership proof needs Repair Instance; files preserved.");
        JSONObject managed=RuntimeFiles.object(record);JSONArray oldUsers=old.optJSONArray("userModFiles");if(oldUsers!=null)for(int i=0;i<oldUsers.length();i++)managed.remove(oldUsers.getString(i));
        Set<String> optionalOwned=InstanceModInventory.optionalRuntimeFiles(old);JSONArray selectedMods=instance.optJSONArray("mods");if(selectedMods!=null)for(int i=0;i<selectedMods.length();i++){String name=selectedMods.getJSONObject(i).optString("filename");if(optionalOwned.contains(name))managed.remove(name);}
        JSONArray mods=instance.optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++){JSONObject m=mods.getJSONObject(i);if(m.optBoolean("pack")||!m.optBoolean("enabled"))continue;File f=RuntimeFiles.safe(instances.gameDirectory(instance.getString("id")),"mods/"+InstanceModInventory.localFileName(m.getString("filename")));if(!f.isFile()||!RuntimeFiles.hash(f,m.getString("sha512"),deadline).equals(m.getString("sha512")))throw new IOException("Selected mod needs repair: "+m.optString("name"));managed.put(f.getName(),RuntimeFiles.sha256(f,deadline));}
        Iterator<String> names=managed.keys();while(names.hasNext()){String name=names.next();File f=RuntimeFiles.safe(instances.gameDirectory(instance.getString("id")),"mods/"+name);if(!f.isFile()||!RuntimeFiles.sha256(f,deadline).equals(managed.getString(name)))throw new IOException("Required runtime mod needs repair: "+name);stamp(kept,f,deadline);}
        String generation=UUID.randomUUID().toString();File dir=RuntimeFiles.safe(new File(runtimeBase(instance),"generations"),generation);dir.mkdirs();record=new File(dir,"managed-mods.json");RuntimeFiles.write(record,managed);stamp(kept,record,deadline);
        next.put("files",kept).put("generation",generation).put("selectionFingerprint",selectionFingerprint(instance)).put("userModFiles",userModFiles(instance));
        if(missingQuestMappings(next))try(RuntimeFiles bundledFiles=downloader(null)){JSONArray mappings=questMappingsForReceipt(next);for(int i=0;i<mappings.length();i++){JSONObject a=mappings.getJSONObject(i);File f=bundled(a,bundledFiles,deadline);if(!quest&&QuestSdlJavaReceipt.PHONE_LEGACY.equals(a.getString("asset"))){QuestSdlJavaReceipt.rebindPhoneLegacy(next,a,f,filesRoot,cache,deadline);continue;}if(quest?QuestSdlJavaReceipt.bridgeAsset(a):QuestSdlJavaReceipt.phoneBridgeAsset(a)){if(quest)QuestSdlJavaReceipt.rebind(next,a,f,filesRoot,cache,deadline);else QuestSdlJavaReceipt.rebindPhone(next,a,f,filesRoot,cache,deadline);continue;}JSONArray cp=next.getJSONArray("classpath");boolean present=false;for(int n=0;n<cp.length();n++)if(f.getAbsolutePath().equals(cp.getString(n)))present=true;if(!present){cp.put(f.getAbsolutePath());stamp(next.getJSONArray("files"),f,deadline);}}if(quest)next.put("questJavaMappings",4039);}
        // Fingerprint belongs to the candidate, never the old receipt. Full hash/path/MC/loader/ABI/VR checks still run.
        verifyReceipt(instance,next,null);if(quest)QuestReceiptRecovery.write(dir,next);else RuntimeFiles.write(new File(dir,"installed.json"),next);return next;
    }
    /** Stage pointer with the content journal: metadata's contentRevision is the commit marker. */
    public void stageContentChange(JSONObject next,InstanceTransaction transaction)throws Exception {
        JSONObject old=savedReceipt(next);if(old==null)return;
        JSONObject receipt=stageContentReceipt(next,old);File pointer=new File(runtimeBase(next),"current.json"),staged=new File(runtimeDirectory(next),"content-pointer.partial");
        try{RuntimeFiles.write(staged,new JSONObject().put("generation",receipt.getString("generation")).put("previous",old.getString("generation")));
            transaction.put("runtime4010/current.json",staged,false,RuntimeFiles.sha256(pointer,System.nanoTime()+TimeUnit.MINUTES.toNanos(1)));
        }finally{Files.deleteIfExists(staged.toPath());}
        verified.remove(next.getString("id"));receiptCache.remove(next.getString("id"));receiptKeys.remove(next.getString("id"));
    }
    public void trimDiscretionaryMemory(){receiptCache.clear();receiptKeys.clear();verified.clear();}
    public JSONObject storage(JSONObject instance)throws Exception {long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);return new JSONObject().put("cacheBytes",RuntimeStorage.size(cache,limit)).put("instanceBytes",RuntimeStorage.size(instances.directory(instance.getString("id")),limit)).put("availableBytes",StorageGuard.available(filesRoot)).put("components",components(instance));}
    public JSONObject storageBreakdown(JSONObject instance)throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        String id = instance.getString("id");
        File game = instances.gameDirectory(id);
        File directory = instances.directory(id);
        return new JSONObject()
            .put("mods", RuntimeStorage.size(new File(game, "mods"), limit))
            .put("worlds", RuntimeStorage.size(new File(game, "saves"), limit))
            .put("downloads", RuntimeStorage.size(new File(directory, "content/packs"), limit))
            .put("instance", RuntimeStorage.size(directory, limit))
            .put("sharedCache", RuntimeStorage.size(cache, limit))
            .put("available", StorageGuard.available(filesRoot));
    }

    public JSONObject unusedCache()throws Exception {return RuntimeStorage.unused(filesRoot,cache,instances);}
    public long cleanCache(JSONObject reviewed)throws Exception {try(RuntimeLease lease=RuntimeLease.acquire(cache)){return RuntimeStorage.clean(filesRoot,cache,instances,reviewed);}}
    public void uninstall(JSONObject instance,boolean entire)throws Exception {
        String id=instance.getString("id");
        if(entire){InstanceDeletion.delete(instances,id);verified.remove(id);return;}
        try(RuntimeLease instanceLease=RuntimeLease.acquire(instances.directory(id));RuntimeLease cacheLease=RuntimeLease.acquire(cache)) {
            verified.remove(id);recover(instance);long limit=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
                File record=new File(runtimeDirectory(instance),"managed-mods.json");
                if(record.isFile()) {
                    JSONObject managed=RuntimeFiles.object(record),current=instances.get(id);Set<String> userNames=new HashSet<>();JSONArray user=current.optJSONArray("mods");
                    if(user!=null)for(int i=0;i<user.length();i++)if(!user.getJSONObject(i).optBoolean("pack"))userNames.add(user.getJSONObject(i).optString("filename"));
                    try(InstanceTransaction transaction=new InstanceTransaction(instances.directory(id),"content",limit)) {
                        Iterator<String> names=managed.keys();while(names.hasNext()) {
                            String name=ContentPolicy.fileName(names.next());File target=RuntimeFiles.safe(instances.gameDirectory(id),"mods/"+name);
                            // Only unchanged runtime-owned VR/required mods may be removed. User additions and edits stay.
                            if(!userNames.contains(name)&&target.isFile()&&RuntimeFiles.sha256(target,limit).equals(managed.getString(name)))transaction.remove("game/mods/"+name,managed.getString(name));
                        }
                        current.put("contentRevision",transaction.token);instances.replace(id,current);transaction.commit();
                    }
                }
                RuntimeStorage.deleteManagedTree(runtimeBase(instance),limit);
        }
    }
    private static JSONArray userModFiles(JSONObject instance)throws Exception {JSONArray out=new JSONArray(),mods=instance.optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++){JSONObject m=mods.getJSONObject(i);if(!m.optBoolean("pack")&&m.optBoolean("enabled"))out.put(m.getString("filename"));}return out;}
    public static String coreFingerprint(JSONObject instance)throws Exception {JSONObject core=new JSONObject(instance.toString());core.remove("mods");return selectionFingerprint(core);}
    /** Display labels/artwork/status cannot change runtime identity. Include every file/enable/pack selection. */
    private static JSONArray modSelection(JSONArray mods)throws Exception {
        java.util.List<String> rows=new java.util.ArrayList<>();if(mods!=null)for(int i=0;i<mods.length();i++){JSONObject mod=mods.getJSONObject(i);JSONArray row=new JSONArray();for(String key:new String[]{"projectId","versionId","filename","sha512","sourcePath","minecraftVersion","loader","fromPack"})row.put(mod.optString(key));for(String key:new String[]{"pack","enabled","imported","includeOptionalFiles"})row.put(mod.optBoolean(key));JSONObject pack=mod.optJSONObject("packFiles");JSONArray files=new JSONArray();if(pack!=null){java.util.TreeSet<String> names=new java.util.TreeSet<>();for(java.util.Iterator<String> keys=pack.keys();keys.hasNext();)names.add(keys.next());for(String name:names)files.put(new JSONArray().put(name).put(pack.getString(name)));}row.put(files);rows.add(row.toString());}java.util.Collections.sort(rows);JSONArray out=new JSONArray();for(String row:rows)out.put(new JSONArray(row));return out;
    }
    public static String selectionFingerprint(JSONObject instance)throws Exception {JSONObject key=new JSONObject().put("id",instance.getString("id")).put("minecraftVersion",instance.optString("minecraftVersion")).put("loader",instance.optString("loader","vanilla")).put("loaderVersion",instance.optString("loaderVersion")).put("ramMb",instance.optInt("ramMb")).put("vrEnabled",instance.optJSONObject("vr")!=null&&instance.optJSONObject("vr").optBoolean("enabled")).put("recommendedMods",instance.optBoolean("recommendedMods")).put("mods",modSelection(instance.optJSONArray("mods")));return RuntimeFiles.hex(MessageDigest.getInstance("SHA-256").digest(key.toString().getBytes(StandardCharsets.UTF_8)));}
    public void pause(){if(!installing.isEmpty())controlInstallation(installing,true);else{RuntimeFiles f=active;if(f!=null)f.cancel();}}
    public void cancel(){if(!installing.isEmpty())controlInstallation(installing,false);else{RuntimeFiles f=active;if(f!=null)f.cancel();}}
    public void close(){cancel();}
}
