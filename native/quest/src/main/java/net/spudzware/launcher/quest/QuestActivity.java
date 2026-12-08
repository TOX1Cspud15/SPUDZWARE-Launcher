package net.spudzware.launcher.quest;

import android.app.Activity;
import android.os.*;
import android.view.*;
import android.graphics.*;
import android.content.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.nativecore.ServiceConnection;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import net.spudzware.launcher.mobile.hosting.ServiceAccount;
import net.spudzware.launcher.mobile.hosting.HostHttp;

/** Original spatial launcher artwork; all input/layout coordinates are shared with OpenXR. */
public final class QuestActivity extends Activity implements SurfaceHolder.Callback {
    private static final boolean HOST_RENDER=BuildConfig.DEBUG&&Boolean.getBoolean("spudzware.quest.hostRender");
    static {if(!HOST_RENDER)System.loadLibrary("spudzware_quest");}
    private native void nativeStart();private native void nativeStop();private native void nativePanel(int[] pixels);
    private native boolean nativeRetainLoading();
    private native void nativeAvatar(int[] pixels,boolean slim);
    private native void nativeAppearance(int side,int pose);
    private native void nativeControllerCheck(boolean enabled);
    private int controllerCheckState;
    private boolean previewSeated,previewVignette;
    private int previewSnap,previewAngle;

    public void onControllerCheck(int state) {
        ui.post(() -> {
            if (!closed && "Controller Check".equals(page)) {
                controllerCheckState = state;
                draw();
            }
        });
    }
    private native void nativeEnvironmentTime(int preset);
    private final QuestPlayConsent playConsent=new QuestPlayConsent();private String playReviewInstance="",playReviewIdentity="";private JSONObject playReviewProfile;
    private String characterKey="";private long characterRetryAt;private boolean characterLoaded,characterPending;
    private native void nativeLayout(int[] buttons,int epoch,float scale,float distance,int pointer,boolean haptics,int graphics,int drawDistance);
    private int artworkPage;private boolean editingInstanceName;private String imageTarget="";private NativeStartup startup;private ContentArtwork artwork;private boolean startupVisible=false;private JSONObject vrSummary;
    private QuestAudio audio;private Bitmap panelBitmap;private int[] panelPixels;private boolean wasVerified,signInRequested;
    private MicrosoftAuth auth;private NativeSettings settings;private NativeInstances instances;private android.content.SharedPreferences comfort;
    private volatile boolean deletionInProgress,cancelDeletionRequested;private volatile long availableStorage=-1,storageCheckedAt;private final java.util.concurrent.atomic.AtomicBoolean storagePending=new java.util.concurrent.atomic.AtomicBoolean();private JSONObject managerStorage,cacheReview,deletionReview,deletionResult;private String deletionId="";private boolean deleteWholeInstance,keepDeletedWorlds=true;private final Map<Integer,String> deletionTargets=new HashMap<>();private String integrityKey="";private long lastInstallUpdate;private long installDone,installTotal;private String installStage="";private String workLabel="Connecting to service…";private String page="Home",notice="",runtime="Waiting for OpenXR";private int epoch=1,offset;private Bitmap logo;private volatile boolean closed;private final java.util.concurrent.atomic.AtomicBoolean destroyQueued=new java.util.concurrent.atomic.AtomicBoolean();
    private final Handler ui=new Handler(Looper.getMainLooper());private final ArrayList<Integer> buttons=new ArrayList<>();private final Paint paint=new Paint(3);
    private final Runnable tick=new Runnable(){public void run(){if(!closed){if(page.equals("Minecraft Launch")&&launchHistory!=null&&!handoffDispatched)AsyncCleanup.execute("pending launch view",()->{try{launchView=launchHistory.refresh();ui.post(()->{if(!closed)draw();});}catch(Exception error){android.util.Log.w("SPUDZWARE-LAUNCH","Pending launch view unavailable",error);}});draw();ui.postDelayed(this,1000);}}};
    private static final int WHITE=DesignTokens.TEXT,MUTED=DesignTokens.MUTED,VIOLET=DesignTokens.VIOLET;
    private NativeCatalog catalog;private ServiceAccount services;private volatile HostHttp directoryHttp;
    private JSONObject recoveryJob,recoveryProposal;private String activePackId="";private final Object workGate=new Object();private boolean workStarted,stopBeforeWork;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private Future<?> operation;
    private JSONArray versions=new JSONArray(),results=new JSONArray(),serviceServers=new JSONArray();private JSONObject review,spudLink;
    private String contentTechnicalDetails="";private String search="",filterLoader="fabric",searchOrigin="Mod Manager",serviceName="Not connected";private int resultPage,requestEpoch;private boolean busy,spudLinking;private String runtimeWorkInstance="";private volatile String workStop="";
    private final VRAccountInput accountInput=new VRAccountInput();private boolean passwordField;private int keyPage;
    private JSONObject vrInfo;private boolean serviceConnected;
    private final QuestNavigation navigation=new QuestNavigation();private JSONArray vrChoices=new JSONArray(),discoveryRows=new JSONArray();private long versionsCheckedAt;private String versionSource="Metadata not refreshed";
    private String versionFilter="RELEASES",versionQuery="",savedContentSearch="";private boolean versionNumberKeys=true;private QuestVersionManifest questManifest;private SpudzwareMinecraftRuntime gameRuntime;private volatile boolean gameLaunching;private QuestMinecraftRuntime.Check gameCheck;private String checkedInstance="";
    private String draftName="My VR World",draftVersion="",draftMode="MANUAL",draftLoader="",draftResolvedLoaderVersion="",draftLoaderMode="MANUAL",versionOrigin="Home",loaderOrigin="Home",loaderVersion="",pendingVersion="";private int createStep;private boolean draftRecommended=true,autoChecked;
    private final QuestExperimentalAccess experimentalAccess=new QuestExperimentalAccess();
    private JSONObject experimentalReviewProfile;private boolean experimentalReviewDraft;private String experimentalReviewIdentity="",experimentalReviewInstanceId="",experimentalConsentedInstanceId="";
    private RuntimeManifest creationManifest;private String creationIdentity="",creationFailure="";
    private String creationProblem(JSONObject p){if(menuReading&&menuCreation.containsKey(p))return menuCreation.get(p);String problem;
        if(menuReading){String key=p==null?"missing":p.optString("minecraftVersion")+"/"+p.optString("loaderType")+"/"+p.optString("loaderVersion");String hint=menuCreationHint.display(questManifest,versions,key,android.os.SystemClock.uptimeMillis(),worker,()->freshCreationProblem(p),()->ui.post(()->{if(!closed)draw();}));problem=hint==null?"Checking runtime requirements…":hint;}
        else problem=computeCreationProblem(p);if(menuReading)menuCreation.put(p,problem);return problem;}
    private String freshCreationProblem(JSONObject p){if(p==null)return "No exact pinned Quest runtime recipe. Resolve the selected loader first.";try{JSONObject policy=questManifest==null?null:questManifest.profile(p.optString("minecraftVersion"),p.optString("loaderType"));if(policy!=null&&policy.optString("status").equals("BROKEN"))return "Quest recipe revoked; existing data is preserved.";return QuestCreationPolicy.problem(p,RuntimeManifest.load(this));}catch(Exception invalid){return "Runtime catalogue unavailable: "+invalid.getMessage();}}
    private String computeCreationProblem(JSONObject p){
        if(p==null)return "No exact pinned Quest runtime recipe. Resolve the selected loader first.";
        JSONObject policy=questManifest==null?null:questManifest.profile(p.optString("minecraftVersion"),p.optString("loaderType"));
        if(policy!=null&&policy.optString("status").equals("BROKEN"))return "Quest recipe revoked; existing data is preserved.";
        String identity=QuestExperimentalReview.identity(p);
        if(identity.isEmpty())return "Malformed Quest recipe.";
        if(!identity.equals(creationIdentity)){
            try{if(creationManifest==null)creationManifest=RuntimeManifest.load(this);creationFailure=QuestCreationPolicy.problem(p,creationManifest);}
            catch(Exception e){creationFailure="Runtime catalogue unavailable: "+e.getMessage();}
            creationIdentity=identity;
        }
        return creationFailure;
    }
    private boolean installableQuestProfile(JSONObject p){return creationProblem(p).isEmpty();}
    private boolean publicPlayAllowed(JSONObject p){if(menuReading&&menuPlay.containsKey(p))return menuPlay.get(p);boolean allowed=computePublicPlayAllowed(p);if(menuReading)menuPlay.put(p,allowed);return allowed;}
    private boolean computePublicPlayAllowed(JSONObject p){if(p==null||!installableQuestProfile(p.optJSONObject("questStack")))return false;if(QuestReleasePolicy.accepted(this,p))return releasePlayAllowed(p);return QuestVRCompatibilityResolver.verified(p.optJSONObject("questStack"));}
    private boolean releasePlayAllowed(JSONObject p){if(!BuildConfig.QUEST_RELEASE_UI)return false;try{return QuestRuntimeHost.requested(this)&&QuestRuntimeHost.normalDefault(this)&&QuestReleasePolicy.accepted(this,p);}catch(Exception unavailable){return false;}}
    private boolean optionalVersionTesting(){try{if(publicPlayAllowed(selected()))return false;return QuestVersionBrowser.optionalTesting(selected(),QuestRuntimeHost.profile(this),BuildConfig.DEBUG&&settings.developerMode())&&installableQuestProfile(selected().optJSONObject("questStack"));}catch(Exception unavailable){return false;}}
    private boolean savedPlayCandidate(JSONObject p){if(p==null||gameRuntime==null||PackPresentation.pending(p))return false;try{JSONObject receipt=gameRuntime.savedReceipt(p);return receipt!=null&&SpudzwareMinecraftRuntime.selectionFingerprint(p).equals(receipt.optString("selectionFingerprint"))&&runtimeState(p)==InstanceInstallState.REPAIR_REQUIRED;}catch(Exception unavailable){return false;}}
    private String launcherAction(JSONObject p){return savedPlayCandidate(p)?"PLAY":menuReading?runtimeState(p).action(gameRuntime.resumable(p)):gameRuntime.action(p);}
    private boolean runtimeActionAllowed(JSONObject p){return p!=null&&gameRuntime!=null&&installableQuestProfile(p.optJSONObject("questStack"));}

    private JSONObject configurationOriginal,installationPlan,installationTarget;private boolean installationRepair;private String loaderError="",installationError="";private JSONArray loaderVersionChoices=new JSONArray();
    private String loaderReason="",loaderSelection="";private JSONObject loaderCandidateProfile;private JSONArray loaderChoices=new JSONArray();private JSONObject pendingProfile,draftRuntimeProfile;private QuestProfileStore profileStore;
    private final Runnable servicePoll=()->{if(!spudLinking||closed)return;worker.execute(()->{try{JSONObject state=services.pollLink();ui.post(()->{if(closed||!spudLinking)return;String value=state.optString("status");if(value.equals("pending"))ui.postDelayed(servicePollTask(),5000);else{spudLinking=false;spudLink=null;notice=value.equals("approved")?"SPUDZWARE account connected.":"SPUDZWARE link "+value;loadServiceName();epoch++;draw();}});}catch(Exception e){ui.post(()->{if(closed)return;spudLinking=false;spudLink=null;services.cancelLink();notice="SPUDZWARE linking failed or timed out. Try again.";epoch++;draw();});}});};
    private Runnable servicePollTask(){return servicePoll;}
    private interface Work{void run() throws Exception;}
    private boolean contentPage(){return Arrays.asList("Modpacks","Mod Manager","Review Downloads","Installed Mods").contains(page);}
    private void work(Work job,Runnable done){
        if(busy)return;busy=true;workStop="";runtimeWorkInstance=page.equals("Installation")&&selected()!=null?selected().optString("id"):"";final boolean contentJob=!activePackId.isEmpty();if(contentPage()||contentJob)contentTechnicalDetails="";int request=++requestEpoch;
        synchronized(workGate){workStarted=false;stopBeforeWork=false;}
        operation=worker.submit(()->{synchronized(workGate){if(stopBeforeWork)return;workStarted=true;}try{job.run();if(!workStop.isEmpty())throw new java.io.InterruptedIOException("Installation stopped.");ui.post(()->{if(request!=requestEpoch)return;busy=false;runtimeWorkInstance="";if(contentJob)activePackId="";if(closed)return;epoch++;done.run();refreshAvailableStorage();draw();});}
            catch(Exception e){ui.post(()->{if(request!=requestEpoch)return;busy=false;runtimeWorkInstance="";if(contentJob)activePackId="";if(closed)return;if(page.equals("SPUDZWARE Account")&&spudLink==null)spudLinking=false;String problem=RuntimeLog.safe(e.getMessage()==null?"Service request failed.":e.getMessage());if(!workStop.isEmpty()){notice=workStop+" · Verified cache and incomplete instance kept.";installationError="";epoch++;draw();return;}if(contentJob||contentPage()){contentTechnicalDetails=problem;notice=ContentPresentation.issue(problem);}else if(page.equals("Loader Picker")||page.equals("Runtime Summary"))loaderError=problem;else if(page.equals("Installation")||page.equals("Install Plan"))installationError=problem;else notice=problem;epoch++;draw();});}
        });draw();
    }
    private void cancelWork(){
        if(deletionInProgress){cancelDeletionRequested=true;notice="Deletion cancellation requested. Waiting for the safe result; committed deletion cannot be undone.";return;}
        if(!activePackId.isEmpty()&&busy){String action=closed?"interrupt":"cancel";
            try{JSONArray jobs=NativeOperations.list(getFilesDir());for(int n=0;n<jobs.length();n++){JSONObject job=jobs.getJSONObject(n);if(activePackId.equals(job.optString("instanceId"))&&job.optBoolean("workerActive")){NativeOperations.control(getFilesDir(),job.getString("id"),action);workLabel="Stopping installation at a safe point…";return;}}
                synchronized(workGate){if(!workStarted){stopBeforeWork=true;if(operation!=null)operation.cancel(true);JSONObject target=instances.get(activePackId);if(!target.optString("modpackProjectId").isEmpty()){target.put("modpackInstallState",closed?"INTERRUPTED":"CANCELLED");instances.replace(activePackId,target);}activePackId="";busy=false;requestEpoch++;return;}}
                catalog.cancel();if(operation!=null)operation.cancel(true);workLabel="Stopping installation at a safe point…";return;
            }catch(Exception e){notice=PackPresentation.issue(e.getMessage());return;}
        }
        stopRuntimeWork(false);
    }
    private void stopRuntimeWork(boolean pause){
        workStop=pause?"PAUSED":"CANCELLED";
        synchronized(workGate){if(busy&&!workStarted){stopBeforeWork=true;if(operation!=null)operation.cancel(true);requestEpoch++;busy=false;runtimeWorkInstance="";return;}}
        if(!runtimeWorkInstance.isEmpty())SpudzwareMinecraftRuntime.controlInstallation(runtimeWorkInstance,pause);
        if(catalog!=null)catalog.cancel();if(gameRuntime!=null){if(pause)gameRuntime.pause();else gameRuntime.cancel();}HostHttp directory=directoryHttp;if(directory!=null)directory.cancel();if(operation!=null)operation.cancel(true);if(services!=null)services.cancelLogin();
    }
    private boolean allowedWhileBusy(int action){return action==998||action==999||action==0||action==10||action==32||(!activePackId.isEmpty()||!runtimeWorkInstance.isEmpty())&&(action==315||action==13||action==4||action>=61000&&action<61002||action>=61100&&action<61102||action>=61300&&action<61302);}
    private void refreshAvailableStorage(){if(closed||System.currentTimeMillis()-storageCheckedAt<30000||!storagePending.compareAndSet(false,true))return;worker.execute(()->{try{availableStorage=StorageGuard.available(getFilesDir());storageCheckedAt=System.currentTimeMillis();}catch(Exception unavailable){availableStorage=-1;}finally{storagePending.set(false);}});}
    private void loadServiceName(){try{JSONObject identity=services.account();serviceConnected=identity!=null;serviceName=identity==null?"Not connected":identity.optString("name","Connected");}catch(Exception e){serviceConnected=false;serviceName="Reconnect SPUDZWARE";}}
    private void browse(){workLabel="Finding compatible Modrinth projects…";offset=0;results=new JSONArray();JSONObject selected=selected();String mc=selected==null||page.equals("Modpacks")?"":selected.optString("minecraftVersion");if(selected!=null)filterLoader=selected.optString("loader","fabric");work(()->{JSONObject result=catalog.search(search,page.equals("Modpacks")?"modpack":"mod",mc,page.equals("Modpacks")?"vanilla":filterLoader,resultPage*12);results=result.getJSONArray("hits");},()->{});}
    private void fetchVersions(){fetchVersions(false);}
    private void fetchVersions(boolean force){workLabel="Loading current Minecraft versions…";work(()->versions=catalog.minecraft(force),()->versionSource=catalog.metadataStatus());}
    private void fetchVrChoices(boolean useLatest){fetchVrChoices(useLatest,false);}
    private void rememberProfile(JSONObject profile){try{profileStore.remember(profile);}catch(Exception unavailable){/* The full verified recipe is already persisted in this instance. */}}
    private final QuestMenuHint menuLatestHint=new QuestMenuHint(),menuCreationHint=new QuestMenuHint();
    private JSONObject displayLatestProfile(){try{QuestVersionManifest manifest=questManifest;JSONArray official=versions;String value=menuLatestHint.display(manifest,official,"latest",android.os.SystemClock.uptimeMillis(),worker,()->{JSONObject fresh=latestProfile(official,manifest);return fresh==null?null:fresh.toString();},()->ui.post(()->{if(!closed)draw();}));return value==null?null:new JSONObject(value);}catch(Exception unavailable){return null;}}
    private JSONObject latestProfile(){return latestProfile(versions,questManifest);}
    private JSONObject latestProfile(JSONArray official,QuestVersionManifest manifest){try{return manifest==null?null:profileStore.latest(official,QuestReleasePolicy.annotate(this,manifest));}catch(Exception e){return null;}}
    private void selectLatestProfile(){workLabel="Finding the latest verified runtime…";JSONObject[] latest=new JSONObject[1];work(()->latest[0]=latestProfile(),()->{if(latest[0]==null)offerNewestExperimental();else selectProfile(latest[0],"AUTO");});}
    private void openVersions(String origin)throws Exception{versionOrigin=origin;if(origin.equals("Create")){versionFilter="RELEASES";versionQuery="";}vrChoices=filteredVersions();go("VR Versions");fetchVrChoices(false);}
    // Official browsing survives unavailable Quest review/instance metadata; it cannot certify Play.
    private QuestVersionManifest availableQuestProfiles()throws Exception{
        QuestVersionManifest current;
        try{current=QuestVersionManifest.current(this);}catch(Exception unavailable){versionSource+=" · Quest compatibility unavailable";return questManifest!=null?questManifest:new QuestVersionManifest(new JSONObject().put("schemaVersion",2).put("revision","unavailable").put("profiles",new JSONArray()));}
        try{return QuestReleasePolicy.annotate(this,profileStore.overlay(current,RuntimeManifest.load(this)));}catch(Exception unavailable){versionSource+=" · saved Quest reviews unavailable";return current;}
    }
    private void fetchVrChoices(boolean useLatest,boolean force){workLabel="Checking official and Quest versions…";work(()->{
        try{versions=catalog.versionIndex(force).all;versionSource=catalog.metadataStatus();}catch(Exception e){if(Thread.currentThread().isInterrupted())throw e;versionSource="Official feed unavailable · saved version data only · retry REFRESH";}
        if(RuntimeCatalogUpdates.configured())try{RuntimeCatalogUpdates.refresh(this);}catch(Exception unavailable){versionSource+=" · signed Quest review refresh unavailable";}
        questManifest=availableQuestProfiles();
        try{discoveryRows=catalog.questDiscovery(versions,questManifest,force,discoveryLoader());}catch(Exception unavailable){if(Thread.currentThread().isInterrupted())throw unavailable;discoveryRows=new JSONArray();versionSource+=" · Vivecraft metadata unavailable";}
        versionsCheckedAt=System.currentTimeMillis();vrChoices=filteredVersions();vrSummary=new JSONObject().put("latestOfficialRelease",catalog.latestRelease()).put("total",versions.length());
    },()->{refreshDraftProfile();if(useLatest)selectLatestProfile();});}
    private void offerNewestExperimental(){if(BuildConfig.QUEST_RELEASE_UI||!BuildConfig.DEBUG||!settings.developerMode()){notice="No physically verified Quest recipe. Browse Versions for current upstream availability.";return;}JSONObject candidate=questManifest.newestExperimental(versions);if(candidate==null){notice="No complete Quest VR runtime is available for the current filter.";return;}new android.app.AlertDialog.Builder(this).setTitle("Newest EXPERIMENTAL Quest VR runtime").setMessage(candidate.optString("minecraftVersion")+" · "+candidate.optString("loaderType")+" · install/files can be validated, physical VR gameplay is unverified. Your current known-good instance is preserved.").setNegativeButton("Keep current",null).setPositiveButton("Use experimental",(d,w)->selectProfile(candidate,"MANUAL")).show();}
    private void createVrProfile(int index){try{if(index<0||index>=vrChoices.length())return;JSONObject choice=vrChoices.getJSONObject(index);String mc=choice.getString("minecraftVersion");JSONObject profile=questManifest.profile(mc,discoveryLoader());if(!allowedQuestProfile(profile)){pendingVersion=mc;go("Version Pending");loaderVersion=mc;loaderOrigin=versionOrigin.equals("Create")?"Create":"Version Change";loaderChoices=questLoaderChoices(mc,null);notice="Checking this version’s exact loader and VR requirements. Current instance preserved.";refreshLoaderChoices();return;}
        JSONObject old=selected();if(!versionOrigin.equals("Create")&&old!=null){JSONObject matching=questManifest.profile(mc,old.optString("loader"));if(!QuestVRCompatibilityResolver.selectable(matching)){pendingProfile=profile;loaderOrigin="Version Change";loaderVersion=mc;loaderChoices=questLoaderChoices(mc,null);go("Loader Change Required");return;}profile=matching;}
        selectProfile(profile,"MANUAL");}catch(Exception e){notice=e.getMessage();}}
    private boolean allowedQuestProfile(JSONObject p){if(p==null)return false;JSONObject policy=questManifest==null?null:questManifest.profile(p.optString("minecraftVersion"),p.optString("loaderType"));if(policy!=null&&policy.optString("status").equals("BROKEN"))return false;return QuestVRCompatibilityResolver.verified(p)||selected()!=null&&playConsent.permits(selected().optString("id"),QuestExperimentalReview.identity(p),installableQuestProfile(p),false)||selected()!=null&&selected().optString("id").equals(experimentalConsentedInstanceId)&&experimentalAccess.permits(QuestExperimentalReview.identity(p),BuildConfig.DEBUG,settings.developerMode(),p.optString("status").equals("EXPERIMENTAL"),false);}
    private void selectProfile(JSONObject profile,String mode){try{if(!installableQuestProfile(profile))throw new java.io.IOException(creationProblem(profile));
        if(versionOrigin.equals("Create")){boolean retained=profile.optString("minecraftVersion").equals(draftVersion)&&profile.optString("loaderType").equals(draftLoader)&&profile.optString("loaderVersion").equals(draftResolvedLoaderVersion);pendingVersion="";draftVersion=profile.getString("minecraftVersion");draftRuntimeProfile=new JSONObject(profile.toString());draftResolvedLoaderVersion=profile.optString("loaderVersion");draftMode=mode;draftLoader=mode.equals("AUTO")||retained||QuestVRCompatibilityResolver.verified(profile)&&"fabric".equals(profile.optString("loaderType"))?profile.getString("loaderType"):"";draftLoaderMode=mode.equals("AUTO")?"AUTO":"MANUAL";createStep=2;go("New Instance");return;}
        JSONObject old=selected();if(old==null){notice="Create an instance first.";return;}
        configurationOriginal=new JSONObject(old.toString());loaderOrigin="Home";loaderVersion=profile.getString("minecraftVersion");loaderSelection=profile.getString("loaderType");loaderCandidateProfile=new JSONObject(profile.toString());loaderError="";go("Runtime Summary");
    }catch(Exception e){notice=e.getMessage();}}
    private JSONArray questLoaderChoices(String minecraft, JSONArray upstream)throws Exception {
        JSONArray rows=upstream==null?questManifest.loaders(minecraft):questManifest.loaders(minecraft,upstream);
        return QuestVersionBrowser.withoutVanilla(rows);
    }
    private void openLoaders(String origin)throws Exception{loaderOrigin=origin;JSONObject old=selected();loaderVersion=origin.equals("Create")?(pendingVersion.isEmpty()?draftVersion:pendingVersion):origin.equals("Version Change")?(pendingProfile!=null?pendingProfile.optString("minecraftVersion"):pendingVersion):old==null?"":old.optString("minecraftVersion");if(loaderVersion.isEmpty()){notice="Choose a Minecraft version first.";return;}configurationOriginal=old==null?null:new JSONObject(old.toString());loaderError="";loaderSelection=origin.equals("Create")?draftLoader:old==null?"":old.optString("loader");loaderCandidateProfile=null;loaderChoices=questLoaderChoices(loaderVersion,null);go("Loader Picker");refreshLoaderChoices();}
    private void chooseLoader(int index)throws Exception {
        if(index<0||index>=loaderChoices.length())return;
        JSONObject choice=loaderChoices.getJSONObject(index);String type=choice.getString("type");
        loaderSelection=type;loaderCandidateProfile=null;loaderError="";
        loaderVersionChoices=choice.optJSONArray("upstreamVersions");if(loaderVersionChoices==null)loaderVersionChoices=choice.optJSONArray("versions");if(loaderVersionChoices==null)loaderVersionChoices=new JSONArray();
        if(!choice.optBoolean("selectable")&&!choice.optBoolean("upstreamAvailable")){
            loaderError="This loader is not available for Minecraft "+loaderVersion+". "+choice.optString("reason");return;
        }
        JSONObject pinned=questManifest.profile(loaderVersion,type);
        if(QuestVRCompatibilityResolver.selectable(pinned)&&choice.optString("version").equals(pinned.optString("loaderVersion"))&&installableQuestProfile(pinned)){
            stageLoaderCandidate(pinned);
            notice="Selected reviewed "+type.toUpperCase(Locale.ROOT)+" "+pinned.optString("loaderVersion")+". "+(net.spudzware.nativecore.runtime.loader.LoaderMetadata.stable(pinned.optString("loaderVersion"))?"Files are verified during installation.":"Prerelease loader: review this exact version before installation.");
            return;
        }
        resolveLoaderChoice(type,"");
    }

    private void resolveLoaderChoice(String type,String requested){
        final String mc=loaderVersion;workLabel="Assembling "+type+" "+(requested.isEmpty()?"latest stable":requested)+" Quest runtime…";
        final JSONObject[] result={null};
        work(()->result[0]=catalog.questRuntimeRecipe(mc,type,requested),()->{
            try{
                if(!mc.equals(loaderVersion)||!type.equals(loaderSelection))return;
                stageLoaderCandidate(result[0]);
                questManifest=availableQuestProfiles();
                go("Loader Picker");notice="Selected "+type.toUpperCase(Locale.ROOT)+" "+result[0].optString("loaderVersion")+". Press NEXT to review the runtime.";
            }catch(Exception e){notice=e.getMessage();}
        });
    }
    private void stageLoaderCandidate(JSONObject profile)throws Exception{
        if(!loaderVersion.equals(profile.getString("minecraftVersion"))||!loaderSelection.equals(profile.getString("loaderType")))throw new IllegalStateException("Resolved runtime changed the selected loader.");
        loaderCandidateProfile=new JSONObject(profile.toString());
        for(int i=0;i<loaderChoices.length();i++){JSONObject row=loaderChoices.getJSONObject(i);if(loaderSelection.equals(row.optString("type")))row.put("status",profile.getString("status")).put("selectable",QuestVRCompatibilityResolver.selectable(profile)).put("version",profile.optString("loaderVersion")).put("reason","Exact standalone runtime resolved; review before installation.");}
    }
    private void confirmLoaderNext()throws Exception{
        if(loaderCandidateProfile==null||!loaderVersion.equals(loaderCandidateProfile.optString("minecraftVersion"))
            ||!loaderSelection.equals(loaderCandidateProfile.optString("loaderType"))
            ||!QuestVRCompatibilityResolver.selectable(loaderCandidateProfile))
            throw new IllegalStateException("Select an available loader and wait for its runtime to resolve.");
        go("Runtime Summary");
    }
    private void installConfirmedLoader()throws Exception{
        if(loaderCandidateProfile==null)throw new IllegalStateException("Review the selected runtime first.");
        JSONObject profile=new JSONObject(loaderCandidateProfile.toString());applyLoaderProfile(profile);if(!loaderOrigin.equals("Create"))loaderCandidateProfile=null;
    }

    private void applyLoaderProfile(JSONObject profile)throws Exception{
        QuestVersionBrowser.requireSeparateInstance(configurationOriginal,profile,loaderOrigin.equals("Create"));
        String type=profile.getString("loaderType");
        if(loaderOrigin.equals("Create")){
            String expected=pendingVersion.isEmpty()?draftVersion:pendingVersion;
            if(!loaderVersion.equals(profile.optString("minecraftVersion"))||!loaderSelection.equals(type)||!expected.isEmpty()&&!expected.equals(profile.optString("minecraftVersion")))
                throw new IllegalStateException("Runtime belongs to another Minecraft/loader selection. Review the selected version again.");
            draftVersion=profile.getString("minecraftVersion");pendingVersion="";draftRuntimeProfile=new JSONObject(profile.toString());draftLoader=type;draftResolvedLoaderVersion=profile.getString("loaderVersion");draftLoaderMode="MANUAL";createStep=2;go("New Instance");android.util.Log.i("SPUDZWARE-COMPAT",draftCompatibility().toString());return;}
        if(configurationOriginal==null)throw new IllegalStateException("Open the instance picker and review again.");
        JSONObject next=InstanceConfiguration.draft(configurationOriginal,profile.getString("minecraftVersion"),type,profile.getString("loaderVersion"),profile,profile.getJSONObject("javaRuntime").getInt("majorVersion"));
        JSONObject saved=InstanceConfiguration.apply(instances,configurationOriginal,next);rememberProfile(profile);selectInstance(saved.getString("id"));pendingProfile=null;versionOrigin="Home";integrityKey="";go("Home");
        notice="Changes applied. Review INSTALL / UPDATE to prepare this runtime. Worlds, mods and settings are preserved.";
    }

