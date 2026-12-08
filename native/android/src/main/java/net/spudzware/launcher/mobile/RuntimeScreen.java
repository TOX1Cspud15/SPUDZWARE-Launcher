package net.spudzware.launcher.mobile;
import android.app.*;import android.content.*;import android.os.*;import android.widget.*;
import net.spudzware.nativecore.*;import net.spudzware.nativecore.runtime.*;import org.json.*;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.Files;import java.util.concurrent.*;import java.util.function.Supplier;
/** Selected-instance runtime manager. Progress is bounded/cancellable and stays off the UI thread. */
public final class RuntimeScreen implements AutoCloseable {
    private final Activity activity;private final NativeInstances instances;private final NativeCatalog catalog;private final Supplier<MicrosoftAuth.Snapshot> account;private final Supplier<JSONObject> selected;private final Runnable changed;
    public final SpudzwareMinecraftRuntime runtime;private final ExecutorService worker=Executors.newSingleThreadExecutor();private final Handler ui=new Handler(Looper.getMainLooper());private Future<?> operation;private AlertDialog dialog;private TextView status;private ProgressBar progress;private volatile boolean busy,closed,workerActive,cancelRequested;private volatile Thread operationThread;private boolean pauseRequested;private int epoch;private long lastUpdate;
    public RuntimeScreen(Activity a,NativeInstances i,NativeCatalog c,Supplier<MicrosoftAuth.Snapshot> account,Supplier<JSONObject> selected,Runnable changed)throws Exception {activity=a;instances=i;catalog=c;this.account=account;this.selected=selected;this.changed=changed;runtime=new AndroidMinecraftRuntime(a,i);}
    private interface Work {void run(JSONObject instance)throws Exception;}
    private String refreshKey="";private JSONObject dialogInstance;private TextView steps,overallLabel;private ProgressBar overall;private String lastProblem="";public boolean isBusy(){return busy;}
    // Home/resume is presentation only. Integrity and ownership are checked in the isolated game process.
    private String recentKey="", recentWorld="";
    private int recentScan;

    public void refresh(boolean force) {
        JSONObject instance=selected.get();
        String id=instance==null?"":instance.optString("id");
        if (closed || (!force && recentKey.equals(id))) return;
        if (!recentKey.equals(id)) recentWorld="";
        recentKey=id;
        int scan=++recentScan;
        if (instance==null) return;
        worker.execute(()->{
            String result="";
            try {
                JSONObject receipt=runtime.savedReceipt(instance);
                if (receipt!=null && hasInstalledSelection(instance)) {
                    JSONObject metadata=RuntimeFiles.object(new File(receipt.getString("metadataPath")));
                    String abi=receipt.getJSONObject("profile").getString("abi");
                    if (MinecraftMetadata.arguments(metadata,"game",abi,MinecraftMetadata.singleplayerQuickPlay())
                        .contains("--quickPlaySingleplayer")) {
                        long latest=0;
                        for (File world : PhoneWorldExport.worlds(instances,id)) {
                            long changedAt=new File(world,"level.dat").lastModified();
                            if (changedAt>latest) { latest=changedAt; result=world.getName(); }
                        }
                    }
                }
            } catch(Exception ignored) {}
            String world=result;
            ui.post(()->{
                if (!closed && scan==recentScan && !recentWorld.equals(world)) {
                    recentWorld=world;
                    changed.run();
                }
            });
        });
    }

    public String recentWorld(JSONObject instance) {
        return instance!=null && recentKey.equals(instance.optString("id"))?recentWorld:"";
    }

