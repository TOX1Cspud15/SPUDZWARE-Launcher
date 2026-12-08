package net.spudzware.nativecore.runtime;
import android.app.*;import android.content.*;import android.graphics.Color;import android.os.*;import android.view.*;import android.widget.*;
import net.spudzware.nativecore.*;import org.json.*;import org.lwjgl.glfw.CallbackBridge;
import java.io.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;
/** Real JLI game entry; default process isolation remains unless the optional Quest host is selected. */
public class RuntimeGameActivity extends Activity implements SurfaceHolder.Callback {
    public static Intent intent(Context c,String id,boolean quest){Intent intent=new Intent(c,RuntimeGameActivity.class).putExtra("instanceId",id).putExtra("quest",quest);if(quest){QuestRuntimeHost.route(c,intent);intent.setAction(Intent.ACTION_MAIN).addCategory("com.oculus.intent.category.VR");}return intent;}
    private final Handler ui=new Handler(Looper.getMainLooper());private final ExecutorService worker=Executors.newSingleThreadExecutor();private final AtomicBoolean started=new AtomicBoolean(),failed=new AtomicBoolean();
    private MicrosoftAuth auth;private SecureVault vault;private SpudzwareMinecraftRuntime runtime;private NativeInstances instances;private SurfaceView surface;private TextView status;private GameInput input;private PhoneGamepad phoneGamepad;private PhoneControllerUi phoneControllerUi;private GameRunState run;private RuntimeLog log;private JSONObject instance;private boolean quest,firstFrame;private volatile boolean closed,nativeReady;private int width,height;private float touchX,touchY;
    private RuntimeLoadingPresentation phoneLoading;
    private RuntimeLease cacheLease,instanceLease;private FrameLayout runtimeRoot;private int handoffParentWitness=Integer.MIN_VALUE;
    private volatile String lastLifecycleEvent="onCreate";private volatile LaunchSession launchSession;private LaunchConsoleView launchConsole;private QuestLaunchPresenter launchPresenter;private volatile JSONObject launchSnapshot=new JSONObject();
    private final ScheduledExecutorService evidenceWorker=Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"SPUDZWARE-launch-evidence");t.setDaemon(true);return t;});private ScheduledFuture<?> livePoll;
    private final Object launchEntryGate=new Object();
    private static final AtomicBoolean QUEST_PROCESS_BUSY=new AtomicBoolean();private volatile boolean ownsQuestProcess;
    private final AtomicBoolean cancelPreparing=new AtomicBoolean();private static final AtomicBoolean JVM_ATTEMPTED=new AtomicBoolean();private volatile long lastValidationLog;
    private void evidence(Runnable action){try{evidenceWorker.execute(action);}catch(RejectedExecutionException ignored){/* Activity cleanup already closed this queue. */}}
    private void fact(String type,String detail){LaunchSession session=launchSession;if(session!=null)try{session.fact(type,detail);}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Cannot persist launch stage",error);}}
    private void startLivePoll(){ scheduleLivePoll(0); }
    private void scheduleLivePoll(long delay){ livePoll=evidenceWorker.schedule(()->{
        if(closed||launchSession==null)return;
        try{JSONObject visual=new JSONObject(RuntimeNativeBridge.xrVisualSnapshot());if(QuestSurfaceLifetimeTest.enabled())offerSurfaceLifetimeSnapshot(visual);launchSession.visual(visual);JSONObject next=launchSession.refresh();launchSnapshot=next;
            boolean idle=next.optString("state").equals("RUNNING");
            ui.post(()->{if(!closed){if(!idle&&launchConsole!=null){launchConsole.render(next);if(next.optBoolean("terminal"))launchConsole.setVisibility(View.VISIBLE);}if(!idle&&launchPresenter!=null)launchPresenter.render(next);}});
            scheduleLivePoll(idle?2500:500);
        }catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Live evidence read failed",error);scheduleLivePoll(2500);}
    },delay,TimeUnit.MILLISECONDS); }
    private void restoreAccount(){MicrosoftAuth.Listener listener=state->ui.post(()->accountRestored(state));auth=quest?MicrosoftAuth.forQuest(vault,listener):MicrosoftAuth.forPhone(vault,listener);auth.restore();}
    private void accountRestored(MicrosoftAuth.Snapshot state){
        if(closed)return;
        if(quest){recordQuestStartup("AUTH_CALLBACK",state);if(started.get()||failed.get()||cancelPreparing.get())return;String problem=QuestStartupGate.terminalAccountFailure(state.status,state.ready(),state.javaOwned,state.profileVerified,state.sessionExpiresAt>System.currentTimeMillis());if(problem!=null){failure(problem,-1);return;}}
        if(!quest&&!started.get()){
            if(status!=null)status.setText(PhoneLaunchStatus.text(state));
            android.util.Log.i("SPUDZWARE-PHONE-START", "Account gate: "+state.status+" / "+MicrosoftAuth.stageName(state.stage));
            if(PhoneLaunchStatus.terminal(state)){failure(PhoneLaunchStatus.text(state)+"\nReturn to Account to retry the saved session or reconnect.",-1);return;}
        }
        if(state.ready())maybeStart("AUTH_READY");
    }
    private JSONObject questStartupSnapshot(String trigger){return questStartupSnapshot(trigger,null);}
    private JSONObject questStartupSnapshot(String trigger,MicrosoftAuth.Snapshot observedAccount){
        boolean surfaceValid=false;String surfaceReadiness="MISSING_VIEW";
        try{if(surface!=null){SurfaceHolder holder=surface.getHolder();Surface current=holder==null?null:holder.getSurface();surfaceValid=current!=null&&current.isValid();surfaceReadiness=holder==null?"MISSING_HOLDER":current==null?"MISSING_SURFACE":surfaceValid?"VALID":"INVALID";}}
        catch(RuntimeException unavailable){surfaceReadiness="READ_FAILED";}
        try{MicrosoftAuth.Snapshot account=observedAccount!=null?observedAccount:auth==null?null:auth.snapshot();
            JSONObject gate=QuestStartupGate.snapshot(surface!=null,surfaceValid,width,height,account!=null,account==null?"restoring":account.status,account!=null&&account.ready(),account!=null&&account.microsoftConnected,account!=null&&account.javaOwned,account!=null&&account.profileVerified,account!=null&&account.sessionExpiresAt>System.currentTimeMillis(),closed,cancelPreparing.get(),started.get(),failed.get()).put("trigger",trigger).put("surfaceReadiness",surfaceReadiness);
            return QuestStartupGate.accountProgress(gate,account==null?"idle":account.stage,account==null?"":account.problem,account==null?null:account.stageResults.get(MicrosoftAuth.stageName(account.stage)));
        }catch(JSONException impossible){throw new IllegalStateException("Cannot describe Quest startup prerequisites",impossible);}
    }
    private JSONObject recordQuestStartup(String trigger){return recordQuestStartup(trigger,null);}
    private JSONObject recordQuestStartup(String trigger,MicrosoftAuth.Snapshot observedAccount){
        JSONObject gate=questStartupSnapshot(trigger,observedAccount);if(!quest)return gate;final String detail=QuestStartupGate.label(gate);android.util.Log.i("SPUDZWARE-STARTUP",gate.toString());
        final LaunchSession session=launchSession;if(session!=null)evidence(()->{try{session.fact(new JSONObject(gate.toString()).put("type","STARTUP_GATE").put("detail",detail));if(!gate.optBoolean("workerQueued")&&!gate.optBoolean("closed")&&!gate.optBoolean("cancelled")&&!gate.optBoolean("failed"))session.fact("RUNTIME_PREPARE",detail);}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Startup prerequisite evidence unavailable",error);}});
        if(status!=null&&!started.get()&&!closed&&!failed.get())status.setText(detail);return gate;
    }
    private List<String> credentials()throws Exception{List<String> result=new ArrayList<>();JSONObject saved=vault.read();if(saved!=null)for(String key:new String[]{"accessToken","access","refresh","refreshToken","token","minecraft"})if(!saved.optString(key).isEmpty())result.add(saved.optString(key));return result;}
    private void cancelled()throws Exception{if(cancelPreparing.get()||closed)throw new InterruptedIOException("Launch preparation cancelled by user.");}
    private RuntimeMainThreadProbe mainProbe;
    private volatile boolean questSuspended,questXrLost,questTakeover,quitSessionRequested,resumePending;
    private volatile String jliState="NOT_STARTED",finishReason="NONE";private volatile int openxrFlags,stereoFrames;
    private String lifecycleState(){return "jli="+jliState+" started="+started.get()+" closed="+closed+" nativeReady="+nativeReady+" openxrFlags="+openxrFlags+" stereoFrames="+stereoFrames+" finishReason="+finishReason+" finishing="+isFinishing()+" changingConfig="+isChangingConfigurations()+" task="+getTaskId()+" intentFlags=0x"+Integer.toHexString(getIntent()==null?0:getIntent().getFlags());}
    private void lifecycle(String event){lastLifecycleEvent=event;if(mainProbe!=null)mainProbe.phase(event);RuntimeLifecycleLog.event(this,event,lifecycleState());final String detail=event+" "+lifecycleState();evidence(()->{LaunchSession session=launchSession;if(session!=null)session.lifecycle("RuntimeActivity",detail);});}
    private static final ExecutorService NATIVE_LIFECYCLE=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"SPUDZWARE-runtime-surface");t.setDaemon(true);return t;});
    private void surfaceWork(String reason,Runnable action){NATIVE_LIFECYCLE.execute(()->{try{RuntimeShutdown.step(reason,action);}catch(Throwable error){android.util.Log.e("SPUDZWARE-LIFECYCLE","Native lifecycle operation failed: "+reason,error);}});}
    private final AtomicBoolean inputTickPending=new AtomicBoolean();
    private final AtomicBoolean shutdownQueued=new AtomicBoolean();
    private final Runnable watchdog=()->{if(!closed&&!firstFrame)failure("Startup reached its 180-second limit. Open Runtime to inspect logs or repair components.",-2);};
    private final Runnable questStartupWatchdog=()->{if(quest&&!closed&&!started.get()&&!failed.get()&&!cancelPreparing.get()){JSONObject gate=recordQuestStartup("PRE_WORKER_TIMEOUT");failure("Minecraft startup worker was not queued within 180 seconds. Last startup gate: "+QuestStartupGate.label(gate)+". Return to the launcher and export this launch's logs.",-3);}};
    private void armQuestStartupWatchdog(){if(quest&&!closed&&!started.get()&&!failed.get()&&!cancelPreparing.get()){ui.removeCallbacks(questStartupWatchdog);ui.postDelayed(questStartupWatchdog,180000);}}
    private final Runnable controllerTick=new Runnable(){public void run(){if(!closed&&nativeReady){if(inputTickPending.compareAndSet(false,true))net.spudzware.nativecore.AsyncCleanup.execute("controller look",()->{try{if(!closed&&nativeReady){if(phoneGamepad!=null){if(firstFrame)phoneGamepad.tick(width,height,CallbackBridge.grabbing);}else input.lookTick();}}finally{inputTickPending.set(false);}});ui.postDelayed(this,16);}}};
    @Override public void onCreate(Bundle state){super.onCreate(state);lifecycle("onCreate BEGIN");getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);quest=getIntent().getBooleanExtra("quest",false);if(quest)mainProbe=new RuntimeMainThreadProbe(ui);instances=new NativeInstances(this);vault=new SecureVault(this);
        if(!quest){try{instance=instances.get(getIntent().getStringExtra("instanceId"));runtime=new SpudzwareMinecraftRuntime(this,instances,false);run=new GameRunState(runtime.runtimeDirectory(instance));}catch(Exception e){failure(e.getMessage(),-1);return;}}
        FrameLayout root=new FrameLayout(this);runtimeRoot=root;root.setBackgroundColor(Color.BLACK);surface=new SurfaceView(this);surface.getHolder().addCallback(this);surface.setFocusableInTouchMode(true);root.addView(surface,new FrameLayout.LayoutParams(-1,-1));status=new TextView(this);status.setText("Checking the selected runtime…\nExperimental Minecraft launch");status.setTextColor(Color.WHITE);status.setTextSize(18);status.setGravity(Gravity.CENTER);root.addView(status,new FrameLayout.LayoutParams(-1,-1));if(quest){launchConsole=new LaunchConsoleView(this,this::launchAction);root.addView(launchConsole,new FrameLayout.LayoutParams(-1,-1));}setContentView(root);input=new GameInput();

        surface.setOnTouchListener((v,event)->{if(!nativeReady||!firstFrame)return true;int a=event.getActionMasked();if(a==MotionEvent.ACTION_DOWN){touchX=event.getX();touchY=event.getY();if(!CallbackBridge.grabbing){input.absolute(touchX,touchY);input.mouse(0,true);}}else if(a==MotionEvent.ACTION_MOVE){if(CallbackBridge.grabbing)input.cursor(event.getX()-touchX,event.getY()-touchY);else input.absolute(event.getX(),event.getY());touchX=event.getX();touchY=event.getY();}else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)input.mouse(0,false);return true;});
        surface.setOnCapturedPointerListener((v,event)->{if(!nativeReady)return false;input.cursor(event.getX(),event.getY());if(event.getActionMasked()==MotionEvent.ACTION_BUTTON_PRESS||event.getActionMasked()==MotionEvent.ACTION_BUTTON_RELEASE){int button=event.getActionButton()==MotionEvent.BUTTON_SECONDARY?1:0;input.mouse(button,event.getActionMasked()==MotionEvent.ACTION_BUTTON_PRESS);}return true;});
        if(!quest){PhoneTouchState.clear();TouchGameOverlay hud=new TouchGameOverlay(this,input,this::stop);hud.setVisibility(View.GONE);hud.setTag("hud");root.addView(hud,new FrameLayout.LayoutParams(-1,-1));phoneGamepad=new PhoneGamepad(PhoneGamepad.output(input),InputDevice::getDevice,PhoneGamepadProfile.load(this));phoneControllerUi=new PhoneControllerUi(this,hud,()->firstFrame&&!closed,input,phoneGamepad);}
        if(!quest)phoneLoading=RuntimeLoadingPresentation.phone(this,root,status,instance,false);
        CallbackBridge.grabListener=value->ui.post(()->{if(!closed&&surface!=null){if(value)surface.requestPointerCapture();else surface.releasePointerCapture();}});
        if(quest){armQuestStartupWatchdog();worker.execute(()->{try{cancelled();instance=instances.get(getIntent().getStringExtra("instanceId"));runtime=new SpudzwareMinecraftRuntime(this,instances,true);String requested=getIntent().getStringExtra("launchSessionId");launchSession=LaunchSession.open(instances.directory(instance.getString("id")),requested,credentials());if(!launchSession.info.optString("instanceId").equals(instance.getString("id")))throw new IOException("Launch session belongs to a different instance");QuestLaunchIdentity.runtime(getIntent(),instance,launchSession,getTaskId());QuestRuntimeHost.verifyRuntime(this,launchSession);launchSession.attachRuntime(android.os.Process.myPid());ui.post(()->recordQuestStartup("SESSION_ATTACHED"));launchSession.memory("RUNTIME_ACTIVITY_BOOTSTRAP");publishSession("ATTACHED");startLivePoll();if(!QUEST_PROCESS_BUSY.compareAndSet(false,true))throw new IOException("The previous Minecraft runtime still owns native resources. Wait for its cleanup or use the confirmed retry/stop action.");ownsQuestProcess=true;if(closed){QUEST_PROCESS_BUSY.set(false);throw new InterruptedIOException("Runtime Activity closed before native ownership");}cancelled();run=new GameRunState(runtime.runtimeDirectory(instance));
            try{QuestLaunchPresenter panel=(QuestLaunchPresenter)Class.forName("net.spudzware.launcher.quest.QuestLaunchUi").getConstructor(RuntimeGameActivity.class).newInstance(this);launchPresenter=panel;if(closed)panel.close();}catch(Throwable error){if(QuestRuntimeHost.isSession(launchSession.info))throw new IOException("Expected retained loading panel was not adopted; JVM startup refused",error);android.util.Log.e("SPUDZWARE-LAUNCH","Spatial launch panel unavailable; keeping live flat console",error);fact("RUNTIME_PREPARE","Spatial launch panel unavailable: "+RuntimeLog.safe(error.getMessage()));}cancelled();run.launchSession(launchSession.id());launchSession.lifecycle("RuntimeActivity",lastLifecycleEvent);launchSession.fact(new JSONObject().put("type","PROCESS_ALIVE"));ui.post(()->{if(!closed)restoreAccount();});}catch(Exception error){failure(error.getMessage(),-1);}});}else{restoreAccount();ui.postDelayed(watchdog,180000);}lifecycle("onCreate RETURN");
    }
    private void maybeStart(){maybeStart("START_CHECK");}
    private void maybeStart(String trigger){
        if(quest){if(!recordQuestStartup(trigger).optBoolean("startAllowed")||!started.compareAndSet(false,true))return;}
        else if(closed||surface==null||!surface.getHolder().getSurface().isValid()||width<=0||height<=0||auth==null||!auth.snapshot().ready()||!started.compareAndSet(false,true))return;
        if(!quest&&status!=null)status.setText("Checking selected runtime files…");
        worker.execute(()->{try{cancelled();if(quest)fact("STARTUP_WORKER_ENTER","Minecraft startup worker entered; Java initialization has not yet been reached");fact("VALIDATING","Checking instance and validating managed files");instanceLease=RuntimeLease.acquire(instances.directory(instance.getString("id")));cacheLease=RuntimeLease.acquire(runtime.cacheDirectory());JSONObject current=instances.get(instance.getString("id"));SpudzwareMinecraftRuntime.requireCompleteContent(current);JSONObject receipt=(quest?runtime.verify(current,phoneLaunchProgress()):runtime.verifyPhoneLaunch(current,phoneLaunchProgress()));cancelled();if(quest)QuestRuntimeHost.verifyStack(this,launchSession,current,receipt);if(quest&&launchSession!=null)launchSession.receipt(receipt.getString("generation"));fact("RUNTIME_PREPARE","Managed installation validation passed; resolving runtime");if(closed)throw new InterruptedIOException("Runtime activity closed before launch.");MinecraftSession session=MinecraftSession.from(auth.snapshot(),vault);List<String> secrets=new ArrayList<>();secrets.add(session.accessToken);if(quest){secrets.add(session.uuid);secrets.add(session.uuid.replaceFirst("^(.{8})(.{4})(.{4})(.{4})(.{12})$","$1-$2-$3-$4-$5"));}JSONObject stored=vault.read();if(stored!=null)secrets.add(stored.optString("refresh"));if(launchSession!=null)launchSession.addSecrets(secrets);log=new RuntimeLog(launchSession==null?new File(runtime.runtimeDirectory(current),"runtime.log"):launchSession.runtimeLog(),secrets);RuntimeLaunchPlan plan=new RuntimeLaunchPlan(current,receipt,instances,new File(getApplicationInfo().nativeLibraryDir),session,width,height,runtime.manifest,runtime.cacheDirectory(),getPackageName(),quest?null:getIntent().getStringExtra("quickPlayWorld"));if(quest&&launchSession!=null){for(int i=0;i<plan.arguments.length;i++)if(plan.arguments[i].equals("-XX:ErrorFile=/dev/null"))plan.arguments[i]="-XX:ErrorFile="+new File(launchSession.directory,"hs_err_pid%p.log");}if(launchSession!=null)launchSession.config(plan.redacted(session));log.chunk("SPUDZWARE "+getPackageManager().getPackageInfo(getPackageName(),0).getLongVersionCode()+" · experimental · "+current.optString("minecraftVersion")+" · "+current.optString("loader")+" "+current.optString("loaderVersion")+"\n"+plan.redacted(session)+"\n");
            if(quest)runtimeWindowSystem=plan.windowSystem;AndroidRuntimeEnvironment.prepare(this,plan.game);
            cancelled();fact("RUNTIME_PREPARE","Preparing Java "+receipt.getJSONObject("profile").getInt("javaMajor")+" ARM64 and native bridge");
            if(quest){RuntimeNativeBridge.load(this);RuntimeNativeBridge.surface(surface.getHolder().getSurface());RuntimeNativeBridge.resize(width,height);if(plan.windowSystem.equals("SDL3")){fact("RUNTIME_PREPARE","Initializing SDL native endpoints");QuestSdlRuntime.prepareNative(this,plan.lwjglNativeDir);}}
            CountDownLatch init=new CountDownLatch(1);AtomicReference<Throwable> error=new AtomicReference<>();ui.post(()->{try{if(closed||cancelPreparing.get())throw new IOException("Runtime activity closed before native initialization.");lifecycle("native UI binding BEGIN");
                if(quest){if(plan.windowSystem.equals("SDL3"))QuestSdlRuntime.prepareBinding(this,surface.getHolder().getSurface());}
                else{RuntimeNativeBridge.load(this);RuntimeNativeBridge.surface(surface.getHolder().getSurface());RuntimeNativeBridge.resize(width,height);if(plan.windowSystem.equals("SDL3"))QuestSdlRuntime.prepare(this,surface.getHolder().getSurface(),width,height,plan.lwjglNativeDir);}
                lifecycle("native UI binding RETURN");status.setText(quest?"Preparing Quest Minecraft runtime…":"Starting Minecraft…");
            }catch(Throwable e){error.set(e);}finally{init.countDown();}});
            if(!init.await(15,TimeUnit.SECONDS))throw new IOException("Native UI binding timed out; lifecycle diagnostics contain the UI stack.");if(error.get()!=null)throw new IOException("Native launch bridge failed: "+error.get().getClass().getSimpleName(),error.get());cancelled();
            if(quest&&plan.windowSystem.equals("SDL3"))QuestSdlRuntime.activateSurface(width,height);nativeReady=true;ui.post(controllerTick);
            if(quest){runtime.trimDiscretionaryMemory();receipt=null;if(launchSession!=null)launchSession.memory("VERIFIER_REFERENCES_RELEASED_BEFORE_JVM");}
            run.stage("JLI_STARTING");jliState="ENTERING";lifecycle("before JLI_Launch");fact("JVM_PREPARE","Starting the verified Java runtime");int code=RuntimeNativeBridge.launch(plan,log,launchSession,()->{synchronized(launchEntryGate){cancelled();if(quest&&!JVM_ATTEMPTED.compareAndSet(false,true))throw new IOException("This Minecraft process already entered a JVM. Stop its previous runtime before retrying; a JVM cannot be restarted inside the same process.");if(quest)QuestRuntimeHost.beforeJvm(launchSession);}});jliState="RETURNED code="+code;if(quest)QuestRuntimeHost.jliReturned(launchSession);lifecycle("JLI_Launch RETURN");reportRuntimeExit(code,false,"JLI_RETURN");
        }catch(Throwable e){if(cancelPreparing.get()){fact("CANCEL","Preparation cancelled; installed files preserved");ui.post(()->{if(!closed)launchAction(6206);});return;}jliState="LAUNCH_EXCEPTION";lifecycle("launch exception type="+e.getClass().getName());failure(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage(),-1);}});
        if(quest){ui.removeCallbacks(questStartupWatchdog);recordQuestStartup("WORKER_QUEUED");}
    }
    private RuntimeFiles.Progress phoneLaunchProgress(){return (stage,done,total)->{long now=System.currentTimeMillis();if(now-lastValidationLog>=500||done==total){lastValidationLog=now;fact("VALIDATING",stage);}ui.post(()->{if(!closed)status.setText(stage);});};}
    private volatile String runtimeWindowSystem="";
    private QuestSurfaceLifetimeTest surfaceLifetimeTest;private boolean surfaceLifetimeCreated;
    private String surfaceLifetimeRefusal(){
        if(!quest||!"GLFW".equals(runtimeWindowSystem)||QuestSdlRuntime.enabled)return "NOT_QUEST_GLFW_RUNTIME";
        if(closed||isFinishing()||isDestroyed()||quitSessionRequested||cancelPreparing.get()||failed.get())return "RUNTIME_CLOSING_OR_FAILED";
        if(!started.get()||!nativeReady||!firstFrame||!questTakeover||questSuspended||questXrLost||resumePending||!jliState.equals("ENTERING"))return "RUNTIME_NOT_LIVE_GAME_OWNER";
        if(!hasWindowFocus())return "ANDROID_WINDOW_NOT_FOCUSED";
        if(surface==null||runtimeRoot==null||surface.getParent()!=runtimeRoot)return "RUNTIME_VIEW_OWNER_CHANGED";
        return "";
    }
    private void offerSurfaceLifetimeSnapshot(JSONObject visual){
        ui.post(()->{if(closed||!quest||!QuestSurfaceLifetimeTest.enabled()||launchSession==null)return;
            if(!surfaceLifetimeCreated){surfaceLifetimeCreated=true;final String boundSession=launchSession.id();final int boundTask=getTaskId();surfaceLifetimeTest=new QuestSurfaceLifetimeTest(ui,new QuestSurfaceLifetimeTest.Owner(){
                public View surface(){return surface;}
                public String refusal(){if(launchSession==null||!boundSession.equals(launchSession.id())||boundTask!=getTaskId())return "ACTIVITY_SESSION_OR_TASK_CHANGED";return surfaceLifetimeRefusal();}
                public void record(JSONObject value){evidence(()->{try{launchSession.fact("ANDROID_SURFACE_LIFETIME_TEST",value.toString());}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Surface lifetime evidence unavailable",error);}});}
            },launchSession.id(),android.os.Process.myPid(),getTaskId());}
            surfaceLifetimeTest.observe(visual);
        });
    }
    private void surfaceLifetimeCallback(boolean recreated,boolean success){
        ui.post(()->{QuestSurfaceLifetimeTest test=surfaceLifetimeTest;if(test==null||closed)return;if(!success)test.abort("NATIVE_SURFACE_CALLBACK_FAILED");else if(recreated){if(surface!=null&&surface.getHolder().getSurface().isValid())test.restored();else test.abort("RECREATED_ANDROID_SURFACE_NOT_VALID");}else test.detached();});
    }
    public void onGameFrame(){ui.post(()->{if(closed||firstFrame)return;if(quest&&(openxrFlags&3)!=3){evidence(()->fact("FRAMEBUFFER_READY","Game framebuffer created; waiting for Minecraft OpenXR stereo frames"));return;}firstFrame=true;ui.removeCallbacks(watchdog);if(phoneLoading!=null)phoneLoading.gameFrame();status.setVisibility(View.GONE);if(launchConsole!=null)launchConsole.setVisibility(View.GONE);evidence(()->fact("GAME_FRAME","Minecraft game frames observed; headset menu acceptance still required"));View hud=((FrameLayout)surface.getParent()).findViewWithTag("hud");if(hud!=null){if(phoneControllerUi!=null)phoneControllerUi.refresh();else hud.setVisibility(View.VISIBLE);}try{run.frame();}catch(Exception ignored){}if(log!=null)log.chunk("First EGL swap observed. Minecraft gameplay/headset acceptance remains unverified.\n");});}
    /** Called only by the OpenXR forwarding layer after successful runtime calls. */
    public void onOpenXRProgress(int flags,int stereoFrames){
        if(closed)return;if(openxrFlags!=flags){android.util.Log.i("SPUDZWARE-OPENXR","progress flags="+flags+" stereoFrames="+stereoFrames);openxrFlags=flags;evidence(()->{try{if(launchSession!=null)launchSession.fact(new JSONObject().put("type","OPENXR_PROGRESS").put("flags",flags).put("frames",stereoFrames));}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","OpenXR fact unavailable",error);}});}this.stereoFrames=stereoFrames;try{if(run!=null)run.openxr(flags,stereoFrames);}catch(Exception ignored){}
        if((flags&3)==3&&stereoFrames>=30){onGameFrame();if(log!=null)log.chunk("OpenXR GLES session: at least30 qualified visible-session stereo submissions. Controller pose flags are separate; physical menu/input acceptance remains required.\n");}
    }
    public void onNativeExit(int code,boolean signal){jliState=(signal?"NATIVE_SIGNAL ":"JVM_EXIT_HOOK ")+code;lifecycle("native terminal callback");reportRuntimeExit(code,signal,signal?"NATIVE_SIGNAL":"JVM_EXIT_HOOK");}
    private void reportRuntimeExit(int code,boolean signal,String source){if(closed)return;evidence(()->{try{if(launchSession!=null)launchSession.fact(new JSONObject().put("type",signal?"NATIVE_SIGNAL":source.equals("JLI_RETURN")?"JLI_RETURN":"JVM_EXIT").put("code",code));}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Exit evidence write failed",error);}});try{if(run!=null)run.exited(code,signal,source);}catch(Exception ignored){}if(log!=null)log.chunk(source+": "+code+"\n");if(code==0&&!signal){publishSession("NORMAL_EXIT");ui.post(()->stop("JLI_RETURN"));}else {publishSession("CRASH");failure(signal?"Minecraft runtime received native signal "+code+". Open Runtime Logs for the captured output.":(source.equals("JLI_RETURN")?"JLI_Launch returned ":"The JVM exit hook reported ")+code+". Open Runtime Logs for the first exception and launch details.",code);}}
    private void failure(String message,int code){
        if(closed||!failed.compareAndSet(false,true))return;
        if(quest)ui.removeCallbacks(questStartupWatchdog);
        final String safe=RuntimeLog.safe(message==null?"Runtime launch failed.":message);
        net.spudzware.nativecore.AsyncCleanup.execute("runtime failure evidence",()->{
            if(closed)return;if(log!=null)log.chunk("SPUDZWARE launch failure: "+safe+"\n");
            if(launchSession!=null&&!launchSnapshot.optBoolean("terminal")&&code<0)fact("PREPARATION_FAILED",safe);
            try{if(run!=null)run.failed(code==-3?"STARTUP_GATE_TIMEOUT":code==-2?"JVM_LAUNCH_STALL":"LAUNCH_EXCEPTION",safe);}catch(Exception error){android.util.Log.e("SPUDZWARE-LIFECYCLE","Failure record unavailable",error);}
            String details="";
            try{if(instance!=null&&runtime!=null){File file=new File(runtime.runtimeDirectory(instance),"runtime.log");if(file.isFile()){String text=new String(java.nio.file.Files.readAllBytes(file.toPath()),java.nio.charset.StandardCharsets.UTF_8);details="\n\n"+RuntimeDiagnostics.excerpt(text,code<0?null:code);if(details.length()>2000)details=details.substring(0,2000)+"\nOpen Runtime Logs for full details.";}}}catch(Exception error){android.util.Log.w("SPUDZWARE-LIFECYCLE","Exception excerpt unavailable",error);}
            final String display=safe+details;
            ui.post(()->{ui.removeCallbacks(watchdog);if(closed||isFinishing())return;if(phoneLoading!=null)phoneLoading.failed();if(quest&&launchConsole!=null){launchConsole.setVisibility(View.VISIBLE);return;}new AlertDialog.Builder(this).setTitle("Minecraft could not start").setMessage(display).setCancelable(false).setPositiveButton("Return to launcher",(d,w)->stop("ACKNOWLEDGED_FAILURE")).show();});
        });
    }
    private void stop(){requestSessionQuit();}
    private void stop(String reason){finishReason=reason;RuntimeLifecycleLog.request(this,"return to launcher",reason,lifecycleState());
        final GameRunState record=run;net.spudzware.nativecore.AsyncCleanup.execute("runtime return evidence",()->{try{if(record!=null)record.returnRequested(reason);}catch(Exception error){android.util.Log.e("SPUDZWARE-LIFECYCLE","Return reason could not be persisted",error);}});
        beginShutdown();if(Looper.myLooper()==Looper.getMainLooper())finish();else ui.post(this::finish);}
    @Override public void onTrimMemory(int level){super.onTrimMemory(level);if(quest)evidence(()->{if(runtime!=null)runtime.trimDiscretionaryMemory();if(launchSession!=null)launchSession.memory("TRIM_"+level);});}
    @Override public void onLowMemory(){super.onLowMemory();if(quest)evidence(()->{if(runtime!=null)runtime.trimDiscretionaryMemory();if(launchSession!=null)launchSession.memory("LOW_MEMORY");});}
    @Override public void finish(){RuntimeLifecycleLog.request(this,"finish",finishReason,lifecycleState());super.finish();}
    @Override public void finishAndRemoveTask(){RuntimeLifecycleLog.request(this,"finishAndRemoveTask",finishReason,lifecycleState());super.finishAndRemoveTask();}
    @Override public void finishAffinity(){RuntimeLifecycleLog.request(this,"finishAffinity",finishReason,lifecycleState());super.finishAffinity();}
    @Override public boolean moveTaskToBack(boolean nonRoot){RuntimeLifecycleLog.request(this,"moveTaskToBack",finishReason,lifecycleState());return super.moveTaskToBack(nonRoot);}
    private void beginShutdown(){
        if(!shutdownQueued.compareAndSet(false,true))return;
        closed=true;nativeReady=false;ui.removeCallbacksAndMessages(null);if(livePoll!=null)livePoll.cancel(false);
        final GameRunState record=run;final RuntimeLog output=log;final GameInput controls=input;final boolean bridgeReady=RuntimeNativeBridge.isLoaded();
        final MicrosoftAuth account=auth;final SpudzwareMinecraftRuntime engine=runtime;final ExecutorService jliWorker=worker;final AtomicBoolean cleanupComplete=new AtomicBoolean();
        RuntimeShutdown.begin(()->{
            // Never interrupt or join the ART thread executing JLI. A JVM may keep running
            // until Minecraft consumes the SDL/GLFW quit request. No process kill fallback.
            RuntimeShutdown.step("JLI executor close gate",()->jliWorker.shutdown());
            if(quest&&!JVM_ATTEMPTED.get())RuntimeShutdown.step("pre-JVM preparation drain",()->{try{SpudzwareMinecraftRuntime preparing=runtime;if(preparing!=null)preparing.cancel();if(!jliWorker.awaitTermination(4,TimeUnit.SECONDS))throw new IllegalStateException("Pre-JVM preparation did not acknowledge cancellation within 4 seconds; resources remain owned until it finishes");}catch(InterruptedException error){Thread.currentThread().interrupt();throw new IllegalStateException("Pre-JVM preparation cleanup interrupted",error);}});
            try{if(!quest||ownsQuestProcess){RuntimeShutdown.step("launch panel release",()->{QuestLaunchPresenter panel=launchPresenter;if(panel!=null)panel.close();});RuntimeShutdown.step("game quit request",RuntimeNativeBridge::requestQuit);
                RuntimeShutdown.step("input release",()->{if(bridgeReady&&controls!=null)controls.release();});
                RuntimeShutdown.step("SDL surface release",QuestSdlRuntime::destroy);
                RuntimeShutdown.step("bridge window release",()->{if(bridgeReady)net.kdt.pojavlaunch.utils.JREUtils.releaseBridgeWindow();});}
            }finally{try{RuntimeShutdown.step("account close",()->{MicrosoftAuth closing=quest?auth:account;if(closing!=null){closing.close();if(launchSession!=null&&QuestRuntimeHost.isSession(launchSession.info))try{if(!closing.awaitClosed(4000))throw new IllegalStateException("Runtime account worker has not closed");}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException(interrupted);}}});}
                finally{RuntimeShutdown.step("runtime close",()->{SpudzwareMinecraftRuntime closing=quest?runtime:engine;if(closing!=null)closing.close();});}}
            // A phone JVM that returned has finished using these files too. Keeping its
            // leases prevents installation/Play of any following version in the launcher.
            if((quest&&!JVM_ATTEMPTED.get())||jliState.startsWith("RETURNED")){RuntimeShutdown.step("completed preparation lease release",()->{try{if(cacheLease!=null)cacheLease.close();}catch(IOException error){throw new IllegalStateException(error);}finally{try{if(instanceLease!=null)instanceLease.close();}catch(IOException error){throw new IllegalStateException(error);}}});RuntimeShutdown.step("completed preparation log close",()->{try{if(output!=null)output.close();}catch(IOException error){throw new IllegalStateException(error);}});}
            cleanupComplete.set(true);
        },timedOut->{
            if(quest&&ownsQuestProcess&&!timedOut&&cleanupComplete.get())QUEST_PROCESS_BUSY.set(false);
            if(quest)QuestRuntimeHost.runtimeCleanup(launchSession,!timedOut&&cleanupComplete.get());
            try{if(record!=null){record.stop();record.cleanup(timedOut?"RUNTIME_SHUTDOWN_TIMEOUT":"ACTIVITY_CLEANUP_COMPLETE");}}catch(Exception error){android.util.Log.e("SPUDZWARE-LIFECYCLE","Shutdown record unavailable",error);}
            if(output!=null)output.chunk(timedOut?"Runtime cleanup deadline exceeded. JVM exit is not inferred; see the last cleanup BEGIN marker.\n":"Activity cleanup finished; waiting for an actual JVM exit, if still running.\n");
            // Once JLI has actually returned and cleanup finished, do not leave an ART
            // process whose JVM can never be entered again blocking the next launcher session.
            if(!timedOut&&cleanupComplete.get()&&jliState.startsWith("RETURNED")&&android.app.Application.getProcessName().equals(getPackageName()+":minecraft")){
                if(bridgeReady)net.kdt.pojavlaunch.Logger.drainCapture(750);
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        },5000);
    }
    @Override public void surfaceCreated(SurfaceHolder holder){lifecycle("surfaceCreated; no exit inferred");if(quest)recordQuestStartup("SURFACE_CREATED");}
    @Override public void surfaceChanged(SurfaceHolder holder,int format,int w,int h){if(quest&&questTakeover){lifecycle("surfaceChanged; retaining OpenXR-owned game surface");return;}width=w;height=h;if(nativeReady){final Surface changed=holder.getSurface();surfaceWork("game surface resize",()->{if(!closed&&nativeReady&&(!quest||!questTakeover)){boolean ok=false;try{RuntimeNativeBridge.surface(changed);RuntimeNativeBridge.resize(w,h);QuestSdlRuntime.resize(changed,w,h);ok=true;}finally{if(QuestSurfaceLifetimeTest.enabled())surfaceLifetimeCallback(true,ok);}}});}maybeStart("SURFACE_CHANGED");}
    @Override public void surfaceDestroyed(SurfaceHolder holder){lifecycle("surfaceDestroyed; detach only, no exit inferred");if(quest)recordQuestStartup("SURFACE_DESTROYED");if(quest&&questTakeover){lifecycle("surfaceDestroyed; retaining OpenXR-owned game surface");return;}if(!closed&&nativeReady)surfaceWork("temporary game surface detach",()->{if(!closed&&(!quest||!questTakeover)){boolean ok=false;try{input.release();QuestSdlRuntime.detachSurface();net.kdt.pojavlaunch.utils.JREUtils.releaseBridgeWindow();ok=true;}finally{if(QuestSurfaceLifetimeTest.enabled())surfaceLifetimeCallback(false,ok);}}});}
    @Override public void setRequestedOrientation(int requested){Intent launch=getIntent();super.setRequestedOrientation(launch==null||launch.getBooleanExtra("quest",false)?requested:android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);}
    @Override public boolean dispatchKeyEvent(KeyEvent event){if(!quest&&nativeReady&&phoneGamepad!=null&&PhoneGamepad.controller(event)){if(!firstFrame)return true;if(phoneGamepad.button(event,CallbackBridge.grabbing))return true;}if((!quest||firstFrame)&&nativeReady&&input!=null&&input.button(event,event.getAction()==KeyEvent.ACTION_DOWN))return true;return super.dispatchKeyEvent(event);}
    @Override public boolean onGenericMotionEvent(MotionEvent event){if(nativeReady&&input!=null){if(phoneGamepad!=null){if(firstFrame&&phoneGamepad.motion(event,CallbackBridge.grabbing))return true;}else if(input.controller(event))return true;if(event.isFromSource(InputDevice.SOURCE_MOUSE)){if(event.getActionMasked()==MotionEvent.ACTION_SCROLL){org.lwjgl.glfw.CallbackBridge.nativeSendScroll(event.getAxisValue(MotionEvent.AXIS_HSCROLL),event.getAxisValue(MotionEvent.AXIS_VSCROLL));return true;}input.absolute(event.getX(),event.getY());return true;}}return super.onGenericMotionEvent(event);}
    @Override public void onBackPressed(){if(!quest&&nativeReady&&input!=null){View hud=runtimeRoot==null?null:runtimeRoot.findViewWithTag("hud");if(hud instanceof TouchGameOverlay)((TouchGameOverlay)hud).reset();input.tap(256);return;}if(quest&&!firstFrame){launchAction(6200);return;}if(nativeReady&&input!=null)net.spudzware.nativecore.AsyncCleanup.execute("game escape",()->{if(!closed)input.tap(256);});new AlertDialog.Builder(this).setTitle("Stop Minecraft?").setMessage("Return to your launcher. Use Minecraft's save menu before stopping a world.").setNegativeButton("Continue",null).setPositiveButton("Stop",(d,w)->stop()).show();}
    @Override protected void onStart(){super.onStart();lifecycle("onStart");}
    @Override protected void onStop(){lifecycle("onStop BEGIN; no exit inferred");super.onStop();lifecycle("onStop RETURN");}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);lifecycle("onNewIntent; preserving existing JVM, no duplicate launch");}
    @Override public void onTopResumedActivityChanged(boolean top){super.onTopResumedActivityChanged(top);lifecycle("onTopResumedActivityChanged "+top+"; no exit inferred");}
    @Override public void onWindowFocusChanged(boolean focus){super.onWindowFocusChanged(focus);if(!focus&&phoneGamepad!=null)phoneGamepad.release();if(focus&&phoneControllerUi!=null)phoneControllerUi.refresh();if(!focus&&surfaceLifetimeTest!=null)surfaceLifetimeTest.abort("ANDROID_WINDOW_FOCUS_LOST");lifecycle("onWindowFocusChanged "+focus+"; no exit inferred");}
    @Override public void onConfigurationChanged(android.content.res.Configuration config){super.onConfigurationChanged(config);lifecycle("onConfigurationChanged; preserving JVM");}
    // System UI/passthrough pauses the Activity independently of the XR session.
    // Once XR owns presentation, its runtime events/shouldRender control frames;
    // do not request xrRequestExitSession or stop SDL's game frame pump here.
    @Override protected void onPause(){lifecycle("onPause BEGIN; no exit inferred");ui.removeCallbacks(controllerTick);if(phoneGamepad!=null)phoneGamepad.release();surfaceWork("game pause",()->{if(!closed){if(nativeReady&&input!=null)input.release();if(!quest||!questTakeover)QuestSdlRuntime.pause();}});super.onPause();lifecycle("onPause RETURN");}
    @Override protected void onResume(){super.onResume();lifecycle("onResume; no exit inferred");surfaceWork("game resume",()->{if(!closed)QuestSdlRuntime.resume();});if(nativeReady&&(!quest||!questTakeover))ui.post(controllerTick);}
    @Override protected void onDestroy(){long began=System.nanoTime();lifecycle("onDestroy BEGIN; external removal if finishReason=NONE");try{if(phoneLoading!=null)phoneLoading.close();if(phoneControllerUi!=null)phoneControllerUi.close();if(surfaceLifetimeTest!=null)surfaceLifetimeTest.close();beginShutdown();ui.removeCallbacksAndMessages(null);CallbackBridge.grabListener=null;super.onDestroy();}finally{if(mainProbe!=null)mainProbe.close();evidenceWorker.shutdown();android.util.Log.i("SPUDZWARE-LIFECYCLE","RuntimeGameActivity onDestroy RETURN ms="+TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-began));}}
    /** Called by the real OpenXR adapter; retain the existing Activity/JVM. */
    public void onQuestXrState(int state){
        if(closed)return;
        if(state==1){questTakeover=true;ui.removeCallbacks(controllerTick);ui.post(()->{if(closed)return;if(launchPresenter!=null)launchPresenter.ownershipReleased();hideLaunchWindow();});}
        else if(state==2){questSuspended=true;firstFrame=false;factAsync("GAME_SUSPENDED","OpenXR ended its session; JVM and XR objects retained");ui.post(()->{if(closed)return;QuestWindowHandoffTest.apply(runtimeRoot,quest,false,QuestWindowHandoffTest.enabled());surface.setAlpha(1f);status.setVisibility(View.GONE);if(launchConsole!=null){launchConsole.setAlpha(1f);launchConsole.setVisibility(View.VISIBLE);}});publishSession("SUSPENDED");}
        else if(state==3){factAsync("GAME_RESUMING","Existing XR session began; waiting for real stereo frames");ui.post(this::hideLaunchWindow);}
        else if(state==4){questSuspended=false;resumePending=false;publishSession("ACTIVE");ui.post(this::hideLaunchWindow);}
        else if(state==5){questXrLost=true;resumePending=false;questSuspended=false;factAsync("GAME_XR_LOST","Runtime reported LOSS_PENDING; do not restart Java automatically");ui.post(()->{QuestWindowHandoffTest.apply(runtimeRoot,quest,false,QuestWindowHandoffTest.enabled());if(launchConsole!=null){launchConsole.setAlpha(1f);launchConsole.setVisibility(View.VISIBLE);}});}
    }
    private void factAsync(String type,String detail){evidence(()->fact(type,detail));}
    private void hideLaunchWindow(){if(closed)return;status.setVisibility(View.GONE);if(launchConsole!=null)launchConsole.setVisibility(View.GONE);surface.setAlpha(0f);getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));QuestWindowHandoffTest.apply(runtimeRoot,quest,questTakeover,QuestWindowHandoffTest.enabled());if(quest){int color=runtimeRoot!=null&&runtimeRoot.getBackground() instanceof android.graphics.drawable.ColorDrawable?((android.graphics.drawable.ColorDrawable)runtimeRoot.getBackground()).getColor():Integer.MIN_VALUE;if(color!=handoffParentWitness){handoffParentWitness=color;String witness="transparentParentTest="+QuestWindowHandoffTest.enabled()+" takeover="+questTakeover+" parentArgb="+Integer.toHexString(color)+" surfaceAlpha="+surface.getAlpha()+" status="+status.getVisibility()+" console="+(launchConsole==null?-1:launchConsole.getVisibility());android.util.Log.i("SPUDZWARE-WINDOW-HANDOFF",witness);factAsync("ANDROID_WINDOW_HANDOFF",witness);}}}
    private void resumeQuestSession(){
        if(!quest||closed||!questSuspended||questXrLost||resumePending||quitSessionRequested||launchSnapshot.optBoolean("terminal"))return;
        final int pid=android.os.Process.myPid();
        if(launchSession==null||launchSession.info.optInt("runtimePid")!=pid)return;
        resumePending=true;factAsync("GAME_RESUMING","User requested resume of the existing JVM PID "+pid);
        if(launchConsole!=null)launchConsole.animate().alpha(0f).setDuration(500).withEndAction(()->{
            if(closed||quitSessionRequested)return;
            if(!RuntimeNativeBridge.resumeQuest()){questSuspended=false;questXrLost=true;factAsync("GAME_XR_LOST","Retained session is not resumable; no JVM restart was attempted");launchConsole.setAlpha(1f);}
        }).start();
    }
    private final android.os.IBinder runtimeDeathToken=new android.os.Binder();
    private void publishSession(String state){
        LaunchSession session=launchSession;if(!quest||session==null)return;
        android.os.Bundle death=new android.os.Bundle();death.putBinder("token",runtimeDeathToken);
        sendBroadcast(new Intent(getPackageName()+".QUEST_SESSION").putExtra("runtimeDeath",death).setPackage(getPackageName()).putExtra("state",state).putExtra("instanceId",session.info.optString("instanceId")).putExtra("launchSessionId",session.id()).putExtra("runtimePid",android.os.Process.myPid()));
    }
    private void requestSessionQuit(){
        if(closed||quitSessionRequested)return;quitSessionRequested=true;factAsync("STOP_REQUEST","User explicitly chose QUIT SESSION");
        cancelPreparing.set(true);ui.removeCallbacks(questStartupWatchdog);
        if(!JVM_ATTEMPTED.get()){evidence(()->{if(runtime!=null)runtime.cancel();publishSession("NORMAL_EXIT");ui.post(()->stop("USER_EXIT"));});return;}
        net.spudzware.nativecore.AsyncCleanup.execute("graceful Quest session quit",()->{
            RuntimeNativeBridge.requestQuit();
            try{worker.shutdown();if(!worker.awaitTermination(8,TimeUnit.SECONDS)){
                fact("QUIT_DEADLINE","Minecraft did not exit within8s; final process fallback requested");fact("USER_FORCE_STOP","Explicit quit exhausted the graceful shutdown deadline");
                org.lwjgl.glfw.CallbackBridge.grabListener=null;
                publishSession("NORMAL_EXIT");
                evidenceWorker.shutdown();evidenceWorker.awaitTermination(750,TimeUnit.MILLISECONDS);
                if(log!=null)log.chunk("Explicit quit timeout; final isolated runtime process termination.\n");
                net.kdt.pojavlaunch.Logger.drainCapture(750);
                if(android.app.Application.getProcessName().equals(getPackageName()+":minecraft"))android.os.Process.killProcess(android.os.Process.myPid());
            }else{publishSession("NORMAL_EXIT");ui.post(()->{if(!closed)stop("USER_EXIT");});}}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
        });
    }
    public boolean isQuestRuntime(){return quest;}
    public void onGameWindowMinimized(){lifecycle("native game window minimized; keep Quest OpenXR task; no HOME/exit request");}
    @Override public void startActivity(Intent intent){if(quest){RuntimeLifecycleLog.request(this,"startActivity","action="+intent.getAction()+" flags=0x"+Integer.toHexString(intent.getFlags())+" categories="+intent.getCategories(),lifecycleState());if(Intent.ACTION_MAIN.equals(intent.getAction())&&intent.hasCategory(Intent.CATEGORY_HOME)&&!launchSnapshot.optBoolean("terminal")){onGameWindowMinimized();return;}}super.startActivity(intent);}
    public void onVrAction(int action){ui.post(()->{if(!closed&&launchPresenter!=null)launchPresenter.action(action);});}
    public void onVrScroll(int direction){ui.post(()->{if(!closed&&launchPresenter!=null)launchPresenter.scroll(direction);});}
    public void onVrBack(){ui.post(()->{if(!closed)launchAction(6200);});}
    public void onVrFeedback(int kind){}
    public void onVrFocusChanged(int focus){lifecycle("launch-panel OpenXR focus="+focus+"; no exit inferred");}
    public void onVrTakeoverRequested(){ui.post(()->{if(!closed&&launchPresenter!=null)launchPresenter.takeoverRequested();});}
    public void onVrStatus(String value){if(!closed&&launchPresenter!=null)launchPresenter.status(value);}
    public void launchPanelStatus(String value){evidence(()->{LaunchSession session=launchSession;if(session!=null)session.lifecycle("LaunchPanel",value);});}
    public void launchAction(int action){
        if(closed)return;
        if(action==6203){exportLaunchLogs();return;}
        if(action==6207){resumeQuestSession();return;}
        if(action==6208){requestSessionQuit();return;}
        if(action==6204){android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);clipboard.setPrimaryClip(ClipData.newPlainText("SPUDZWARE launch error",LaunchSession.failureText(launchSnapshot)));return;}
        if(action==6205){returnForRetry();return;}
        if(action==6206){if(launchConsole!=null)launchConsole.render(launchSnapshot);return;}
        if(action!=6200)return;
        if(launchSnapshot.optBoolean("terminal")){stop("ACKNOWLEDGED_FAILURE");return;}
        if(launchSnapshot.optString("state").equals("STOPPING")){
            new AlertDialog.Builder(this).setTitle("Force stop Minecraft?").setMessage("This stops only the Minecraft process. Unsaved game changes may be lost. Installed files and worlds are kept.").setNegativeButton("Keep waiting",null).setPositiveButton("Force stop",(d,w)->evidence(()->{try{if(launchSession!=null)launchSession.fact("USER_FORCE_STOP","User confirmed force stop of Minecraft process");if(android.app.Application.getProcessName().equals(getPackageName()+":minecraft"))android.os.Process.killProcess(android.os.Process.myPid());}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Explicit force-stop evidence failed",error);}})).show();return;
        }
        boolean cancelledBeforeEntry=false;synchronized(launchEntryGate){if(!JVM_ATTEMPTED.get()){cancelPreparing.set(true);cancelledBeforeEntry=true;}}
        if(cancelledBeforeEntry){if(quest){ui.removeCallbacks(questStartupWatchdog);recordQuestStartup("USER_CANCELLED");}evidence(()->{fact("CANCEL","Launch preparation cancelled; completed installation kept");SpudzwareMinecraftRuntime engine=runtime;if(engine!=null)engine.cancel();});return;
        }
        new AlertDialog.Builder(this).setTitle("Stop Minecraft?").setMessage("Request a normal runtime shutdown. SPUDZWARE will wait for a real JVM exit; temporary Quest focus changes do not stop the game.").setNegativeButton("Continue",null).setPositiveButton("Stop",(d,w)->evidence(()->{fact("STOP_REQUEST","User requested a graceful Minecraft shutdown");ui.post(this::requestSessionQuit);})).show();
    }
    private void returnForRetry(){
        if(!launchSnapshot.optBoolean("terminal"))return;
        new AlertDialog.Builder(this).setTitle("Retry Minecraft?").setMessage("Retry the same installed instance using a fresh Minecraft process. Confirm stopping this failed runtime first. Installed files are preserved.").setNegativeButton("Cancel",null).setPositiveButton("Stop failed runtime and retry",(d,w)->evidence(()->{try{fact("USER_FORCE_STOP","User confirmed stopping the failed JVM before retry");Intent result=new Intent().putExtra("spudzwareRetryInstance",instance.getString("id")).putExtra("launchSessionId",launchSession.id());ui.post(()->{if(!closed){setResult(RESULT_OK,result);stop("CONFIRMED_RETRY_SAME_INSTANCE");if(android.app.Application.getProcessName().equals(getPackageName()+":minecraft"))android.os.Process.killProcess(android.os.Process.myPid());}});}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Retry failed",error);}})).show();
    }
    private void exportLaunchLogs(){
        LaunchSession session=launchSession;if(session==null)return;
        evidence(()->{try{File game=instances.gameDirectory(instance.getString("id"));File zip=session.export(game,new File(getCacheDir(),"quest-log-exports"));UriShare(zip);}catch(Exception error){ui.post(()->{if(!closed)new AlertDialog.Builder(this).setTitle("Log export failed").setMessage(RuntimeLog.safe(error.getMessage())).setPositiveButton("Close",null).show();});}});
    }
    private void UriShare(File zip){try{Class.forName("net.spudzware.launcher.quest.QuestLogExport").getMethod("deliver",Activity.class,File.class,java.util.function.Consumer.class).invoke(null,this,zip,(java.util.function.Consumer<String>)(text->launchPanelStatus(text)));}catch(Exception error){android.util.Log.e("SPUDZWARE-LAUNCH","Quest export provider unavailable",error);}}

}