    private void useRecommendedLoader()throws Exception{if(page.equals("New Instance")){loaderOrigin="Create";loaderVersion=draftVersion;}loaderChoices=questLoaderChoices(loaderVersion,null);for(int i=0;i<loaderChoices.length();i++)if(loaderChoices.getJSONObject(i).optBoolean("recommended")){chooseLoader(i);return;}notice="No compatible Quest loader is available for this version.";}
    private void fetchVrMetadata(){go("Ready Details");checkGame(false);}
    private void chooseVersion(int index){createVrProfile(index);}
    private void selectInstance(String id)throws Exception{experimentalAccess.clear();experimentalConsentedInstanceId="";instances.select(id);comfort.edit().putString("instance",id).apply();JSONObject p=instances.get(id);filterLoader=p.optString("loader","fabric");loaderCandidateProfile=null;configurationOriginal=null;installationPlan=null;installationTarget=null;loaderError="";installationError="";integrityKey="";review=null;results=new JSONArray();resultPage=0;gameCheck=null;checkedInstance="";}
    private void createDraft(){try{if(!canContinueDraft())throw new IllegalStateException(draftBlockReason());JSONObject profile=draftRuntimeProfile;if(profile==null||!draftVersion.equals(profile.optString("minecraftVersion"))||!draftLoader.equals(profile.optString("loaderType")))profile=questManifest.profile(draftVersion,draftLoader);if(profile!=null&&!draftResolvedLoaderVersion.isEmpty()&&!draftResolvedLoaderVersion.equals(profile.optString("loaderVersion")))throw new IllegalStateException("Loader recipe changed; choose the exact loader version again.");if(!installableQuestProfile(profile))throw new IllegalStateException(creationProblem(profile));JSONObject base=NativeInstances.create(draftName,draftVersion,QuestMemoryLimit.DEFAULT_MB).put("loader",draftLoader).put("loaderMode",draftLoaderMode);JSONObject p=QuestVRCompatibilityResolver.select(base,profile,draftMode);p.put("loaderMode",draftLoaderMode).put("recommendedMods",false).put("performanceBaseline",QuestModCompatibility.load(this).baseline(p,draftRecommended));instances.add(p);rememberProfile(profile);selectInstance(p.getString("id"));draftRuntimeProfile=null;go("Home");notice=QuestVRCompatibilityResolver.verified(profile)?"Instance created. Press INSTALL for the base runtime.":"Instance saved. INSTALL checks files; Play reviews this combination before launch.";}catch(Exception e){notice=e.getMessage();}}
    private void refreshIntegrity(boolean force){if(!force||gameLaunching||gameOwner.blocksHome())return;JSONObject p=selected();if(p==null||gameRuntime==null||busy)return;if(gameRuntime.interruptedValidation(p)&&!PackPresentation.pending(p)){go("Installation");workLabel="Resuming interrupted local validation…";work(()->gameRuntime.retryValidation(p,this::installProgress),()->{notice="Interrupted validation completed. Existing downloads were kept.";gameCheck=null;checkedInstance="";});return;}if(gameRuntime.savedReceipt(p)==null||!force&&gameRuntime.installed(p)!=null)return;try{String key=SpudzwareMinecraftRuntime.selectionFingerprint(p);if(!force&&key.equals(integrityKey))return;integrityKey=key;worker.submit(()->{try{gameRuntime.verifyLocal(p,null);}catch(Exception ignored){}ui.post(()->{if(!closed){gameCheck=null;epoch++;draw();}});});}catch(Exception ignored){}}
    private void installProgress(String stage,long done,long total){long now=System.nanoTime();if(now-lastInstallUpdate<TimeUnit.MILLISECONDS.toNanos(120)&&done!=total)return;lastInstallUpdate=now;int request=requestEpoch;String publicStage=NativeOperations.publicStage();ui.post(()->{if(closed||!busy||request!=requestEpoch)return;installStage=stage;installDone=done;installTotal=total;workLabel=((contentPage()||!activePackId.isEmpty())?publicStage:stage)+((contentPage()||!activePackId.isEmpty())?"":total>1?" · "+(stage.endsWith("download")?RuntimeStorage.bytes(done)+" / "+RuntimeStorage.bytes(total):done+" / "+total)+" · "+Math.min(100,done*100/total)+"%":"");draw();});}
    private JSONObject official(JSONObject p)throws Exception{try{JSONArray list=catalog.versionIndex(false).all;for(int i=0;i<list.length();i++)if(list.getJSONObject(i).optString("id").equals(p.optString("minecraftVersion")))return list.getJSONObject(i);}catch(Exception unavailable){}return gameRuntime.officialCached(p);}
    private void playOrPrepare()throws Exception {
        JSONObject item=selected();
        if(item==null||gameRuntime==null||PackPresentation.pending(item)||publicPlayAllowed(item)){checkGame(false);return;}
        if(gameOwner.blocksHome()||QuestRuntimeHost.blocksHome()){notice="Exit the current Minecraft session before pressing Play again.";return;}
        if(runtimeState(item)!=InstanceInstallState.INSTALLED&&!savedPlayCandidate(item)){checkGame(false);return;}
        if(!auth.snapshot().ready()){go("Microsoft");notice="Connect Microsoft and verify Minecraft Java ownership before Play.";return;}
        JSONObject target=item.optJSONObject("questStack"),policy=target==null?null:questManifest.profile(target.optString("minecraftVersion"),target.optString("loaderType"));
        if(target==null||!installableQuestProfile(target)||policy!=null&&policy.optString("status").equals("BROKEN")){go("Ready Details");notice="This runtime needs compatible components before Play.";return;}
        String id=item.getString("id"),identity=QuestExperimentalReview.identity(target);

        JSONObject reviewed=new JSONObject(target.toString());playConsent.clear();playReviewProfile=null;
        workLabel="Checking this version and loader for Play…";
        work(()->{JSONObject entry=official(item);QuestExperimentalReview.validate(this,reviewed,entry);},()->{
            JSONObject now=selected();if(now==null||!id.equals(now.optString("id"))||!identity.equals(QuestExperimentalReview.identity(now.optJSONObject("questStack")))){notice="Selection changed. Press Play to review the current instance.";return;}
            playReviewInstance=id;playReviewIdentity=identity;playReviewProfile=reviewed;playConsent.reviewed(id,identity);go("Play Review");
        });
    }
    private void confirmPlayReview()throws Exception {
        if(!page.equals("Play Review")||playReviewProfile==null)return;
        JSONObject item=selected(),target=item==null?null:item.optJSONObject("questStack"),policy=target==null?null:questManifest.profile(target.optString("minecraftVersion"),target.optString("loaderType"));
        if(item==null||!playReviewInstance.equals(item.optString("id"))||target==null||!playReviewIdentity.equals(QuestExperimentalReview.identity(target))||!playConsent.confirm(item.optString("id"),QuestExperimentalReview.identity(target),installableQuestProfile(target),policy!=null&&policy.optString("status").equals("BROKEN"))){playConsent.clear();notice="Runtime changed. Press Play and review the current instance again.";backPage();return;}
        launchGame(item,true);playConsent.clear();
    }
    private JSONObject confirmedFabric(String minecraft){
        JSONObject fabric=questManifest==null?null:questManifest.profile(minecraft,"fabric");
        return QuestVRCompatibilityResolver.verified(fabric)&&QuestReleasePolicy.acceptedRecipe(this,fabric)?fabric:null;
    }
    private JSONObject supportedPlayAlternative(JSONObject reviewed)throws JSONException {
        String current=reviewed.optString("minecraftVersion");
        JSONObject sameVersion=confirmedFabric(current);
        if(sameVersion!=null)return sameVersion;
        for(int i=0;i<versions.length();i++){
            JSONObject official=versions.optJSONObject(i);
            JSONObject alternative=official==null?null:confirmedFabric(official.optString("id"));
            if(alternative!=null)return alternative;
        }
        if(questManifest==null)return null;
        JSONArray profiles=questManifest.profiles();
        for(int i=0;i<profiles.length();i++){
            JSONObject profile=profiles.getJSONObject(i);
            if("fabric".equals(profile.optString("loaderType"))&&QuestVRCompatibilityResolver.verified(profile)&&QuestReleasePolicy.acceptedRecipe(this,profile))return profile;
        }
        return null;
    }
    private void switchPlayReviewToFabric()throws Exception {
        if(!page.equals("Play Review")||playReviewProfile==null)return;
        JSONObject item=selected();
        if(item==null||!playReviewInstance.equals(item.optString("id"))||!playReviewIdentity.equals(QuestExperimentalReview.identity(item.optJSONObject("questStack")))){
            playConsent.clear();backPage();notice="Selection changed. Press Play to review the current instance.";return;
        }
        JSONObject fabric=supportedPlayAlternative(playReviewProfile);
        if(fabric==null){notice="No headset-confirmed Quest version is available in the current catalog.";return;}
        playConsent.clear();playReviewProfile=null;
        String mc=fabric.getString("minecraftVersion");
        JSONArray existing=instances.read();
        for(int i=0;i<existing.length();i++){
            JSONObject candidate=existing.getJSONObject(i);
            if(mc.equals(candidate.optString("minecraftVersion"))&&"fabric".equals(candidate.optString("loader"))&&!PackPresentation.pending(candidate)&&publicPlayAllowed(candidate)){
                selectInstance(candidate.getString("id"));go("Home");notice="Switched to your Minecraft "+mc+" Fabric instance.";return;
            }
        }
        JSONObject base=NativeInstances.create("Minecraft "+mc+" Fabric",mc,QuestMemoryLimit.DEFAULT_MB).put("loader","fabric");
        JSONObject candidate=QuestVRCompatibilityResolver.select(base,fabric,"MANUAL");
        candidate.put("recommendedMods",false).put("performanceBaseline",QuestModCompatibility.load(this).baseline(candidate,false));
        instances.add(candidate);selectInstance(candidate.getString("id"));go("Home");
        notice="Fabric instance created. Press INSTALL to prepare it. Your original instance is kept.";
    }
    private void playReviewPage(Canvas c){
        glass(c,58,166,1164,406);text(c,"COMPATIBILITY REVIEW",88,219,32,WHITE);
        JSONObject p=playReviewProfile;if(p==null){text(c,"Review expired. Press Play again.",88,300,26,MUTED);button(c,0,"BACK",1040,52,182,64,false);return;}
        textLimit(c,"Minecraft "+p.optString("minecraftVersion")+" · "+p.optString("loaderType").toUpperCase(Locale.ROOT)+" "+p.optString("loaderVersion"),88,277,28,VIOLET,1060);
        JSONObject alternative=null;try{alternative=supportedPlayAlternative(p);}catch(JSONException ignored){}
        wrap(c,"This version on this loader is unverified on Quest. Do you wish to continue?",88,324,1060,24,WHITE,4);
        JSONObject instance=selected();
        if(instance!=null&&largeForgeContent(p.optString("loaderType"),instance.optJSONArray("mods")))
            textLimit(c,"Large Forge setups can take several minutes to start and may run out of memory on Quest.",88,393,20,DesignTokens.WARNING,1090);
        textLimit(c,alternative==null?"Play still checks your account and installed files.":"Supported option: Minecraft "+alternative.optString("minecraftVersion")+" · Fabric in a separate instance.",88,455,21,MUTED,1090);
        button(c,5713,"YES",88,493,alternative==null?1096:534,64,true);
        if(alternative!=null)button(c,5714,"CHANGE TO A SUPPORTED VERSION",648,493,536,64,false);
        button(c,0,"BACK",1040,52,182,64,false);
    }
    static boolean largeForgeContent(String loader,JSONArray files){
        if(!"forge".equalsIgnoreCase(loader)||files==null)return false;
        long bytes=0;int mods=0;
        for(int i=0;i<files.length();i++){
            JSONObject file=files.optJSONObject(i);
            if(file==null||!file.optBoolean("enabled",true))continue;
            if(!file.optBoolean("pack"))mods++;
            bytes+=Math.min(50L*1024*1024,Math.max(0,file.optLong("size")));
            if(mods>=50||bytes>=50L*1024*1024)return true;
        }
        return false;
    }
    private void appearancePage(Canvas c){
        glass(c,58,166,1164,428);text(c,"YOUR LAUNCHER",88,214,32,WHITE);int time=QuestEnvironmentTime.preset(comfort);
        text(c,"ENCHANTED VALLEY · "+QuestEnvironmentTime.label(time).toUpperCase(Locale.ROOT),590,214,22,VIOLET);
        text(c,"Time of day",88,252,23,MUTED);
        button(c,5906,"DAY",88,270,350,52,time==QuestEnvironmentTime.DAY);button(c,5907,"SUNSET",456,270,350,52,time==QuestEnvironmentTime.SUNSET);button(c,5908,"NIGHT",824,270,360,52,time==QuestEnvironmentTime.NIGHT);
        text(c,"Character position",88,358,23,MUTED);int side=QuestHomeAppearance.side(comfort),pose=QuestHomeAppearance.pose(comfort);
        button(c,5901,"LEFT",88,376,534,52,side==0);button(c,5902,"RIGHT",648,376,536,52,side==1);
        text(c,"Character pose",88,464,23,MUTED);
        button(c,5903,"STANDING",88,482,350,54,pose==0);button(c,5904,"SITTING ON DECK",456,482,350,54,pose==1);button(c,5905,"ON THE FENCE",824,482,360,54,pose==2);
        text(c,"Launcher appearance saves instantly. Your Minecraft skin is used automatically.",88,569,20,MUTED);
        button(c,318,"INSTANCE IMAGE",88,604,534,58,false);button(c,0,"BACK",1040,52,182,64,false);
    }
    private void checkGame(boolean repair){JSONObject selectedProfile=selected();if(selectedProfile!=null&&!installableQuestProfile(selectedProfile.optJSONObject("questStack"))){go("Ready Details");notice=creationProblem(selectedProfile.optJSONObject("questStack"));return;}JSONObject pack=selected();if(pack!=null&&(PackPresentation.pending(pack)||NativeOperations.activeInstance(pack.optString("id")))){go("Downloads");return;}
        JSONObject p=selected();if(p==null){go("Instances");return;}
        if(gameRuntime!=null&&!repair&&gameRuntime.state(p)==InstanceInstallState.INSTALLED){performGame(false);return;}
        installationTarget=p;installationRepair=repair;installationPlan=null;installationError="";go("Install Plan");workLabel="Preparing installation plan…";
        work(()->{JSONObject space=gameRuntime.preflight(p,official(p),this::installProgress);JSONObject profile=p.optJSONObject("questStack");installationPlan=new JSONObject().put("space",space).put("profile",profile).put("steps",InstallProgress.steps(true,p.optString("loader","vanilla")));},()->{});
    }
    private void startInstallation()throws Exception{
        JSONObject now=selected();if(now==null||installationTarget==null||!SpudzwareMinecraftRuntime.selectionFingerprint(now).equals(SpudzwareMinecraftRuntime.selectionFingerprint(installationTarget)))throw new IllegalStateException("Instance changed. Review the installation plan again.");
        if(installationPlan==null)throw new IllegalStateException("Wait for the installation plan.");performGame(installationRepair);
    }
    private void startOverInstallation(){if(selected()!=null)go("Start Over Confirmation");}
    private void confirmStartOver(){JSONObject p=selected();if(p==null)return;workLabel="Clearing staged installation…";work(()->gameRuntime.startOver(p),()->{go("Home");notice="Staging cleared. Review INSTALL to start again.";});}
    private void startOverPage(Canvas c){glass(c,58,166,1164,414);text(c,"START INSTALLATION OVER?",88,219,32,WHITE);wrap(c,"Only the unactivated managed installation will be cleared. Your active runtime and shared verified downloads are kept.",88,287,1060,26,MUTED,3);wrap(c,"Worlds, screenshots, mods, resource packs, options and user configuration are preserved.",88,419,1060,26,WHITE,3);button(c,5213,"CLEAR STAGING",88,602,534,62,true);button(c,0,"CANCEL",650,602,534,62,false);button(c,0,"BACK",1040,52,182,64,false);}

