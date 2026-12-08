package net.spudzware.nativecore.runtime;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** QCXR-inspired process ownership; does not implement or replace a graphics provider. */
public final class QuestRuntimeHost {
    public static final String FLAG="questcraftRuntimeHost", META="spudzware.quest.runtimeHostAvailable";
    public static final String ACTIVITY="net.spudzware.launcher.quest.QuestHostRuntimeActivity";
    public static final String EXTRA="spudzwareQuestRuntimeHost", PID="questRuntimeHostPid";
    public static final String DEFAULT_META="spudzware.quest.runtimeHostDefault", DEFAULT_ACTIVATION="questRuntimeHostDefaultActivation";
    private static final String PACKAGE="net.spudzware.launcher.quest";
    private static final Ownership OWNER=new Ownership();
    private static final List<Home> HOMES=new ArrayList<>();
    private static final android.os.Handler MAIN=new android.os.Handler(android.os.Looper.getMainLooper());
    private static final java.util.concurrent.atomic.AtomicBoolean RETIRING=new java.util.concurrent.atomic.AtomicBoolean();
    private QuestRuntimeHost() {}

    /** Session-scoped, monotonic ownership. A launcher PID alone is never a game-liveness test. */
    public static final class Ownership {
        private String session=""; private boolean entered,returned,clean;
        public synchronized void reserve(String id)throws IOException {
            if(id==null||id.isEmpty()||blocksHome())throw new IOException("Host already owns a runtime; a fresh application process is required");
            session=id;returned=false;clean=false;
        }
        public synchronized boolean owns(String id){return !session.isEmpty()&&session.equals(id);}
        public synchronized boolean blocksHome(){return entered||!session.isEmpty();}
        public synchronized void enter(String id)throws IOException {
            if(!owns(id)||entered)throw new IOException("Host JVM re-entry or session mismatch refused");entered=true;
        }
        public synchronized void cancel(String id){if(owns(id)&&!entered)session="";}
        public synchronized void returned(String id){if(owns(id)&&entered)returned=true;}
        public synchronized void cleaned(String id,boolean complete){if(!owns(id))return;clean=complete;if(complete&&!entered)session="";}
        public synchronized boolean canRetire(String id){return owns(id)&&entered&&returned&&clean;}
    }