    public void resumeWorld(String world) { launch(world); }
    public boolean hasInstalledSelection(JSONObject i){
        if(i==null||PackPresentation.pending(i)||NativeOperations.activeInstance(i.optString("id")))return false;
        try{JSONObject receipt=runtime.savedReceipt(i);return receipt!=null&&SpudzwareMinecraftRuntime.coreFingerprint(i).equals(receipt.optString("coreFingerprint"));}catch(Exception absent){return false;}
    }
    public String action(JSONObject i){return hasInstalledSelection(i)?"PLAY":runtime.action(i);}
    public void primarySelected(){
        JSONObject pendingPack=selected.get();if(pendingPack!=null&&(PackPresentation.pending(pendingPack)||NativeOperations.activeInstance(pendingPack.optString("id")))){new AlertDialog.Builder(activity).setTitle("Modpack installation").setMessage("Open the saved installation to review its current task, staged conflicts or resume controls.").setNegativeButton("Back",null).setPositiveButton("OPEN DOWNLOADS",(d,w)->{if(activity instanceof LauncherActivity)((LauncherActivity)activity).openDownloads();}).show();return;}

        JSONObject p=selected.get();if(p==null||closed)return;if(busy){if(dialog!=null){dialog.show();ui.removeCallbacks(refreshProgress);ui.post(refreshProgress);}return;}
        InstanceInstallState state=runtime.state(p);if(state==InstanceInstallState.UNSUPPORTED){show();return;}
        if(state==InstanceInstallState.INSTALLED||hasInstalledSelection(p)){launch();return;}
        operationDialog(p,"Ready to install");primary.setText(runtime.resumable(p)?"RESUME INSTALL":"INSTALL");primary.setOnClickListener(v->installReviewed(p));
        run(i->{JSONObject space=runtime.preflight(i,official(i),this::progress);String estimate="Estimated core download: "+RuntimeStorage.bytes(space.getLong("downloadBytesUpperBound"))+" · loader/mod downloads additional · available "+RuntimeStorage.bytes(space.getLong("availableBytes"));post(estimate);ui.post(()->{if(!closed&&primary!=null){primary.setVisibility(android.view.View.VISIBLE);primary.setEnabled(true);}});});
    }
    private void installReviewed(JSONObject reviewed){
        JSONObject now=selected.get();try{if(now==null||!SpudzwareMinecraftRuntime.selectionFingerprint(reviewed).equals(SpudzwareMinecraftRuntime.selectionFingerprint(now)))throw new IOException("Instance changed. Review INSTALL again.");}catch(Exception e){post(e.getMessage());return;}
        if(!account.get().ready()){post("Connect Microsoft in Account to verify Minecraft Java ownership, then return to INSTALL.");return;}
        primary.setVisibility(android.view.View.GONE);lastProblem="";
        run(i->{if(i.optJSONObject("modpackInstallPlan")!=null&&!i.optString("modpackInstallState").equals("READY")){catalog.installPackRuntime(i.getJSONObject("modpackInstallPlan"),account.get().ready(),this::progress);}else{
            JSONObject entry=official(i);if(runtime.state(i)==InstanceInstallState.REPAIR_REQUIRED&&runtime.savedReceipt(i)!=null)runtime.repair(i,entry,account.get().ready(),this::progress);else runtime.prepare(i,entry,account.get().ready(),this::progress);
        }runtime.verifyLocal(instances.get(i.getString("id")),this::progress);post("READY · All required managed files verified.");ui.post(()->{if(!closed&&primary!=null){primary.setText("PLAY");primary.setOnClickListener(v->launch());primary.setVisibility(android.view.View.VISIBLE);}});});
    }
    public void playSelected(){primarySelected();}
    private Button primary,cancelButton,pauseButton,validationButton;
    private final Runnable refreshProgress=new Runnable(){public void run(){if(!closed&&dialog!=null&&dialog.isShowing()){renderProgress();ui.postDelayed(this,400);}}};
    private void operationDialog(JSONObject instance,String title){
        if(dialog!=null&&dialog.isShowing())dialog.dismiss();dialogInstance=instance;LinearLayout body=PhoneUi.form(activity);
        body.addView(new InstanceArtwork.Profile(activity,instances,instance),new LinearLayout.LayoutParams(PhoneUi.dp(activity,72),PhoneUi.dp(activity,72)));PhoneUi.heading(body,instance.optString("name"));PhoneUi.text(body,"Minecraft "+instance.optString("minecraftVersion")+" · "+instance.optString("loader").toUpperCase(java.util.Locale.ROOT)+" "+instance.optString("loaderVersion"),17,PhoneUi.MUTED);
        JSONObject javaInfo=instance.optJSONObject("javaRuntime");PhoneUi.text(body,"Java "+(javaInfo==null?"resolved before install":javaInfo.optInt("majorVersion"))+" · MobileGlues · Android",15,PhoneUi.VIOLET);
        overallLabel=PhoneUi.text(body,"Installation plan",16,PhoneUi.MUTED);overall=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);overall.setMax(100);body.addView(overall);
        steps=PhoneUi.text(body,"Minecraft client\nMinecraft libraries\nAssets\nJava runtime\n"+instance.optString("loader").toUpperCase(java.util.Locale.ROOT)+"\nMobile renderer\nNative libraries\nValidation",16,PhoneUi.MUTED);
        status=PhoneUi.text(body,"Preparing installation plan…",16,PhoneUi.VIOLET);progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);body.addView(progress);
        primary=PhoneUi.button(body,"INSTALL",true,()->installReviewed(instance));primary.setVisibility(android.view.View.GONE);
        pauseButton=PhoneUi.button(body,"PAUSE",false,()->{stop(true);renderProgress();});
        cancelButton=PhoneUi.button(body,"CANCEL",false,()->{cancel();post("Cancelling at a safe stopping point…");renderProgress();changed.run();});
        if(runtime.resumable(instance))PhoneUi.button(body,"START OVER…",false,()->new AlertDialog.Builder(activity).setTitle("Clear staged installation?").setMessage("Only unactivated managed staging is cleared. Worlds, screenshots, mods, resource packs, options and user configuration are preserved. Shared verified downloads remain cached.").setNegativeButton("Cancel",null).setPositiveButton("Clear staging",(d,w)->run(i->{runtime.startOver(i);post("Staging cleared. Close this plan and review INSTALL again.");})).show());
        validationButton=PhoneUi.button(body,"RETRY VALIDATION",false,()->run(i->{runtime.retryValidation(i,this::progress);post("Installation validated.");}));PhoneUi.button(body,"DETAILS",false,()->new AlertDialog.Builder(activity).setTitle("Installation details").setMessage(lastProblem.isEmpty()?status.getText():lastProblem).setPositiveButton("Close",null).show());
        body.removeView(pauseButton);body.removeView(cancelButton);dialog=new AlertDialog.Builder(activity).setTitle(title).setView(PhoneUi.scrolled(activity,body)).setNegativeButton("Pause",null).setNeutralButton("Cancel",null).setPositiveButton("Close",null).create();dialog.setOnDismissListener(d->ui.removeCallbacks(refreshProgress));dialog.show();pauseButton=dialog.getButton(AlertDialog.BUTTON_NEGATIVE);cancelButton=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);pauseButton.setOnClickListener(v->{stop(true);renderProgress();});cancelButton.setOnClickListener(v->{cancel();renderProgress();});ui.post(refreshProgress);renderProgress();
    }
    private void renderProgress(){
        if(dialogInstance==null||steps==null)return;JSONObject journal=runtime.progressSnapshot(dialogInstance);
        boolean active=journal!=null&&journal.optBoolean("workerActive")||busy;
        boolean stopping=cancelRequested||journal!=null&&!journal.optString("controlRequested").isEmpty();
        if(cancelButton!=null){cancelButton.setVisibility(active?0:8);cancelButton.setEnabled(!stopping);}
        if(pauseButton!=null){pauseButton.setVisibility(active?0:8);pauseButton.setEnabled(!stopping);}
        if(journal==null){overallLabel.setText(active?(stopping?"STOPPING":"PREPARING"):"Installation plan");overall.setIndeterminate(active);steps.setText("Waiting for the worker’s component plan…");return;}
        String state=SpudzwareMinecraftRuntime.progressLabel(journal);
        boolean validationFailed=state.equals("REPAIR REQUIRED");
        if(validationButton!=null)validationButton.setVisibility(!active&&validationFailed?0:8);
        if(primary!=null){primary.setVisibility(active?8:0);primary.setEnabled(!active);if(!active&&state.equals("READY")){primary.setText("PLAY");primary.setOnClickListener(v->{if(dialog!=null)dialog.dismiss();primarySelected();});}else if(!active){primary.setText(validationFailed?"REPAIR":"RESUME INSTALL");primary.setOnClickListener(v->installReviewed(dialogInstance));}}
        overall.setIndeterminate(false);overallLabel.setText(state+" · "+journal.optInt("completedSteps")+" / "+journal.optInt("totalSteps")+" components verified");overall.setProgress(journal.optInt("overallPercent"));
        StringBuilder list=new StringBuilder();JSONArray rows=journal.optJSONArray("steps");if(rows!=null)for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);String phase=row.optString("status");list.append(phase.equals("COMPLETE")?"✓ ":phase.equals("QUEUED")?"○ ":"▶ ").append(row.optString("name")).append(" · ").append(row.optBoolean("reused")&&phase.equals("COMPLETE")?"Already installed":phase).append('\n');}steps.setText(list.toString().trim());
        if(active)status.setText(stopping?state+" · Waiting for the worker to stop safely…":journal.optString("stage",journal.optString("component","Preparing installation…")));
        JSONObject d=journal.optJSONObject("downloads");if(d!=null)overallLabel.append("\n"+RuntimeStorage.bytes(d.optLong("received"))+(d.optLong("knownTotal")>0?" / "+RuntimeStorage.bytes(d.optLong("knownTotal"))+" known":"")+" · "+RuntimeStorage.bytes(active?d.optLong("speed"):0)+"/s · "+d.optInt("reusedFiles")+" cached");
    }
    private void launch(){ launch(null); }

    private void launch(String world){
        if(activity instanceof LauncherActivity&&!((LauncherActivity)activity).allowLauncherPlay())return;
        if(!account.get().ready()){post("Connect Microsoft in Account first.");return;}
        JSONObject i=selected.get();if(i==null||closed||busy)return;
        try{SpudzwareMinecraftRuntime.requireCompleteContent(i);if(dialog!=null)dialog.dismiss();
            // No validation ticket or saved authorization: the game Activity restores the live account,
            // takes the instance/cache leases, validates files and refreshes the pinned bridge itself.
            Intent intent=RuntimeGameActivity.intent(activity,i.getString("id"),false);
            if(world!=null) {
                if(!world.equals(recentWorld(i))||!hasInstalledSelection(i))throw new IOException("The selected world is no longer ready.");
                intent.putExtra("quickPlayWorld",world);
            }
            activity.startActivity(intent);
        }catch(Exception failure){new AlertDialog.Builder(activity).setTitle("Minecraft couldn't start").setMessage(RuntimeLog.safe(failure.getMessage())).setPositiveButton("Close",null).show();}
    }
    public void show(){JSONObject instance=selected.get();if(instance==null)return;if(dialog!=null&&dialog.isShowing())return;LinearLayout body=PhoneUi.form(activity);PhoneUi.heading(body,"SPUDZWARE Android Runtime");PhoneUi.text(body,instance.optString("name")+" · "+runtime.status(instance),14,PhoneUi.MUTED);status=PhoneUi.text(body,"Managed runtimes coexist. Worlds, screenshots and user mods are preserved during repair.",14,PhoneUi.MUTED);progress=new ProgressBar(activity,null,android.R.attr.progressBarStyleHorizontal);body.addView(progress);progress.setVisibility(android.view.View.GONE);
        PhoneUi.button(body,action(instance),true,()->{dialog.dismiss();primarySelected();}).setEnabled(runtime.state(instance)!=InstanceInstallState.UNSUPPORTED);
        PhoneUi.button(body,"VERIFY local files",false,()->run(i->{runtime.verifyLocal(i,this::progress);post("All required local files verified ✓");}));
        PhoneUi.button(body,"Resolve support / storage estimate",false,()->run(i->{JSONObject space=runtime.preflight(i,official(i),this::progress);post("Download "+RuntimeStorage.bytes(space.getLong("downloadBytesUpperBound"))+" · required "+RuntimeStorage.bytes(space.getLong("requiredBytesUpperBound"))+" · available "+RuntimeStorage.bytes(space.getLong("availableBytes")));}));
        Button battery = PhoneUi.button(body, batteryLabel(RuntimePerformanceSettings.batterySaverEnabled(instance)), false,
            () -> run(i -> {
                boolean enabled = RuntimePerformanceSettings.toggleBatterySaver(instances, i.getString("id"));
                post(enabled ? "Battery saver applies on the next Play · 30 FPS · 6 render chunks."
                    : "Your previous frame cap and distances were restored.");
                ui.post(() -> {
                    if (!closed && dialog != null && dialog.isShowing()) {
                        android.view.View button = dialog.getWindow().getDecorView().findViewWithTag("battery-saver");
                        if (button instanceof Button) ((Button) button).setText(batteryLabel(enabled));
                    }
                });
            }));
        battery.setTag("battery-saver");
        PhoneUi.button(body, "Storage breakdown", false, () -> run(i -> {
            JSONObject storage = runtime.storageBreakdown(i);
            post("This instance  " + RuntimeStorage.bytes(storage.getLong("instance"))
                + "\nWorlds  " + RuntimeStorage.bytes(storage.getLong("worlds"))
                + "\nMods  " + RuntimeStorage.bytes(storage.getLong("mods"))
                + "\nSaved modpack downloads  " + RuntimeStorage.bytes(storage.getLong("downloads"))
                + "\nShared cache  " + RuntimeStorage.bytes(storage.getLong("sharedCache"))
                + "\nAvailable on device  " + RuntimeStorage.bytes(storage.getLong("available")));
        }));
        PhoneUi.button(body, "Installed components", false, () -> run(i ->
            post(runtime.storage(i).getJSONObject("components").toString(2))));
        PhoneUi.button(body, "Export a world", false, () -> run(i -> {
            String id = i.getString("id");
            File[] worlds = PhoneWorldExport.worlds(instances, id);
            if (worlds.length == 0) {
                post("No worlds to export for this instance.");
                return;
            }
            String[] names = java.util.Arrays.stream(worlds).map(File::getName).toArray(String[]::new);
            ui.post(() -> {
                if (closed || !(activity instanceof LauncherActivity)) return;
                new AlertDialog.Builder(activity).setTitle("Export a world")
                    .setItems(names, (d, index) -> ((LauncherActivity) activity).exportWorld(id, names[index]))
                    .setNegativeButton("Cancel", null).show();
            });
        }));
        PhoneUi.button(body,"CLEAN unused cache",false,()->run(i->{JSONObject review=runtime.unusedCache();ui.post(()->{if(closed)return;new AlertDialog.Builder(activity).setTitle("Clean unused cache?").setMessage("Recover up to "+RuntimeStorage.bytes(review.optLong("recoverableBytes"))+". Active instance files and worlds are preserved.").setNegativeButton("Cancel",null).setPositiveButton("Clean",(d,w)->run(x->post("Recovered "+RuntimeStorage.bytes(runtime.cleanCache(review))))).show();});}));
        PhoneUi.button(body,"Uninstall…",false,()->new AlertDialog.Builder(activity).setTitle("Uninstall "+instance.optString("name")+"?").setItems(new String[]{"Remove Runtime/Game Files — preserve worlds, mods and configs","Delete Entire Instance — includes ALL worlds"},(d,which)->new AlertDialog.Builder(activity).setTitle(which==0?"Remove runtime files?":"Delete entire instance and all worlds?").setMessage(which==0?"INSTALL will be shown again. Shared cache and all game user data stay intact.":"This permanently removes this instance, its worlds, screenshots, configs and mods.").setNegativeButton("Cancel",null).setPositiveButton(which==0?"Remove runtime":"DELETE ENTIRE INSTANCE",(confirm,w)->run(i->{runtime.uninstall(i,which==1);post("Removed.");})).show()).show());
        PhoneUi.button(body,"Minecraft render / simulation distance",false,()->performance(instance));PhoneUi.button(body,"Game memory",false,()->memory(instance));PhoneUi.button(body,"View last runtime log",false,()->logs(instance));PhoneUi.button(body,"Disable most recent managed mod",false,()->disableRecent(instance));PhoneUi.button(body,"Cancel current operation",false,this::cancel);dialog=new AlertDialog.Builder(activity).setTitle("Runtime Manager").setView(PhoneUi.scrolled(activity,body)).setPositiveButton("Close",null).create();dialog.setOnDismissListener(d->cancel());dialog.show();}
    private JSONObject official(JSONObject instance)throws Exception {JSONArray rows=catalog.versionIndex(false).all;for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).getString("id").equals(instance.getString("minecraftVersion")))return rows.getJSONObject(i);return runtime.officialCached(instance);}
    private void run(Work work){if(closed||busy)return;JSONObject p=selected.get();if(p==null)return;busy=true;cancelRequested=false;pauseRequested=false;int request=++epoch;progress.setVisibility(android.view.View.VISIBLE);progress.setIndeterminate(true);status.setText("Checking selected instance…");operation=worker.submit(()->{workerActive=true;operationThread=Thread.currentThread();String problem=null;try{if(cancelRequested)throw new InterruptedIOException("Installation cancelled before it started.");work.run(p);}catch(Exception e){problem=RuntimeLog.safe(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}workerActive=false;operationThread=null;Thread.interrupted();String message=problem;ui.post(()->{if(closed||request!=epoch)return;busy=false;progress.setVisibility(android.view.View.GONE);if(message!=null&&!cancelRequested){lastProblem=message;JSONObject journal=dialogInstance==null?null:runtime.progressSnapshot(dialogInstance);status.setText((journal==null?"Installation":journal.optString("component","Installation"))+" needs attention. Open DETAILS or review REPAIR.");primary.setText("RETRY / REPAIR");primary.setOnClickListener(v->installReviewed(dialogInstance));primary.setVisibility(android.view.View.VISIBLE);}if(cancelRequested)status.setText(pauseRequested?"PAUSED · Resume this instance when ready.":"CANCELLED · Incomplete instance kept. Resume or remove it in Runtime Manager.");renderProgress();changed.run();});});}
    private String friendlyProgress(){JSONObject journal=dialogInstance==null?null:runtime.progressSnapshot(dialogInstance);if(journal==null)return "Preparing installation…";String phase=journal.optString("status");return phase.equals("VALIDATING")?"Validating installation…":"Installing "+journal.optString("component","runtime")+"…";}
    private void progress(String stage,long done,long total){long now=System.nanoTime();if(now-lastUpdate<TimeUnit.MILLISECONDS.toNanos(100)&&done!=total)return;lastUpdate=now;int request=epoch;ui.post(()->{if(closed||request!=epoch||status==null)return;status.setText(stage+(total>0?" · "+(stage.toLowerCase(java.util.Locale.ROOT).contains("download")?RuntimeStorage.bytes(done)+" / "+RuntimeStorage.bytes(total):done+" / "+total)+" · "+Math.min(100,done*100/total)+"%":""));progress.setIndeterminate(total<=0);if(total>0){progress.setMax(100);progress.setProgress((int)Math.min(100,done*100/total));}renderProgress();});}
    private void post(String message){int request=epoch;ui.post(()->{if(!closed&&request==epoch&&status!=null)status.setText(message);});}
    private static String batteryLabel(boolean enabled) {
        return "Battery saver · " + (enabled ? "On" : "Off");
    }
    private void performance(JSONObject instance){new AlertDialog.Builder(activity).setTitle("Minecraft performance").setMessage("Presets change render/simulation distance and graphics only when chosen. Existing custom options are kept on future launches.").setItems(new String[]{"BATTERY SAVER · 6 / 4 chunks","BALANCED · 10 / 6 chunks","PERFORMANCE · 14 / 8 chunks","CUSTOM"},(d,which)->{if(which<3){run(i->{RuntimePerformanceSettings.save(instances,i,RuntimePerformanceSettings.preset(which,false,false));post("Minecraft preset saved.");});}else{LinearLayout body=PhoneUi.form(activity);JSONObject current=instance.optJSONObject("runtimePerformance");EditText render=PhoneUi.input(body,"Render chunks (2–24)",Integer.toString(current==null?10:current.optInt("renderDistance",10)),false),simulation=PhoneUi.input(body,"Simulation chunks (2–12)",Integer.toString(current==null?6:current.optInt("simulationDistance",6)),false);render.setInputType(2);simulation.setInputType(2);new AlertDialog.Builder(activity).setTitle("Custom Minecraft distances").setView(body).setNegativeButton("Cancel",null).setPositiveButton("Save",(confirm,w)->run(i->{RuntimePerformanceSettings.save(instances,i,new JSONObject().put("mode","CUSTOM").put("renderDistance",Integer.parseInt(render.getText().toString())).put("simulationDistance",Integer.parseInt(simulation.getText().toString())));post("Custom Minecraft distances saved.");})).show();}}).show();}
    private void memory(JSONObject instance){EditText ram=new EditText(activity);ram.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);ram.setText(Integer.toString(instance.optInt("ramMb",1536)));new AlertDialog.Builder(activity).setTitle("Game memory (MB)").setView(ram).setMessage("Java 17+ profiles require at least 1536 MB. Leave memory for Android. Re-prepare after changing settings.").setNegativeButton("Cancel",null).setPositiveButton("Save",(d,w)->{try{int mb=Integer.parseInt(ram.getText().toString());if(mb<768||mb>4096)throw new IOException("Choose 768–4096 MB.");JSONObject p=instances.get(instance.getString("id"));p.put("ramMb",mb).put("performanceProfile","Custom");instances.replace(p.getString("id"),p);changed.run();post("Memory saved. Prepare this runtime again.");}catch(Exception e){post(e.getMessage());}}).show();}
    private void logs(JSONObject instance){run(i->{File f=new File(runtime.runtimeDirectory(i),"runtime.log");String text="No game run has been recorded.";if(f.isFile()){byte[] b=Files.readAllBytes(f.toPath());int start=Math.max(0,b.length-48000);text=RuntimeLog.safe(new String(b,start,b.length-start,StandardCharsets.UTF_8));}post(text);});}
    private void disableRecent(JSONObject instance){new AlertDialog.Builder(activity).setTitle("Disable latest managed mod?").setMessage("Its downloaded file and worlds stay intact. Prepare again to move the disabled mod out of the active game folder.").setNegativeButton("Cancel",null).setPositiveButton("Disable",(d,w)->{try{JSONObject p=instances.get(instance.getString("id"));JSONArray mods=p.optJSONArray("mods");boolean found=false;if(mods!=null)for(int n=mods.length()-1;n>=0;n--){JSONObject m=mods.getJSONObject(n);if(m.optBoolean("enabled")){m.put("enabled",false);found=true;break;}}if(found){instances.replace(p.getString("id"),p);post("Mod disabled. Prepare / repair before Play.");changed.run();}else post("No enabled managed mod to disable.");}catch(Exception e){post(e.getMessage());}}).show();}
    public void cancel(){stop(false);}
    public void stop(boolean pause){if(!busy)return;cancelRequested=true;pauseRequested=pause;try{if(dialogInstance!=null){JSONArray jobs=NativeOperations.list(activity.getFilesDir());for(int n=0;n<jobs.length();n++){JSONObject job=jobs.getJSONObject(n);if(dialogInstance.optString("id").equals(job.optString("instanceId"))&&job.optBoolean("workerActive"))NativeOperations.control(activity.getFilesDir(),job.getString("id"),pause?"pause":"cancel");}}}catch(Exception ignored){}if(pause)runtime.pause();else runtime.cancel();catalog.cancel();Thread owner=operationThread;if(owner!=null)owner.interrupt();}

    public void close(){closed=true;cancel();runtime.close();worker.shutdownNow();ui.removeCallbacksAndMessages(null);if(dialog!=null)dialog.dismiss();}
}