    private void performGame(boolean repair){if(gameOwner.blocksHome()){notice="Minecraft still owns the runtime session. Resume or exit Minecraft before starting another instance.";return;}JSONObject p=selected();if(p==null){go("Instances");notice="Create or select an instance first.";return;}if(!installableQuestProfile(p.optJSONObject("questStack"))){notice=creationProblem(p.optJSONObject("questStack"));return;}if(gameRuntime==null){notice="Game runtime configuration unavailable.";return;}InstanceInstallState state=gameRuntime.state(p);if(state==InstanceInstallState.UNSUPPORTED){go("Version Pending");pendingVersion=p.optString("minecraftVersion");return;}if(!auth.snapshot().ready()){go("Microsoft");notice="Connect Microsoft to verify Minecraft Java ownership, then return to INSTALL.";return;}boolean launch=!repair&&(state==InstanceInstallState.INSTALLED||gameRuntime.savedReceipt(p)!=null);if(launch){launchGame(p);return;}go(launch?"Home":"Installation");installationError="";workLabel=launch?"Checking local Minecraft files…":"Installing Minecraft "+p.optString("minecraftVersion")+"…";String id=p.optString("id");work(()->{
        if(!launch&&p.optJSONObject("modpackInstallPlan")!=null&&!p.optString("modpackInstallState").equals("READY")){catalog.installPackRuntime(p.getJSONObject("modpackInstallPlan"),auth.snapshot().ready(),this::installProgress);}else if(!launch&&gameRuntime.canRetryValidation(p)&&(gameRuntime.savedReceipt(p)==null||gameRuntime.resumable(p))){gameRuntime.retryValidation(p,this::installProgress);}else if(!launch){JSONObject entry=official(p);JSONObject space=repair&&gameRuntime.savedReceipt(p)!=null?new JSONObject().put("downloadBytesUpperBound",0).put("requiredBytesUpperBound",0).put("availableBytes",getFilesDir().getUsableSpace()):gameRuntime.preflight(p,entry,this::installProgress);installProgress("Storage estimate: download "+RuntimeStorage.bytes(space.getLong("downloadBytesUpperBound"))+" · required "+RuntimeStorage.bytes(space.getLong("requiredBytesUpperBound"))+" · available "+RuntimeStorage.bytes(space.getLong("availableBytes")),0,1);if(repair&&gameRuntime.savedReceipt(p)!=null)gameRuntime.repair(p,entry,auth.snapshot().ready(),this::installProgress);else gameRuntime.prepare(p,entry,auth.snapshot().ready(),this::installProgress);}
        if(launch||gameRuntime.installed(instances.get(id))==null)gameRuntime.verifyLocal(instances.get(id),this::installProgress);SpudzwareMinecraftRuntime.requireCompleteContent(instances.get(id));gameCheck=null;checkedInstance="";
    },()->{if(!launch){installationError="";notice="Installation complete. All required managed files verified.";return;}JSONObject now=selected();if(now==null||!id.equals(now.optString("id"))){notice="Selected instance changed. Check again.";return;}gameOwner.requested(System.currentTimeMillis());gameLaunching=true;if(audio!=null)audio.setGameLaunching(true);RuntimeLifecycleLog.request(this,"PLAY handoff","validated instance",lifecycleState());stopVrHome(()->{try{Intent intent=RuntimeGameActivity.intent(this,id,true);RuntimeLifecycleLog.request(this,"start RuntimeGameActivity","PLAY flags=0x"+Integer.toHexString(intent.getFlags()),lifecycleState());startActivityForResult(intent,QUEST_RUNTIME_REQUEST);checkRuntimeOwnership("PLAY dispatched");}catch(RuntimeException error){runtimeDispatched=false;gameOwner.rejected();gameLaunching=false;notice="Minecraft Activity could not start: "+RuntimeLog.safe(error.getMessage());lifecycle("HANDOFF_REJECTED");startVrHome();}});});}
    private volatile long lastLaunchPreparationUpdate;
    private volatile boolean pendingLaunchCancelled,handoffDispatched,runtimeDispatched;private volatile LaunchSession launchHistory;private volatile JSONObject launchView=new JSONObject();private boolean launchFollow=true,launchFullLog;private int launchScroll;private String pendingRetry="";
    private java.util.List<String> launchSecrets()throws Exception{JSONObject saved=new SecureVault(this).read();java.util.List<String> secrets=new ArrayList<>();if(saved!=null)for(String key:new String[]{"minecraft","refresh","accessToken","token"})if(!saved.optString(key).isEmpty())secrets.add(saved.optString(key));return secrets;}
    private static final int QUEST_RUNTIME_REQUEST=4031;
    private void launchGame(JSONObject profile){launchGame(profile,false);}
    private void launchGame(JSONObject profile,boolean experimental){
        if(updater!=null&&!updater.allowPlay())return;
        if(profile==null)return;
        if(QuestRuntimeHost.blocksHome()){notice="The existing runtime host still owns the JVM; exit normally before reopening the launcher.";return;}
        if(gameOwner.blocksHome()){notice="Minecraft still owns the runtime session. Resume or exit it before another launch.";return;}
        if(selected()==null||!profile.optString("id").equals(selected().optString("id"))){notice="Selected instance changed; review the current instance before launch.";return;}
        if(experimental){
            if(!allowedQuestProfile(profile.optJSONObject("questStack"))||!installableQuestProfile(profile.optJSONObject("questStack"))){go("Ready Details");notice="Review prerequisites and explicitly authorize this instance's experimental test first.";return;}
        }else if(!publicPlayAllowed(profile)){go("Ready Details");notice="Quest runtime unverified. Normal Play is blocked. Developer Mode exposes REVIEW EXPERIMENTAL TEST.";return;}
        if(!auth.snapshot().ready()){go("Microsoft");notice="Verify Microsoft sign-in and Minecraft Java entitlement before test launch.";return;}
        final QuestLaunchAttempt attempt;try{attempt=experimental?new QuestLaunchAttempt(profile):null;}catch(Exception invalid){notice="Reviewed runtime identity is unavailable. Review this instance again.";return;}
        android.util.Log.i("SPUDZWARE-COMPAT","LAUNCH_AUTHORIZATION instance="+profile.optString("id")+" experimental="+experimental+" headsetVerified="+publicPlayAllowed(profile));
        String id=profile.optString("id");gameOwner.requested(System.currentTimeMillis());gameLaunching=true;pendingLaunchCancelled=false;handoffDispatched=false;runtimeDispatched=false;runtimeObservedPid=0;if(audio!=null)audio.setGameLaunching(true);
        AsyncCleanup.execute("create Quest PLAY session",()->{try{LaunchSession session=LaunchSession.create(instances.directory(id),profile,launchSecrets(),QuestProcessLiveness.currentBootCount(this));if(attempt!=null)attempt.bindSession(session.id());QuestHostVersionAdmission.record(session,profile,experimental);if(!experimental)QuestReleasePolicy.recordPublic(this,session,profile);QuestLaunchIdentity.selected(profile,session);session.fact("LAUNCH_CAPABILITY",!experimental?"CONFIRMED_PUBLIC_PLAY":QuestRuntimeHost.requested(this)?"QUESTCRAFT_INSPIRED_HOST_EXPERIMENTAL; physical visibility NOT VERIFIED":"EXPLICIT_DEVELOPER_TEST; physical visibility NOT VERIFIED; launcher frames are not Minecraft frames");session.fact("PREPARING","Waiting for existing launcher work before the runtime handoff");JSONObject snapshot=session.refresh();final boolean retirementRequested=QuestLauncherRetirementTest.requested(this);ui.post(()->{if(closed)return;closeRetirementTest();homeReleasedForRetirement=false;launchHistory=session;prepareRetirementTest(session,retirementRequested);launchView=snapshot;launchFollow=true;launchFullLog=false;page="Minecraft Launch";draw();
            // The page exists before queued validation finishes. The same worker provides a barrier:
            // no launcher verifier can still hold the instance lease when the game acquires it.
            worker.execute(()->{try{if(closed||pendingLaunchCancelled)return;
                QuestItemGrip.applyDefault(instances,profile);
                session.fact("VALIDATING","Checking installation before transferring the launcher");
                JSONObject prepared=gameRuntime.prepareForLaunch(profile,auth.snapshot().ready(),()->official(profile),(stage,done,total)->{
                    if (pendingLaunchCancelled || closed) throw new java.io.UncheckedIOException(new java.io.InterruptedIOException("PLAY preparation cancelled"));
                    long now=System.currentTimeMillis();
                    if(now-lastLaunchPreparationUpdate>=250 || done==total){lastLaunchPreparationUpdate=now;
                        try { session.fact("VALIDATING",stage+" · "+done+" / "+total);
                        JSONObject live=session.refresh();JSONObject grouped=gameRuntime.progressSnapshot(profile);if(grouped!=null)live.put("preparation",grouped);
                        ui.post(()->{if(!closed){launchView=live;draw();}});
                        } catch(Exception problem) { throw new IllegalStateException("Launch progress persistence failed",problem); }
                    }
                });
                session.receipt(prepared.getString("generation"));
                if(experimental){JSONObject current=instances.selected(comfort.getString("instance","")),recipe=current==null?null:current.optJSONObject("questStack"),policy=recipe==null||questManifest==null?null:questManifest.profile(recipe.optString("minecraftVersion"),recipe.optString("loaderType"));attempt.requireCurrent(session.id(),current,policy,freshCreationProblem(recipe).isEmpty());}
                if(!id.equals(selected()==null?"":selected().optString("id")))throw new java.io.IOException("Selected instance changed before runtime launch");
                if(closed||pendingLaunchCancelled)return;final Intent runtimeIntent=RuntimeGameActivity.intent(this,id,true).putExtra("launchSessionId",session.id());QuestLaunchIdentity.dispatch(runtimeIntent,session,getTaskId());session.fact("RUNTIME_PREPARE","Launcher preparation completed; transferring VR ownership");ui.post(()->{if(closed||pendingLaunchCancelled){QuestRuntimeHost.cancelDispatch(session);return;}RuntimeLifecycleLog.request(this,"PLAY handoff","runtime-owned live launch panel",lifecycleState());handoffDispatched=true;
                handoffLoadingPanel(QuestRuntimeHost.isSession(session.info),()->{homeReleasedForRetirement=true;if(pendingLaunchCancelled){QuestRuntimeHost.cancelDispatch(session);gameOwner.rejected();gameLaunching=false;startVrHome();return;}try{lifecycle("start RuntimeGameActivity in original task session="+session.id());runtimeDispatched=true;trimHomeMemory();session.memory("LAUNCHER_RESOURCES_RELEASED");startActivityForResult(runtimeIntent,QUEST_RUNTIME_REQUEST);checkRuntimeOwnership("PLAY dispatched");}catch(RuntimeException error){QuestRuntimeHost.cancelDispatch(session);runtimeDispatched=false;gameOwner.rejected();gameLaunching=false;notice="Minecraft Activity could not start: "+RuntimeLog.safe(error.getMessage());AsyncCleanup.execute("handoff failure",()->{try{session.fact("PREPARATION_FAILED",notice);launchView=session.refresh();ui.post(this::draw);}catch(Exception ignored){}});startVrHome();}});
            });}catch(Exception error){if(pendingLaunchCancelled)return;android.util.Log.e("SPUDZWARE-LAUNCH","Launch handoff barrier failed",error);QuestRuntimeHost.cancelDispatch(session);try{session.fact("PREPARATION_FAILED","Runtime handoff failed: "+RuntimeLog.safe(error.getMessage()));launchView=session.refresh();}catch(Exception evidenceError){android.util.Log.e("SPUDZWARE-LAUNCH","Handoff failure evidence unavailable",evidenceError);}ui.post(()->{if(!closed){gameOwner.rejected();gameLaunching=false;notice="Runtime handoff failed: "+RuntimeLog.safe(error.getMessage());draw();}});}});
        });}catch(Exception error){ui.post(()->{if(closed)return;gameOwner.rejected();gameLaunching=false;notice="Cannot prepare launch session: "+RuntimeLog.safe(error.getMessage());draw();});}});
    }
    private boolean recoverLaunchSession(JSONObject profile)throws Exception{
        LaunchSession session=LaunchSession.latest(instances.directory(profile.getString("id")),launchSecrets());if(session==null)return false;
        QuestProcessLiveness.Result observed=QuestProcessLiveness.inspect(this,QuestProcessLiveness.sessionPid(session),session.info);
        if(observed.state==QuestProcessLiveness.State.ENDED){String evidence=observed.evidence+". "+(observed.previousBoot?"The historical runtime cannot survive a reboot; its Java exit status is unknown. No current PID exit history was attributed.":RuntimeProcessEvidence.observed(this,session));session.androidExitEvidence(evidence);session.processEnded(evidence);}
        JSONObject snapshot=session.refresh();
        java.io.File last=new java.io.File(gameRuntime.runtimeDirectory(profile),"last-run.json");
        if(last.isFile()){JSONObject record=RuntimeFiles.object(last);if(record.optString("launchSessionId").equals(session.id())&&snapshot.optBoolean("terminal")){
            record.put("launchState",snapshot.optString("state")).put("exitKind",snapshot.optString("classification")).put("finishedAt",System.currentTimeMillis());if(!snapshot.isNull("exitCode"))record.put("javaExitCode",snapshot.getInt("exitCode")).put("exitCode",snapshot.getInt("exitCode")).put("signal",false);RuntimeFiles.write(last,record);}}
        ui.post(()->{if(closed||gameLaunching||gameOwner.blocksHome())return;launchHistory=session;launchView=snapshot;comfort.edit().putString("launchSessionShown",session.id()).apply();if(snapshot.optBoolean("needsAttention"))notice="Previous launch details are available in Runtime logs.";draw();});return true;
    }
    private void launchHistoryAction(int action){
        if(action==6201){if((launchView.optBoolean("terminal")||launchView.optBoolean("needsAttention"))&&!launchFullLog){launchFullLog=true;launchFollow=true;draw();return;}launchFollow=!launchFollow;if(!launchFollow)launchScroll=Math.max(0,launchView.optString("console").split("\n").length-10);draw();return;}
        if(action==6202){launchFullLog=true;launchFollow=true;draw();return;}
        if(action==6204){((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SPUDZWARE launch error",LaunchSession.failureText(launchView)));return;}
        if(action==6200){if(!launchView.optBoolean("terminal")){if(runtimeDispatched){notice="Minecraft owns this launch. Use its live runtime page to cancel or stop.";return;}pendingLaunchCancelled=true;gameOwner.rejected();gameLaunching=false;if(launchHistory!=null)AsyncCleanup.execute("cancel pending PLAY",()->{try{launchHistory.fact("CANCEL","User cancelled the pending handoff; installed files preserved");launchView=launchHistory.refresh();ui.post(this::draw);}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Pending cancellation could not be recorded",error);}});if(handoffDispatched)stopVrHome(this::startVrHome);return;}go("Home");return;}
        if(action==6205){retryLaunchHistory();return;}
        if(action==6203&&launchHistory!=null){final LaunchSession exporting=launchHistory;worker.execute(()->{try{QuestProcessLiveness.Result process=QuestProcessLiveness.inspect(this,QuestProcessLiveness.sessionPid(exporting));if(process.state==QuestProcessLiveness.State.ENDED){String evidence=process.evidence+". "+RuntimeProcessEvidence.observed(this,exporting);exporting.androidExitEvidence(evidence);exporting.processEnded(evidence);}java.io.File zip=exporting.export(instances.gameDirectory(exporting.info.getString("instanceId")),new java.io.File(getCacheDir(),"quest-log-exports"));QuestLogExport.deliver(this,zip,error->ui.post(()->{if(!closed)notice=error;}));}catch(Exception error){ui.post(()->{if(!closed)notice="Log export failed: "+RuntimeLog.safe(error.getMessage());});}});}
    }
    private void retryLaunchHistory(){if(gameOwner.blocksHome()||launchHistory==null)return;final LaunchSession retrySession=launchHistory;worker.execute(()->{try{if(QuestRuntimeHost.isSession(retrySession.info)&&QuestRuntimeHost.blocksHome())throw new java.io.IOException("The shared host cannot restart an embedded JVM; exit normally and reopen the launcher.");JSONObject profile=QuestLaunchIdentity.retry(retrySession,instances);QuestProcessLiveness.Result process=QuestProcessLiveness.inspect(this,QuestProcessLiveness.sessionPid(retrySession));if(process.state==QuestProcessLiveness.State.UNKNOWN)throw new java.io.IOException("Cannot prove the previous runtime ended; retry has not been started");final int previous=process.state==QuestProcessLiveness.State.ALIVE?process.pid:0;ui.post(()->{if(closed)return;if(previous==0){launchGame(profile);return;}new android.app.AlertDialog.Builder(this).setTitle("Retry Minecraft?").setMessage("The previous failed Minecraft process is still alive. Confirm stopping only that runtime before retrying. Installed files are preserved.").setNegativeButton("Cancel",null).setPositiveButton("Stop failed runtime and retry",(d,w)->worker.execute(()->{try{retrySession.fact("USER_FORCE_STOP","User confirmed stopping the failed Minecraft process before retry");QuestProcessLiveness.Result again=QuestProcessLiveness.inspect(this,previous);boolean same=again.state==QuestProcessLiveness.State.ALIVE&&again.pid==previous;if(same)android.os.Process.killProcess(previous);ui.post(()->{pendingRetry=profile.optString("id");attemptPendingRetry();});}catch(Exception error){ui.post(()->notice="Retry failed: "+RuntimeLog.safe(error.getMessage()));}})).show();});}catch(Exception error){ui.post(()->notice="Retry unavailable: "+RuntimeLog.safe(error.getMessage()));}});}
    private void launchHistoryPage(Canvas canvas){
        glass(canvas,58,164,1164,104);text(canvas,launchView.optBoolean("needsAttention")?"PREVIOUS MINECRAFT LAUNCH NEEDS ATTENTION":launchView.optString("state").equals("FAILED")?"MINECRAFT FAILED TO START":"MINECRAFT LAUNCH",84,195,28,WHITE);JSONObject launchInfo=launchView.optJSONObject("session");if(launchInfo!=null)textLimit(canvas,launchInfo.optString("instanceName")+" · Minecraft "+launchInfo.optString("minecraftVersion")+" · "+launchInfo.optString("loader")+" "+launchInfo.optString("loaderVersion")+" · Quest ARM64 / OpenXR",84,219,16,MUTED,1100);textLimit(canvas,launchView.optString("stage")+(launchInfo!=null&&!launchView.optBoolean("terminal")?" · elapsed "+Math.max(0,(System.currentTimeMillis()-launchInfo.optLong("startedAt",System.currentTimeMillis()))/1000)+"s":""),84,247,18,VIOLET,1100);
        glass(canvas,58,280,1164,276);String content=launchView.optBoolean("terminal")&&!launchFullLog?LaunchSession.failureText(launchView)+"\n"+launchView.optString("console"):launchView.optString("console");String[] lines=content.split("\n");int start=launchView.optBoolean("terminal")&&!launchFullLog?0:launchFollow?Math.max(0,lines.length-10):Math.max(0,Math.min(launchScroll,Math.max(0,lines.length-10)));
        for(int i=0;i<10&&i+start<lines.length;i++){paint.setTypeface(Typeface.MONOSPACE);paint.setTextSize(17);paint.setColor(WHITE);String line=lines[i+start];while(line.length()>2&&paint.measureText(line)>1090)line=line.substring(0,line.length()-2);canvas.drawText(line,83,306+i*24,paint);}
        if(launchView.optBoolean("needsAttention")){
            button(canvas,6201,"VIEW LAST LAUNCH LOG",58,574,390,58,true);button(canvas,6203,"EXPORT LAST LAUNCH LOGS",466,574,490,58,false);enabledButton(canvas,6205,"RETRY",974,574,248,58,false,launchView.optBoolean("terminal")&&!gameOwner.blocksHome());button(canvas,6200,"RETURN TO LAUNCHER",58,644,390,48,false);button(canvas,6204,"COPY DETAILS",466,644,350,48,false);button(canvas,6202,"SCROLL TO BOTTOM",834,644,388,48,false);
        }else{button(canvas,6200,launchView.optBoolean("terminal")?"RETURN TO LAUNCHER":"CANCEL",58,574,356,58,true);button(canvas,6203,"EXPORT LOGS",432,574,250,58,false);button(canvas,6204,"COPY ERROR",700,574,250,58,false);enabledButton(canvas,6205,"RETRY",968,574,254,58,false,launchView.optBoolean("terminal")&&!gameOwner.blocksHome());button(canvas,6201,launchView.optBoolean("terminal")&&!launchFullLog?"VIEW FULL LOG":launchFollow?"PAUSE AUTO-SCROLL":"RESUME AUTO-SCROLL",58,644,550,48,false);button(canvas,6202,"SCROLL TO BOTTOM",626,644,596,48,false);}
    }
    private void runtimeManager(){JSONObject p=selected();if(p==null||gameRuntime==null){notice="Select an instance first.";return;}workLabel="Inspecting runtime components / storage…";work(()->managerStorage=gameRuntime.storage(p),()->go("Runtime Manager"));}
    private void confirmContent(){
        if(review==null)return;
        if(review.optBoolean("pack")){confirmPack(review.optBoolean("enableVr",true));return;}
        if(reviewCompatibility().startsWith("INCOMPATIBLE")){notice=reviewCompatibility();return;}
        final JSONObject confirmed=review;
        activePackId=confirmed.optString("instanceId");
        workLabel="Installing reviewed client content…";
        work(()->{
            QuestVRCompatibilityResolver.requireReviewTarget(confirmed,selected());
            confirmed.put("acceptUnknownCompatibility",true);
            catalog.install(confirmed,this::installProgress);
        },()->{go("Installed Mods");notice="Installed in this instance's game folders. Quest gameplay compatibility remains unverified.";integrityKey="";refreshIntegrity(false);});
    }
    private void confirmPack(boolean enableVr){
        if(!page.equals("Review Downloads")||review==null||!review.optBoolean("pack"))return;
        if(reviewCompatibility().startsWith("INCOMPATIBLE")){notice=reviewCompatibility();return;}
        final JSONObject confirmed=review;
        try{
            confirmed.put("autoInstance",true).put("enableVr",enableVr).put("acceptExperimentalVr",enableVr);
            activePackId=catalog.registerPack(confirmed).getString("id");
        }catch(Exception failure){notice=ContentPresentation.issue(failure.getMessage());contentTechnicalDetails=RuntimeLog.safe(failure.getMessage());return;}
        workLabel="Installing dedicated modpack instance…";
        work(()->catalog.installPackRuntime(confirmed,auth.snapshot().ready(),this::installProgress),()->{
            try{
                JSONObject chosen=instances.get(confirmed.getString("instanceId"));
                notice=chosen.optString("modpackInstallState").equals("CONTENT READY")?"CONTENT READY · Pack files imported. A playable runtime still needs setup.":"READY ✓ · Dedicated modpack instance installed.";
            }catch(Exception failure){notice=ContentPresentation.issue(failure.getMessage());}
            integrityKey="";refreshIntegrity(false);
        });
        go("Home");
    }
    private String discoveryLoader(){return "fabric";}
    private JSONArray filteredVersions()throws Exception{
        java.util.Set<String> installed=new java.util.HashSet<>();try{JSONArray saved=instances.read();for(int i=0;i<saved.length();i++){JSONObject p=saved.getJSONObject(i);if(gameRuntime!=null&&gameRuntime.savedReceipt(p)!=null)installed.add(p.optString("minecraftVersion"));}}catch(Exception unavailable){versionSource+=" · installed-version metadata unavailable";}if(questManifest==null)questManifest=availableQuestProfiles();
        java.util.Set<String> officialIds=new java.util.HashSet<>();for(int n=0;n<versions.length();n++)officialIds.add(versions.getJSONObject(n).getString("id"));JSONArray choices=questManifest.choices(versions);String loader=discoveryLoader();
        for(int n=0;n<choices.length();n++){
            JSONObject choice=choices.getJSONObject(n),profile=questManifest.profile(choice.optString("minecraftVersion"),loader);boolean verified=QuestVRCompatibilityResolver.verified(profile)||QuestReleasePolicy.acceptedRecipe(this,profile);
            choice.put("officialAvailable",officialIds.contains(choice.optString("minecraftVersion"))).put("loader",loader).put("selectable",verified).put("upstreamLabel","Unable to check Vivecraft — refresh").put("label",verified?"VERIFIED QUEST RECIPE":"Quest compatibility unverified").put("reason",verified?"Verified Quest recipe; pinned-file validation required":"Refresh official Vivecraft metadata; Quest acceptance is separately required.");
            for(int k=0;k<discoveryRows.length();k++){JSONObject live=discoveryRows.getJSONObject(k);if(live.optString("minecraftVersion").equals(choice.optString("minecraftVersion"))&&loader.equals(live.optString("loader"))){for(String key:new String[]{"label","reason","reasonCode","upstreamLabel","upstreamRelease","metadataFresh","questPortAvailable","questRuntimeVerified"})if(live.has(key))choice.put(key,live.get(key));break;}}
            if(profile!=null&&profile.optString("status").equals("BROKEN"))choice.put("selectable",false).put("label","QUEST SUPPORT REVOKED");
            else if(verified)choice.put("selectable",true).put("label","VERIFIED QUEST RECIPE"+(choice.optBoolean("metadataFresh")?"":" · upstream stale"));
            else if(BuildConfig.DEBUG&&settings.developerMode()&&QuestVRCompatibilityResolver.selectable(profile))choice.put("selectable",true).put("label","DEVELOPER TEST · VR UNVERIFIED");

            String compatibility=verified?"VR VERIFIED":QuestVersionBrowser.compatibility(profile);
            if(installed.contains(choice.optString("minecraftVersion"))&&compatibility.equals("INSTALLATION REQUIRED"))compatibility="UNTESTED";
            choice.put("compatibilityStatus",compatibility);
        }
        choices=QuestVersionBrowser.ordered(versions,choices,catalog.latestRelease());
        return QuestVersionBrowser.filter(QuestVersionBrowser.supportedRange(choices),versionFilter,settings.snapshotsEnabled(),installed,versionQuery);
    }
    private void refreshLoaderChoices(){final String mc=loaderVersion;workLabel="Resolving upstream loaders and standalone VR components…";work(()->{JSONArray upstream=catalog.loaderAvailability(mc);questManifest=QuestReleasePolicy.annotate(this,profileStore.overlay(QuestVersionManifest.current(this),RuntimeManifest.load(this)));loaderChoices=QuestLoaderSupport.annotate(this,mc,questManifest,questLoaderChoices(mc,upstream));vrChoices=filteredVersions();},()->{notice="Loader metadata resolved for Minecraft "+mc+". Select an option to inspect its exact status.";});}
    private void confirmVrAcceptance(){new android.app.AlertDialog.Builder(this).setTitle("Confirm this VR runtime worked").setMessage("Only confirm after Minecraft displayed correctly in standalone VR and both controllers worked. SPUDZWARE also requires recorded OpenXR GLES session, stereo frames and tracked controller poses. This saves a local known-good profile for Latest VR Compatible.").setNegativeButton("Not yet",null).setPositiveButton("VR and controllers worked",(d,w)->{workLabel="Validating recorded Quest VR acceptance…";work(()->QuestRuntimeValidation.confirm(this,instances,gameRuntime,selected()),()->{try{questManifest=availableQuestProfiles();vrChoices=filteredVersions();notice="Verified Quest VR profile saved. Latest VR Compatible can now select it.";}catch(Exception e){notice=e.getMessage();}});}).show();}
    private void performancePreset(int mode)throws Exception{JSONObject p=selected();if(p==null){notice="Select an instance first.";return;}RuntimePerformanceSettings.save(instances,p,RuntimePerformanceSettings.preset(mode,true,android.os.Build.MODEL.toLowerCase(Locale.ROOT).contains("quest 3")));notice="Minecraft render/simulation preset saved. Custom settings are not overwritten on launch.";}
    private void customGameDistance(){go("Custom Game Distance");}
    private void changeGameDistance(boolean render,int change)throws Exception{JSONObject p=selected();if(p==null)return;JSONObject old=p.optJSONObject("runtimePerformance"),next=old==null?new JSONObject().put("renderDistance",8).put("simulationDistance",4):new JSONObject(old.toString());next.put("mode","CUSTOM");String key=render?"renderDistance":"simulationDistance";next.put(key,Math.max(2,Math.min(render?24:12,next.getInt(key)+change)));if(next.getInt("simulationDistance")>next.getInt("renderDistance"))next.put("simulationDistance",next.getInt("renderDistance"));RuntimePerformanceSettings.save(instances,p,next);notice="Custom distances saved. They are kept on future launches.";}
    private void runtimeLogs(){JSONObject p=selected();if(p==null||gameRuntime==null){notice="Select an instance first.";return;}
        worker.execute(()->{try{LaunchSession latest=LaunchSession.latest(instances.directory(p.getString("id")),launchSecrets());if(latest!=null){JSONObject view=latest.refresh();ui.post(()->{if(!closed){launchHistory=latest;launchView=view;go("Minecraft Launch");draw();}});return;}String text=RuntimeDiagnostics.report(p,gameRuntime.runtimeDirectory(p),instances.gameDirectory(p.getString("id")))+RuntimeDiagnostics.androidExitHistory(getApplicationContext());
            ui.post(()->{if(closed||isFinishing())return;android.widget.TextView view=new android.widget.TextView(this);view.setText(text);view.setTextIsSelectable(true);android.widget.ScrollView scroll=new android.widget.ScrollView(this);scroll.addView(view);new android.app.AlertDialog.Builder(this).setTitle("Quest runtime diagnostics").setView(scroll).setPositiveButton("Close",null).show();});
        }catch(Exception e){ui.post(()->{if(!closed)notice="Runtime diagnostics unavailable: "+RuntimeLog.safe(e.getMessage());});}});
    }
    private JSONArray modInventory=new JSONArray(),modDestinations=new JSONArray();private JSONObject managedMod;private String pendingModProject="",modInventoryId="",modQuery="";private boolean modsUsersOnly,modsEnabledOnly;
    private JSONArray visibleMods(){try{return InstanceModInventory.filter(modInventory,modQuery,modsUsersOnly,modsEnabledOnly);}catch(Exception ignored){return new JSONArray();}}
    private void refreshMods(){JSONObject target=selected();if(target==null){modInventory=new JSONArray();return;}String id=target.optString("id");workLabel="Reading this instance's actual mod files…";work(()->{JSONArray inventory=InstanceModInventory.scan(instances,instances.get(id),QuestModCompatibility.load(this));modInventory=inventory;modInventoryId=id;},()->{offset=0;draw();});}
    private void chooseModDestination()throws Exception{modDestinations=instances.read();if(modDestinations.length()==0){notice="Create an instance before installing mods.";return;}go("Mod Destination");}
    private void modAction(int action)throws Exception{
        if(action==64500){searchOrigin="Installed Mods";search=modQuery;go("Search");}
        else if(action==64501){modsUsersOnly=!modsUsersOnly;offset=0;}
        else if(action==64502){modsEnabledOnly=!modsEnabledOnly;offset=0;}
        else if(action==64503){refreshMods();}
        else if(action==64504){go("Mod Manager");resultPage=0;browse();}
        else if(action==64505){go("Pack Content");}
        else if(action==64510||action==64511){JSONObject item=managedMod,target=selected();if(item==null||target==null||!target.optString("id").equals(modInventoryId))throw new java.io.IOException("Instance changed; reopen its mod list.");if(item.optBoolean("protected"))throw new java.io.IOException("Required runtime component is protected.");if(gameOwner.blocksHome())throw new java.io.IOException("Minecraft is active. Exit it before changing mods; changes apply on the next launch.");if(action==64511){comfort.edit().putString("removeProject",item.getString("projectId")).putString("removeInstance",target.getString("id")).apply();go("Remove Mod");}else work(()->catalog.toggle(target.getString("id"),item.getString("projectId")),()->{go("Installed Mods");notice="Mod state saved; applies on the next launch.";});}
        else if(action==64512){JSONObject target=selected(),item=managedMod;if(item==null||item.optBoolean("manual")||item.optBoolean("protected")){notice="No catalog update source for this file.";return;}pendingModProject=item.getString("projectId");chooseModDestination();}
        else if(action==64514){chooseModDestination();}
        else if(action==64515){go("Performance Baseline");}
        else if(action==64600){offset=Math.max(0,offset-3);}
        else if(action==64601){offset=Math.min(Math.max(0,(page.equals("Performance Baseline")?6:modDestinations.length())-3),offset+3);}
        else if(action>=66000&&action<66100){JSONObject target=modDestinations.getJSONObject(action-66000);String project=pendingModProject;selectInstance(target.getString("id"));workLabel="Resolving releases for "+target.optString("name")+"…";work(()->review=catalog.plan(instances.get(target.getString("id")),project,false),()->go("Review Downloads"));}
        else if(action>=67000&&action<70000){JSONArray rows=visibleMods();managedMod=rows.getJSONObject(action-67000);go("Manage Mod");}
        else if(action>=71000&&action<71100){String id=deletionTargets.get(action);if(!page.equals("Instances")||id==null)throw new java.io.IOException("Instance list changed; review deletion again.");reviewInstanceDeletion(instances.get(id));}
        else if(action>=70000&&action<70100){JSONObject target=instances.read().getJSONObject(action-70000);selectInstance(target.getString("id"));go("Installed Mods");}
    }
    private JSONArray packContent(){JSONArray out=new JSONArray();JSONObject p=selected();if(p==null)return out;JSONArray rows=NativeInstances.content(p);for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&(row.optBoolean("pack")||row.has("contentKind")))out.put(row);}return out;}
    private java.util.List<String> modDetailLines(){java.util.List<String> lines=new java.util.ArrayList<>();if(managedMod==null)return lines;if(managedMod.optBoolean("blocked")){lines.add(managedMod.optString("compatibilityReason"));lines.add("Enable / Restore blocked. Original file and history retained.");lines.add("Install a replacement only after a reviewed Quest compatibility change.");}if(managedMod.optBoolean("protected")){lines.add("Configured: "+managedMod.optString("configurationState","UNKNOWN")+"; installed: "+managedMod.optString("installationState","UNKNOWN"));lines.add(managedMod.optString("runtimeState","No matching runtime observation"));lines.add("Loaded: "+managedMod.optString("runtimeLoaded","NOT OBSERVED"));lines.add("Initialization: "+managedMod.optString("runtimeInitialized","NOT VERIFIED"));lines.add("VR-ready: "+managedMod.optString("runtimeVrReady","NOT VERIFIED"));lines.add("Headset gameplay: UNVERIFIED; configuration is not a device test.");lines.add(managedMod.optString("attribution","Required runtime dependency"));}JSONObject dependencies=managedMod.optJSONObject("dependencies");if(dependencies!=null){java.util.TreeSet<String> names=new java.util.TreeSet<>();for(java.util.Iterator<String> i=dependencies.keys();i.hasNext();)names.add(i.next());for(String name:names)lines.add("Requires "+name+" "+dependencies.opt(name));}if(lines.isEmpty())lines.add("No readable dependency declarations");JSONArray nested=managedMod.optJSONArray("bundledLibraries");if(nested!=null)for(int i=0;i<nested.length();i++){JSONObject lib=nested.optJSONObject(i);if(lib!=null)lines.add("Bundled: "+lib.optString("id")+" "+lib.optString("version")+" · managed with parent mod");}return lines;}
    private void modPage(Canvas c){glass(c,58,166,1164,414);button(c,0,"BACK",1040,52,182,64,false);
        if(page.equals("Performance Baseline")){text(c,"PERFORMANCE MODS · 0 INCLUDED",88,212,29,WHITE);try{JSONArray exclusions=QuestModCompatibility.load(this).baseline(new JSONObject().put("minecraftVersion",draftVersion).put("loader",draftLoader),true).getJSONArray("exclusions");for(int row=0;row<3&&offset+row<exclusions.length();row++){JSONObject exclusion=exclusions.getJSONObject(offset+row);float y=260+row*94;text(c,exclusion.optString("name")+" · EXCLUDED",88,y,23,VIOLET);wrap(c,exclusion.optString("reason"),88,y+30,1080,20,MUTED,2);}}catch(Exception error){text(c,"Compatibility review unavailable; no mods installed.",88,300,24,MUTED);}button(c,64600,"PREVIOUS",88,548,520,48,false);button(c,64601,"NEXT",630,548,554,48,false);return;}
        if(page.equals("Mod Destination")){text(c,"CHOOSE DESTINATION INSTANCE",88,212,30,WHITE);text(c,"Select explicitly before release/dependency resolution",88,251,22,MUTED);for(int row=0;row<3&&offset+row<modDestinations.length();row++){JSONObject p=modDestinations.optJSONObject(offset+row);float y=272+row*82;button(c,66000+offset+row,"",88,y,1096,74,false);textLimit(c,p.optString("name"),108,y+28,25,WHITE,1050);textLimit(c,"MC "+p.optString("minecraftVersion")+" · "+p.optString("loader")+" "+p.optString("loaderVersion")+" · Quest ARM64",108,y+58,21,MUTED,1050);}button(c,64600,"PREVIOUS",88,530,520,48,false);button(c,64601,"NEXT",630,530,554,48,false);return;}
        JSONObject item=managedMod;if(item==null)return;textLimit(c,item.optString("name"),88,212,29,WHITE,1090);textLimit(c,item.optString("filename"),88,250,21,MUTED,1090);textLimit(c,item.optString("version")+" · "+item.optString("provenance")+" · "+InstanceModInventory.stateLabel(item),88,285,22,VIOLET,1090);
        textLimit(c,"MC "+item.optString("minecraftVersion")+" · "+item.optString("loader")+" · "+item.optString("compatibility","UNKNOWN"),88,319,20,MUTED,1090);java.util.List<String> details=modDetailLines();for(int row=0;row<3&&offset+row<details.size();row++)textLimit(c,details.get(offset+row),88,354+row*27,21,MUTED,1090);text(c,"Details "+(offset+1)+"–"+Math.min(details.size(),offset+3)+" of "+details.size()+" · thumbstick to scroll",88,435,18,MUTED);
        if(item.optBoolean("protected")){text(c,"REQUIRED QUEST RUNTIME · removal protected",88,497,24,VIOLET);}else{enabledButton(c,64510,item.optBoolean("blocked")&&!item.optBoolean("enabled")?"RESTORE BLOCKED":item.optBoolean("removed")?"RESTORE":item.optBoolean("enabled")?"DISABLE":"ENABLE",88,466,346,58,false,!item.optBoolean("blocked")||item.optBoolean("enabled"));enabledButton(c,64511,"UNINSTALL",452,466,346,58,false,!item.optBoolean("removed"));enabledButton(c,64512,"CHECK UPDATE",816,466,368,58,true,!item.optBoolean("manual"));}
    }
    private void reviewProject(int index){boolean pack=page.equals("Modpacks");String project=results.optJSONObject(index).optString("project_id");if(pack){workLabel="Reviewing pack release…";work(()->review=catalog.plan(selected(),project,true),()->go("Review Downloads"));return;}pendingModProject=project;try{chooseModDestination();}catch(Exception e){notice=e.getMessage();}}

    private net.spudzware.nativecore.update.LauncherUpdateClient updater;
    private String[] updateNoteLines(){
        net.spudzware.nativecore.update.LauncherUpdateClient.View v=updater.view();String notes=v.release==null?"Updates are checked when the launcher opens. Your game files and accounts stay in place.":v.release.notes;
        java.util.ArrayList<String> lines=new java.util.ArrayList<>();for(String paragraph:notes.split("\n",-1)){String line="";for(String word:paragraph.split(" +")){if((line+word).length()>84&&!line.isEmpty()){lines.add(line);line="";}while(word.length()>84){lines.add(word.substring(0,84));word=word.substring(84);}line+=(line.isEmpty()?"":" ")+word;}lines.add(line);}return lines.toArray(new String[0]);
    }
    private void launcherUpdatesPage(Canvas c){
        net.spudzware.nativecore.update.LauncherUpdateClient.View v=updater.view();glass(c,58,166,1164,406);text(c,"LAUNCHER UPDATES",88,211,32,WHITE);
        text(c,"Installed "+v.installed+" · "+v.channel.toUpperCase(Locale.ROOT),88,254,22,MUTED);textLimit(c,v.message,88,297,23,WHITE,1090);
        text(c,v.release==null?"MOBILE AND META RELEASES ARE INDEPENDENT":"WHAT’S NEW IN VERSION "+v.release.version,88,343,21,VIOLET);
        String[] lines=updateNoteLines();offset=Math.max(0,Math.min(offset,Math.max(0,lines.length-5)));for(int n=0;n<5&&n+offset<lines.length;n++)textLimit(c,lines[n+offset],88,378+n*29,21,MUTED,1090);
        text(c,v.release!=null&&v.release.required?"Required before the next Play · System installation needs your approval":"Approve updates yourself in the system installer. Thumbstick scrolls release notes.",88,555,19,MUTED);
        enabledButton(c,6300,v.busy()?v.stage.name()+((v.stage==net.spudzware.nativecore.update.LauncherUpdateClient.Stage.DOWNLOADING)?" · "+v.percent+"%":""):v.action(),88,610,714,56,true,!v.busy());
        if(v.stage==net.spudzware.nativecore.update.LauncherUpdateClient.Stage.DOWNLOADING)button(c,6302,"PAUSE DOWNLOAD",826,610,358,56,false);else enabledButton(c,6301,"CHANNEL: "+v.channel.toUpperCase(Locale.ROOT),826,610,358,56,false,!v.busy());button(c,0,"BACK",1040,52,182,64,false);
    }
    @Override protected void onSaveInstanceState(Bundle state){state.putString("imageTarget",imageTarget);super.onSaveInstanceState(state);}
    @Override public void onCreate(Bundle state){super.onCreate(state);QuestRuntimeHost.registerHome(this);registerSupervisor();lifecycle("onCreate");pendingRetry=getIntent().getStringExtra("spudzwareRetryInstance")==null?"":getIntent().getStringExtra("spudzwareRetryInstance");if(state!=null)imageTarget=state.getString("imageTarget","");Platform.detect(getPackageName());settings=new NativeSettings(this,BuildConfig.DEBUG);instances=new NativeInstances(this);catalog=new NativeCatalog(this,instances);services=new ServiceAccount(this);loadServiceName();comfort=getSharedPreferences("vr-comfort",0);if(!comfort.contains("worldDistance"))comfort.edit().putInt("worldDistance",android.os.Build.MODEL.toLowerCase(Locale.ROOT).contains("quest 3")?2:1).apply();if(!comfort.contains("graphics"))comfort.edit().putInt("graphics",QuestEnvironmentQuality.initial(android.os.Build.MODEL)).apply();try{gameRuntime=new QuestStandaloneRuntime(this,instances);}catch(Exception e){notice="Game runtime configuration unavailable. Saved instances remain intact.";}profileStore=new QuestProfileStore(this,instances);try{questManifest=profileStore.overlay(QuestVersionManifest.current(this),RuntimeManifest.load(this));vrChoices=filteredVersions();JSONObject chosen=selected();if(chosen!=null)filterLoader=chosen.optString("loader","fabric");}catch(Exception e){notice="Quest runtime manifest unavailable. Existing data preserved.";}logo=BitmapFactory.decodeResource(getResources(),R.mipmap.ic_launcher_foreground);audio=new QuestAudio(this,comfort);panelBitmap=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);panelPixels=new int[1280*720];artwork=new ContentArtwork(this);startup=new NativeStartup(this,instances,settings,()->{try{return services.token();}catch(Exception e){return null;}},()->ui.post(()->{if(!closed){JSONObject current=selected();if(!autoChecked&&!busy&&current!=null&&current.optString("versionMode").equals("AUTO")&&!current.optString("loaderMode","AUTO").equals("MANUAL")){autoChecked=true;versionOrigin="Home";fetchVrChoices(true);}draw();}}));
        if(BuildConfig.DEBUG&&settings.developerMode()&&getIntent().hasExtra("spudzwareDevelopmentClientId"))try{settings.saveOverride(true,getIntent().getStringExtra("spudzwareDevelopmentClientId"),getIntent().getStringExtra("spudzwareDevelopmentAuthority")==null?"consumers":getIntent().getStringExtra("spudzwareDevelopmentAuthority"));}catch(Exception e){notice="Invalid public Microsoft development configuration.";}
        auth=MicrosoftAuth.forQuest(new SecureVault(this),s->ui.post(()->{if(closed)return;if(s.status.equals("requesting"))signInRequested=true;if(s.ready()&&!wasVerified&&signInRequested){signInRequested=false;if(audio!=null)audio.feedback(3);go("Minecraft Ready");}else if(s.status.equals("error")&&audio!=null)audio.feedback(4);wasVerified=s.ready();draw();}));SurfaceView surface=new SurfaceView(this);surface.getHolder().addCallback(this);setContentView(surface);auth.restore();updater=new net.spudzware.nativecore.update.LauncherUpdateClient(this,settings,()->busy||gameLaunching);updater.embedded(view->{if(page.equals("Launcher Updates"))draw();},()->{if(!closed&&!busy&&!gameOwner.blocksHome()&&!QuestRuntimeHost.blocksHome()){startupVisible=false;go("Launcher Updates");draw();}});if(!HOST_RENDER)updater.checkOnLaunch();ui.post(tick);
    }
    public void onVrFocusChanged(int focused){ui.post(()->{if(!closed&&audio!=null)audio.setXrFocused(focused==1);});}
    public void onVrFeedback(int kind){ui.post(()->{if(!closed&&audio!=null)audio.feedback(kind);});}
    public void onVrStatus(String status){ui.post(()->{runtime=status;draw();});}
    private void showPage(String target){if((page.equals("Confirm Removal")||page.equals("Confirm World Deletion"))&&!target.equals("Confirm Removal")&&!target.equals("Confirm World Deletion")&&!deletionInProgress){deletionId="";deletionReview=null;keepDeletedWorlds=true;}if(busy&&activePackId.isEmpty()&&runtimeWorkInstance.isEmpty())cancelWork();if(!target.equals("SPUDZWARE Account")&&!target.equals("SPUDZWARE Keyboard"))accountInput.clear();page=target;offset=0;notice="";contentTechnicalDetails="";epoch++;if(target.equals("Installed Mods"))refreshMods();}
    private void go(String target){showPage(navigation.go(target));}
    private void backPage(){if(page.equals("Confirm World Deletion"))keepDeletedWorlds=true;if(page.equals("Microsoft")&&!auth.snapshot().status.equals("connected"))auth.cancel();showPage(navigation.back());}
    public void onVrAction(int action){ui.post(()->{if(closed||QuestRuntimeHost.blocksHome())return;if(action>=6200&&action<=6205){launchHistoryAction(action);return;}if(startupVisible&&action!=90&&action!=91&&action!=92&&action!=0)return;if(busy&&!allowedWhileBusy(action))return;if(audio!=null)audio.feedback(action==0?2:1);try{
        if(action>=64500&&action<70100||action>=71000&&action<71100){modAction(action);draw();return;}
        switch(action){case 6401:go("Review Downloads");break;case 6400:try{PackPreflight();go("Pack Performance");}catch(Exception e){notice="Estimate unavailable: "+RuntimeLog.safe(e.getMessage());}break;case 93:runtimeLogs();break;case 90:startupVisible=false;break;case 91:startup.connection.retry();break;case 92:if(startupVisible)startup.refresh(true);else fetchVersions(true);break;case 0:if(page.equals("Search")&&searchOrigin.equals("VR Versions"))search=savedContentSearch;if(startupVisible)startupVisible=false;else backPage();break;case 1:playOrPrepare();break;
        case 13:go("Home");break;
        case 2:go("Mod Manager");resultPage=0;browse();break;case 3:go("Modpacks");resultPage=0;browse();break;case 4:go("Instances");break;case 5:go("Servers");workLabel="Loading your SPUDZWARE servers…";work(()->{try(HostHttp http=new HostHttp()){directoryHttp=http;serviceServers=LauncherServices.servers(services,http);}finally{directoryHttp=null;}},()->{});break;case 6:go("VR Settings");break;case 7:go("Account");break;
        case 8:Platform.detect(getPackageName()).requireLocalHosting();break;
        case 9:go("Microsoft");MicrosoftAuth.Snapshot pending=auth.snapshot();if(!pending.ready()&&pending.userCode==null&&!pending.status.equals("requesting")&&!pending.status.equals("authorizing"))auth.start(settings.microsoft());break;case 10:auth.cancel();notice="Microsoft sign-in cancelled.";break;case 11:auth.signOut();notice="";break;
        case 332:go("Microsoft");MicrosoftAuth.Snapshot reconnect=auth.snapshot();if(reconnect.userCode==null&&!reconnect.status.equals("requesting")&&!reconnect.status.equals("authorizing"))auth.start(settings.microsoft());break;
        case 12:MicrosoftAuth.Snapshot s=auth.snapshot();if(s.userCode!=null){((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("Microsoft Device Code",s.userCode));notice="Microsoft code copied.";}break;
        case 20:createStep=0;draftRuntimeProfile=null;draftResolvedLoaderVersion="";versionFilter="RELEASES";versionQuery="";draftName="My VR World";draftVersion="";draftMode="MANUAL";draftLoader="";draftLoaderMode="MANUAL";draftRecommended=true;go("New Instance");break;case 21:go("Instances");break;
        case 30:go("SPUDZWARE Account");loadServiceName();break;
        case 31:workLabel="Signing into SPUDZWARE…";work(()->{try{services.login(accountInput.email(),accountInput.password());}finally{accountInput.clearPassword();}},()->{loadServiceName();startup.connection.retry();notice="SPUDZWARE account connected.";});break;
        case 32:cancelWork();accountInput.clearPassword();notice="SPUDZWARE sign-in cancelled.";break;
        case 33:services.signOut();startup.connection.retry();accountInput.clear();spudLinking=false;spudLink=null;loadServiceName();break;
        case 34:if(spudLink!=null)((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SPUDZWARE link code",spudLink.optString("code")));break;
        case 40:searchOrigin=page;go("Search");break;
        case 41:search=search.isEmpty()?"":search.substring(0,search.length()-1);break;
        case 42:if(search.length()<120)search+=" ";break;
        case 43:if(searchOrigin.equals("VR Versions")){versionQuery=search;search=savedContentSearch;backPage();offset=0;vrChoices=filteredVersions();}else if(searchOrigin.equals("Installed Mods")){modQuery=search;backPage();}else{backPage();resultPage=0;browse();}break;
        case 44:search="";break;
        case 45:notice="Mod filters follow the selected instance. Change Instance to use another version or loader.";break;
        case 46:go("Installed Mods");break;
        case 47:JSONObject selected=selected();if(selected==null)notice="Select an instance first.";else work(()->review=catalog.updatePlan(selected),()->go("Review Downloads"));break;
        case 48:confirmContent();break;case 94:runtimeManager();break;case 96:if(selected()!=null)work(()->catalog.repairContent(selected().getString("id"),this::installProgress),()->{notice="Managed content repaired.";integrityKey="";refreshIntegrity(false);});break;case 5600:workLabel="Verifying local files…";work(()->gameRuntime.verifyLocal(selected(),this::installProgress),()->{notice="Local files verified ✓ · headset gameplay acceptance remains pending.";managerStorage=null;});break;
        case 5601:checkGame(true);break;case 5602:workLabel="Finding unused cache…";work(()->cacheReview=gameRuntime.unusedCache(),()->go("Clean Cache"));break;
        case 5603:if(cacheReview!=null)work(()->gameRuntime.cleanCache(cacheReview),()->{notice="Unused cache cleaned.";go("Home");});break;
        case 5604:go("Uninstall Instance");break;case 5605:deleteWholeInstance=false;go("Confirm Removal");break;case 5606:reviewInstanceDeletion(selected());break;
        case 5690:if(page.equals("Confirm Removal")&&deleteWholeInstance)keepDeletedWorlds=!keepDeletedWorlds;break;
        case 5691:if(page.equals("Confirm World Deletion")&&deleteWholeInstance&&!keepDeletedWorlds)deleteConfirmedInstance();break;
        case 5607:if(deleteWholeInstance){if(!page.equals("Confirm Removal"))throw new java.io.IOException("Review deletion again.");if(!keepDeletedWorlds)go("Confirm World Deletion");else deleteConfirmedInstance();}else{JSONObject removing=selected();if(removing!=null)work(()->gameRuntime.uninstall(removing,false),()->{integrityKey="";gameCheck=null;go("Home");notice="Runtime files removed; worlds and user data preserved.";});}break;case 5699:work(()->InstanceDeletion.finishPending(instances,getFilesDir()),()->{managerStorage=null;notice="Confirmed deletion cleanup completed.";go("Instances");});break;
        case 5608:confirmVrAcceptance();break;case 5810:savedContentSearch=search;search=versionQuery;searchOrigin="VR Versions";versionNumberKeys=true;go("Search");break;case 5811:versionNumberKeys=!versionNumberKeys;break;case 5609:String[] filters=QuestVersionBrowser.filters(settings.snapshotsEnabled());versionFilter=filters[(java.util.Arrays.asList(filters).indexOf(versionFilter)+1)%filters.length];offset=0;vrChoices=filteredVersions();break;case 88:offset=Math.max(0,offset-3);break;case 89:offset=Math.min(Math.max(0,vrChoices.length()-3),offset+3);break;case 86:JSONObject experimental=questManifest.newestExperimental(versions);if(experimental!=null){JSONArray all=questManifest.choices(versions);for(int i=0;i<all.length();i++)if(all.getJSONObject(i).optString("minecraftVersion").equals(experimental.optString("minecraftVersion"))){vrChoices=all;createVrProfile(i);break;}}break;case 318:artworkPage=0;page="Instance Image";break;case 319:chooseProfileImage();break;case 320:setProfileImage("pack");break;case 321:setProfileImage("default");break;case 324:case 325:case 326:case 327:setProfileImage("builtin:"+BuiltinArtwork.IDS[Math.min(BuiltinArtwork.IDS.length-1,artworkPage*4+action-324)]);break;case 329:artworkPage=Math.max(0,artworkPage-1);break;case 330:artworkPage=Math.min((BuiltinArtwork.IDS.length-1)/4,artworkPage+1);break;case 331:if(selected()!=null){editingInstanceName=true;draftName=selected().optString("name");keyPage=1;go("Instance Name");}break;case 328:try{String uri=auth.snapshot().verificationUri;if(uri!=null&&uri.startsWith("https://"))startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(uri)));}catch(Exception unavailable){notice="Open the displayed sign-in page on your phone.";}break;case 322:auth.checkOwnershipAgain();break;case 323:try{startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://www.minecraft.net/")));}catch(Exception ignored){notice="Visit minecraft.net to learn about Java Edition.";}break;case 317:new android.app.AlertDialog.Builder(this).setTitle("Content installation details").setMessage(contentTechnicalDetails).setPositiveButton("Close",null).show();break;case 316:updater.showSettings();break;case 6300:updater.primary();break;case 6301:updater.selectChannel(settings.updateChannel().equals("stable")?"beta":"stable");offset=0;break;case 6302:updater.cancelDownload();break;case 315:page="Downloads";offset=0;break;case 5835:
            previewSeated=instanceBool("seated",false);
            previewVignette=instanceBool("vignette",true);
            previewSnap=instanceText("turn","Snap").equals("Smooth")?0:instanceInt("snap",30);
            previewAngle=0;go("Comfort Setup");break;
        case 5836:previewSeated=!previewSeated;break;
        case 5837:previewSnap=previewSnap==30?45:previewSnap==45?0:30;break;
        case 5838:previewVignette=!previewVignette;break;
        case 5839:previewAngle=(previewAngle+(previewSnap==0?15:previewSnap))%360;break;
        case 5840:saveComfort();break;
        case 5832:go("Handedness Preset");break;
        case 5833:case 5834:applyHandednessPreset(action==5833);break;
        case 5831:controllerCheckState=0;go("Controller Check");break;case 5821:QuestDiscordPresence.toggle(this);notice="Discord presence "+(QuestDiscordPresence.enabled(this)?"enabled":"disabled");break;case 5822:JSONObject hudInstance=selected();if(hudInstance==null)throw new java.io.IOException("Select an instance for its hotbar position.");String hudStyle=QuestHotbarLayout.CLEAR.equals(QuestHotbarLayout.style(hudInstance))?QuestHotbarLayout.WRIST:QuestHotbarLayout.CLEAR;workLabel="Saving hotbar position…";work(()->QuestHotbarLayout.save(instances,hudInstance,hudStyle),()->{notice="Hotbar: "+QuestHotbarLayout.label(hudInstance)+". Used the next time Minecraft opens.";draw();});break;case 5820:JSONObject gripInstance=selected();if(gripInstance==null)throw new java.io.IOException("Select an instance for its item grip.");String gripStyle=QuestItemGrip.UPRIGHT.equals(QuestItemGrip.style(gripInstance))?QuestItemGrip.ORIGINAL:QuestItemGrip.UPRIGHT;workLabel="Saving held-item grip…";work(()->QuestItemGrip.save(instances,gripInstance,gripStyle),()->{notice="Held items: "+QuestItemGrip.label(gripInstance)+". Used the next time Minecraft opens.";draw();});break;case 5800:if(settings.developerMode())go("Minecraft Memory");break;case 5801:case 5802:case 5803:changeMemory(action);break;case 314:experimentalAccess.clear();settings.developerMode(!settings.developerMode());notice="Developer Mode "+(settings.developerMode()?"enabled":"disabled");draw();return;case 313:settings.snapshotsEnabled(!settings.snapshotsEnabled());notice="Official snapshots "+(settings.snapshotsEnabled()?"enabled":"disabled")+". Refresh version metadata to update the catalogue.";break;case 5623:confirmPack(false);break;
        case 95:if(review!=null)review.put("includeOptionalFiles",!review.optBoolean("includeOptionalFiles"));break;
        case 49:notice="Downloads cancelled; no changes made.";go("Mod Manager");browse();break;
        case 50:go("Remove Mod");break;
        case 51:String removeInstance=comfort.getString("removeInstance",selected()==null?"":selected().optString("id"));if(selected()==null||!removeInstance.equals(selected().optString("id")))throw new java.io.IOException("Instance changed; removal cancelled.");work(()->catalog.uninstall(removeInstance,comfort.getString("removeProject","")),()->{go("Installed Mods");notice="Uninstalled from this instance. Retained source is available through RESTORE.";});break;
        case 52:backPage();break;
        case 53:backPage();resultPage=0;if(page.equals("Mod Manager")||page.equals("Modpacks"))browse();break;
        case 54:resultPage=Math.max(0,resultPage-1);browse();break;
        case 55:if(results.length()==12){resultPage++;browse();}break;
        case 60:passwordField=false;keyPage=1;go("SPUDZWARE Keyboard");break;
        case 61:passwordField=true;keyPage=1;go("SPUDZWARE Keyboard");break;
        case 62:accountInput.erase(passwordField);break;
        case 63:keyPage=(keyPage+1)%4;break;
        case 64:backPage();break;
        case 70:go("VR Compatibility");fetchVrMetadata();break;
        case 71:fetchVrMetadata();break;
        case 72:openVersions("Home");break;
        case 73:fetchVrChoices(true);break;
        case 74:fetchVrChoices(false,true);break;
        case 75:if(selected()!=null&&gameRuntime!=null&&gameRuntime.resumable(selected()))go("Installation");else go("Ready Details");break;case 76:playOrPrepare();break;case 77:checkGame(true);break;
        case 5713:confirmPlayReview();break;case 5714:switchPlayReviewToFabric();break;case 5900:go("Launcher Appearance");break;case 5901:QuestHomeAppearance.saveSide(comfort,0);break;case 5902:QuestHomeAppearance.saveSide(comfort,1);break;case 5903:QuestHomeAppearance.savePose(comfort,0);break;case 5904:QuestHomeAppearance.savePose(comfort,1);break;case 5905:QuestHomeAppearance.savePose(comfort,2);break;case 5906:QuestEnvironmentTime.save(comfort,QuestEnvironmentTime.DAY);break;case 5907:QuestEnvironmentTime.save(comfort,QuestEnvironmentTime.SUNSET);break;case 5908:QuestEnvironmentTime.save(comfort,QuestEnvironmentTime.NIGHT);break;
        case 5712:if((!BuildConfig.QUEST_RELEASE_UI||optionalVersionTesting())&&page.equals("Ready Details"))launchGame(selected(),true);break;case 5710:if(!BuildConfig.QUEST_RELEASE_UI||optionalVersionTesting())requestExperimentalReview();break;case 5711:if(!BuildConfig.QUEST_RELEASE_UI||optionalVersionTesting())confirmExperimentalReview();break;
        case 5700:if(page.equals("New Instance")&&createStep==1){versionOrigin="Create";fetchVrChoices(true);}break;
        case 5701:if(page.equals("New Instance")&&createStep==1)openVersions("Create");break;
        case 78:if(!page.equals("New Instance"))break;if(!canContinueDraft()){notice=draftBlockReason();android.util.Log.i("SPUDZWARE-COMPAT",draftCompatibility().toString());break;}if(createStep==0){createStep=1;versionOrigin="Create";epoch++;fetchVrChoices(false);}else if(createStep<4){createStep++;epoch++;}else createDraft();break;
        case 79:editingInstanceName=false;keyPage=1;go("Instance Name");break;case 80:if(!draftName.isEmpty())draftName=draftName.substring(0,draftName.length()-1);break;case 81:keyPage=(keyPage+1)%4;break;case 82:if(editingInstanceName){String name=draftName.trim();if(name.isEmpty())throw new IllegalArgumentException("Enter an instance name.");JSONObject updated=instances.get(selected().getString("id"));updated.put("name",name);instances.replace(updated.getString("id"),updated);editingInstanceName=false;go("Instance Image");notice="Instance name saved.";}else go("New Instance");break;case 83:draftRecommended=!draftRecommended;break;
        case 5213:confirmStartOver();break;case 5210:startInstallation();break;case 5214:installationError="";if(selected()!=null)work(()->gameRuntime.retryValidation(selected(),this::installProgress),()->{notice="Installation validated.";refreshIntegrity(false);});break;case 5211:startOverInstallation();break;case 5212:go("Install Details");break;case 5202:offset=0;go("Loader Versions");break;case 5200:confirmLoaderNext();break;case 5201:installConfirmedLoader();break;case 84:openLoaders(page.equals("New Instance")?"Create":page.equals("Loader Change Required")||page.equals("Version Pending")||page.equals("Loader Details")?loaderOrigin:"Home");break;case 85:useRecommendedLoader();break;case 87:selectLatestProfile();break;
        case 61000:downloadAction(61000);break;case 61001:downloadAction(61001);break;case 61002:downloadAction(61002);break;case 61003:downloadAction(61003);break;case 61100:downloadAction(61100);break;case 61101:downloadAction(61101);break;case 61102:downloadAction(61102);break;case 61103:downloadAction(61103);break;case 61200:downloadAction(61200);break;case 61201:downloadAction(61201);break;case 61202:downloadAction(61202);break;case 61203:downloadAction(61203);break;case 61300:downloadAction(61300);break;case 61301:downloadAction(61301);break;case 61400:downloadAction(61400);break;case 61401:downloadAction(61401);break;case 61500:downloadAction(61500);break;case 61501:downloadAction(61501);break;case 62000:case 62001:case 62002:case 62003:case 62004:case 62005:case 62006:recoveryAction(action);break;case 998:stopRuntimeWork(true);notice="Pausing installation…";break;case 999:cancelWork();accountInput.clearPassword();notice=busy?"Stopping installation…":"Operation cancelled.";break;
        case 300:cycle("uiScale",new float[]{.8f,1f,1.15f});break;case 301:cycle("uiDistance",new float[]{1.8f,2.4f,3f});break;
        case 302:comfort.edit().putInt("pointer",(comfort.getInt("pointer",0)+1)%3).apply();break;case 303:comfort.edit().putBoolean("haptics",!comfort.getBoolean("haptics",true)).apply();break;
        case 304:instanceSetting("turn",instanceText("turn","Snap").equals("Snap")?"Smooth":"Snap");break;case 305:instanceSetting("snap",instanceInt("snap",30)==30?45:30);break;
        case 306:instanceSetting("vignette",!instanceBool("vignette",true));break;
        case 307:go("Game Performance");break;
        case 308:comfort.edit().putInt("graphics",(comfort.getInt("graphics",1)+1)%3).apply();break;
        case 312:comfort.edit().putInt("worldDistance",(comfort.getInt("worldDistance",1)+1)%(android.os.Build.MODEL.toLowerCase(Locale.ROOT).contains("quest 3")?4:3)).apply();break;case 5630:performancePreset(0);break;case 5631:performancePreset(1);break;case 5632:performancePreset(2);break;case 5633:customGameDistance();break;case 5640:changeGameDistance(true,-2);break;case 5641:changeGameDistance(true,2);break;case 5642:changeGameDistance(false,-1);break;case 5643:changeGameDistance(false,1);break;case 309:comfort.edit().putBoolean("music",!comfort.getBoolean("music",true)).apply();audio.settingsChanged();break;
        case 310:volume("musicVolume",25);break;case 311:volume("uiSoundVolume",20);break;
        default:if(action>=100&&action<200){JSONArray list=instances.read();int at=action-100;if(at<list.length()){selectInstance(list.getJSONObject(at).getString("id"));go("Home");}}
        else if(action>=2000&&action<2000+versions.length())chooseVersion(action-2000);else if(page.equals("VR Versions")&&action>=QuestVersionBrowser.ACTION_BASE&&action<QuestVersionBrowser.ACTION_BASE+vrChoices.length())createVrProfile(action-QuestVersionBrowser.ACTION_BASE);
        else if(action>=5000&&action<5005)chooseLoader(action-5000);
        else if(action>=5300&&action<5500){JSONObject row=loaderVersionChoices.optJSONObject(action-5300);String value=row==null?loaderVersionChoices.optString(action-5300):row.optString("version");go("Loader Picker");resolveLoaderChoice(loaderSelection,value);}
        else if(action>=400&&action<412)reviewProject(action-400);
        else if(action>=600&&action<626){String keys=searchOrigin.equals("VR Versions")&&versionNumberKeys?"0123456789.-_":"ABCDEFGHIJKLMNOPQRSTUVWXYZ";if(search.length()<120&&action-600<keys.length())search+=keys.charAt(action-600);}
        else if(action>=6000&&action<11000){JSONObject instance=selected();if(instance!=null){JSONArray mods=instance.optJSONArray("mods");int at=action-6000;if(mods!=null&&at<mods.length())work(()->catalog.toggle(instance.getString("id"),mods.getJSONObject(at).getString("projectId")),()->{});}}
        else if(action>=12000&&action<17000){JSONObject instance=selected();JSONArray mods=instance==null?null:instance.optJSONArray("mods");if(mods!=null&&action-12000<mods.length()){comfort.edit().putString("removeProject",mods.getJSONObject(action-12000).getString("projectId")).putString("removeInstance",instance.getString("id")).apply();go("Remove Mod");}}
        else if(action>=1200&&action<1400&&action-1200<serviceServers.length()){String address=serviceServers.getJSONObject(action-1200).getString("hostname");((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("SPUDZWARE server address",address));notice="Server address copied: "+address;}
        else if(action>=1700&&action<1730&&page.equals("Instance Name")){char value=VRAccountInput.key(keyPage,action-1700);if(value!=0&&draftName.length()<64)draftName+=value;}
        else if(action>=1500&&action<1530&&page.equals("SPUDZWARE Keyboard")){char value=VRAccountInput.key(keyPage,action-1500);if(value!=0)accountInput.append(passwordField,value);}
        }
    }catch(Exception e){notice=e.getMessage()==null?"Action unavailable.":e.getMessage();}epoch++;draw();});}
    public void onVrBack(){ui.post(()->{if(QuestRuntimeHost.blocksHome())return;if(audio!=null)audio.feedback(2);if(startupVisible)startupVisible=false;else backPage();draw();});}
    public void onVrScroll(int direction){ui.post(()->{if(QuestRuntimeHost.blocksHome())return;if(page.equals("Minecraft Launch")){launchFollow=false;launchScroll=Math.max(0,launchScroll+direction*3);draw();return;}int count=0,visible=4;if(page.equals("Launcher Updates")){count=updateNoteLines().length;visible=5;}else if(page.equals("VR Settings"))count=settingsItemCount();else if(page.equals("Downloads")){count=downloadJobs().length();visible=2;}else if(page.equals("Runtime Manager")){count=8;visible=4;}else if(page.equals("Instances")){count=instanceCount();visible=3;}else if(page.equals("Loader Versions")){count=loaderVersionChoices.length();visible=4;}else if(page.equals("Install Plan")||page.equals("Installation")){count=11;visible=4;}else if(page.equals("Ready Details")||page.equals("VR Compatibility")){count=runtimeCheck().stages.size()+6;visible=5;}else if(page.equals("VR Versions")){count=vrChoices.length();visible=3;}else if(page.equals("Mod Manager")||page.equals("Modpacks")){count=results.length();visible=2;}else if(page.equals("Servers")){count=serviceServers.length();visible=3;}else if(page.equals("Pack Performance")){count=review==null?0:review.optJSONObject("performanceReview")==null?0:review.optJSONObject("performanceReview").optJSONArray("warnings").length();visible=3;}else if(page.equals("Review Downloads")){count=review==null?0:review.optJSONArray("files").length();visible=3;}else if(page.equals("Pack Recovery")){count=recoveryProposal==null?0:recoveryProposal.optJSONArray("removals").length();visible=3;}else if(page.equals("Download Details")){count=technicalLines(downloadDetails).length;visible=9;}else if(page.equals("Manage Mod")){count=modDetailLines().size();visible=3;}else if(page.equals("Mod Destination")){count=modDestinations.length();visible=3;}else if(page.equals("Performance Baseline")){count=6;visible=3;}else if(page.equals("Pack Content")){count=packContent().length();visible=2;}else if(page.equals("Installed Mods")){count=visibleMods().length();visible=2;}else return;int next=Math.max(0,Math.min(Math.max(0,count-visible),offset+direction));if(next!=offset){offset=next;epoch++;draw();}});}
    private int instanceCount(){try{return instances.read().length();}catch(Exception e){return 0;}}
    private void volume(String key,int fallback){int current=Math.max(0,Math.min(100,comfort.getInt(key,fallback)));comfort.edit().putInt(key,current>=100?0:Math.min(100,current+10)).apply();if(audio!=null)audio.settingsChanged();}
    private String instanceText(String key,String fallback){JSONObject p=selected(),v=p==null?null:p.optJSONObject("vr");return v==null?fallback:v.optString(key,fallback);}
    private int instanceInt(String key,int fallback){JSONObject p=selected(),v=p==null?null:p.optJSONObject("vr");return v==null?fallback:v.optInt(key,fallback);}
    private boolean instanceBool(String key,boolean fallback){JSONObject p=selected(),v=p==null?null:p.optJSONObject("vr");return v==null?fallback:v.optBoolean(key,fallback);}
    private void instanceSetting(String key,Object value)throws Exception{JSONObject p=selected();if(p==null)throw new IllegalStateException("Select an instance for its VR settings.");JSONObject v=p.optJSONObject("vr");if(v==null)v=new JSONObject();v.put(key,value);p.put("vr",v);instances.replace(p.getString("id"),p);}
    private void cycle(String key,float[] values){float current=comfort.getFloat(key,key.equals("uiScale")?1:2.4f);int next=0;for(int i=0;i<values.length;i++)if(Math.abs(values[i]-current)<.01)next=(i+1)%values.length;comfort.edit().putFloat(key,values[next]).apply();}
    private void cycleText(String key,String[] values){String current=comfort.getString(key,values[0]);int next=0;for(int i=0;i<values.length;i++)if(values[i].equals(current))next=(i+1)%values.length;comfort.edit().putString(key,values[next]).apply();}
    // A display snapshot lasts only for this synchronous draw. Actions always read current state.
    private boolean menuReading,menuSelectionLoaded;private JSONObject menuSelection;
    private final Map<JSONObject,InstanceInstallState> menuStates=new IdentityHashMap<>();
    private final Map<JSONObject,Boolean> menuPlay=new IdentityHashMap<>();
    private final Map<JSONObject,String> menuCreation=new IdentityHashMap<>();
    private void beginMenuRead(){menuReading=true;menuSelectionLoaded=false;menuSelection=null;menuStates.clear();menuPlay.clear();menuCreation.clear();}
    private void endMenuRead(){menuReading=false;menuSelectionLoaded=false;menuSelection=null;menuStates.clear();menuPlay.clear();menuCreation.clear();}
    private JSONObject selected(){if(menuReading&&menuSelectionLoaded)return menuSelection;JSONObject value=null;try{value=instances.selected(comfort==null?"":comfort.getString("instance",""));}catch(Exception ignored){}if(menuReading){menuSelection=value;menuSelectionLoaded=true;}return value;}
    private InstanceInstallState runtimeState(JSONObject item){if(!menuReading)return gameRuntime.state(item);InstanceInstallState state=menuStates.get(item);if(state==null){state=gameRuntime.state(item);menuStates.put(item,state);}return state;}
    private void text(Canvas c,String text,float x,float y,int size,int color){paint.setStyle(Paint.Style.FILL);paint.setShader(null);paint.setColor(color);paint.setTextSize(size);paint.setTypeface(Typeface.create(size>=32?"sans-serif-medium":"sans-serif",0));c.drawText(text==null?"":text,x,y,paint);}
    private void textLimit(Canvas c,String value,float x,float y,int size,int color,float width){paint.setTextSize(size);paint.setTypeface(Typeface.create(size>=32?"sans-serif-medium":"sans-serif",0));String line=value==null?"":value;while(line.length()>3&&paint.measureText(line)>width)line=line.substring(0,line.length()-2)+"…";text(c,line,x,y,size,color);}
    private void wrap(Canvas c,String message,float x,float y,float maxWidth,int size,int color,int maxLines){paint.setTextSize(size);String[] words=(message==null?"":message).split("\\s+");String line="";int lines=0;for(String word:words){String trial=line.isEmpty()?word:line+" "+word;if(paint.measureText(trial)>maxWidth&&!line.isEmpty()){text(c,line,x,y+lines*(size+10),size,color);if(++lines>=maxLines)return;line=word;}else line=trial;}if(lines<maxLines)text(c,line,x,y+lines*(size+10),size,color);}
    private void glass(Canvas c,float x,float y,float w,float h){if(QuestLauncherVisuals.applies(page,startupVisible)){QuestLauncherVisuals.card(c,paint,x,y,w,h,page.equals("Home"));return;}paint.setShader(new LinearGradient(x,y,x+w,y+h,new int[]{Color.argb(242,27,24,39),Color.argb(236,13,12,21)},null,Shader.TileMode.CLAMP));paint.setStyle(Paint.Style.FILL);c.drawRoundRect(x,y,x+w,y+h,26,26,paint);paint.setShader(null);paint.setColor(Color.argb(125,117,99,150));paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2);c.drawRoundRect(x+1,y+1,x+w-1,y+h-1,25,25,paint);paint.setStyle(Paint.Style.FILL);}
    private void button(Canvas c,int action,String label,float x,float y,float w,float h,boolean primary){if(QuestLauncherVisuals.applies(page,startupVisible)){QuestLauncherVisuals.button(c,paint,x,y,w,h,primary);}else{paint.setShader(new LinearGradient(x,y,x+w,y+h,primary?DesignTokens.PRIMARY:Color.argb(244,37,32,51),primary?Color.rgb(100,57,180):Color.argb(244,26,23,37),Shader.TileMode.CLAMP));c.drawRoundRect(x,y,x+w,y+h,18,18,paint);paint.setShader(null);paint.setStyle(Paint.Style.STROKE);paint.setColor(primary?Color.rgb(195,145,255):Color.rgb(77,54,108));paint.setStrokeWidth(2);c.drawRoundRect(x+1,y+1,x+w-1,y+h-1,17,17,paint);paint.setStyle(Paint.Style.FILL);}int size=primary&&h>=70?34:26;paint.setTextSize(size);while(size>20&&paint.measureText(label)>w-36){paint.setTextSize(--size);}paint.setTypeface(Typeface.create(size>=32?"sans-serif-medium":"sans-serif",0));while(label.length()>3&&paint.measureText(label)>w-40)label=label.substring(0,label.length()-2)+"…";float width=paint.measureText(label);text(c,label,x+(w-width)/2,y+h/2+size*.35f,size,WHITE);for(int v:new int[]{action,Math.round(x),Math.round(y),Math.round(w),Math.round(h)})buttons.add(v);}
    private void enabledButton(Canvas c,int action,String label,float x,float y,float w,float h,boolean primary,boolean enabled){button(c,action,label,x,y,w,h,primary&&enabled);if(!enabled){for(int i=0;i<5;i++)buttons.remove(buttons.size()-1);paint.setColor(Color.argb(95,0,0,0));c.drawRoundRect(x,y,x+w,y+h,18,18,paint);}}
    private void draw(){beginMenuRead();try{drawMenuPanel();}finally{endMenuRead();}}
    private void drawMenuPanel(){if(QuestRuntimeHost.blocksHome())return;if(auth==null||closed||(!resumed&&runtimeDispatched)||(gameOwner.blocksHome()&&!page.equals("Minecraft Launch")))return;if(panelBitmap==null){panelBitmap=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);panelPixels=new int[1280*720];}Bitmap bitmap=panelBitmap;Canvas c=new Canvas(bitmap);c.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);buttons.clear();
        glass(c,40,24,1200,120);if(logo!=null)c.drawBitmap(logo,null,new Rect(50,24,166,140),paint);text(c,"SPUDZWARE",162,80,35,WHITE);text(c,"YOUR WORLD. YOUR WAY.",166,113,16,VIOLET);MicrosoftAuth.Snapshot s=auth.snapshot();updateCharacter(s);if(!page.equals("Installed Mods")){if(!page.equals("Home")){text(c,page,440,76,23,WHITE);}text(c,s.username==null?"Connect Minecraft":s.username,440,113,20,MUTED);}
        if(page.equals("Launcher Updates"))launcherUpdatesPage(c);else if(page.equals("Play Review"))playReviewPage(c);else if(page.equals("Launcher Appearance"))appearancePage(c);else if(page.equals("Experimental Review"))experimentalReviewPage(c);else if(page.equals("Minecraft Launch"))launchHistoryPage(c);else if(startupVisible)startupPage(c);else if(page.equals("Home"))home(c,s);else if(page.equals("Account"))accountLanding(c,s);else if(page.equals("Microsoft"))account(c,s);else if(page.equals("Minecraft Ready"))minecraftReady(c,s);else if(page.equals("VR Versions"))vrVersionsPage(c);else if(page.equals("Loader Picker"))loaderPicker(c);else if(page.equals("Runtime Summary"))runtimeSummary(c);else if(page.equals("Loader Versions"))loaderVersionsPage(c);else if(page.equals("Start Over Confirmation"))startOverPage(c);else if(page.equals("Install Plan"))installPlanPage(c);else if(page.equals("Install Details"))installDetailsPage(c);else if(page.equals("Installation"))installationPage(c);else if(page.equals("Loader Details")){glass(c,58,166,1164,406);text(c,"LOADER COMPATIBILITY",88,212,32,WHITE);wrap(c,loaderReason,88,265,1060,24,MUTED,9);button(c,84,"LOADER OPTIONS",88,510,1096,56,false);button(c,0,"BACK",1040,52,182,64,false);}else if(page.equals("Loader Change Required"))loaderRequired(c);else if(page.equals("Version Pending"))versionPending(c);else if(page.equals("Downloads"))downloadsPage(c);else if(page.equals("Download Details"))downloadDetailsPage(c);else if(page.equals("Pack Recovery"))recoveryPage(c);else if(page.equals("Remove Incomplete Instance"))removeIncompletePage(c);else if(page.equals("Instance Image"))profileImagePage(c);else if(page.equals("Comfort Setup"))comfortSetupPage(c);else if(page.equals("Handedness Preset"))handednessPage(c);else if(page.equals("Controller Check"))controllerCheckPage(c);else if(page.equals("VR Settings"))settingsPage(c);else if(page.equals("Minecraft Memory"))memoryPage(c);else if(page.equals("VR Compatibility")||page.equals("Ready Details"))readyDetails(c,s);else if(page.equals("Instance Name"))instanceName(c);else if(page.equals("Instances")||page.equals("New Instance"))instancesPage(c);else if(page.equals("SPUDZWARE Account"))servicePage(c);else if(page.equals("SPUDZWARE Keyboard"))serviceKeyboard(c);else if(page.equals("Search"))searchPage(c);else if(page.equals("Performance Baseline")||page.equals("Manage Mod")||page.equals("Mod Destination"))modPage(c);else if(page.equals("Mod Manager")||page.equals("Modpacks")||page.equals("Installed Mods")||page.equals("Pack Content")||page.equals("Review Downloads")||page.equals("Pack Performance")||page.equals("Remove Mod"))contentPage(c);else if(page.equals("Runtime Manager")||page.equals("Clean Cache")||page.equals("Uninstall Instance")||page.equals("Confirm Removal")||page.equals("Confirm World Deletion")||page.equals("Game Performance")||page.equals("Custom Game Distance"))runtimePage(c);else featurePage(c);
        if(busy&&!page.equals("Installation")&&!page.equals("Minecraft Launch")){glass(c,58,590,1164,76);textLimit(c,workLabel,78,638,22,MUTED,650);if(!activePackId.isEmpty()||!runtimeWorkInstance.isEmpty())button(c,315,"DOWNLOADS",748,598,218,60,false);button(c,999,"CANCEL",988,598,218,60,false);}
        if(!notice.isEmpty()&&!busy&&!page.equals("Installation")){float y=680;glass(c,58,y,1164,34);textLimit(c,notice,78,y+23,17,VIOLET,contentTechnicalDetails.isEmpty()?1118:880);if(!contentTechnicalDetails.isEmpty())button(c,317,"DETAILS",988,y+1,218,32,false);}
        
        if(notice.isEmpty()&&!busy)text(c,"AIM + TRIGGER · RELEASE TO SELECT     THUMBSTICK · NAVIGATE / SCROLL     B / MENU · BACK",65,697,16,MUTED);
        ArrayList<Integer> enabled=new ArrayList<>();for(int i=0;i<buttons.size();i+=5){int action=buttons.get(i);if(!busy||allowedWhileBusy(action))for(int j=0;j<5;j++)enabled.add(buttons.get(i+j));}int[] layout=new int[enabled.size()];for(int i=0;i<layout.length;i++)layout[i]=enabled.get(i);if(!HOST_RENDER){nativeControllerCheck("Controller Check".equals(page));nativeEnvironmentTime(QuestEnvironmentTime.preset(comfort));nativeAppearance(QuestHomeAppearance.side(comfort),QuestHomeAppearance.pose(comfort));}if(!HOST_RENDER)nativeLayout(layout,epoch,comfort.getFloat("uiScale",1),comfort.getFloat("uiDistance",2.4f),comfort.getInt("pointer",0),comfort.getBoolean("haptics",true),comfort.getInt("graphics",1),comfort.getInt("worldDistance",1));
        bitmap.getPixels(panelPixels,0,1280,0,0,1280,720);if(!HOST_RENDER)nativePanel(panelPixels);
    }
    private void startupPage(Canvas c){glass(c,58,166,1164,406);text(c,"STARTING SPUDZWARE",88,220,34,WHITE);String[] lines=startup.lines();for(int i=0;i<lines.length;i++)textLimit(c,lines[i],88,267+i*43,23,MUTED,1090);button(c,90,"CONTINUE TO LAUNCHER",88,493,672,66,true);button(c,91,"RETRY SERVICES",782,493,402,66,false);}
    private static boolean managed(JSONObject instance,String project){JSONArray mods=instance==null?null:instance.optJSONArray("mods");if(mods!=null)for(int i=0;i<mods.length();i++)if(project.equals(mods.optJSONObject(i).optString("projectId")))return true;return false;}
    private String reviewCompatibility(){JSONArray files=review==null?null:review.optJSONArray("files");if(files==null||files.length()==0)return "NO DOWNLOADS";for(int i=0;i<files.length();i++){String policy=MobileModPolicy.compatibility(files.optJSONObject(i),true);if(policy.startsWith("INCOMPATIBLE"))return policy;}return "COMPATIBILITY UNKNOWN · Exact client/game/loader match; headset gameplay unverified";}
    private static JSONObject artworkItem(JSONObject item,JSONObject instance){try{return new JSONObject(item.toString()).put("artworkInstanceId",instance.getString("id"));}catch(Exception e){return item;}}
    private void profileArt(Canvas canvas,JSONObject item,float x,float y,float size){Bitmap image=InstanceArtwork.profile(this,instances,item);ContentArtwork.draw(canvas,new RectF(x,y,x+size,y+size),image,true);if(InstanceArtwork.needsPack(instances,item)){JSONArray records=item.optJSONArray("mods");if(records!=null)for(int i=0;i<records.length();i++){JSONObject record=records.optJSONObject(i);if(record!=null&&record.optBoolean("pack")){artwork.request(artworkItem(record,item),true,value->{if(value!=null&&!closed)draw();});break;}}}}
    private void profileImagePage(Canvas c){
        JSONObject item=selected();glass(c,58,166,1164,406);text(c,"CUSTOMIZE INSTANCE",88,214,32,WHITE);
        profileArt(c,item,88,244,220);textLimit(c,item==null?"Select an instance first":item.optString("name"),340,262,28,WHITE,820);
        text(c,"Original SPUDZWARE artwork · "+(artworkPage+1)+" / "+((BuiltinArtwork.IDS.length+3)/4),340,300,21,MUTED);enabledButton(c,331,"RENAME",88,484,220,58,false,item!=null);
        String mode=InstanceArtwork.selectedMode(instances,item);
        for(int col=0;col<4&&artworkPage*4+col<BuiltinArtwork.IDS.length;col++){int index=artworkPage*4+col;
            float x=340+col*208;ContentArtwork.draw(c,new RectF(x,322,x+186,418),BuiltinArtwork.image(this,BuiltinArtwork.IDS[index]),true);
            enabledButton(c,324+col,BuiltinArtwork.LABELS[index].toUpperCase(java.util.Locale.ROOT),x,426,186,52,mode.equals("builtin:"+BuiltinArtwork.IDS[index]),item!=null);
        }
        enabledButton(c,319,"UPLOAD IMAGE",340,496,260,56,true,item!=null);
        enabledButton(c,320,"MODPACK ART",616,496,256,56,false,item!=null);
        enabledButton(c,321,"RESET TO DEFAULT",888,496,262,56,false,item!=null);
        enabledButton(c,329,"PREVIOUS",340,600,400,62,false,artworkPage>0);enabledButton(c,330,"NEXT IMAGES",764,600,400,62,false,(artworkPage+1)*4<BuiltinArtwork.IDS.length);button(c,0,"BACK",1040,52,182,64,false);
    }
    private void chooseProfileImage(){JSONObject item=selected();if(item==null){notice="Select an instance first.";return;}imageTarget=item.optString("id");Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/png","image/jpeg","image/webp"});try{startActivityForResult(intent,731);}catch(Exception e){notice="Picture picker unavailable. Choose one of the built-in artwork.";}}
    private void setProfileImage(String mode){try{JSONObject item=selected();if(item==null)return;InstanceArtwork.mode(instances,item.getString("id"),mode);notice="Instance image saved.";}catch(Exception e){notice="Image could not be saved. Your instance is unchanged.";}}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==QUEST_RUNTIME_REQUEST){runtimeActivityResult(result,data);return;}if(request==731){String id=imageTarget;imageTarget="";if(result==RESULT_OK&&data!=null&&data.getData()!=null&&!id.isEmpty()){android.net.Uri picture=data.getData();worker.execute(()->{try{InstanceArtwork.choose(this,instances,id,picture);ui.post(()->{if(!closed){notice="Instance image saved.";draw();}});}catch(Exception e){ui.post(()->{notice="Picture could not be loaded. Choose a PNG, JPEG or WEBP up to 8 MB.";draw();});}});}}}
    private void art(Canvas c,JSONObject item,boolean pack,float x,float y,float w,float h){Bitmap image=artwork.cached(item,pack);ContentArtwork.draw(c,new RectF(x,y,x+w,y+h),image,pack);if(image==null)artwork.request(item,pack,value->{if(!closed)draw();});}
    private java.io.File nativeDirectory(){String path=getApplicationInfo().nativeLibraryDir;return path==null?null:new java.io.File(path);}
    private QuestMinecraftRuntime.Check runtimeCheck(){JSONObject p=selected();String id=p==null?"":p.optString("id");QuestMinecraftRuntime.Check check=new QuestMinecraftRuntime.Check();MicrosoftAuth.Snapshot s=auth.snapshot();boolean installed=gameRuntime!=null&&p!=null&&(gameRuntime.installed(p)!=null||savedPlayCandidate(p));check.put("Account",s.ready(),s.ready()?"Connected ✓":"Connect Microsoft");check.put("Ownership",s.ready()&&s.javaOwned,s.ready()&&s.javaOwned?"Java owned ✓":"Verification required");check.put("Game files",installed,installed?"Installed; checked when you press Play":"INSTALL required");check.put("Java",installed,installed?"Managed Android Java installed":"Version-specific Java resolved on Prepare");check.put("Loader",installed,installed?p.optString("loader").toUpperCase(Locale.ROOT)+" installed":"Prepare matching loader");check.put("Renderer",installed,installed?"MobileGlues GLES installed":"Bundled MobileGlues · preparation required");check.put("OpenXR",installed,installed?"Packaged loader / Android JNI verified":"Packaged OpenXR · verify during INSTALL");check.put("Quest VR",installed,installed?(publicPlayAllowed(p)?"Confirmed Quest VR runtime installed":"Pinned Quest Vivecraft installed · headset testing pending"):"Matching VR recipe required");check.put("Mods",installed,installed?"Instance mods prepared":"Review / prepare selected mods");gameCheck=check;checkedInstance=id;return check;}
    private String overall(MicrosoftAuth.Snapshot s){if(gameRuntime!=null&&selected()!=null&&(gameRuntime.installed(selected())!=null||savedPlayCandidate(selected())))return publicPlayAllowed(selected())?"READY":"READY · EXPERIMENTAL";QuestMinecraftRuntime.Check check=runtimeCheck();ServiceConnection.State state=startup.connection.state();return QuestReadiness.overall(busy,state==ServiceConnection.State.OFFLINE,state==ServiceConnection.State.CONNECTED,s.ready(),selected()!=null,check.passed.contains("Game files"),check.passed.contains("Java"),check.passed.contains("Loader"),check.passed.contains("Renderer"),check.passed.contains("Quest VR"),check.passed.contains("Mods"));}
    private void home(Canvas c,MicrosoftAuth.Snapshot account){refreshIntegrity(false);
        JSONObject p=selected();button(c,7,account.microsoftConnected?"ACCOUNT ✓":"ACCOUNT",850,52,172,64,false);button(c,6,"SETTINGS",1050,52,172,64,false);
        text(c,"MY MINECRAFT INSTANCE",64,176,23,VIOLET);
        button(c,4,"",58,192,1164,96,false);profileArt(c,p,76,204,70);textLimit(c,p==null?"Create your first instance":p.optString("name"),164,230,31,WHITE,748);
        textLimit(c,p==null?"Choose a version and loader to get started":"Minecraft "+p.optString("minecraftVersion")+"  ·  "+p.optString("loader").toUpperCase(Locale.ROOT)+" "+p.optString("loaderVersion"),164,266,23,MUTED,748);
        text(c,"⌄",1164,252,34,VIOLET);textLimit(c,p==null?"SELECT INSTANCE":stateLabel(p),920,234,21,VIOLET,224);
        glass(c,58,308,724,232);glass(c,804,308,418,232);
        text(c,"INSTANCE CONFIGURATION",86,344,18,MUTED);
        text(c,"MINECRAFT",86,384,17,MUTED);text(c,p==null?"—":p.optString("minecraftVersion"),86,417,29,WHITE);
        text(c,"LOADER",370,384,17,MUTED);textLimit(c,p==null?"—":p.optString("loader").toUpperCase(Locale.ROOT)+" "+p.optString("loaderVersion"),370,417,27,WHITE,378);
        textLimit(c,"QUEST ARM64 · OPENXR VR · "+(availableStorage<0?"Storage measuring…":"Available "+RuntimeStorage.bytes(availableStorage)),86,451,20,VIOLET,668);
        enabledButton(c,72,"VERSION",86,473,204,52,false,p!=null&&questManifest!=null);enabledButton(c,84,"LOADER",306,473,204,52,false,p!=null);button(c,94,"SETTINGS",526,473,228,52,false);
        boolean pendingPack=p!=null&&(PackPresentation.pending(p)||NativeOperations.activeInstance(p.optString("id")));String state=p==null?"NOT INSTALLED":stateLabel(p),action=pendingPack?"OPEN INSTALLATION":p==null?"CREATE INSTANCE":gameRuntime==null?"SUPPORT PENDING":launcherAction(p);
        textLimit(c,state,832,349,24,state.equals("READY")?DesignTokens.SUCCESS:VIOLET,362);
        textLimit(c,p==null?"Make a home for your worlds":p.optString("name"),832,383,21,MUTED,362);
        boolean enabled=pendingPack||p==null||gameRuntime!=null&&runtimeActionAllowed(p)&&QuestReadiness.matches(p)&&runtimeState(p)!=InstanceInstallState.UNSUPPORTED&&runtimeState(p)!=InstanceInstallState.INSTALLING;
        enabledButton(c,pendingPack?315:p==null?20:1,!pendingPack&&account.microsoftConnected&&!account.javaOwned?"JAVA OWNERSHIP REQUIRED":p!=null&&!installableQuestProfile(p.optJSONObject("questStack"))?"REVIEW RUNTIME DETAILS":action,828,394,370,82,true,enabled&&(pendingPack||!(account.microsoftConnected&&!account.javaOwned)));
        button(c,pendingPack?315:75,pendingPack?"INSTALLATION DETAILS":p!=null&&gameRuntime!=null&&gameRuntime.resumable(p)?"INSTALLATION DETAILS":"RUNTIME DETAILS",832,486,362,52,false);
        text(c,"QUICK ACCESS",64,576,21,MUTED);String[] labels={"MODS","MODPACKS","SERVERS","INSTANCES"};int[] actions={2,3,5,4};for(int i=0;i<4;i++)button(c,actions[i],labels[i],58+i*296,593,276,66,false);
    }
    private String stateLabel(JSONObject p){if(PackPresentation.pending(p)||NativeOperations.activeInstance(p.optString("id")))return PackPresentation.label(p);if(gameRuntime==null)return "SUPPORT PENDING";InstanceInstallState state=runtimeState(p);if(state==InstanceInstallState.INSTALLED)return "READY";if(savedPlayCandidate(p))return "INSTALLED";if(state==InstanceInstallState.NOT_INSTALLED&&gameRuntime.resumable(p)){JSONObject journal=gameRuntime.progressSnapshot(p);return journal==null?"INCOMPLETE":SpudzwareMinecraftRuntime.progressLabel(journal);}return state.name().replace('_',' ');}

    private void loaderPicker(Canvas c){
        glass(c,58,166,1164,414);text(c,"CHANGE LOADER",88,210,32,WHITE);text(c,"Minecraft "+loaderVersion+"  ·  Select, review, apply",88,246,22,MUTED);
        for(int i=0;i<loaderChoices.length();i++){JSONObject row=loaderChoices.optJSONObject(i);float y=262+i*58;boolean selected=row.optString("type").equals(loaderSelection);button(c,5000+i,"",88,y,1096,52,selected);text(c,(selected?"✓  ":"")+row.optString("type").toUpperCase(Locale.ROOT),110,y+34,25,WHITE);textLimit(c,(row.optBoolean("recommended")?"RECOMMENDED  ·  ":"")+row.optString("status")+"  "+row.optString("version"),520,y+34,21,selected?WHITE:MUTED,636);}
        if(!loaderError.isEmpty())wrap(c,loaderError,88,609,1070,21,DesignTokens.WARNING,2);
        else if(!busy){button(c,5202,"LOADER VERSION",88,602,490,58,false);enabledButton(c,5200,"NEXT · REVIEW CHANGES",600,602,584,58,true,loaderCandidateProfile!=null);}
        button(c,0,"CANCEL",1040,52,182,64,false);
    }
    private void loaderVersionsPage(Canvas c){glass(c,58,166,1164,414);text(c,loaderSelection.toUpperCase(Locale.ROOT)+" VERSION",88,212,32,WHITE);text(c,"Compatible with Minecraft "+loaderVersion,88,250,23,MUTED);for(int row=0;row<4&&offset+row<loaderVersionChoices.length();row++){int at=offset+row;JSONObject item=loaderVersionChoices.optJSONObject(at);String v=item==null?loaderVersionChoices.optString(at):item.optString("version");boolean stable=item!=null&&item.optBoolean("stable");button(c,5300+at,v+(stable?"  ·  STABLE":""),88,274+row*68,1096,58,false);}text(c,"Thumbstick scrolls compatible releases",88,618,21,MUTED);button(c,0,"BACK",1040,52,182,64,false);}

    private void installPlanPage(Canvas c){
        glass(c,58,166,1164,414);text(c,"READY TO INSTALL",88,212,32,WHITE);JSONObject p=installationTarget;
        textLimit(c,p==null?"Choose an instance":p.optString("name")+"  ·  Minecraft "+p.optString("minecraftVersion")+"  ·  "+p.optString("loader").toUpperCase(Locale.ROOT)+" "+p.optString("loaderVersion"),88,250,23,WHITE,1080);
        JSONObject profile=p==null?null:p.optJSONObject("questStack");JSONObject j=profile==null?null:profile.optJSONObject("javaRuntime"),v=profile==null?null:profile.optJSONObject("questVivecraft"),r=profile==null?null:profile.optJSONObject("questRenderer");
        String[] facts={"Java "+(j==null?"pending":j.optInt("majorVersion"))+" ARM64", "Vivecraft "+(v==null?"pending":v.optString("version")),r==null?"Renderer pending":r.optString("name")+" "+r.optString("version"),"Quest ARM64 · OpenXR"};for(int i=0;i<4;i++)textLimit(c,facts[i],88+(i%2)*566,294+(i/2)*36,23,MUTED,535);
        JSONArray rows=installationPlan==null?new JSONArray():installationPlan.optJSONArray("steps");for(int row=0;row<4&&offset+row<rows.length();row++)textLimit(c,"○  "+rows.optJSONObject(offset+row).optString("name"),88,387+row*38,23,WHITE,1040);
        if(!installationError.isEmpty())wrap(c,installationError,88,552,1070,21,DesignTokens.WARNING,2);
        else if(installationPlan!=null){JSONObject space=installationPlan.optJSONObject("space");text(c,"Estimated core download: "+RuntimeStorage.bytes(space.optLong("downloadBytesUpperBound"))+" · includes pinned loader / VR estimates",88,551,22,VIOLET);}
        if(!busy)enabledButton(c,5210,installationTarget!=null&&gameRuntime.resumable(installationTarget)?"RESUME INSTALL":"INSTALL",88,606,1096,62,true,installationPlan!=null&&installationError.isEmpty());button(c,0,"CANCEL",1040,52,182,64,false);
    }
    /** Break long private-storage paths as well as words so the actual error stays readable. */
    private void wrapDiagnostic(Canvas c,String message,float x,float y,float width,int size,int color,int maxLines){
        String remaining=RuntimeLog.safe(message==null?"":message);paint.setTextSize(size);
        for(int row=0;row<maxLines&&!remaining.isEmpty();row++){
            int newline=remaining.indexOf('\n'),limit=newline<0?remaining.length():newline;
            int count=Math.min(limit,paint.breakText(remaining,0,limit,true,width,null));
            if(count==0&&limit>0)count=1;
            text(c,remaining.substring(0,count),x,y+row*(size+8),size,color);
            remaining=remaining.substring(count);if(remaining.startsWith("\n"))remaining=remaining.substring(1);
        }
    }
    private void installDetailsPage(Canvas c){glass(c,58,166,1164,414);text(c,"INSTALLATION DETAILS",88,214,32,WHITE);JSONObject p=selected(),j=p==null||gameRuntime==null?null:gameRuntime.progressSnapshot(p);textLimit(c,j==null?"No recorded installation":j.optString("component")+" · "+j.optString("status"),88,261,24,VIOLET,1090);String detail=!installationError.isEmpty()?installationError:j==null?"Review INSTALL to prepare this runtime.":j.optString("error",j.optString("stage"));wrapDiagnostic(c,detail,88,310,1080,20,MUTED,9);button(c,0,"BACK",1040,52,182,64,false);}
    private void installationPage(Canvas c){
        JSONObject p=selected(),journal=p==null?null:gameRuntime.progressSnapshot(p);glass(c,58,166,1164,414);
        boolean active=journal!=null&&journal.optBoolean("workerActive")||busy&&!runtimeWorkInstance.isEmpty();String state=journal==null?(active?workStop.isEmpty()?"PREPARING":workStop.equals("PAUSED")?"PAUSING":"CANCELLING":"SYNCING PROGRESS"):SpudzwareMinecraftRuntime.progressLabel(journal),name=p==null?"Minecraft":p.optString("name");
        textLimit(c,state+"  "+name,88,212,31,WHITE,1096);
        int completed=journal==null?0:journal.optInt("completedSteps"),total=journal==null?0:journal.optInt("totalSteps"),percent=journal==null?0:journal.optInt("overallPercent");
        text(c,journal==null?"Waiting for the worker’s component plan…":completed+" of "+total+" components verified  ·  "+percent+"%",88,250,23,VIOLET);paint.setColor(DesignTokens.RAISED);c.drawRoundRect(88,269,1184,283,7,7,paint);paint.setColor(VIOLET);c.drawRoundRect(88,269,88+1096*percent/100f,283,7,7,paint);
        textLimit(c,journal==null?"Preparing installation…":journal.optString("stage",journal.optString("component","Preparing installation…")),88,325,23,WHITE,1096);
        if(journal!=null&&journal.optJSONObject("downloads")!=null){JSONObject d=journal.optJSONObject("downloads");textLimit(c,"Downloads · "+d.optInt("filesComplete")+" / "+d.optInt("filesTotal")+" files · "+RuntimeStorage.bytes(d.optLong("received"))+" · "+RuntimeStorage.bytes(active?d.optLong("speed"):0)+"/s",88,359,19,MUTED,1096);}else if(journal!=null&&journal.optLong("total")>1)textLimit(c,journal.optString("unit").equals("bytes")?RuntimeStorage.bytes(journal.optLong("done"))+" / "+RuntimeStorage.bytes(journal.optLong("total")):journal.optLong("done")+" / "+journal.optLong("total")+" items",88,359,22,MUTED,1096);
        JSONArray rows=journal==null?new JSONArray():journal.optJSONArray("steps");for(int row=0;row<4&&offset+row<rows.length();row++){JSONObject item=rows.optJSONObject(offset+row);String status=item.optString("status");textLimit(c,(status.equals("COMPLETE")?"✓  ":status.equals("QUEUED")?"○  ":"▶  ")+item.optString("name"),88,406+row*38,23,status.equals("FAILED")?DesignTokens.WARNING:WHITE,810);text(c,status,944,406+row*38,19,MUTED);}
        String error=!installationError.isEmpty()?installationError:journal==null?"":journal.optString("error");
        if(!error.isEmpty()&&!Arrays.asList("PAUSED","CANCELLED","INTERRUPTED","PAUSING","CANCELLING").contains(state))textLimit(c,(journal==null?"Install":journal.optString("component"))+" needs attention. Open DETAILS.",88,568,21,DesignTokens.WARNING,1080);
        if(journal!=null&&journal.optString("status").equals("REPAIR REQUIRED")&&!busy)button(c,5214,"RETRY VALIDATION",676,52,328,64,false);
        if(active){boolean controllable=workStop.isEmpty()&&(journal==null||journal.optString("controlRequested").isEmpty());enabledButton(c,998,"PAUSE",88,606,534,62,false,controllable);enabledButton(c,999,"CANCEL",650,606,534,62,false,controllable);}
        else{boolean ready=p!=null&&runtimeState(p)==InstanceInstallState.INSTALLED;button(c,ready?1:77,ready?"PLAY":"RETRY / RESUME",88,606,508,62,true);button(c,5211,"START OVER",614,606,270,62,false);button(c,5212,"DETAILS",902,606,282,62,false);}button(c,0,"BACK",1040,52,182,64,false);
    }
    private void runtimeSummary(Canvas c){
        glass(c,58,166,1164,484);text(c,"INSTANCE UPDATE",88,212,30,WHITE);
        JSONObject p=loaderCandidateProfile;if(p==null){text(c,"Choose a loader first.",88,285,25,MUTED);button(c,0,"BACK",1040,52,182,64,false);return;}
        JSONObject j=p.optJSONObject("javaRuntime"),v=p.optJSONObject("questVivecraft"),r=p.optJSONObject("questRenderer"),b=p.optJSONObject("compatibilityRuntime");
        String[] left={"MINECRAFT", "LOADER", "LOADER VERSION", "JAVA", "PINNED MOBILE VIVECRAFT"};
        String[] values={p.optString("minecraftVersion"),p.optString("loaderType").toUpperCase(Locale.ROOT),p.optString("loaderVersion","").isEmpty()?"Not required":p.optString("loaderVersion"),"Android ARM64 · Java "+(j==null?"?":j.optInt("majorVersion")),v==null?"Pending":v.optString("version")};
        for(int i=0;i<left.length;i++){float y=260+i*51;text(c,left[i],88,y,17,MUTED);textLimit(c,values[i],88,y+25,23,WHITE,510);}
        String[] right={"RENDERER", "ARCHITECTURE / VR API", "RUNTIME STATUS", "STORAGE", "INTERNAL BOOTSTRAP"};
        String[] other={r==null?"Pending":r.optString("name")+" "+r.optString("version"),"ARM64-v8a · OpenXR",p.optString("status"),p.optJSONObject("storageEstimate")==null?"Calculated before download":"Up to "+RuntimeStorage.bytes(p.optJSONObject("storageEstimate").optLong("requiredBytesUpperBound")),b!=null&&b.optString("type").equals("INTERNAL_FABRIC_BOOTSTRAP")?"Fabric "+b.optString("loaderVersion")+" for Vanilla VR":"Selected loader"};
        for(int i=0;i<right.length;i++){float y=260+i*51;text(c,right[i],650,y,17,MUTED);textLimit(c,other[i],650,y+25,23,WHITE,510);}
        JSONObject discovery=selectedDiscovery(p.optString("minecraftVersion"),p.optString("loaderType"));JSONObject upstream=discovery==null?null:discovery.optJSONObject("upstreamRelease");
        textLimit(c,"Official release: "+(upstream==null?"metadata not loaded":upstream.optString("version"))+" · Mobile pin above uses the reviewed Android/OpenXR adapter.",88,548,18,MUTED,1090);
        textLimit(c,(QuestVRCompatibilityResolver.verified(p)||QuestReleasePolicy.acceptedRecipe(this,p))?"Recorded headset acceptance; installed files still require validation":"EXPERIMENTAL · physical Quest gameplay has not been verified",88,573,18,VIOLET,1090);
        enabledButton(c,5201,"APPLY CHANGES",88,582,1096,58,true,QuestVRCompatibilityResolver.selectable(p));
        button(c,0,"BACK",1040,52,182,64,false);
    }

    private void loaderRequired(Canvas c){glass(c,58,166,1164,406);text(c,"LOADER CHANGE REQUIRED",88,212,32,WHITE);JSONObject old=selected();text(c,"Current loader: "+(old==null?"None":old.optString("loader")),88,275,26,WHITE);text(c,"Minecraft "+loaderVersion+" needs another Quest VR loader.",88,321,25,MUTED);JSONObject recommended=questManifest.profile(loaderVersion);text(c,"Recommended: "+(recommended==null?"None":recommended.optString("loaderType")),88,369,27,VIOLET);wrap(c,"This loader is not available for Minecraft "+loaderVersion+". Choose another loader; nothing changes until APPLY.",88,413,1060,22,MUTED,2);enabledButton(c,85,"USE "+(recommended==null?"RECOMMENDED":recommended.optString("loaderType").toUpperCase(Locale.ROOT)),88,490,534,64,true,QuestVRCompatibilityResolver.selectable(recommended));button(c,84,"CHOOSE LOADER",648,490,536,64,false);button(c,0,"BACK",1040,52,182,64,false);}
    private String pendingAlternativeText(){
        JSONObject latest=displayLatestProfile();
        return latest==null?"No verified playable Quest combination is available.":
            "Verified alternative: Minecraft "+latest.optString("minecraftVersion")+
            (pendingVersion.equals(latest.optString("minecraftVersion"))?" · review exact loader":" · DIFFERENT VERSION · explicit switch only");
    }
    private void versionPending(Canvas c){
        glass(c,58,166,1164,406);text(c,"QUEST VR COMPATIBILITY",88,212,32,WHITE);text(c,"Minecraft "+pendingVersion,88,274,30,WHITE);
        String type=loaderVersion.equals(pendingVersion)&&!loaderSelection.isEmpty()?loaderSelection:discoveryLoader();
        JSONObject profile=questManifest==null?null:questManifest.profile(pendingVersion,type);
        String reason=selectionBlockReason(pendingVersion,type,profile);
        if(reason.isEmpty())reason="This exact recipe is available. Review its loader before continuing; your current instance is preserved.";
        wrap(c,reason,88,314,1060,22,MUTED,4);
        textLimit(c,pendingAlternativeText(),88,447,22,VIOLET,1096);
        JSONObject latest=displayLatestProfile();
        enabledButton(c,87,latest==null?"NO VERIFIED ALTERNATIVE":"SWITCH TO "+latest.optString("minecraftVersion"),88,490,534,64,true,latest!=null);
        button(c,84,"LOADER DETAILS",648,490,536,64,false);button(c,74,"REFRESH",812,52,192,64,false);button(c,0,"BACK",1040,52,182,64,false);
    }

    private void readyDetails(Canvas c,MicrosoftAuth.Snapshot s){if(!BuildConfig.QUEST_RELEASE_UI&&BuildConfig.DEBUG&&settings.developerMode()){button(c,5710,"REVIEW TEST PREREQUISITES",88,610,534,52,false);enabledButton(c,5712,"TEST UNVERIFIED VR",648,610,536,52,true,selected()!=null&&allowedQuestProfile(selected().optJSONObject("questStack"))&&installableQuestProfile(selected().optJSONObject("questStack")));}glass(c,58,166,1164,406);text(c,"PLAY REQUIREMENTS",88,212,32,WHITE);JSONObject p=selected();QuestMinecraftRuntime.Check check=runtimeCheck();ArrayList<String> lines=new ArrayList<>();lines.add("SPUDZWARE services · "+startup.connection.label());lines.add("MICROSOFT · "+(s.microsoftConnected?"Connected ✓":AccountPresentation.title(s)));lines.add("MINECRAFT JAVA · "+(s.javaOwned?"Owned ✓":s.problem.equals("not_owned")?"NOT OWNED":"Ownership/profile verification required"));lines.add("INSTANCE · "+QuestReadiness.selection(p));for(java.util.Map.Entry<String,String> e:check.stages.entrySet())if(!e.getKey().equals("Account")&&!e.getKey().equals("Ownership"))lines.add(e.getKey().toUpperCase(Locale.ROOT)+" · "+e.getValue());if(p!=null){JSONObject stack=p.optJSONObject("questStack");lines.add("VERSION MODE · "+p.optString("versionMode","MANUAL"));lines.add("LOADER MODE · "+p.optString("loaderMode","MANUAL")+" · "+p.optString("loader"));if(stack!=null){lines.add("VIVECRAFT · Quest OpenXR "+stack.optJSONObject("questVivecraft").optString("version"));lines.add("GAME CONTROLLERS · Quest Vivecraft OpenXR bindings · headset acceptance pending");}}for(int row=0;row<5&&offset+row<lines.size();row++)textLimit(c,lines.get(offset+row),88,259+row*42,23,MUTED,1060);enabledButton(c,76,p==null||gameRuntime==null?"INSTALL":launcherAction(p),88,492,352,66,true,p!=null&&gameRuntime!=null&&runtimeActionAllowed(p)&&runtimeState(p)!=InstanceInstallState.UNSUPPORTED);button(c,94,"RUNTIME MANAGER",458,492,352,66,false);button(c,93,"RUNTIME LOGS",828,492,356,66,false);button(c,0,"BACK",1040,52,182,64,false);text(c,BuildConfig.QUEST_RELEASE_UI?"Use PLAY for the supported runtime. Other combinations require compatibility review.":"Quest runtime unverified? Enable Developer Mode in VR Settings, then REVIEW TEST PREREQUISITES.",88,589,17,MUTED);}
    private void accountLanding(Canvas c,MicrosoftAuth.Snapshot s){glass(c,58,166,1164,192);text(c,"SPUDZWARE ACCOUNT",88,210,30,WHITE);textLimit(c,(serviceName.equals("Not connected")?"Not linked":serviceName)+" · "+startup.connection.label(),88,252,23,MUTED,1070);button(c,serviceConnected?33:30,serviceConnected?"UNLINK / SIGN OUT":"LINK YOUR SPUDZWARE ACCOUNT",88,275,1096,64,true);
        glass(c,58,378,1164,198);text(c,"MICROSOFT / MINECRAFT",88,420,30,WHITE);text(c,s.username==null?AccountPresentation.title(s):s.username,88,456,26,WHITE);text(c,s.ready()?"Microsoft ✓ · Java owned ✓":s.microsoftConnected&&!s.javaOwned?"Microsoft ✓ · Java NOT OWNED":"Verification incomplete",638,454,22,s.ready()?DesignTokens.SUCCESS:MUTED);if(s.uuid!=null)text(c,AccountPresentation.uuid(s.uuid),88,486,20,MUTED);button(c,9,s.microsoftConnected?"MANAGE MICROSOFT ACCOUNT":s.userCode==null?"CONNECT MICROSOFT":"CONTINUE MICROSOFT SIGN-IN",88,501,1096,64,true);button(c,0,"BACK",1040,52,182,64,false);}
    private void accountAvatar(Canvas canvas,MicrosoftAuth.Snapshot state){
        RectF bounds=new RectF(1080,244,1176,340);
        Bitmap face=state.skinUrl.isEmpty()?null:artwork.cachedAvatar(state.skinUrl);
        Paint avatarPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        if(face!=null){canvas.drawBitmap(face,null,bounds,avatarPaint);return;}
        ContentArtwork.fallbackHead(canvas,bounds);
        if(!state.skinUrl.isEmpty())artwork.requestAvatar(state.skinUrl,bitmap->{if(bitmap!=null&&!closed)draw();});
    }
    private void account(Canvas c,MicrosoftAuth.Snapshot s){glass(c,58,166,1164,406);text(c,"MICROSOFT · CONNECT MINECRAFT",88,213,32,WHITE);accountAvatar(c,s);if(s.ready()){text(c,s.username,88,278,40,WHITE);text(c,AccountPresentation.uuid(s.uuid),88,321,24,MUTED);text(c,"Microsoft connected ✓",88,371,27,DesignTokens.SUCCESS);text(c,"Minecraft Services connected ✓ · Java owned ✓",88,417,27,DesignTokens.SUCCESS);button(c,332,"RECONNECT MICROSOFT",88,478,534,80,true);button(c,11,"SIGN OUT OF MICROSOFT",648,478,536,80,false);}else if(s.microsoftConnected&&s.status.equals("connected")){text(c,"MICROSOFT CONNECTED",88,274,32,WHITE);text(c,"MINECRAFT JAVA · NOT OWNED",88,319,25,MUTED);wrap(c,"Minecraft: Java Edition ownership is required to play. You can stay signed in and browse content.",88,365,1050,23,MUTED,3);button(c,322,"CHECK OWNERSHIP AGAIN",88,450,1096,60,true);button(c,323,"GET / LEARN ABOUT MINECRAFT",88,520,760,52,false);button(c,11,"SIGN OUT",864,520,320,52,false);}else if(s.userCode!=null){text(c,"1. OPEN THIS PAGE ON YOUR PHONE:",88,257,23,MUTED);wrap(c,s.verificationUri,88,300,1060,30,VIOLET,2);text(c,"2. ENTER THIS CODE:",88,362,23,MUTED);text(c,s.userCode,88,450,76,WHITE);long sec=Math.max(0,(s.expiresAt-System.currentTimeMillis())/1000);text(c,String.format(Locale.ROOT,"Waiting for sign-in · Expires %02d:%02d",sec/60,sec%60),88,494,24,MUTED);button(c,12,"COPY CODE",88,513,340,56,false);button(c,328,"OPEN SIGN-IN",444,513,390,56,true);button(c,10,"CANCEL",850,513,334,56,false);}else{text(c,AccountPresentation.title(s),88,276,32,WHITE);wrap(c,AccountPresentation.detail(s),88,324,1060,27,MUTED,4);if(s.status.equals("requesting")||s.status.equals("authorizing"))button(c,10,"CANCEL",88,478,1096,80,false);else button(c,9,s.status.equals("error")?"GENERATE NEW CODE":"CONNECT MICROSOFT",88,478,1096,80,true);}button(c,0,"BACK",1040,52,182,64,false);}
    private void minecraftReady(Canvas c,MicrosoftAuth.Snapshot s){glass(c,58,166,1164,406);text(c,s.ready()?"MINECRAFT JAVA VERIFIED":"MINECRAFT VERIFICATION",88,218,34,WHITE);if(s.ready()){text(c,"✓ Microsoft connected",88,279,29,DesignTokens.SUCCESS);text(c,"✓ Minecraft Java owned",88,325,29,DesignTokens.SUCCESS);text(c,s.username,88,389,45,WHITE);text(c,AccountPresentation.uuid(s.uuid),88,429,23,MUTED);button(c,13,"CONTINUE",88,474,1096,76,true);}else{wrap(c,AccountPresentation.detail(s),88,298,1060,28,MUTED,4);button(c,9,"CONNECT MICROSOFT",88,474,1096,76,true);}}
    private JSONObject downloadDetails;
    private JSONArray downloadJobs(){JSONArray jobs=NativeOperations.list(getFilesDir());try{JSONArray all=instances.read();for(int n=0;n<all.length()&&jobs.length()<30;n++){JSONObject instance=all.getJSONObject(n),journal=gameRuntime==null?null:gameRuntime.progressSnapshot(instance);if(journal==null)continue;boolean covered=false;for(int j=0;j<jobs.length();j++){JSONObject op=jobs.getJSONObject(j);if(op.optString("kind").equals("modpack")&&op.optString("instanceId").equals(instance.optString("id"))&&(op.optBoolean("workerActive")||op.optLong("ended")>=journal.optLong("started")))covered=true;}if(covered)continue;jobs.put(new JSONObject(journal.toString()).put("runtime",true).put("workerActive",!SpudzwareMinecraftRuntime.activePhase(instance.getString("id")).isEmpty()).put("instanceId",instance.getString("id")).put("name",instance.optString("name")).put("stage",journal.optString("stage",journal.optString("component","Preparing installation…"))));}}catch(Exception ignored){}return jobs;}
    private void downloadsPage(Canvas c){glass(c,58,166,1164,414);text(c,"DOWNLOADS",88,212,32,WHITE);JSONArray jobs=downloadJobs();if(jobs.length()==0)text(c,"No installations yet.",88,278,24,MUTED);
        for(int row=0;row<2&&offset+row<jobs.length();row++){JSONObject job=jobs.optJSONObject(offset+row);float y=252+row*150;String phase=SpudzwareMinecraftRuntime.progressLabel(job);
            textLimit(c,job.optString("name")+" · "+phase,88,y,24,WHITE,1050);textLimit(c,job.optString("controlRequested",job.optBoolean("workerActive")?job.optString("stage","Installing content…"):phase.equals("NEEDS ATTENTION")?"Review staged mods to continue.":phase.equals("FAILED")?PackPresentation.issue(job.optString("error")):"Open this installation to continue."),88,y+34,20,MUTED,1050);
            JSONObject d=job.optJSONObject("downloads");textLimit(c,TransferPresentation.summary(job,System.currentTimeMillis()),88,y+63,18,MUTED,1050);
            button(c,61000+row,"DETAILS",88,y+77,242,55,false);
            if(job.optBoolean("workerActive")){enabledButton(c,61300+row,"PAUSE",346,y+77,400,55,false,job.optString("controlRequested").isEmpty());enabledButton(c,61100+row,"CANCEL",762,y+77,422,55,false,job.optString("controlRequested").isEmpty());}
            else if(phase.equals("NEEDS ATTENTION")&&!job.optBoolean("runtime")){button(c,61500+row,"RESOLVE",346,y+77,260,55,true);button(c,61400+row,"REVIEW",622,y+77,260,55,false);button(c,61100+row,"CANCEL",898,y+77,286,55,false);}
            else if(Arrays.asList("READY","CONTENT READY").contains(phase))button(c,61200+row,"OPEN INSTANCE",346,y+77,838,55,true);
            else{button(c,61200+row,phase.equals("FAILED")?"RETRY":"RESUME",346,y+77,260,55,true);button(c,61400+row,"REVIEW",622,y+77,260,55,false);button(c,61100+row,"CANCEL",898,y+77,286,55,false);}
        }button(c,0,"BACK",1040,52,182,64,false);
    }
    private String[] technicalLines(JSONObject value){try{return RuntimeLog.safe(value==null?"No operation selected":value.toString(2)).split("\n");}catch(Exception e){return new String[]{"Technical details unavailable"};}}
    private void downloadDetailsPage(Canvas c){glass(c,58,166,1164,414);text(c,"TECHNICAL DETAILS",88,212,30,WHITE);String[] rows=technicalLines(downloadDetails);for(int row=0;row<9&&offset+row<rows.length;row++)textLimit(c,rows[offset+row],88,260+row*32,18,MUTED,1090);button(c,0,"BACK",1040,52,182,64,false);}
    private void downloadAction(int action){try{int base=(action/100)*100;JSONObject job=downloadJobs().getJSONObject(offset+action-base);
        if(base==61000){downloadDetails=job;go("Download Details");return;}
        if(base==61100||base==61300){if(job.optBoolean("runtime"))SpudzwareMinecraftRuntime.controlInstallation(job.getString("instanceId"),base==61300);else NativeOperations.control(getFilesDir(),job.getString("id"),base==61300?"pause":"cancel");notice=job.optBoolean("workerActive")?"Stopping at a safe point…":"Installation cancelled. Verified cache preserved.";return;}
        recoveryJob=job;recoveryProposal=null;
        if(base==61400||base==61500){if(job.optBoolean("runtime")){instances.select(job.getString("instanceId"));go("Home");return;}try{JSONObject state=PackStaging.review(instances,job.getString("instanceId"));recoveryProposal=state.optJSONObject("proposal");}catch(Exception ignored){}go("Pack Recovery");if(base==61500)resolveRecovery();return;}
        resumeRecovery();
    }catch(Exception e){notice=PackPresentation.issue(e.getMessage());}}
    private void resumeRecovery()throws Exception {if(recoveryJob==null)return;String id=recoveryJob.optString("instanceId");if(!id.isEmpty())instances.select(id);if(recoveryJob.optBoolean("runtime")||Arrays.asList("READY","CONTENT READY").contains(recoveryJob.optString("status"))){go("Home");return;}review=NativeOperations.plan(getFilesDir(),recoveryJob.getString("id"));go("Review Downloads");}
    private void resolveRecovery(){if(recoveryJob==null||busy)return;workLabel="Checking staged mod requirements…";String id=recoveryJob.optString("instanceId");work(()->recoveryProposal=PackStaging.resolve(instances,id),()->{notice="Review the proposal. Files have not been changed.";});}
    private void recoveryAction(int action)throws Exception {if(recoveryJob==null)return;String id=recoveryJob.optString("instanceId");
        if(action==62000){resolveRecovery();return;}
        if(action==62001){JSONObject proposal=recoveryProposal;if(proposal==null||!proposal.optBoolean("recommended"))return;workLabel="Applying staged resolution and rechecking mods…";work(()->{PackStaging.apply(instances,id,proposal.getString("id"));NativeOperations.reviewed(getFilesDir(),id);},()->{recoveryProposal=null;go("Downloads");notice="Staged resolution applied. Resume when ready.";});return;}
        if(action==62002){NativeOperations.control(getFilesDir(),recoveryJob.getString("id"),"cancel");go("Downloads");notice="Installation cancelled. Worlds and shared cache preserved.";return;}
        if(action==62003){go("Remove Incomplete Instance");return;}
        if(action==62004){NativeOperations.control(getFilesDir(),recoveryJob.getString("id"),"remove");recoveryJob=null;go("Downloads");notice="Incomplete entry removed. Worlds and working files preserved.";return;}
        if(action==62005){resumeRecovery();return;}
        if(action==62006){downloadDetails=recoveryProposal!=null?recoveryProposal:recoveryJob;go("Download Details");}
    }
    private void recoveryPage(Canvas c){glass(c,58,166,1164,414);text(c,recoveryProposal==null?"MODPACK INSTALLATION":recoveryProposal.optBoolean("recommended")?"RESOLUTION READY":"MANUAL REVIEW REQUIRED",88,210,30,WHITE);
        if(recoveryJob==null){text(c,"Select an installation from Downloads.",88,270,24,MUTED);return;}
        textLimit(c,recoveryJob.optString("name")+" · Minecraft "+recoveryJob.optString("minecraftVersion")+" · "+recoveryJob.optString("loader"),88,246,22,VIOLET,1088);
        if(recoveryProposal!=null){JSONArray removals=recoveryProposal.optJSONArray("removals");for(int row=0;removals!=null&&row<3&&offset+row<removals.length();row++){JSONObject item=removals.optJSONObject(offset+row);String modId=item.optString("modId");textLimit(c,"Skip: "+(modId.isEmpty()?item.optString("filename"):modId),88,291+row*60,24,WHITE,1088);textLimit(c,PackPresentation.issue(item.optString("reason")),88,317+row*60,19,MUTED,1088);}textLimit(c,recoveryProposal.optString("summary"),88,477,20,MUTED,1088);enabledButton(c,62001,"APPLY RESOLUTION",88,516,520,56,true,recoveryProposal.optBoolean("recommended"));button(c,62006,"VIEW TECHNICAL DETAILS",630,516,554,56,false);}
        else{wrap(c,PackPresentation.issue(recoveryJob.optString("error")),88,294,1060,24,MUTED,3);wrap(c,"Resolve checks the complete staged mod set without changing files. Apply requires your review and revalidates before continuing.",88,396,1060,22,MUTED,3);button(c,62000,"RESOLVE",88,516,520,56,true);button(c,62006,"VIEW TECHNICAL DETAILS",630,516,554,56,false);}
        button(c,62005,"RESUME / RETRY",88,598,342,58,false);button(c,62002,"CANCEL INSTALL",450,598,342,58,false);button(c,62003,PackPresentation.title("remove",recoveryJob),812,598,372,58,false);button(c,0,"BACK",1040,52,182,64,false);
    }
    private void removeIncompletePage(Canvas c){glass(c,58,166,1164,414);text(c,recoveryJob!=null&&recoveryJob.optString("kind").equals("modpack")?"REMOVE INCOMPLETE INSTANCE?":"REMOVE DOWNLOAD ENTRY?",88,216,30,WHITE);wrap(c,"Only the incomplete record and its owned import staging are removed. Worlds, existing working game files and shared verified downloads stay on disk.",88,289,1060,26,MUTED,5);button(c,62004,"REMOVE",88,598,534,64,true);button(c,0,"BACK",650,598,534,64,false);}
    private void changeMemory(int action){
        if(!settings.developerMode()||!page.equals("Minecraft Memory"))return;
        JSONObject p=selected();if(p==null){notice="Select an instance first.";return;}
        if(busy||gameLaunching||gameOwner.blocksHome()){notice="Exit Minecraft and finish preparation before changing memory.";return;}
        final String id=p.optString("id");try{int current=QuestMemoryLimit.megabytes(p);int next=action==5803?2048:Math.max(512,Math.min(4096,((current+128)/256)*256+(action==5801?-256:256)));
        work(()->QuestMemoryLimit.save(instances,id,next,settings.developerMode()),()->{gameCheck=null;notice="Minecraft memory saved for this instance: "+next+" MB. Used on the next launch.";});}catch(Exception error){notice=RuntimeLog.safe(error.getMessage());}
    }
    private void memoryPage(Canvas c){
        glass(c,58,166,1164,406);text(c,"DEVELOPER OPTIONS · MINECRAFT MEMORY",88,212,28,WHITE);
        JSONObject p=selected();boolean allowed=settings.developerMode()&&p!=null&&!busy&&!gameLaunching&&!gameOwner.blocksHome();int mb=2048;
        try{if(p!=null)mb=QuestMemoryLimit.megabytes(p);}catch(Exception ignored){allowed=false;}
        textLimit(c,p==null?"Select an instance first.":p.optString("name"),88,268,27,WHITE,1060);
        text(c,"Minecraft Java heap limit: "+mb+" MB",88,316,28,WHITE);
        wrap(c,"Default for new Quest instances: 2 GB (2048 MB). This limits Java heap; Android and VR graphics use additional memory. Saved per instance and applied next launch.",88,360,1040,22,MUTED,3);
        enabledButton(c,5801,"− 256 MB",88,472,330,64,false,allowed&&mb>512);
        enabledButton(c,5802,"+ 256 MB",436,472,330,64,false,allowed&&mb<4096);
        enabledButton(c,5803,"RESET TO 2 GB",784,472,400,64,true,allowed);
        if(!settings.developerMode())text(c,"Enable Developer Mode in VR Settings to change this limit.",88,590,22,MUTED);
        button(c,0,"BACK",1040,52,182,64,false);
    }
    private void updateCharacter(MicrosoftAuth.Snapshot state){
        if(QuestRuntimeHost.blocksHome()||artwork==null||gameLaunching||gameOwner.blocksHome())return;
        String address=ContentArtwork.skinUrl(state.skinUrl),key=(state.username==null?"":state.username)+"|"+address;
        if(!key.equals(characterKey)){characterKey=key;characterLoaded=false;characterPending=false;characterRetryAt=0;Bitmap fallback=QuestPlayerSkin.fallback();if(!HOST_RENDER)nativeAvatar(QuestPlayerSkin.pixels(fallback),false);fallback.recycle();}
        if(address.isEmpty()||characterLoaded||characterPending||System.currentTimeMillis()<characterRetryAt)return;
        characterPending=true;artwork.request(address,skin->{
            if(closed||!key.equals(characterKey))return;characterPending=false;characterRetryAt=System.currentTimeMillis()+30000;
            if(QuestRuntimeHost.blocksHome()||gameLaunching||gameOwner.blocksHome())return;
            Bitmap normalized=QuestPlayerSkin.normalize(skin);if(normalized!=null){characterLoaded=true;if(!HOST_RENDER)nativeAvatar(QuestPlayerSkin.pixels(normalized),skin.getHeight()==skin.getWidth()&&QuestPlayerSkin.slim(normalized));normalized.recycle();}
        });
    }
    private int settingsItemCount() { return settings.developerMode()?24:23; }

    private void comfortSetupPage(Canvas canvas) {
        glass(canvas,58,166,1164,424);
        text(canvas,"VR COMFORT SETUP",88,216,32,WHITE);
        text(canvas,"Preview movement settings before applying them to this instance.",88,256,21,MUTED);
        button(canvas,5836,previewSeated?"MODE · SEATED":"MODE · STANDING",88,280,438,55,false);
        button(canvas,5837,previewSnap==0?"TURN · SMOOTH":"SNAP TURN · "+previewSnap+"°",88,348,438,55,false);
        button(canvas,5838,previewVignette?"VIGNETTE · ON":"VIGNETTE · OFF",88,416,438,55,false);
        button(canvas,5839,"PREVIEW TURN",88,484,438,55,false);
        drawComfortPreview(canvas);
        enabledButton(canvas,5840,"APPLY TO INSTANCE",88,610,438,55,true,selected()!=null);
        button(canvas,0,"BACK",1040,52,182,64,false);
    }

    private void drawComfortPreview(Canvas canvas) {
        Paint preview=new Paint(Paint.ANTI_ALIAS_FLAG);
        canvas.save();
        canvas.clipRect(562,280,1184,539);
        canvas.drawColor(0xff2f3156);
        float horizon=previewSeated?364:404;
        preview.setColor(0xff29243d);
        canvas.drawRect(562,horizon,1184,539,preview);
        for (int i=0;i<8;i++) {
            float x=562+i*98-(previewAngle*3%98);
            preview.setColor(i%2==0?0xff9375d1:0xff59467d);
            canvas.drawRect(x,horizon-34-(i%3)*21,x+48,horizon+3,preview);
        }
        if(previewVignette){
            preview.setShader(new RadialGradient(873,410,340,new int[]{0x00110c18,0xdd110c18},
                new float[]{.36f,1f},Shader.TileMode.CLAMP));
            canvas.drawRect(562,280,1184,539,preview);
        }
        canvas.restore();
        text(canvas,"Preview heading "+previewAngle+"°",586,523,19,WHITE);
    }

    private void saveComfort() throws Exception {
        JSONObject instance=selected();
        if(instance==null)throw new java.io.IOException("Select an instance for comfort settings.");
        boolean seated=previewSeated,vignette=previewVignette;
        int snap=previewSnap;
        workLabel="Saving comfort settings…";
        work(()->QuestHotbarLayout.comfort(instances,instance,seated,snap,vignette),()->{
            notice="Comfort settings saved for the next Play.";
            draw();
        });
    }

    private void handednessPage(Canvas canvas) {
        glass(canvas,58,166,1164,404);
        text(canvas,"HANDEDNESS PRESET",88,218,32,WHITE);
        text(canvas,"Choose your dominant hand, menu pointer, and wrist hotbar together.",88,274,22,MUTED);
        text(canvas,"Fine-tune the pointer in VR Settings and hand bindings in Minecraft.",88,316,21,MUTED);
        JSONObject instance=selected();
        if(instance!=null)textLimit(canvas,instance.optString("name"),88,364,22,VIOLET,1096);
        enabledButton(canvas,5833,"LEFT-HANDED",88,452,530,64,true,instance!=null);
        enabledButton(canvas,5834,"RIGHT-HANDED",654,452,530,64,false,instance!=null);
        button(canvas,0,"BACK",1040,52,182,64,false);
    }

    private void applyHandednessPreset(boolean left) throws Exception {
        JSONObject instance=selected();
        if(instance==null)throw new java.io.IOException("Select an instance to set its dominant hand.");
        workLabel="Saving handedness…";
        work(()->QuestHotbarLayout.handedPreset(instances,instance,left),()->{
            comfort.edit().putInt("pointer",left?1:2).apply();
            notice=(left?"Left-handed":"Right-handed")+" preset saved.";
            draw();
        });
    }

    private void controllerCheckPage(Canvas canvas) {
        glass(canvas,58,166,1164,420);
        text(canvas,"CONTROLLER CHECK",88,211,32,WHITE);
        boolean focused=(controllerCheckState&(1<<18))!=0;
        text(canvas,focused?"Test the inputs used by the launcher.":"Waiting for headset focus…",88,254,22,MUTED);
        for(int hand=0;hand<2;hand++){
            int x=hand==0?88:660;
            int bits=(controllerCheckState>>(hand*9))&511;
            text(canvas,hand==0?"LEFT CONTROLLER":"RIGHT CONTROLLER",x,305,25,VIOLET);
            text(canvas,!focused?"Waiting":(bits&1)==0?"Not tracked":"Tracking",x,344,20,MUTED);
            String[] labels={"Trigger","Thumbstick","Confirm","Back"};
            for(int input=0;input<labels.length;input++){
                int bound=1<<(2*input+1),pressed=bound<<1;
                String value=(bits&pressed)!=0?"Active":(bits&bound)!=0?"Ready":"Unavailable";
                text(canvas,labels[input]+" · "+value,x,387+42*input,23,(bits&pressed)!=0?VIOLET:WHITE);
            }
        }
        button(canvas,0,"BACK",1040,52,182,64,false);
    }
    private void settingsPage(Canvas c){glass(c,58,166,1164,406);text(c,"VR SETTINGS",88,210,32,WHITE);button(c,5900,"APPEARANCE",444,52,214,64,false);button(c,5831,"CONTROLLER CHECK",676,52,328,64,false);String[] names={"UI scale: "+Math.round(comfort.getFloat("uiScale",1)*100)+"%","UI distance: "+comfort.getFloat("uiDistance",2.4f)+" m","Controller pointers: "+new String[]{"Both","Left","Right"}[comfort.getInt("pointer",0)],"Haptics: "+(comfort.getBoolean("haptics",true)?"On":"Off"),"Turn mode: "+instanceText("turn","Snap"),"Snap angle: "+instanceInt("snap",30)+"°","Movement comfort vignette: "+(instanceBool("vignette",true)?"On":"Off"),"Performance: "+instanceText("performance","Automatic"),"Home graphics: "+new String[]{"LOW","BALANCED","HIGH"}[comfort.getInt("graphics",1)],"Music: "+(comfort.getBoolean("music",true)?"On":"Off"),"Music volume: "+comfort.getInt("musicVolume",25)+"%","UI sound volume: "+comfort.getInt("uiSoundVolume",20)+"%","Launcher world draw distance: "+new String[]{"LOW 192 m","MEDIUM 320 m","HIGH 512 m","EXTENDED 768 m"}[comfort.getInt("worldDistance",1)],"Official snapshots: "+(settings.snapshotsEnabled()?"On":"Off"),"Developer Mode: "+(settings.developerMode()?"On":"Off"),"Downloads","Launcher updates: "+settings.updateChannel(),"Held items: "+QuestItemGrip.label(selected()),"Show on Discord: "+(QuestDiscordPresence.enabled(this)?"On":"Off"),"Hotbar position: "+QuestHotbarLayout.label(selected()),"Runtime manager","Handedness preset","VR comfort setup"};int total=settingsItemCount();offset=Math.min(offset,total-4);for(int row=0;row<4&&offset+row<total;row++){int index=offset+row;button(c,index==23?5800:index==22?5835:index==21?5832:index==20?94:index==19?5822:index==18?5821:index==17?5820:300+index,index==23?"Developer options: Minecraft memory":names[index],88,238+row*76,1096,64,false);}text(c,"Thumbstick scrolls · "+(offset+1)+"–"+Math.min(total,offset+4)+" of "+total,88,556,18,MUTED);text(c,audio==null?"Ambient audio unavailable":audio.status(),72,631,20,MUTED);button(c,0,"BACK",1040,52,182,64,false);}
    private void vrVersionsPage(Canvas c){glass(c,58,166,1164,406);text(c,"SELECT MINECRAFT VERSION",88,210,32,WHITE);JSONObject latest=displayLatestProfile(),experimental=!BuildConfig.QUEST_RELEASE_UI&&latest==null?questManifest.newestExperimental(versions):null;boolean developer=!BuildConfig.QUEST_RELEASE_UI&&latest==null&&experimental!=null&&BuildConfig.DEBUG&&settings.developerMode();button(c,73,"LATEST VR COMPATIBLE · AUTO",88,234,developer?534:1096,66,true);if(developer)button(c,86,"EXPERIMENTAL · MANUAL",648,234,536,66,false);textLimit(c,latest==null?"Automatic: no verified Quest combination yet · Browse versions and support details below":"Automatic: "+latest.optString("minecraftVersion")+" · VERIFIED",88,333,20,MUTED,1060);if(vrChoices.length()==0)wrap(c,"No versions match "+versionFilter+". Choose ALL or REFRESH. If offline, saved official versions are used; unavailable Quest reviews do not hide Minecraft releases.",88,389,1060,24,MUTED,4);for(int row=0;row<3&&offset+row<vrChoices.length();row++){JSONObject item=vrChoices.optJSONObject(offset+row);float y=354+row*65;button(c,QuestVersionBrowser.ACTION_BASE+offset+row,"",88,y,1096,58,false);textLimit(c,"Minecraft "+item.optString("minecraftVersion")+(item.optBoolean("officialAvailable")?" · OFFICIAL":" · SAVED RECIPE"),110,y+35,23,WHITE,382);textLimit(c,item.optString("upstreamLabel"),508,y+22,17,WHITE,648);textLimit(c,item.optString("loader").toUpperCase(Locale.ROOT)+" · "+item.optString("compatibilityStatus")+" · "+item.optString("label")+(item.optBoolean("selectable")?"":" · DETAILS"),508,y+46,17,item.optBoolean("selectable")?VIOLET:MUTED,648);}button(c,5810,versionQuery.isEmpty()?"SEARCH":"SEARCH: "+versionQuery,558,52,238,64,false);button(c,74,"REFRESH",812,52,192,64,false);button(c,5609,versionFilter,786,610,398,52,false);button(c,0,"BACK",1040,52,182,64,false);textLimit(c,versionSource+" · "+(vrChoices.length()==0?0:offset+1)+"–"+Math.min(vrChoices.length(),offset+3)+" of "+vrChoices.length(),88,591,18,MUTED,1070);enabledButton(c,88,"PREVIOUS",88,610,320,52,false,offset>0);enabledButton(c,89,"NEXT PAGE",432,610,320,52,false,offset+3<vrChoices.length());}
    private void vrPage(Canvas c){readyDetails(c,auth.snapshot());}
    private void instancesPage(Canvas c){deletionTargets.clear();if(page.equals("New Instance")){createInstancePage(c);return;}glass(c,58,166,1164,414);text(c,"MY INSTANCES",88,212,32,WHITE);JSONObject chosen=selected();try{JSONArray list=instances.read();if(list.length()==0)text(c,"Create your first Minecraft instance.",88,306,27,MUTED);for(int row=0;row<3&&offset+row<list.length();row++){int at=offset+row;JSONObject item=list.getJSONObject(at);boolean active=chosen!=null&&item.optString("id").equals(chosen.optString("id"));float y=234+row*104;button(c,100+at,"",88,y,766,94,active);button(c,70000+at,"MODS",878,y+3,306,40,false);deletionTargets.put(71000+at,item.getString("id"));button(c,71000+at,"DELETE INSTANCE",878,y+50,306,40,false);profileArt(c,item,100,y+8,78);textLimit(c,(active?"✓  ":"")+item.optString("name"),194,y+35,29,WHITE,634);textLimit(c,"Minecraft "+item.optString("minecraftVersion")+"  ·  "+item.optString("loader").toUpperCase(Locale.ROOT)+" "+item.optString("loaderVersion"),194,y+70,23,active?WHITE:MUTED,634);}}catch(Exception e){text(c,"Instance metadata unavailable; user data preserved.",88,302,24,MUTED);}button(c,20,"+ CREATE NEW INSTANCE",88,602,722,62,true);button(c,94,"MANAGE SELECTED",834,602,350,62,false);button(c,0,"BACK",1040,52,182,64,false);}

    private JSONObject selectedDiscovery(String mc,String loader){
        for(int i=0;i<discoveryRows.length();i++){
            JSONObject row=discoveryRows.optJSONObject(i);
            if(row!=null&&mc.equals(row.optString("minecraftVersion"))&&loader.equals(row.optString("loader")))return row;
        }return null;
    }
    private String selectionBlockReason(String mc,String loader,JSONObject profile){
        if(mc.isEmpty())return "Choose a Minecraft version. Automatic uses verified Quest recipes; Manual also shows unsupported versions.";
        String tuple="Minecraft "+mc+" + "+loader;
        if(profile!=null&&(!mc.equals(profile.optString("minecraftVersion"))||!loader.equals(profile.optString("loaderType"))))
            return tuple+": the runtime belongs to a different version or loader. Select the exact runtime again; no substitution was applied.";
        JSONObject policy=questManifest==null?null:questManifest.profile(mc,loader);
        if(profile!=null&&profile.optString("status").equals("BROKEN")||policy!=null&&policy.optString("status").equals("BROKEN"))return tuple+": this Quest recipe was revoked. Existing data is preserved.";
        if(profile!=null)return creationProblem(profile);

        JSONObject row=selectedDiscovery(mc,loader);
        if(row==null)return tuple+": compatibility metadata is unavailable. REFRESH to retry; this does not mean Vivecraft is absent. Play remains unavailable.";
        if(!row.optBoolean("metadataFresh"))return tuple+": upstream metadata is offline or stale. "+(row.optJSONObject("upstreamRelease")==null?"Availability is unknown.":"The cached official Vivecraft release is retained.")+" REFRESH to retry. No verified Quest recipe is recorded.";
        return tuple+": "+row.optString("reason","No complete validated Quest recipe is available.")+" Resolve a complete pinned recipe to create; normal Play separately requires headset acceptance.";
    }
    private String draftBlockReason(){
        if(createStep==0)return draftName.trim().isEmpty()?"Enter an instance name.":"";
        if(availableStorage>=0&&availableStorage<65536)return "INSUFFICIENT STORAGE: free space before saving instance configuration. Installation separately checks the full download/runtime estimate.";
        String mc=draftVersion.isEmpty()?pendingVersion:draftVersion;
        String loader=draftLoader.isEmpty()?(draftRuntimeProfile==null?"fabric":draftRuntimeProfile.optString("loaderType","fabric")):draftLoader;
        String reason=selectionBlockReason(mc,loader,draftRuntimeProfile);if(!reason.isEmpty())return reason;
        if(draftVersion.isEmpty())return "Review and apply the selected Minecraft version before continuing. No version has been applied yet.";
        if(createStep>1&&draftLoader.isEmpty())return "Minecraft "+mc+": choose and review the exact loader before continuing.";
        if(createStep>1&&(!draftLoader.equals("vanilla")&&draftResolvedLoaderVersion.isEmpty()||!draftResolvedLoaderVersion.equals(draftRuntimeProfile.optString("loaderVersion"))))
            return "Minecraft "+mc+" + "+loader+": the exact loader version changed or was not resolved. Review it again; your selection is preserved.";
        return "";
    }
    private JSONObject experimentalTarget(boolean draft){JSONObject p=draft?draftRuntimeProfile:selected();return draft?p:p==null?null:p.optJSONObject("questStack");}
    private void requestExperimentalReview()throws Exception{
        if(!BuildConfig.DEBUG||!settings.developerMode())throw new IllegalStateException("Experimental testing requires this private developer build and Developer Mode in VR Settings.");
        boolean draft=false;
        if(!page.equals("Ready Details"))return;
        String reviewedInstanceId=selected()==null?"":selected().optString("id");
        if(reviewedInstanceId.isEmpty())throw new IllegalStateException("Create and select an experimental instance first.");
        JSONObject target=experimentalTarget(draft);if(target==null)throw new IllegalStateException("Apply the exact Minecraft and loader recipe first.");
        JSONObject review=new JSONObject(target.toString());String identity=QuestExperimentalReview.identity(review);
        if(identity.isEmpty()||!review.optString("status").equals("EXPERIMENTAL"))throw new IllegalStateException("No complete experimental recipe to review.");
        String origin=page;experimentalAccess.clear();experimentalConsentedInstanceId="";experimentalReviewProfile=null;
        workLabel="Checking pinned binaries, ARM64/GLES, dependencies and storage…";
        work(()->{
            JSONObject entry=null;JSONArray index=catalog.versionIndex(false).all;
            for(int i=0;i<index.length();i++)if(review.getString("minecraftVersion").equals(index.getJSONObject(i).optString("id"))){entry=index.getJSONObject(i);break;}
            if(entry==null)throw new java.io.IOException("Selected Minecraft version is absent from the saved official index. Refresh metadata; no other version was selected.");
            QuestExperimentalReview.validate(this,review,entry);
        },()->{
            if(selected()==null||!reviewedInstanceId.equals(selected().optString("id"))||!page.equals(origin)||!identity.equals(QuestExperimentalReview.identity(experimentalTarget(draft)))||!BuildConfig.DEBUG||!settings.developerMode()){notice="Selection or Developer Mode changed; review the current recipe again.";return;}
            experimentalReviewInstanceId=reviewedInstanceId;experimentalReviewProfile=review;experimentalReviewIdentity=identity;experimentalReviewDraft=draft;experimentalAccess.reviewed(identity);go("Experimental Review");
        });
    }
    private void confirmExperimentalReview()throws Exception{
        if(!page.equals("Experimental Review")||experimentalReviewProfile==null)return;
        JSONObject current=experimentalTarget(experimentalReviewDraft);
        JSONObject policy=current==null?null:questManifest.profile(current.optString("minecraftVersion"),current.optString("loaderType"));
        if(selected()==null||!experimentalReviewInstanceId.equals(selected().optString("id"))||current==null||!experimentalReviewIdentity.equals(QuestExperimentalReview.identity(current))||policy!=null&&policy.optString("status").equals("BROKEN")
                ||!experimentalAccess.confirm(experimentalReviewIdentity,BuildConfig.DEBUG,settings.developerMode())){
            experimentalAccess.clear();throw new IllegalStateException("Recipe changed, was revoked, or developer access ended. Review again.");
        }
        experimentalConsentedInstanceId=experimentalReviewInstanceId;
        android.util.Log.i("SPUDZWARE-COMPAT","EXPERIMENTAL_TEST_CONSENT recipe="+experimentalReviewIdentity+" headsetVerified=false");
        backPage();notice="Experimental test consent recorded for this session. Install and launch still validate every managed file. Quest gameplay remains UNVERIFIED.";
    }
    private void experimentalReviewPage(Canvas c){
        glass(c,58,166,1164,406);text(c,"OWNER / DEVELOPER TEST REVIEW",88,212,30,WHITE);
        JSONObject p=experimentalReviewProfile;if(p==null){wrap(c,"Review expired. Return to the exact runtime selection.",88,285,1060,25,MUTED,3);button(c,0,"BACK",1040,52,182,64,false);return;}
        textLimit(c,"Minecraft "+p.optString("minecraftVersion")+" · "+p.optString("loaderType")+" "+p.optString("loaderVersion"),88,270,25,VIOLET,1060);
        wrap(c,"Pinned binaries and static prerequisites checked. This does not prove OpenXR initialization or visible Minecraft gameplay. The test may fail or show a black screen. Diagnostics are recorded. No compatibility certification is granted.",88,325,1060,24,WHITE,5);
        button(c,5711,"I UNDERSTAND · ALLOW EXPERIMENTAL TEST",88,493,1096,64,true);button(c,0,"CANCEL",1040,52,182,64,false);
    }
    private boolean canContinueDraft(){return draftBlockReason().isEmpty();}
    /** Public compatibility facts only; local file validation and Play remain separate. */
    private JSONObject draftCompatibility(){
        JSONObject out=new JSONObject();try{
            String mc=draftVersion.isEmpty()?pendingVersion:draftVersion,type=draftLoader.isEmpty()?"fabric":draftLoader;
            JSONObject p=draftRuntimeProfile,row=selectedDiscovery(mc,type),java=p==null?null:p.optJSONObject("javaRuntime"),renderer=p==null?null:p.optJSONObject("questRenderer");
            boolean discovered=false;for(int i=0;i<versions.length();i++)if(mc.equals(versions.optJSONObject(i).optString("id")))discovered=true;
            boolean exact=p!=null&&mc.equals(p.optString("minecraftVersion"))&&type.equals(p.optString("loaderType"));
            out.put("minecraftVersion",mc).put("loader",type).put("loaderVersion",draftResolvedLoaderVersion).put("minecraftDiscovered",discovered)
                .put("officialVivecraft",row==null?JSONObject.NULL:row.opt("upstreamRelease"))
                .put("metadata",row==null?"UNKNOWN":row.optBoolean("metadataFresh")?"FRESH":"OFFLINE_OR_STALE")
                .put("exactQuestRecipe",exact&&p.optBoolean("complete")).put("headsetVerified",exact&&QuestVRCompatibilityResolver.verified(p))
                .put("javaMajor",java==null?JSONObject.NULL:java.optInt("majorVersion")).put("abi",p==null?"UNKNOWN":p.optString("architecture"))
                .put("glesRenderer",renderer==null?"UNKNOWN":renderer.optString("name")).put("openXR",p==null?"UNKNOWN":p.optString("xrRuntime"))
                .put("localComponents","NOT_CHECKED — installation and pinned-file validation still required")
                .put("continueEnabled",canContinueDraft()).put("playable",false).put("reason",draftBlockReason());
        }catch(Exception ignored){}return out;
    }
    private void refreshDraftProfile(){
        if(draftVersion.isEmpty()||draftLoader.isEmpty()||questManifest==null)return;
        JSONObject refreshed=questManifest.profile(draftVersion,draftLoader);
        if(refreshed!=null&&draftResolvedLoaderVersion.equals(refreshed.optString("loaderVersion"))&&installableQuestProfile(refreshed))
            try{draftRuntimeProfile=new JSONObject(refreshed.toString());}catch(Exception ignored){}
    }
    private void createInstancePage(Canvas c){glass(c,58,166,1164,406);text(c,"CREATE QUEST INSTANCE · "+(createStep+1)+" / 5",88,212,30,WHITE);String[] stages={"NAME","MINECRAFT VERSION","LOADER","VR RUNTIME","PERFORMANCE MODS"};text(c,stages[Math.min(createStep,4)],88,264,27,VIOLET);if(createStep==0){button(c,79,draftName.isEmpty()?"ENTER INSTANCE NAME":draftName,88,301,1096,80,false);text(c,"Choose a name you will recognize on Home.",88,423,25,MUTED);}else if(createStep==1){text(c,"Choose automatic or manual version selection.",88,293,20,WHITE);button(c,5700,"AUTOMATIC · LATEST VERIFIED QUEST VERSION",88,310,1096,60,true);button(c,5701,"MANUAL · BROWSE MINECRAFT VERSIONS",88,386,1096,60,false);textLimit(c,draftVersion.isEmpty()?"No version selected · unsupported versions remain visible in Browse":("Selected: "+draftVersion+" · "+draftMode),88,472,18,MUTED,1060);}else if(createStep==2){JSONObject recommended=questManifest.profile(draftVersion);text(c,"Minecraft "+draftVersion+" · Recommended: "+(recommended==null?"None":recommended.optString("loaderType")),88,310,25,WHITE);text(c,draftLoader.isEmpty()?"No loader chosen yet":"Selected: "+draftLoader+" · "+draftLoaderMode,88,353,26,VIOLET);button(c,85,"USE RECOMMENDED",88,386,534,64,false);button(c,84,"CHOOSE ANOTHER LOADER",648,386,536,64,false);}else if(createStep==3){text(c,"QUEST OPENXR + QUEST VIVECRAFT",88,333,29,WHITE);text(c,QuestVRCompatibilityResolver.label(draftRuntimeProfile),88,390,26,VIOLET);text(c,"Java and required components are resolved automatically.",88,435,23,MUTED);}else{button(c,83,"RECOMMENDED PERFORMANCE MODS: "+(draftRecommended?"ON":"OFF"),88,301,1096,66,false);wrap(c,"0 included · No verified compatible performance mods available yet. Lithium/FerriteCore lack Quest tests; renderer replacements need GLES/OpenXR validation. ModernFix has no matching original Fabric release.",88,433,1090,19,MUTED,3);button(c,64515,"VIEW EXCLUSIONS",88,380,1096,36,false);}enabledButton(c,78,createStep==4?"CREATE INSTANCE":"CONTINUE",88,484,1096,72,true,canContinueDraft());
        if(createStep>0){if(draftRuntimeProfile!=null&&!QuestVRCompatibilityResolver.verified(draftRuntimeProfile))text(c,"EXPERIMENTAL / UNVERIFIED · creation is not Play approval",88,145,20,DesignTokens.WARNING);button(c,74,"REFRESH",812,52,192,64,false);if(!busy&&!canContinueDraft()){glass(c,58,566,1164,100);wrap(c,draftBlockReason(),88,590,1080,20,DesignTokens.WARNING,3);}}
        button(c,0,"BACK",1040,52,182,64,false);}
    private void instanceName(Canvas c){glass(c,58,166,1164,406);text(c,"INSTANCE NAME",88,209,29,WHITE);textLimit(c,draftName,88,248,24,VIOLET,1060);for(int i=0;i<30;i++){char key=VRAccountInput.key(keyPage,i);if(key!=0)button(c,1700+i,key==' '?"SPACE":String.valueOf(key),88+(i%10)*110,270+(i/10)*70,98,60,false);}button(c,80,"ERASE",88,490,340,64,false);button(c,81,"MORE KEYS",452,490,366,64,false);button(c,82,"DONE",842,490,342,64,true);button(c,0,"BACK",1040,52,182,64,false);}
    private void servicePage(Canvas c){glass(c,58,166,1164,406);text(c,"LINK YOUR SPUDZWARE ACCOUNT",88,212,30,WHITE);text(c,"Sign into your existing SPUDZWARE account. Microsoft is separate.",88,256,20,MUTED);
        if(serviceConnected){wrap(c,"Signed into SPUDZWARE as "+serviceName+". Open Servers to view your account's existing routes.",88,330,1050,28,WHITE,3);button(c,33,"UNLINK / SIGN OUT",88,480,1096,64,false);}else{button(c,60,"EMAIL: "+(accountInput.email().isEmpty()?"SELECT TO ENTER":accountInput.email()),88,284,1096,72,false);button(c,61,"PASSWORD: "+accountInput.masked(),88,374,1096,72,false);button(c,31,"LINK / SIGN IN TO SPUDZWARE",88,480,1096,64,true);}button(c,0,"BACK",1040,52,182,64,false);}
    private void serviceKeyboard(Canvas c){glass(c,58,166,1164,406);text(c,passwordField?"SPUDZWARE PASSWORD":"SPUDZWARE EMAIL",88,208,28,WHITE);String value=passwordField?accountInput.masked():accountInput.email();if(value.length()>70)value="…"+value.substring(value.length()-69);text(c,value,88,246,22,VIOLET);
        for(int i=0;i<30;i++){char key=VRAccountInput.key(keyPage,i);if(key!=0)button(c,1500+i,key==' '?"SPACE":String.valueOf(key),88+(i%10)*110,270+(i/10)*70,98,60,false);}button(c,62,"ERASE",88,490,340,64,false);button(c,63,"MORE KEYS "+(keyPage+1)+"/4",452,490,366,64,false);button(c,64,"DONE",842,490,342,64,true);button(c,0,"BACK",1040,52,182,64,false);}
    private void searchPage(Canvas c){glass(c,58,166,1164,406);text(c,"SEARCH: "+search,88,211,28,WHITE);String keys=searchOrigin.equals("VR Versions")&&versionNumberKeys?"0123456789.-_":"ABCDEFGHIJKLMNOPQRSTUVWXYZ";for(int i=0;i<keys.length();i++)button(c,600+i,String.valueOf(keys.charAt(i)),88+(i%9)*122,236+(i/9)*73,108,61,false);if(searchOrigin.equals("VR Versions"))button(c,5811,versionNumberKeys?"LETTERS":"NUMBERS / . -",88,548,512,52,false);button(c,41,"ERASE",88,465,246,72,false);button(c,42,"SPACE",354,465,246,72,false);button(c,44,"CLEAR",620,465,246,72,false);button(c,43,"SEARCH",886,465,298,72,true);button(c,0,"BACK",1040,52,182,64,false);}
    private JSONObject PackPreflight() throws Exception {boolean optional=review.optBoolean("includeOptionalFiles");JSONObject cached=review.optJSONObject("performanceReview");if(cached!=null&&cached.optBoolean("includeOptionalFiles")==optional)return cached;JSONObject result=net.spudzware.nativecore.runtime.PackPerformanceReview.inspect(review.getJSONObject("packRequirements"),optional).put("includeOptionalFiles",optional);review.put("performanceReview",result);return result;}
    private void contentPage(Canvas c){glass(c,58,166,1164,406);text(c,page.toUpperCase(Locale.ROOT),88,212,30,WHITE);JSONObject instance=selected();
        if(page.equals("Pack Performance")){
            JSONObject estimate=review==null?null:review.optJSONObject("performanceReview");
            if(estimate!=null){
                textLimit(c,"Pack content: "+RuntimeStorage.bytes(estimate.optLong("downloadBytes"))+" · "+estimate.optInt("modCount")+" mods · estimated Java RAM "+estimate.optInt("ramLowMiB")+"–"+estimate.optInt("ramHighMiB")+" MiB",88,258,22,VIOLET,1090);
                textLimit(c,"Sizing guide only. Leave RAM for Quest OS. Runtime downloads need additional storage.",88,298,19,MUTED,1090);
                JSONArray warnings=estimate.optJSONArray("warnings");
                if(warnings==null||warnings.length()==0)textLimit(c,"No filename warnings found. Gameplay and device compatibility still need testing.",88,354,21,MUTED,1090);
                else for(int n=0;n<3&&offset+n<warnings.length();n++)wrap(c,warnings.optString(offset+n),88,349+n*62,1050,19,DesignTokens.WARNING,2);
            }else text(c,"No pack estimate available. Review a pack first.",88,280,22,MUTED);
            button(c,6401,"BACK TO PACK REVIEW",88,548,1096,60,true);
        }
        else if(page.equals("Remove Mod")){wrap(c,"Uninstall from this instance? Required dependents are checked first. The original source and metadata are retained for RESTORE. Worlds are preserved. Exit Minecraft before changing mods.",88,285,1060,28,MUTED,3);button(c,51,"CONFIRM REMOVE",88,430,536,78,true);button(c,52,"CANCEL",650,430,534,78,false);}
        else if(page.equals("Review Downloads")){
            JSONArray files=review==null?new JSONArray():review.optJSONArray("files");
            boolean pack=review!=null&&review.optBoolean("pack");
            textLimit(c,PackPresentation.reviewedTarget(review,instance),88,250,20,VIOLET,1090);
            if(!pack&&review!=null)button(c,64514,"CHANGE TARGET",676,52,328,64,false);
            for(int row=0;row<3&&offset+row<files.length();row++){
                JSONObject item=files.optJSONObject(offset+row);
                textLimit(c,item.optString("name")+" · "+item.optString("version"),88,298+row*49,25,WHITE,1090);
            }
            String policy=reviewCompatibility();
            boolean available=files.length()>0&&!policy.startsWith("INCOMPATIBLE");
            if(pack){
                JSONObject estimate=review.optJSONObject("performanceReview");try{estimate=PackPreflight();}catch(Exception ignored){}
                textLimit(c,estimate==null?"Pack estimate unavailable":("Pack content: "+RuntimeStorage.bytes(estimate.optLong("downloadBytes"))+(estimate.optInt("unknownSizes")>0?" + unknown files":"")+" · "+estimate.optInt("modCount")+" mods · estimated Java RAM "+estimate.optInt("ramLowMiB")+"–"+estimate.optInt("ramHighMiB")+" MiB"),88,341,18,VIOLET,1090);
                textLimit(c,available?"Quest gameplay is unverified. Accepting installs the reviewed VR runtime.":policy,88,374,19,MUTED,1090);
                button(c,95,"OPTIONAL FILES: "+(review.optBoolean("includeOptionalFiles")?"INCLUDED":"EXCLUDED"),88,402,676,44,false);
                button(c,6400,"PERFORMANCE CHECK",780,402,404,44,false);
                boolean filesOnly=review.has("enableVr")&&!review.optBoolean("enableVr");
                enabledButton(c,48,filesOnly?"RESUME FILE IMPORT":"ACCEPT & INSTALL VR PACK",88,480,filesOnly?826:522,66,true,available);
                if(!review.has("enableVr"))enabledButton(c,5623,"IMPORT FILES ONLY",628,480,286,66,false,available);
            }else{
                long downloadBytes=0;for(int i=0;i<files.length();i++)downloadBytes+=Math.max(0,files.optJSONObject(i).optLong("size"));
                textLimit(c,files.length()+" files with required dependencies · download "+RuntimeStorage.bytes(downloadBytes)+" · retained copies use additional disk",88,427,18,MUTED,1090);
                textLimit(c,policy,88,459,18,MUTED,1090);
                enabledButton(c,48,files.length()==0?"NO UPDATES":available?"INSTALL REVIEWED CONTENT":"INCOMPATIBLE",88,480,826,66,true,available);
            }
            JSONObject requirements=review==null?null:review.optJSONObject("packRequirements");
            String loader=requirements!=null?requirements.optString("loader"):instance==null?"":instance.optString("loader");
            if("forge".equalsIgnoreCase(loader)&&(pack||largeForgeContent(loader,files)))
                textLimit(c,"Large Forge setups may take several minutes to install or start and can run out of memory on Quest.",88,564,18,DesignTokens.WARNING,1090);
            button(c,53,"BACK",936,480,248,66,false);
        }
        else if(page.equals("Pack Content")){JSONArray content=packContent();text(c,"MODPACKS / RESOURCE PACKS / SHADER PACKS",88,249,21,VIOLET);if(content.length()==0)text(c,"No pack-managed content in this instance.",88,321,24,MUTED);for(int row=0;row<2&&offset+row<content.length();row++){JSONObject item=artworkItem(content.optJSONObject(offset+row),instance);float y=275+row*118;art(c,item,item.optBoolean("pack"),88,y,100,96);textLimit(c,item.optString("name"),212,y+26,25,WHITE,930);textLimit(c,item.optBoolean("pack")?(item.optBoolean("imported")?"MODPACK INSTALLED":"PACK NEEDS IMPORT"):item.optString("contentKind")+" · Managed by pack",212,y+66,21,MUTED,930);if(item.optBoolean("pack")){JSONArray records=instance.optJSONArray("mods");if(records!=null)for(int i=0;i<records.length();i++)if(records.optJSONObject(i).optString("projectId").equals(item.optString("projectId")))button(c,12000+i,"REMOVE PACK",854,y+39,330,56,false);}}}
        else if(page.equals("Installed Mods")){JSONArray mods=visibleMods();textLimit(c,(instance==null?"Select an instance":instance.optString("name"))+" · "+mods.length()+" shown · "+InstanceModInventory.summary(modInventory),88,250,21,MUTED,1090);
            button(c,64500,"SEARCH",440,52,168,64,false);button(c,64501,modsUsersOnly?"USER ONLY":"ALL MODS",622,52,180,64,false);button(c,64502,modsEnabledOnly?"ENABLED":"ANY STATE",816,52,188,64,false);
            if(mods.length()==0)text(c,busy?"Reading mod manifests…":"No matching user mods. Bundled runtime files are protected.",88,321,23,MUTED);
            for(int row=0;row<2&&offset+row<mods.length();row++){JSONObject mod=artworkItem(mods.optJSONObject(offset+row),instance);float y=272+row*112;art(c,mod,false,88,y,84,84);textLimit(c,mod.optString("name")+" · "+mod.optString("version"),194,y+25,23,WHITE,790);textLimit(c,mod.optString("provenance")+" · "+InstanceModInventory.stateLabel(mod),194,y+58,20,MUTED,790);button(c,67000+offset+row,"MANAGE",992,y+18,192,60,false);}
            button(c,64503,"REFRESH",88,514,160,52,false);button(c,64505,"PACK FILES",264,514,164,52,false);button(c,64504,"BROWSE MODS",446,514,340,52,true);button(c,47,"CHECK UPDATES",804,514,380,52,false);}

        else{button(c,40,"SEARCH",676,52,158,64,false);button(c,46,"INSTALLED",848,52,172,64,false);textLimit(c,page.equals("Modpacks")?"Browse modpacks · Exact Minecraft version and loader shown in review":(instance==null?"Select an instance before downloading":instance.optString("minecraftVersion"))+" · "+filterLoader+" · Quest VR compatibility: experimental",88,250,20,MUTED,1080);
            for(int row=0;row<2&&offset+row<results.length();row++){JSONObject hit=results.optJSONObject(offset+row);float y=265+row*118;boolean pack=page.equals("Modpacks");button(c,400+offset+row,"",88,y,1096,106,false);int width=pack?190:94;art(c,hit,pack,96,y+6,width,94);float x=pack?306:208;textLimit(c,hit.optString("title"),x,y+34,29,WHITE,1000-x);textLimit(c,hit.optString("description"),x,y+65,20,MUTED,1000-x);textLimit(c,(pack?PackPresentation.advertisedLoaders(hit):filterLoader)+" · "+(hit.has("downloads")?hit.optLong("downloads")+" downloads":"Metadata available")+(hit.optString("author").isEmpty()?"":" · "+hit.optString("author")),x,y+91,18,VIOLET,1000-x);text(c,managed(instance,hit.optString("project_id"))?"INSTALLED":"REVIEW",1010,y+61,22,WHITE);}
            if(results.length()==0&&!busy)text(c,"No matching results. Change search, version/profile or loader.",88,321,24,MUTED);button(c,45,"INSTANCE FILTERS",88,510,382,54,false);button(c,54,"PREVIOUS",486,510,328,54,false);button(c,55,"NEXT",830,510,354,54,false);text(c,"Page "+(resultPage+1)+" · 12 results per page (thumbstick scroll)",88,594,18,MUTED);}
        button(c,0,"BACK",1040,52,182,64,false);
    }
    private void reviewInstanceDeletion(JSONObject target)throws Exception {
        if(target==null)throw new java.io.IOException("Choose an instance to delete.");
        if(gameOwner.blocksHome()||NativeOperations.activeInstance(target.optString("id")))throw new java.io.IOException("Stop Minecraft and instance installation before deleting. Worlds remain.");
        final String id=target.getString("id");workLabel="Measuring instance storage…";work(()->deletionReview=InstanceDeletion.review(instances,id),()->{deletionId=id;deleteWholeInstance=true;keepDeletedWorlds=true;go("Confirm Removal");});
    }
    private void deleteConfirmedInstance()throws Exception {
        final String target=deletionId;final boolean retain=keepDeletedWorlds;
        if(target.isEmpty()||deletionReview==null||!target.equals(deletionReview.optString("instanceId")))throw new java.io.IOException("Review deletion again.");
        workLabel="Deleting confirmed instance…";deletionInProgress=true;cancelDeletionRequested=false;
        work(()->{try{deletionResult=InstanceDeletion.delete(instances,target,retain,()->cancelDeletionRequested);}finally{deletionInProgress=false;}},()->{
            integrityKey="";gameCheck=null;managerStorage=null;storageCheckedAt=0;refreshAvailableStorage();deletionId="";deletionReview=null;go("Instances");
            notice=deletionResult.optBoolean("cleanupPending")?"Instance removed from list; cleanup pending: "+deletionResult.optString("cleanupError")+". Retry deletion cleanup in Runtime Manager.":retain?"Instance deleted. Worlds/backups retained in app storage: "+deletionResult.optString("retainedWorldsPath")+". Export before clearing app data.":"Instance and its worlds deleted. Other instances preserved.";
        });
    }
    private void runtimePage(Canvas c){glass(c,58,166,1164,414);text(c,page.toUpperCase(Locale.ROOT),88,211,30,WHITE);JSONObject p=selected();if(p==null){text(c,"Select an instance first.",88,280,25,MUTED);button(c,0,"BACK",1040,52,182,64,false);return;}
        if(page.equals("Runtime Manager")){JSONObject parts=gameRuntime.components(p);String[] names={"Java","Minecraft","Loader","Renderer","Natives","OpenXR","VR","Mods"};for(int row=0;row<4&&offset+row<names.length;row++){String name=names[offset+row];textLimit(c,name.toUpperCase(Locale.ROOT)+" · "+parts.optString(name,gameRuntime.status(p)),88,260+row*42,22,MUTED,1090);}String usage=managerStorage==null?gameRuntime.status(p):"Shared "+RuntimeStorage.bytes(managerStorage.optLong("cacheBytes"))+" · instance "+RuntimeStorage.bytes(managerStorage.optLong("instanceBytes"))+" · free "+RuntimeStorage.bytes(managerStorage.optLong("availableBytes"));textLimit(c,usage,88,438,20,VIOLET,1090);button(c,5600,"VERIFY",88,478,252,64,false);button(c,5601,"REPAIR / UPDATE",356,478,252,64,true);button(c,5602,"CLEAN CACHE",624,478,270,64,false);button(c,5604,"UNINSTALL…",910,478,274,64,false);button(c,5608,"CONFIRM TESTED VR",88,554,476,50,false);button(c,5699,"RETRY DELETION CLEANUP",590,554,594,50,false);}
        else if(page.equals("Custom Game Distance")){JSONObject performance=p.optJSONObject("runtimePerformance");int render=performance==null?8:performance.optInt("renderDistance",8),simulation=performance==null?4:performance.optInt("simulationDistance",4);text(c,"MINECRAFT RENDER DISTANCE · "+render+" chunks",88,283,27,WHITE);button(c,5640,"− 2 CHUNKS",88,311,534,64,false);button(c,5641,"+ 2 CHUNKS",650,311,534,64,false);text(c,"SIMULATION DISTANCE · "+simulation+" chunks",88,432,27,WHITE);button(c,5642,"− 1 CHUNK",88,464,534,64,false);button(c,5643,"+ 1 CHUNK",650,464,534,64,false);text(c,"Changes save immediately · launcher world distance is separate",88,572,20,MUTED);}
        else if(page.equals("Game Performance")){JSONObject performance=p.optJSONObject("runtimePerformance");textLimit(c,performance==null?"Minecraft uses its saved options until you choose a preset.":performance.optString("mode")+" · render "+performance.optInt("renderDistance")+" · simulation "+performance.optInt("simulationDistance"),88,278,23,MUTED,1090);for(int i=0;i<4;i++)button(c,5630+i,RuntimePerformanceSettings.PRESETS[i],88,320+i*64,1096,56,false);}
        else if(page.equals("Clean Cache")){text(c,"Recover up to "+RuntimeStorage.bytes(cacheReview==null?0:cacheReview.optLong("recoverableBytes")),88,282,30,WHITE);wrap(c,"Only unreferenced cached download copies are removed. Active instance files and worlds are preserved.",88,339,1070,25,MUTED,3);button(c,5603,"CLEAN REVIEWED CACHE",88,480,1096,64,true);}
        else if(page.equals("Uninstall Instance")){wrap(c,"Choose exactly what to remove. Valuable user data is preserved when removing runtime files.",88,280,1070,27,MUTED,3);button(c,5605,"REMOVE RUNTIME / GAME FILES",88,408,1096,64,false);button(c,5606,"DELETE ENTIRE INSTANCE…",88,486,1096,64,false);}
        else if(page.equals("Confirm World Deletion")){text(c,"PERMANENTLY DELETE WORLDS TOO?",88,272,29,WHITE);textLimit(c,deletionReview==null?"Review required":deletionReview.optString("name"),88,322,26,VIOLET,1060);wrap(c,"This deletes this instance's world saves and backup folders along with its mods, settings and runtime. No undo or retained world copy. BACK returns to the safe retention choice.",88,374,1060,24,MUTED,4);button(c,0,"CANCEL / BACK",88,525,534,64,false);button(c,5691,"DELETE INSTANCE AND WORLDS",650,525,534,64,false);}
        else if(page.equals("Confirm Removal")){text(c,deleteWholeInstance?"DELETE INSTANCE?":"REMOVE RUNTIME FILES?",88,265,30,WHITE);if(deleteWholeInstance&&deletionReview!=null){textLimit(c,deletionReview.optString("name")+" · Minecraft "+deletionReview.optString("minecraftVersion")+" · "+deletionReview.optString("loader"),88,304,24,VIOLET,1070);text(c,"Instance files: "+RuntimeStorage.bytes(deletionReview.optLong("bytes")),88,344,23,MUTED);wrap(c,"Removes this instance's mods, settings, receipts and runtime. Other instances, shared downloads and accounts remain. Choose whether to retain world/backup folders in app storage.",88,378,1060,21,MUTED,3);button(c,5690,keepDeletedWorlds?"KEEP WORLDS / BACKUPS: ON (SAFE DEFAULT)":"DELETE WORLDS TOO — EXTRA CONFIRMATION REQUIRED",88,458,1096,46,false);}else wrap(c,"Only managed runtime files are removed. Worlds, screenshots, user mods and configs remain.",88,330,1070,25,MUTED,4);button(c,0,"CANCEL / KEEP INSTANCE",88,525,534,64,false);button(c,5607,deleteWholeInstance?(keepDeletedWorlds?"DELETE / KEEP WORLDS":"CONTINUE TO WARNING"):"REMOVE RUNTIME",650,525,534,64,false);}
        button(c,0,page.equals("Confirm Removal")?"CANCEL":"BACK",1010,52,212,64,false);
    }
    private void featurePage(Canvas c){glass(c,58,166,1164,406);text(c,"MY SPUDZWARE SERVERS",88,215,32,WHITE);for(int row=0;row<3&&offset+row<serviceServers.length();row++){JSONObject server=serviceServers.optJSONObject(offset+row);text(c,server.optString("name")+" · "+server.optString("state"),88,263+row*87,23,MUTED);button(c,1200+offset+row,"COPY "+server.optString("hostname"),88,280+row*87,1096,62,false);}if(serviceServers.length()==0&&!busy)text(c,"Connect SPUDZWARE to load your existing server routes.",88,302,26,MUTED);button(c,30,"SPUDZWARE ACCOUNT",88,505,634,60,false);button(c,8,"HOSTING INFO",742,505,442,60,false);button(c,0,"BACK",1040,52,182,64,false);}
    private static final java.util.concurrent.ExecutorService VR_LIFECYCLE=java.util.concurrent.Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"SPUDZWARE-home-lifecycle");t.setDaemon(true);return t;});
    private final QuestRuntimeOwnership gameOwner=new QuestRuntimeOwnership();
    private final java.util.concurrent.atomic.AtomicBoolean runtimeProbePending=new java.util.concurrent.atomic.AtomicBoolean();
    private QuestLauncherRetirement retirementTest;private boolean homeReleasedForRetirement;
    private void closeRetirementTest(){if(retirementTest!=null){retirementTest.close();retirementTest=null;}}
    private void prepareRetirementTest(LaunchSession session,boolean requested){if(!requested)return;retirementTest=new QuestLauncherRetirement(session,getTaskId(),ui,new QuestLauncherRetirement.Owner(){public String refusal(String sid,int pid,int task){return retirementRefusal(sid,pid,task);}public void retire(){lifecycle("LAUNCHER_HANDOFF_RETIRE_REQUEST finishOldActivityOnly=true");finish();}},this::retirementRuntimeAlive);}
    private boolean retirementRuntimeAlive(int pid){QuestProcessLiveness.Result live=QuestProcessLiveness.inspect(this,pid);return live.state==QuestProcessLiveness.State.ALIVE&&live.pid==pid;}
    private String retirementRefusal(String session,int pid,int task){
        if(closed||isFinishing()||isDestroyed()||resumed||!runtimeDispatched||!homeReleasedForRetirement||!gameOwner.blocksHome())return "launcher lifecycle/ownership guard";
        if(launchHistory==null||!session.equals(launchHistory.id())||pid!=runtimeObservedPid||getTaskId()!=task||!isTaskRoot())return "session/PID/task/root mismatch";
        if(busy||deletionInProgress||!runtimeWorkInstance.isEmpty()||!activePackId.isEmpty()||NativeOperations.hasActiveJobs())return "launcher or hosting operation active";
        if(auth!=null&&!"connected".equals(auth.snapshot().status))return "launcher account operation not idle";
        if(launchHistory.info.optInt("runtimePid",pid)!=pid)return "launch record runtime PID mismatch";
        return "";
    }
    private volatile boolean homeSurfaceReady,resumed;private String ownershipReason="UNCHECKED";private volatile int runtimeObservedPid;
    private final Runnable runtimeProbe=()->checkRuntimeOwnership("process observation");
    private String lifecycleState(){return "gameLaunching="+gameLaunching+" homeBlocked="+gameOwner.blocksHome()+" runtime="+ownershipReason;}
    private void lifecycle(String event){RuntimeLifecycleLog.event(this,event,lifecycleState());final String exported=event+" finishing="+isFinishing()+" changingConfig="+isChangingConfigurations()+" task="+getTaskId()+" intentFlags=0x"+Integer.toHexString(getIntent()==null?0:getIntent().getFlags());LaunchSession session=launchHistory;if(session!=null&&!closed)AsyncCleanup.execute("launcher lifecycle fact",()->session.lifecycle("LauncherActivity",exported));}
    private void checkRuntimeOwnership(String trigger){
        if(closed||!runtimeProbePending.compareAndSet(false,true))return;
        AsyncCleanup.execute("Quest runtime ownership",()->{try{
            JSONObject activeProfile=launchHistory==null?selected():instances.get(launchHistory.info.getString("instanceId"));LaunchSession known=activeProfile==null?null:LaunchSession.latest(instances.directory(activeProfile.getString("id")),launchSecrets());int liveKnownPid=runtimeObservedPid;int knownPid=liveKnownPid>0?liveKnownPid:QuestProcessLiveness.sessionPid(known);QuestProcessLiveness.Result process=QuestProcessLiveness.inspect(this,knownPid,known!=null&&QuestRuntimeHost.isSession(known.info)?known.info:liveKnownPid>0||known==null?null:known.info);
            if(process.state==QuestProcessLiveness.State.UNKNOWN||(process.state==QuestProcessLiveness.State.NONE&&gameOwner.requestedAt()>0)){android.util.Log.w("SPUDZWARE-LIFECYCLE","Runtime liveness unknown; retaining ownership: "+process.evidence);runtimeProbePending.set(false);if(!closed)ui.postDelayed(runtimeProbe,1000);return;}
            boolean alive=process.state==QuestProcessLiveness.State.ALIVE;int pid=alive?process.pid:0;if(alive)runtimeObservedPid=pid;
            boolean runEnded=false;JSONObject profile=activeProfile;long requested=gameOwner.requestedAt();
            if(profile!=null&&gameRuntime!=null){java.io.File last=new java.io.File(gameRuntime.runtimeDirectory(profile),"last-run.json");if(last.isFile()){JSONObject run=RuntimeFiles.object(last);boolean matching=run.optInt("pid")>0&&run.optLong("startedAt")>=requested&&(!alive||run.optInt("pid")==pid);String kind=run.optString("exitKind"),returned=run.optString("returnRequestedReason");boolean terminal=kind.equals("JAVA_EXIT")||kind.equals("NATIVE_SIGNAL")||kind.equals("LAUNCH_EXCEPTION");boolean user=returned.equals("USER_EXIT")||returned.equals("ACKNOWLEDGED_FAILURE");runEnded=matching&&!alive;}}
            final String reason=gameOwner.reconcile(alive,runEnded);final int observedPid=pid;
            ui.post(()->{runtimeProbePending.set(false);if(closed)return;boolean changed=!reason.equals(ownershipReason);ownershipReason=reason;gameLaunching=gameOwner.blocksHome();
                if(changed)lifecycle("ownership trigger="+trigger+" observedPid="+observedPid+" decision="+(gameLaunching?"KEEP_RUNTIME":"ALLOW_HOME"));
                if(audio!=null)audio.setGameLaunching(gameLaunching);
                if(!gameLaunching){if(artwork!=null)artwork.setPaused(false);gameCheck=null;checkedInstance="";if(resumed&&homeSurfaceReady)startVrHome();recoverGameExit();if(!pendingRetry.isEmpty())attemptPendingRetry();}
                ui.removeCallbacks(runtimeProbe);if(gameLaunching&&resumed)ui.postDelayed(runtimeProbe,2500);
            });
        }catch(Exception error){runtimeProbePending.set(false);android.util.Log.e("SPUDZWARE-LIFECYCLE","Quest ownership unavailable; retaining VR ownership guard",error);if(!closed)ui.postDelayed(runtimeProbe,1000);}});
    }
    private final android.content.BroadcastReceiver sessionSupervisor=new android.content.BroadcastReceiver(){
        @Override public void onReceive(android.content.Context context,Intent event){
            if(closed||launchHistory==null||!launchHistory.id().equals(event.getStringExtra("launchSessionId"))||!launchHistory.info.optString("instanceId").equals(event.getStringExtra("instanceId")))return;
            int pid=event.getIntExtra("runtimePid",0);if(pid<=0||launchHistory.info.optInt("runtimePid",pid)!=pid)return;
            runtimeObservedPid=pid;String state=event.getStringExtra("state");if("ATTACHED".equals(state))gameOwner.reconcile(true,false);observeRuntimeDeath(event);
            if("ATTACHED".equals(state)&&retirementTest!=null){android.os.Bundle data=event.getBundleExtra("runtimeDeath");retirementTest.attached(pid,data==null?null:data.getBinder("token"));}
            if("NORMAL_EXIT".equals(state)){lifecycle("Minecraft session ended; await process exit before restoring launcher");checkRuntimeOwnership("runtime normal exit; await actual process exit");}
            else if("CRASH".equals(state)){checkRuntimeOwnership("runtime crash; await actual process exit");}
        }
    };
    private android.os.IBinder observedRuntimeBinder;private android.os.IBinder.DeathRecipient observedRuntimeDeath;
    private void clearRuntimeDeath(){if(observedRuntimeBinder!=null&&observedRuntimeDeath!=null)try{observedRuntimeBinder.unlinkToDeath(observedRuntimeDeath,0);}catch(java.util.NoSuchElementException ignored){}observedRuntimeBinder=null;observedRuntimeDeath=null;}
    private void observeRuntimeDeath(Intent event){android.os.Bundle payload=event.getBundleExtra("runtimeDeath");android.os.IBinder token=payload==null?null:payload.getBinder("token");if(token==null||token==observedRuntimeBinder)return;clearRuntimeDeath();observedRuntimeBinder=token;String session=event.getStringExtra("launchSessionId");observedRuntimeDeath=()->ui.post(()->{if(closed||launchHistory==null||!session.equals(launchHistory.id()))return;checkRuntimeOwnership("runtime Binder death");try{startActivity(new Intent(this,QuestActivity.class).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT|Intent.FLAG_ACTIVITY_SINGLE_TOP));}catch(RuntimeException error){android.util.Log.w("SPUDZWARE-LIFECYCLE","Launcher recovery waits for Activity resume",error);}});try{token.linkToDeath(observedRuntimeDeath,0);}catch(android.os.RemoteException ended){observedRuntimeDeath.binderDied();}}
    private void trimHomeMemory(){characterPending=false;if(artwork!=null)artwork.setPaused(true);if(gameRuntime!=null)gameRuntime.trimDiscretionaryMemory();modInventory=new JSONArray();results=new JSONArray();installationPlan=null;managerStorage=null;cacheReview=null;review=null;if(panelBitmap!=null){panelBitmap.recycle();panelBitmap=null;panelPixels=null;}}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(!resumed)trimHomeMemory();else if(artwork!=null){artwork.setPaused(true);artwork.setPaused(false);}LaunchSession session=launchHistory;if(session!=null)AsyncCleanup.execute("launcher memory pressure",()->session.memory("LAUNCHER_TRIM_"+level));}
    @Override public void onLowMemory(){super.onLowMemory();onTrimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE);}
    private boolean supervisorRegistered;
    private void registerSupervisor(){android.content.IntentFilter filter=new android.content.IntentFilter(getPackageName()+".QUEST_SESSION");if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(sessionSupervisor,filter,android.content.Context.RECEIVER_NOT_EXPORTED);else registerReceiver(sessionSupervisor,filter);supervisorRegistered=true;}
    private static QuestActivity vrOwner; // Access only on VR_LIFECYCLE.
    private void startVrHome(){if(!HOST_RENDER)VR_LIFECYCLE.execute(()->{if(closed||QuestRuntimeHost.blocksHome()||!homeSurfaceReady||gameOwner.blocksHome())return;if(vrOwner!=null&&vrOwner!=this)vrOwner.nativeStop();vrOwner=this;lifecycle("OPENXR_HOME_START reason=no active Minecraft process");nativeStart();});}
    /** Same-process transfer keeps the current panel/session; legacy process still needs teardown. */
    private void handoffLoadingPanel(boolean retained,Runnable after){
        if(!retained){stopVrHome(after);return;}
        VR_LIFECYCLE.execute(()->{
            try{
                if(closed||pendingLaunchCancelled){QuestRuntimeHost.cancelDispatch(launchHistory);ui.post(()->{if(!closed){draw();startVrHome();}});return;}
                if(!HOST_RENDER&&(vrOwner!=this||!nativeRetainLoading()))throw new IllegalStateException("Existing SPUDZWARE loading session is not transferable");
                vrOwner=null; // This Activity's later surfaceDestroyed must not stop the adopted panel.
                lifecycle("LOADING_PANEL_RETAINED sameProcess=true noLauncherXrStop=true");
                ui.post(()->{if(!closed&&!isFinishing())after.run();else{QuestRuntimeHost.cancelDispatch(launchHistory);VR_LIFECYCLE.execute(()->{if(!HOST_RENDER)nativeStop();});}});
            }catch(Throwable failure){
                QuestRuntimeHost.cancelDispatch(launchHistory);
                ui.post(()->{if(closed)return;gameOwner.rejected();gameLaunching=false;notice="Loading panel transfer refused: "+RuntimeLog.safe(failure.getMessage());draw();startVrHome();});
            }
        });
    }
    private void stopVrHome(Runnable after){
        VR_LIFECYCLE.execute(()->{try{if(!HOST_RENDER&&vrOwner==this){lifecycle("OPENXR_HOME_STOP");nativeStop();vrOwner=null;}if(after!=null&&!closed)ui.post(()->{if(!closed&&!isFinishing())after.run();});}catch(Throwable error){android.util.Log.e("SPUDZWARE-LIFECYCLE","Home OpenXR release failed; runtime handoff prevented",error);ui.post(()->{if(!closed){gameOwner.rejected();gameLaunching=false;notice="OpenXR launch handoff failed: "+RuntimeLog.safe(error.getMessage());if(launchHistory!=null)worker.execute(()->{try{launchHistory.fact("PREPARATION_FAILED",notice);launchView=launchHistory.refresh();ui.post(this::draw);}catch(Exception ignored){}});}});}});
    }
    @Override public void surfaceCreated(SurfaceHolder holder){homeSurfaceReady=true;lifecycle("surfaceCreated");startVrHome();checkRuntimeOwnership("surfaceCreated");}
    @Override public void surfaceDestroyed(SurfaceHolder holder){homeSurfaceReady=false;lifecycle("surfaceDestroyed");stopVrHome(null);}
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int width,int height){}
    @Override public boolean onKeyDown(int key,KeyEvent event){if(key==KeyEvent.KEYCODE_BACK){onVrBack();return true;}return super.onKeyDown(key,event);}
    private void recoverGameExit(){JSONObject profile=selected();if(profile==null||gameRuntime==null||closed)return;
        worker.execute(()->{try{if(gameOwner.blocksHome())return;if(recoverLaunchSession(profile))return;java.io.File dir=gameRuntime.runtimeDirectory(profile);JSONObject exit=RuntimeExitEvidence.read(dir);if(exit==null)return;String key=RuntimeExitEvidence.key(exit);if(key.equals(comfort.getString("runtimeExitShown","")))return;RuntimeExitEvidence.recover(dir,exit);final String message=RuntimeExitEvidence.message(dir,exit);ui.post(()->{if(closed||isFinishing())return;comfort.edit().putString("runtimeExitShown",key).apply();if(exit.optInt("javaExitCode")!=0)new android.app.AlertDialog.Builder(this).setTitle("Minecraft could not start").setMessage(message).setPositiveButton("Runtime logs",(d,w)->runtimeLogs()).setNegativeButton("Close",null).show();});}
            catch(Exception error){android.util.Log.e("SPUDZWARE-LIFECYCLE","Native JVM exit evidence unavailable",error);}});
    }
    private void attemptPendingRetry(){if(QuestRuntimeHost.blocksHome()){notice="A fresh application process is required before another JVM launch.";pendingRetry="";return;}String id=pendingRetry;pendingRetry="";ui.postDelayed(()->{if(closed)return;worker.execute(()->{try{QuestProcessLiveness.Result process=QuestProcessLiveness.inspect(this,runtimeObservedPid);if(process.state==QuestProcessLiveness.State.UNKNOWN)throw new java.io.IOException("Runtime process exit is not yet proven");boolean alive=process.state==QuestProcessLiveness.State.ALIVE;if(alive){ui.post(()->{notice="Previous Minecraft process is still closing; retry from Launch Logs after shutdown.";draw();});return;}JSONObject profile=instances.get(id);ui.post(()->{if(!closed&&!gameOwner.blocksHome())launchGame(profile);});}catch(Exception error){ui.post(()->notice="Retry unavailable: "+RuntimeLog.safe(error.getMessage()));}});},250);}
    @Override protected void onStart(){super.onStart();lifecycle("onStart");}
    @Override protected void onStop(){lifecycle("onStop BEGIN");super.onStop();lifecycle("onStop RETURN");}
    private void runtimeActivityResult(int result,Intent data){lifecycle("runtime Activity result="+result+"; not itself exit evidence");if(result==RESULT_OK&&data!=null&&launchHistory!=null){String id=data.getStringExtra("spudzwareRetryInstance");if(launchHistory.id().equals(data.getStringExtra("launchSessionId"))&&launchHistory.info.optString("instanceId").equals(id))pendingRetry=id;else notice="Retry identity/session mismatch; no instance was launched.";}checkRuntimeOwnership("runtime Activity result");}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);pendingRetry=intent.getStringExtra("spudzwareRetryInstance")==null?"":intent.getStringExtra("spudzwareRetryInstance");lifecycle("onNewIntent action="+intent.getAction()+"; no runtime finish requested");checkRuntimeOwnership("onNewIntent");}
    @Override public void onTopResumedActivityChanged(boolean top){super.onTopResumedActivityChanged(top);lifecycle("onTopResumedActivityChanged "+top+"; no exit inferred");if(top)checkRuntimeOwnership("top resumed");}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);lifecycle("onWindowFocusChanged "+focus+"; no exit inferred");}
    @Override protected void onResume(){super.onResume();resumed=true;lifecycle("onResume");checkRuntimeOwnership("onResume");if(updater!=null)updater.resume();refreshAvailableStorage();if(!HOST_RENDER&&!busy&&!gameOwner.blocksHome()&&System.currentTimeMillis()-versionsCheckedAt>=600000)fetchVrChoices(false,false);if(audio!=null){audio.setGameLaunching(gameOwner.blocksHome());audio.setResumed(true);}if(startup!=null)startup.resume();refreshIntegrity(true);ui.removeCallbacks(tick);ui.post(tick);}
    @Override protected void onPause(){lifecycle("onPause BEGIN");resumed=false;ui.removeCallbacks(runtimeProbe);if(audio!=null)audio.setResumed(false);if(startup!=null)startup.pause();ui.removeCallbacks(tick);super.onPause();lifecycle("onPause RETURN");}
    @Override protected void onDestroy(){
        lifecycle("onDestroy BEGIN");
        if(!destroyQueued.compareAndSet(false,true)){super.onDestroy();return;}
        closed=true;closeRetirementTest();clearRuntimeDeath();if(supervisorRegistered){unregisterReceiver(sessionSupervisor);supervisorRegistered=false;}requestEpoch++;ui.removeCallbacksAndMessages(null);accountInput.clear();
        if(updater!=null)updater.close();
        if(startup!=null)startup.close(); // Marks closed immediately; socket cleanup is asynchronous.
        Runnable[] cleanup={()->{if(artwork!=null)artwork.close();},()->{if(audio!=null)audio.close();},
            this::cancelWork,()->{if(catalog!=null)catalog.close();},()->{if(services!=null)services.close();},()->{if(gameRuntime!=null)gameRuntime.close();},
            ()->worker.shutdownNow(),()->{if(auth!=null)auth.close();},()->{if(QuestRuntimeHost.blocksHome())try{if(!worker.awaitTermination(4,TimeUnit.SECONDS)||(auth!=null&&!auth.awaitClosed(4000)))throw new IllegalStateException("Launcher/account worker cleanup not complete");}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException(interrupted);}}};
        java.util.concurrent.Future<?> resources=net.spudzware.nativecore.AsyncCleanup.sequence("Quest activity resources",cleanup);
        java.util.concurrent.CompletableFuture<Void> xrStopped=new java.util.concurrent.CompletableFuture<>();
        stopVrHome(null);
        VR_LIFECYCLE.execute(()->{if(vrOwner==this)xrStopped.completeExceptionally(new IllegalStateException("Launcher XR release not confirmed"));else xrStopped.complete(null);});
        QuestRuntimeHost.homeCleanup(this,resources,xrStopped); // Never join the OpenXR thread on Android's main thread.
        if(panelBitmap!=null)panelBitmap.recycle();if(logo!=null)logo.recycle();super.onDestroy();lifecycle("onDestroy RETURN");
    }
}