    public static boolean selection(JSONObject config)throws IOException {
        Object value=config.opt(FLAG);
        if(value!=null&&value!=JSONObject.NULL&&!(value instanceof Boolean))throw new IOException(FLAG+" must be boolean");
        if(!Boolean.TRUE.equals(value))return false;
        if(!"baseline".equals(config.optString("profile","baseline")))throw new IOException("Runtime host requires baseline configuration");
        // Do not silently combine this architecture with old surface/color/EGL interventions.
        for(Iterator<String> it=config.keys();it.hasNext();){String key=it.next();
            if(!key.equals("profile")&&!key.equals(FLAG))throw new IOException("Isolated runtime host refuses concurrent diagnostic key: "+key);
        }
        return true;
    }
    /** Normal-Play default is an APK contract, never a silent rewrite of saved settings. */
    public static boolean resolve(JSONObject config,boolean normalDefault)throws IOException {
        if(!normalDefault)return selection(config);
        Object value=config.opt(FLAG);
        if(value!=null&&value!=JSONObject.NULL&&!(value instanceof Boolean))throw new IOException(FLAG+" must be boolean");
        if(Boolean.FALSE.equals(value))return false; // Explicit compatibility rollback, not the default.
        if(!"baseline".equals(config.optString("profile","baseline")))throw new IOException("Normal Quest loading requires the baseline native profile");
        for(Iterator<String> it=config.keys();it.hasNext();){String key=it.next();
            if(key.equals("surfaceLifetimeTest")){
                if(!(config.opt(key) instanceof Boolean))throw new IOException("surfaceLifetimeTest must be boolean");
            }else if(!key.equals("profile")&&!key.equals(FLAG))throw new IOException("Normal loading refuses concurrent diagnostic key: "+key);
        }
        return true;
    }
    public static boolean normalDefault(Context context)throws Exception {
        if(!PACKAGE.equals(context.getPackageName()))return false;
        ApplicationInfo app=context.getPackageManager().getApplicationInfo(PACKAGE,PackageManager.GET_META_DATA);
        return app.metaData!=null&&app.metaData.getBoolean(DEFAULT_META,false);
    }
    public static boolean requested(Context context)throws Exception {
        if(!PACKAGE.equals(context.getPackageName()))return false;
        File root=context.getFilesDir().getCanonicalFile(),file=new File(root,"quest-native-diagnostics.json");
        if(!file.getCanonicalFile().equals(file.getAbsoluteFile()))throw new IOException("Host config is not app-private");
        ApplicationInfo app=context.getPackageManager().getApplicationInfo(PACKAGE,PackageManager.GET_META_DATA);
        boolean normal=app.metaData!=null&&app.metaData.getBoolean(DEFAULT_META,false);
        JSONObject config=file.isFile()?QuestNativeDiagnostics.readConfig(file):new JSONObject();
        if(!resolve(config,normal))return false;
        if((app.flags&ApplicationInfo.FLAG_DEBUGGABLE)==0||app.metaData==null||!app.metaData.getBoolean(META,false)||!app.metaData.getBoolean("spudzware.quest.nativeDiagnostics",false))throw new IOException("APK has no runtime-host development capability");
        ActivityInfo entry=context.getPackageManager().getActivityInfo(new ComponentName(PACKAGE,ACTIVITY),0);
        if(!entry.enabled||entry.exported||!PACKAGE.equals(entry.processName))throw new IOException("Host entry must be private and in the application process");
        return true;
    }
    public static void route(Context context,Intent intent){
        try{if(requested(context))intent.setClassName(PACKAGE,ACTIVITY).putExtra(EXTRA,true).putExtra(DEFAULT_ACTIVATION,normalDefault(context));}
        catch(Exception error){throw new IllegalStateException("Runtime host refused: "+error.getMessage(),error);}
    }
    public static boolean isSession(JSONObject info){return info!=null&&info.optBoolean(FLAG,false);}
    public static boolean blocksHome(){return OWNER.blocksHome();}
    public static boolean owns(String id){return OWNER.owns(id);}
    public static void dispatch(Intent intent,LaunchSession session)throws Exception {
        boolean selected=intent.getBooleanExtra(EXTRA,false);
        boolean component=intent.getComponent()!=null&&ACTIVITY.equals(intent.getComponent().getClassName());
        if(selected!=component)throw new IOException("Host component/selection mismatch");
        if(!selected)return;
        OWNER.reserve(session.id());
        try{session.info.put(FLAG,true).put(PID,android.os.Process.myPid()).put("runtimeHostStatus","EXPERIMENTAL").put(DEFAULT_ACTIVATION,intent.getBooleanExtra(DEFAULT_ACTIVATION,false));
            session.fact("QUEST_RUNTIME_HOST_DISPATCH","sameProcess=true sameActivity=false launcherPid="+android.os.Process.myPid()+" activation="+(session.info.optBoolean(DEFAULT_ACTIVATION)?"NORMAL_PLAY_DEFAULT":"EXPLICIT_OPT_IN")+" rendererChanged=false visibilityVerified=false");
        }catch(Exception failure){OWNER.cancel(session.id());throw failure;}
    }
    public static void cancelDispatch(LaunchSession session){if(session!=null&&isSession(session.info))OWNER.cancel(session.id());}
    /** Exact session registry lookup, independent of the survival of the application PID. */
    public static boolean ownsRecordedAttempt(JSONObject info){return isSession(info)&&OWNER.owns(info.optString("sessionId"));}
    public static String identityProblem(boolean selected,boolean recorded,int expected,int actual,String process,String pkg,String component){
        if(selected!=recorded)return "intent/session selection mismatch";
        if(!selected)return ACTIVITY.equals(component)?"unselected host entry":"";
        if(!PACKAGE.equals(pkg)||!pkg.equals(process))return "not the Quest application process";
        if(expected<=0||expected!=actual)return "launcher/runtime process mismatch";
        return ACTIVITY.equals(component)?"":"wrong runtime component";
    }
    public static void verifyRuntime(Activity activity,LaunchSession session)throws Exception {
        boolean selected=activity.getIntent().getBooleanExtra(EXTRA,false);
        String problem=identityProblem(selected,isSession(session.info),session.info.optInt(PID),android.os.Process.myPid(),Application.getProcessName(),activity.getPackageName(),activity.getClass().getName());
        if(!problem.isEmpty())throw new IOException(problem);
        if(selected!=requested(activity))throw new IOException("Runtime host configuration changed after dispatch");
        if(selected&&(session.info.optBoolean(DEFAULT_ACTIVATION)!=activity.getIntent().getBooleanExtra(DEFAULT_ACTIVATION,false)||session.info.optBoolean(DEFAULT_ACTIVATION)!=normalDefault(activity)))throw new IOException("Runtime host default activation does not match this APK/attempt");
        if(selected){if(!OWNER.owns(session.id()))throw new IOException("No matching host dispatch reservation");
            session.fact("QUEST_RUNTIME_HOST_ATTACHED","sameProcess=true launcherPid="+session.info.getInt(PID)+" runtimePid="+android.os.Process.myPid()+" task="+activity.getTaskId()+" status=EXPERIMENTAL");}
    }
    public static void verifyConfig(JSONObject config,LaunchSession session)throws Exception {
        if(resolve(config,session.info.optBoolean(DEFAULT_ACTIVATION,false))!=isSession(session.info))throw new IOException("Runtime host selection changed before JVM entry");
    }
    public static JSONObject profile(Context context)throws Exception {
        try(InputStream in=context.getAssets().open("quest-runtime-host-profile.json");ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] buf=new byte[2048];int n;while((n=in.read(buf))!=-1){if(n==0||out.size()+n>16384)throw new IOException("Invalid host profile size");out.write(buf,0,n);}
            return new JSONObject(out.toString("UTF-8"));
        }
    }
    public static void validateStack(JSONObject profile,JSONObject instance,JSONObject receipt)throws Exception {
        if(!"EXPERIMENTAL".equals(profile.getString("status"))||profile.optBoolean("physicalVisibilityVerified",true))throw new IOException("Host profile must remain physically unverified");
        JSONObject j=receipt.getJSONObject("profile"),recipe=receipt.getJSONObject("questRecipe"),vr=recipe.getJSONObject("questVivecraft"),loader=receipt.getJSONObject("loaderMetadata");
        for(JSONObject selected:new JSONObject[]{instance,recipe}){
            if(!profile.getString("minecraftVersion").equals(selected.getString("minecraftVersion"))||!profile.getString("loaderVersion").equals(selected.getString("loaderVersion")))throw new IOException("Host candidate admits only the recorded playable version combination");
        }
        if(!profile.getString("minecraftVersion").equals(receipt.getString("minecraftVersion"))||!"fabric".equals(instance.getString("loader"))||!"fabric".equals(recipe.getString("loaderType"))||!profile.getString("loaderVersion").equals(loader.getString("spudzwareLoaderVersion"))
            ||j.getInt("javaMajor")!=profile.getInt("javaMajor")||!j.getBoolean("quest")||!"arm64-v8a".equals(j.getString("abi"))||!"GLFW".equals(j.getString("windowSystem"))
            ||!profile.getString("nativeGeneration").equals(receipt.getString("nativeGeneration"))||!profile.getString("vivecraftVersion").equals(vr.getString("version"))||!profile.getString("vivecraftSha256").equals(vr.getString("checksum"))||!profile.getString("vivecraftReleaseTagRevision").equals(vr.getString("sourceRevision"))
            ||!"MobileGlues".equals(recipe.getJSONObject("questRenderer").getString("name")))throw new IOException("Host candidate runtime, loader, graphics or Vivecraft pin mismatch");
    }
    public static void verifyStack(Context context,LaunchSession session,JSONObject instance,JSONObject receipt)throws Exception {
        if(!isSession(session==null?null:session.info))return;
        JSONObject baseline=profile(context);
        if(!baseline.getString("minecraftVersion").equals(instance.getString("minecraftVersion"))
            ||!"fabric".equals(instance.optString("loader"))||!baseline.getString("loaderVersion").equals(instance.optString("loaderVersion"))){
            JSONObject metadata=RuntimeFiles.object(new File(receipt.getString("metadataPath")));
            QuestHostVersionAdmission.validate(session.info,instance,receipt,RuntimeManifest.load(context),metadata);
            session.fact("QUEST_RUNTIME_HOST_PROFILE","recordedPlayableCombination=false exactExperimentalRecipe=true physicalVisibilityVerified=false Java="+receipt.getJSONObject("profile").getInt("javaMajor")+" nativeGeneration="+receipt.getString("nativeGeneration")+" rendererChanged=false");
            return;
        }
        validateStack(baseline,instance,receipt);
        session.fact("QUEST_RUNTIME_HOST_PROFILE","recordedPlayableCombination=true hostProfile=EXPERIMENTAL physicalVisibilityVerified=false Java=21 nativeGeneration=ANDROID_GLFW_LWJGL33 rendererChanged=false");
    }
    public static void beforeJvm(LaunchSession session)throws Exception {if(session!=null&&isSession(session.info)){OWNER.enter(session.id());session.fact("QUEST_RUNTIME_HOST_JVM_ENTRY","oneJVMPerProcess=true pid="+android.os.Process.myPid());}}

    private static final class Home {
        final WeakReference<Activity> activity; final CompletableFuture<Void> cleaned=new CompletableFuture<>();
        Home(Activity value){activity=new WeakReference<>(value);}
    }
    public static synchronized void registerHome(Activity activity){HOMES.add(new Home(activity));}
    public static synchronized void homeCleanup(Activity activity,Future<?> resources,CompletableFuture<Void> xrStopped){
        Home found=null;for(Home h:HOMES)if(h.activity.get()==activity){found=h;break;}if(found==null)return;final Home home=found;
        net.spudzware.nativecore.AsyncCleanup.execute("runtime host home cleanup receipt",()->{
            try{resources.get(8,TimeUnit.SECONDS);xrStopped.get(8,TimeUnit.SECONDS);home.cleaned.complete(null);}
            catch(Exception failure){home.cleaned.completeExceptionally(failure);}
        });
    }
    public static void jliReturned(LaunchSession session){if(session!=null&&isSession(session.info)){OWNER.returned(session.id());maybeRetire(session);}}
    public static void runtimeCleanup(LaunchSession session,boolean complete){if(session!=null&&isSession(session.info)){OWNER.cleaned(session.id(),complete);maybeRetire(session);}}
    private static void maybeRetire(LaunchSession session){
        if(!OWNER.canRetire(session.id())||!RETIRING.compareAndSet(false,true))return;
        net.spudzware.nativecore.AsyncCleanup.execute("returned Quest host retirement",()->{
            try{
                final List<Home> homes;synchronized(QuestRuntimeHost.class){homes=new ArrayList<>(HOMES);}
                if(homes.isEmpty())throw new IOException("No launcher cleanup receipt available");
                MAIN.post(()->{for(Home h:homes){Activity a=h.activity.get();if(a!=null&&!a.isFinishing())a.finish();}});
                for(Home h:homes)h.cleaned.get(10,TimeUnit.SECONDS);
                if(!OWNER.canRetire(session.id())||!PACKAGE.equals(Application.getProcessName())||session.info.optInt(PID)!=android.os.Process.myPid())throw new IOException("Host retirement ownership changed");
                session.fact("QUEST_RUNTIME_HOST_RETURN_CLEAN","actualJliReturn=true gameCleanupComplete=true launcherCleanupComplete=true; reopen launcher for a fresh JVM");
                android.os.Process.killProcess(android.os.Process.myPid());
            }catch(Exception refused){android.util.Log.e("SPUDZWARE-HOST","Host retirement refused; no JVM restart or process kill",refused);try{session.fact("QUEST_RUNTIME_HOST_RETIRE_REFUSED",RuntimeLog.safe(refused.getMessage()));}catch(Exception ignored){}}
        });
    }
}
