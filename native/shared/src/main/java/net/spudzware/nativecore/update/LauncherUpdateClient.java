package net.spudzware.nativecore.update;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.widget.*;
import net.spudzware.nativecore.NativeSettings;
import net.spudzware.nativecore.NativeOperations;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

/** Public HTTPS releases; never holds publisher credentials or silently installs. */
public final class LauncherUpdateClient implements AutoCloseable {
    public static final String API = "https://api.spudzware.net";
    private static final AtomicBoolean DOWNLOAD = new AtomicBoolean();
    public enum Stage {IDLE,CHECKING,CURRENT,AVAILABLE,DOWNLOADING,VERIFYING,READY,PERMISSION,INSTALLER,ERROR}
    public static final class View {
        public final Stage stage;public final String installed,channel,message;public final UpdatePolicy.Release release;public final int percent;
        private View(Stage s,String i,String c,String m,UpdatePolicy.Release r,int p){stage=s;installed=i;channel=c;message=m;release=r;percent=p;}
        public boolean busy(){return stage==Stage.CHECKING||stage==Stage.DOWNLOADING||stage==Stage.VERIFYING||stage==Stage.INSTALLER;}
        public String action(){return stage==Stage.READY?"INSTALL VERIFIED UPDATE":stage==Stage.PERMISSION?"ALLOW SYSTEM INSTALLER":release!=null?"DOWNLOAD UPDATE":"CHECK FOR UPDATES";}
    }
    private final Activity activity;private final NativeSettings settings;private final String platform;
    interface Connector {HttpURLConnection open(URL url)throws Exception;}
    private final Connector connector;
    private final BooleanSupplier inUse;private final ExecutorService io = Executors.newSingleThreadExecutor();
    private volatile boolean closed, cancelled;private volatile HttpURLConnection connection;
    private final AtomicBoolean checking=new AtomicBoolean();private volatile Stage stage=Stage.IDLE;private volatile String message="Check for the latest launcher release.";private volatile int percent;
    private volatile UpdatePolicy.Release available;private Consumer<View> observer;private Runnable openPage;private boolean awaitingPermission,installerOpened;
    private AlertDialog progress;private RuntimeLease installLease;private File ready;private UpdatePolicy.Release readyRelease;
    public LauncherUpdateClient(Activity activity, NativeSettings settings, BooleanSupplier inUse) {
        this(activity,settings,inUse,url->(HttpURLConnection)url.openConnection());
    }
    LauncherUpdateClient(Activity activity,NativeSettings settings,BooleanSupplier inUse,Connector connector){
        this.activity = activity;this.settings = settings;this.inUse = inUse;
        this.connector=connector;
        platform = activity.getPackageName().equals("net.spudzware.launcher.quest") ? "quest-arm64" : "android";
    }
    private boolean alive() {return !closed && !activity.isFinishing() && !activity.isDestroyed();}
    private void ui(Runnable task) {activity.runOnUiThread(() -> {if (alive()) task.run();});}
    /** Quest draws updates in its existing controller-operated panel, in both eyes. */
    public void embedded(Consumer<View> changed,Runnable open){observer=changed;openPage=open;}
    public View view(){return new View(stage,installedVersion(),settings.updateChannel(),message,available,percent);}
    private void state(Stage value,String text){stage=value;message=text;ui(()->{if(observer!=null)observer.accept(view());});}
    private void page(){if(openPage!=null)openPage.run();}
    public boolean blocksPlay(){return available!=null&&available.required;}
    public boolean allowPlay(){if(!blocksPlay())return true;ui(()->offer(available));return false;}
    public void primary(){if(view().busy())return;if(stage==Stage.PERMISSION){openInstallSettings();return;}if(ready!=null){install();return;}if(available!=null)download(available);else check(true);}
    public void cancelDownload(){cancelled=true;HttpURLConnection c=connection;if(c!=null)c.disconnect();}
    public void selectChannel(String channel){if(view().busy())return;if(!Arrays.asList("stable","beta").contains(channel))throw new IllegalArgumentException("Choose Stable or Beta");settings.updateChannel(channel);available=null;ready=null;readyRelease=null;state(Stage.IDLE,"Channel changed. Check for its latest release.");}
    public void checkOnLaunch() {check(false);}
    public void showSettings() {
        if(openPage!=null){page();return;}
        String[] channels = {"stable", "beta"};
        new AlertDialog.Builder(activity).setTitle("Launcher updates · " + settings.updateChannel())
            .setMessage("Installed version " + installedVersion() + "\nWindows, Android and Quest releases are independent.")
            .setPositiveButton("Check for updates", (d, w) -> check(true))
            .setNeutralButton("Channel", (d, w) -> new AlertDialog.Builder(activity).setTitle("Update channel")
                .setSingleChoiceItems(channels, Arrays.asList(channels).indexOf(settings.updateChannel()), (dialog, n) -> {selectChannel(channels[n]);dialog.dismiss();showSettings();})
                .setNegativeButton("Cancel", null).show()).setNegativeButton("Close", null).show();
    }
    private String installedVersion() {try {return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;} catch (Exception e) {return "0.0.0";}}
    private HttpURLConnection open(String address) throws Exception {
        HttpURLConnection c = connector.open(new URL(address));c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setRequestProperty("User-Agent","SPUDZWARE-Launcher/"+installedVersion()+" ("+platform+"; Android)");c.setRequestProperty("Accept",address.contains("/files/")||address.endsWith("/download")?"application/vnd.android.package-archive":"application/json");connection = c;return c;
    }
    private JSONObject metadata(String endpoint,boolean allowMissing)throws Exception {
        HttpURLConnection c=open(endpoint);
        try {
            c.setUseCaches(false);c.setRequestProperty("Cache-Control","no-cache");
            int code=c.getResponseCode();
            if(allowMissing&&code==404)return null;
            if(code!=200)throw new IOException("Update service returned HTTP "+code);
            try(InputStream in=c.getInputStream()){
                ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                byte[] buffer=new byte[8192];int count;
                while((count=in.read(buffer))!=-1){
                    if(bytes.size()+count>256*1024)throw new IOException("Update metadata exceeds the limit");
                    bytes.write(buffer,0,count);
                }
                return new JSONObject(bytes.toString("UTF-8"));
            }
        }finally{c.disconnect();connection=null;}
    }
    public void check(boolean manual) {
        if(closed||DOWNLOAD.get()||!checking.compareAndSet(false,true))return;
        final String channel = settings.updateChannel(), current = installedVersion();
        state(Stage.CHECKING,"Checking for launcher updates…");if(manual)ui(this::page);
        try{io.execute(() -> {try {
            JSONObject catalog=metadata(API+"/api/launcher/releases",true);
            UpdatePolicy.Release release=catalog==null?null:UpdatePolicy.approvedRelease(catalog,platform,channel,current);
            if(release==null){
                String endpoint=API+"/api/launcher/update/check?platform="+platform+"&channel="+channel+"&currentVersion="+URLEncoder.encode(current,"UTF-8");
                JSONObject response=metadata(endpoint,true);
                if(response!=null&&response.getBoolean("updateAvailable"))release=new UpdatePolicy.Release(response,platform,channel,current);
            }
            if (!channel.equals(settings.updateChannel())) return;
            if(release==null){available=null;String text="No newer launcher update is available.";state(Stage.CURRENT,text);if(manual&&openPage==null)ui(()->new AlertDialog.Builder(activity).setTitle("Launcher updates").setMessage(text).setPositiveButton("OK",null).show());return;}
            UpdatePolicy.Release offer=release;available=offer;state(Stage.AVAILABLE,"Version "+offer.version+" is available.");if(!inUse.getAsBoolean())ui(()->offer(offer));
        } catch (Exception e) {state(Stage.ERROR,"Could not check for updates. "+RuntimeLog.safe(e.getMessage()));if (manual&&openPage==null) ui(() -> showProblem("Could not check for updates. Your launcher is still available.", e, () -> check(true)));}finally{checking.set(false);}});}catch(RejectedExecutionException stopped){checking.set(false);}
    }
    private void offer(UpdatePolicy.Release r) {
        if(openPage!=null){page();return;}
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle(r.required ? "Update required" : "SPUDZWARE update available")
            .setMessage("What’s new in version " + r.version + " · " + r.channel + "\n\n" + r.notes + (r.required ? "\n\nThe publisher requires this version to keep your launcher supported. Approve installation in the system installer." : ""))
            .setPositiveButton("Update now", (d, w) -> download(r));
        if (r.required) dialog.setCancelable(false);else dialog.setNegativeButton("Later", null);dialog.show();
    }
    private void problem(String message, Exception error) {
        state(Stage.ERROR,message+" "+RuntimeLog.safe(error.getMessage()));if(openPage!=null){page();return;}
        showProblem(message,error,null);
    }
    private void showProblem(String message, Exception error, Runnable retry) {
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity).setTitle("Launcher update needs attention").setMessage(message)
            .setNeutralButton("Technical details", (d, w) -> new AlertDialog.Builder(activity).setTitle("Update details").setMessage(RuntimeLog.safe(error.getMessage())).setPositiveButton("Close", null).show());
        if (retry == null) dialog.setPositiveButton("OK", null);
        else dialog.setPositiveButton("Retry check", (d, w) -> retry.run()).setNegativeButton("Close", null);
        dialog.show();
    }
    private void idle() throws Exception {
        if (inUse.getAsBoolean()) throw new IOException("Finish the current launcher operation before updating");
        JSONArray jobs = NativeOperations.list(activity.getFilesDir());for (int n = 0; n < jobs.length(); n++) if (Arrays.asList("INSTALLING", "VALIDATING").contains(jobs.getJSONObject(n).optString("status"))) throw new IOException("Finish or cancel the active installation before updating");
        File[] servers = new File(activity.getFilesDir(), "local-servers").listFiles();if (servers != null) for (File server : servers) {
            File pid = new File(server, "spudzware.pid");if (pid.isFile()) {String value = new String(Files.readAllBytes(pid.toPath()), StandardCharsets.US_ASCII).trim();File command = new File("/proc/" + value + "/cmdline");if (value.matches("[0-9]{1,10}") && command.isFile() && new String(Files.readAllBytes(command.toPath()),StandardCharsets.UTF_8).contains(server.getCanonicalPath())) throw new IOException("Save and stop Local Hosting before installing this update");}
        }
    }
    public void download(UpdatePolicy.Release release) {
        if(closed)return;
        try {idle();} catch (Exception e) {problem("Finish active work and stop your local server before updating. Your update can be checked again afterward.", e);return;}
        if (!DOWNLOAD.compareAndSet(false, true)) return;cancelled = false;
        LinearLayout body = new LinearLayout(activity);body.setOrientation(1);TextView label = new TextView(activity);label.setPadding(32, 24, 32, 24);label.setText("Downloading update…");body.addView(label);ProgressBar bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);bar.setMax(100);body.addView(bar);
        if(openPage==null)progress = new AlertDialog.Builder(activity).setTitle("Updating SPUDZWARE").setView(body).setCancelable(false).setNegativeButton("Cancel download", (d, w) -> cancelDownload()).show();
        percent=0;state(Stage.DOWNLOADING,"Downloading the signed launcher update…");page();
        try{io.execute(() -> {
            File partial = null;try {
                if(cancelled||closed)throw new InterruptedIOException("Update cancelled");if (!release.channel.equals("stable")&&!settings.updateChannel().equals(release.channel)) throw new IOException("Update channel changed; check again");UpdatePolicy.url(release.url);
                File dir = new File(activity.getCacheDir(), "updates");dir.mkdirs();partial = new File(dir, release.sha256 + ".partial");File apk = new File(dir, release.sha256 + ".apk");
                if (!apk.isFile() || !RuntimeFiles.sha256(apk, System.nanoTime() + TimeUnit.MINUTES.toNanos(5)).equals(release.sha256)) {
                    long offset = partial.isFile() ? partial.length() : 0;
                    if (offset > release.size) {Files.deleteIfExists(partial.toPath());offset = 0;}
                    if (offset < release.size) receive(release, partial, offset, label, bar);
                    if (partial.length() < release.size) throw new EOFException("Update download interrupted. Retry to resume.");
                    if (!RuntimeFiles.sha256(partial, System.nanoTime() + TimeUnit.MINUTES.toNanos(5)).equals(release.sha256)) {Files.deleteIfExists(partial.toPath());throw new IOException("Update SHA-256 mismatch");}
                    state(Stage.VERIFYING,"Verifying package and installed app signature…");ui(() -> label.setText(message));verifyArchive(partial, release);RuntimeFiles.move(partial, apk);
                } else verifyArchive(apk, release);
                if (cancelled || closed) throw new InterruptedIOException("Update cancelled");
                ui(() -> {if (progress != null) progress.dismiss();ready = apk;readyRelease = release;confirmInstall();});
            } catch (Exception e) {ui(() -> {if (progress != null) progress.dismiss();if (!cancelled) problem("The update could not be downloaded or verified. Nothing was installed. Check your connection and try again.", e);else state(Stage.AVAILABLE,"Download paused. Choose Download to resume safely.");});}
            finally {DOWNLOAD.set(false);HttpURLConnection c = connection;if (c != null) c.disconnect();connection = null;}
        });}catch(RejectedExecutionException stopped){DOWNLOAD.set(false);}
    }
    private void receive(UpdatePolicy.Release release, File partial, long offset, TextView label, ProgressBar bar) throws Exception {
        HttpURLConnection c = open(release.url);
        try {
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (offset > 0) c.setRequestProperty("Range", "bytes=" + offset + "-");
            int code = c.getResponseCode();
            if (code == 200) offset = 0;
            else if (code != 206 || !("bytes " + offset + "-" + (release.size - 1) + "/" + release.size).equals(c.getHeaderField("Content-Range")))
                throw new IOException("Update download did not match the expected range");
            if (c.getContentLengthLong() != release.size - offset) throw new IOException("Update download size mismatch");
            long done = offset, last = 0;
            try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(partial, offset > 0)) {
                byte[] bytes = new byte[128 * 1024];
                int n;
                while ((n = in.read(bytes)) != -1) {
                    if (cancelled || closed || Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Update download cancelled");
                    done += n;
                    if (done > release.size) throw new IOException("Update exceeds its declared size");
                    out.write(bytes, 0, n);
                    long now = System.nanoTime();
                    if (now - last > 500_000_000L) {
                        last = now;
                        percent = (int)(100 * done / release.size);
                        state(Stage.DOWNLOADING, "Downloading update… " + done / 1048576 + " / " + release.size / 1048576 + " MB");
                        ui(() -> {label.setText(message);bar.setProgress(percent);});
                    }
                }
            }
        } finally {c.disconnect();connection = null;}
    }
    private static Set<String> signers(PackageInfo info) throws Exception {
        Signature[] signatures = Build.VERSION.SDK_INT >= 28 && info.signingInfo != null ? info.signingInfo.getApkContentsSigners() : info.signatures;
        Set<String> hashes = new HashSet<>();if (signatures != null) for (Signature signature : signatures) {byte[] digest = MessageDigest.getInstance("SHA-256").digest(signature.toByteArray());StringBuilder h = new StringBuilder();for (byte b : digest) h.append(String.format(Locale.ROOT, "%02x", b));hashes.add(h.toString());}return hashes;
    }
    private void verifyArchive(File apk, UpdatePolicy.Release r) throws Exception {
        if (apk.length() != r.size) throw new IOException("APK size mismatch");PackageManager pm = activity.getPackageManager();int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo installed = pm.getPackageInfo(activity.getPackageName(), flags), archive = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);if (archive == null) throw new IOException("Downloaded file is not a valid APK");
        UpdatePolicy.installedPackage(r, installed.packageName, Build.VERSION.SDK_INT >= 28 ? installed.getLongVersionCode() : installed.versionCode, signers(installed), archive.packageName, archive.versionName, Build.VERSION.SDK_INT >= 28 ? archive.getLongVersionCode() : archive.versionCode, signers(archive));
        UpdatePolicy.nativeArchive(apk, platform, Build.SUPPORTED_ABIS);
    }
    private void confirmInstall() {
        if (ready == null) return;state(Stage.READY,"Update verified. The system installer will ask for your approval; app data stays in place.");if(openPage!=null){page();return;}new AlertDialog.Builder(activity).setTitle("Update verified").setMessage("Version " + readyRelease.version + " is verified. Android/Quest will ask you to approve installation. Your app data stays in place.")
            .setPositiveButton("Install update", (d, w) -> install()).setNegativeButton("Later", null).show();
    }
    private void install() {
        try {idle();if (!readyRelease.channel.equals("stable")&&!settings.updateChannel().equals(readyRelease.channel)) throw new IOException("Update channel changed; check again");
            if (Build.VERSION.SDK_INT >= 26 && !activity.getPackageManager().canRequestPackageInstalls()) {state(Stage.PERMISSION,"Allow SPUDZWARE to open the system installer, then return to install the verified update.");if(openPage!=null){page();return;}new AlertDialog.Builder(activity).setTitle("Allow SPUDZWARE updates").setMessage(message).setPositiveButton("Open system settings", (d, w) -> openInstallSettings()).setNegativeButton("Later", null).show();return;}
            installLease = RuntimeLease.acquire(new File(activity.getFilesDir(), "minecraft-runtime-cache"));
            Uri uri = new Uri.Builder().scheme("content").authority(activity.getPackageName() + ".updater.files").appendPath(ready.getName()).build();
            Intent install = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            install.setClipData(ClipData.newRawUri("SPUDZWARE update", uri));activity.startActivity(install);installerOpened=true;state(Stage.INSTALLER,"Approve the update in the system installer.");
        } catch (Exception e) {releaseInstallLease();problem("The system installer could not be opened. Nothing was installed.", e);}
    }
    private void openInstallSettings(){try{awaitingPermission=true;activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:"+activity.getPackageName())));}catch(Exception e){awaitingPermission=false;problem("System install settings could not be opened.",e);}}
    private void releaseInstallLease(){if(installLease!=null){try{installLease.close();}catch(Exception ignored){}installLease=null;}}
    public void resume() {releaseInstallLease();if(!alive())return;if(awaitingPermission){awaitingPermission=false;if(activity.getPackageManager().canRequestPackageInstalls())confirmInstall();}else if(installerOpened){installerOpened=false;state(Stage.READY,"Installer closed. If you cancelled, you can install the verified update when ready.");}}
    @Override public void close() {
        final AlertDialog dialog;final HttpURLConnection current;final RuntimeLease lease;
        synchronized(this){if(closed)return;closed=true;cancelled=true;dialog=progress;progress=null;current=connection;lease=installLease;installLease=null;}
        if(dialog!=null)activity.runOnUiThread(dialog::dismiss);
        io.shutdownNow();
        net.spudzware.nativecore.AsyncCleanup.execute("update transport",()->{try{if(current!=null)current.disconnect();}finally{if(lease!=null)try{lease.close();}catch(Exception error){android.util.Log.e("SPUDZWARE-CLEANUP","Update lease close failed",error);}}});
    }
}
