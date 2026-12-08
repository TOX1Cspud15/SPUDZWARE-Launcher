package net.spudzware.launcher.mobile;

import android.app.*;
import android.content.*;
import android.os.*;
import net.spudzware.nativecore.Platform;
import net.spudzware.launcher.mobile.hosting.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;

/** Separate foreground Android process owns the real Java child and authenticated relay. */
public final class LocalHostingService extends Service {
    public static final String START="net.spudzware.launcher.mobile.START_HOSTING",STOP="net.spudzware.launcher.mobile.STOP_HOSTING",RESTART="net.spudzware.launcher.mobile.RESTART_HOSTING",CONSOLE="net.spudzware.launcher.mobile.HOST_CONSOLE",BACKUP="net.spudzware.launcher.mobile.HOST_BACKUP";
    private final ExecutorService operations=Executors.newSingleThreadExecutor();
    private final ScheduledExecutorService health=Executors.newSingleThreadScheduledExecutor();
    private volatile String id,status="offline",tunnel="disconnected",message="";
    private volatile ServerProcess process;private volatile boolean stopping,destroyed,starting;private volatile long relayGeneration;
    private ServerWorkspace.Lease worldLease;
    private volatile HostHttp preparing;private ServiceAccount account;private HostRepository repository;private TunnelAgent agent;private volatile JSONObject record;
    private PowerManager.WakeLock wake;private final ArrayDeque<String> lines=new ArrayDeque<>();
    private long startedAt,bootDeadline,lastAutoBackup,lastCpu,lastProgress;private double cpuPercent;private int port,players;private Long usedMb;
    private final Object stateLock=new Object();private PowerManager.OnThermalStatusChangedListener thermalListener;
    private volatile CountDownLatch savedWorld;
    @Override public void onCreate(){
        super.onCreate();Platform.detect(getPackageName()).requireLocalHosting();account=new ServiceAccount(this);repository=new HostRepository(this,account);
        PowerManager manager=getSystemService(PowerManager.class);wake=manager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"SPUDZWARE:LocalHosting");wake.setReferenceCounted(false);
        if(Build.VERSION.SDK_INT>=29){thermalListener=value->{if(value>=PowerManager.THERMAL_STATUS_CRITICAL){message="Device is too hot; saving and stopping the server.";stopAsync(true);}};manager.addThermalStatusListener(getMainExecutor(),thermalListener);}
        health.scheduleAtFixedRate(this::monitor,2,5,TimeUnit.SECONDS);
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        Platform.detect(getPackageName()).requireLocalHosting();
        if(intent==null){String previous=getSharedPreferences("hosting-service",0).getString("activeServer",null);if(previous!=null){id=previous;foreground("Recovering hosting…");operations.execute(()->start(previous));}else stopSelf();return START_STICKY;}
        String action=intent.getAction(),selected=intent.getStringExtra("serverId");
        if(START.equals(action)||RESTART.equals(action)){
            if(selected==null){stopSelf();return START_NOT_STICKY;}
            if(starting||stopping){message="Wait for the current hosting operation to finish.";persist();return START_STICKY;}
            if(id!=null&&!id.equals(selected)&&process!=null&&process.isAlive()){message="Stop the current server before starting another.";persist();return START_STICKY;}
            starting=true;
            id=selected;foreground(RESTART.equals(action)?"Restarting server…":"Preparing server…");
            operations.execute(()->{if(RESTART.equals(action))stopServer(false);start(selected);});
        }else if(RETRY_CONNECTION.equals(action)){operations.execute(()->retryPublic(selected));}
        else if(STOP.equals(action)){if(id==null)id=selected;foreground("Saving and stopping…");stopAsync(true);}
        else if(CONSOLE.equals(action)){if(id==null){id=selected;foreground("Checking server console…");}String command=intent.getStringExtra("command");operations.execute(()->{try{if(process==null||!id.equals(selected))throw new IOException("The selected server is offline.");if(command!=null&&command.trim().equals("stop")){stopping=true;stopServer(true);}else process.command(command);}catch(Exception e){message=safeError(e);persist();if(process==null)finish();}});}
        else if(BACKUP.equals(action)){if(id==null){id=selected;foreground("Backing up world…");}operations.execute(()->{boolean offline=process==null||!process.isAlive();try{if(record==null)record=repository.read(id);backup();message="World backup saved.";}catch(Exception e){message=safeError(e);}persist();if(offline)finish();});}
        return START_STICKY;
    }
    public static final String RETRY_CONNECTION="net.spudzware.RETRY_CONNECTION";
    private net.spudzware.nativecore.NativeOperations.ServerJob serverJob;
    private void retryPublic(String selected){
        if(destroyed||stopping||selected==null||!selected.equals(id)||!status.equals("online")||process==null||!process.isAlive()){message="Start the selected Minecraft server before reconnecting its address.";persist();return;}
        try{repository.agent(id);relayGeneration++;if(agent!=null){agent.close();agent=null;}if(serverJob!=null)serverJob.retry();connectPublic();}
        catch(Exception failure){tunnel=failure instanceof HostHttp.ServiceError&&Arrays.asList(401,403,404).contains(((HostHttp.ServiceError)failure).status)?"unauthorized":"error";if(serverJob!=null)serverJob.failed(failure);message=safeError(failure);persist();}
    }
    private void start(String serverId){
        if(destroyed||stopping||process!=null&&process.isAlive()){starting=false;return;}
        serverJob=null;
        try{
            record=repository.read(serverId);JSONObject owner=account.account();if(owner==null||!owner.getString("id").equals(record.getString("accountId")))throw new IOException("SPUDZWARE SIGN-IN REQUIRED. Sign in with the account that owns this server.");
            repository.agent(serverId);serverJob=new net.spudzware.nativecore.NativeOperations.ServerJob(getFilesDir(),record,()->stopAsync(true));
            JSONObject settings=record.getJSONObject("settings");HostingPolicy.check(this,settings.getInt("ramMb"));File directory=repository.directory(serverId);recover(directory);worldLease=ServerWorkspace.lockForService(directory);
            id=serverId;status="installing";message="Preparing Java and Minecraft server…";persist();foreground(message);if(!wake.isHeld())wake.acquire(60*60*1000L);
            getSharedPreferences("hosting-service",0).edit().putString("activeServer",id).apply();
            try(ServerSocket reserve=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){port=reserve.getLocalPort();}
            preparing=new HostHttp();File runtime=new ServerPreparer(this,preparing,value->{message=value;if(serverJob!=null)serverJob.stage(value);long now=System.currentTimeMillis();if(now-lastProgress>500){lastProgress=now;persist();}}).prepare(record,directory,port);preparing.close();preparing=null;
            if(stopping||destroyed)throw new InterruptedIOException("Server preparation cancelled.");
            RuntimeManager manager=new RuntimeManager(this,null,value->{});
            startedAt=System.currentTimeMillis();bootDeadline=startedAt+6*60*1000;lastAutoBackup=startedAt;
            process=new ServerProcess(this::consoleLine);process.start(manager.command(runtime,directory,settings.getInt("ramMb")),directory,manager.environment(runtime));
            status="starting";message="Starting Minecraft and preparing its world…";persist();
        }catch(Exception error){boolean cancelled=stopping||destroyed||error instanceof InterruptedIOException;boolean accountRequired=error instanceof HostHttp.ServiceError&&Arrays.asList(401,403,404).contains(((HostHttp.ServiceError)error).status)||String.valueOf(error.getMessage()).startsWith("SPUDZWARE SIGN-IN REQUIRED");if(serverJob!=null)serverJob.failed(cancelled?new InterruptedIOException("Server setup cancelled."):error);status=cancelled||accountRequired?"offline":"error";message=cancelled?"Server setup cancelled.":accountRequired?"SPUDZWARE SIGN-IN REQUIRED. Sign in, then start your server again.":safeError(error);append(message);if(process!=null)process.close();process=null;finish();}
        finally{starting=false;if(serverJob!=null)serverJob.leave();}
    }
    private synchronized void connectPublic(){
        if(destroyed||stopping||!status.equals("online")||process==null||!process.isAlive()||agent!=null)return;
        try{JSONObject settings=record.getJSONObject("settings");final long generation=++relayGeneration;
            agent=new TunnelAgent(id,record.getString("hostname"),port,Math.max(16,settings.getInt("maxPlayers")*2),new TunnelAgent.Owner(){
                public JSONObject credential() throws Exception{return repository.agent(id);}
                public JSONObject telemetry() throws Exception{return snapshot().getJSONObject("telemetry");}
                public String serverStatus(){return status;}
                public boolean serverRunning(){return "online".equals(status)&&process!=null&&process.isAlive();}
                public void status(String value,String detail){if(generation!=relayGeneration||destroyed||stopping)return;if(serverJob!=null)serverJob.relay(value,detail);tunnel=value;if(value.equals("connected"))message="Server and public address ready.";else if(value.equals("unauthorized"))message="SPUDZWARE SIGN-IN REQUIRED. Minecraft is still running locally. Sign in and retry the address.";else if(!detail.isEmpty())message=detail;persist();}
                public String command(String action,JSONObject settings) throws Exception{
                    if(settings!=null&&settings.length()>0){JSONObject updated=repository.read(id),old=updated.getJSONObject("settings");
                        if(!old.getString("minecraftVersion").equals(settings.getString("minecraftVersion"))||!old.getString("software").equals(settings.getString("software")))throw new IOException("Create a separate server to change Minecraft version or software; the world is preserved.");
                        if(settings.getInt("ramMb")!=old.getInt("ramMb"))HostingPolicy.check(LocalHostingService.this,settings.getInt("ramMb"));
                        if(!settings.toString().equals(old.toString())){updated.put("settings",settings);repository.save(updated);record=updated;message="Server settings changed; restart to apply.";persist();}}
                    if(action.equals("settings"))return "Settings saved; restart required.";
                    if(action.equals("stop")){stopAsync(true);return "Saving and stopping server.";}
                    if(action.equals("restart")){operations.execute(()->{stopServer(false);start(id);});return "Restart requested.";}
                    if(action.equals("start")){operations.execute(()->start(id));return "Start requested.";}
                    throw new IOException("Unsupported remote hosting action.");
                }
            });agent.start();
        }catch(Exception error){if(serverJob!=null)serverJob.failed(error);tunnel="error";message=safeError(error);append(message);persist();}
    }
    private void recover(File directory) throws Exception{
        File file=new File(directory,"spudzware.pid");if(!file.isFile())return;int pid;
        try{pid=Integer.parseInt(new String(Files.readAllBytes(file.toPath()),StandardCharsets.US_ASCII).trim());}catch(Exception ignored){Files.deleteIfExists(file.toPath());return;}
        File command=new File("/proc/"+pid+"/cmdline");
        if(command.isFile()){
            String args=new String(Files.readAllBytes(command.toPath()),StandardCharsets.UTF_8);
            java.util.List<String> exact=java.util.Arrays.asList(args.split("\u0000"));
            if(exact.contains(getApplicationInfo().nativeLibraryDir+"/libspudzware_java.so")&&exact.contains(directory.getCanonicalPath())){
                android.os.Process.sendSignal(pid,15);long end=System.currentTimeMillis()+30000;
                while(command.exists()&&System.currentTimeMillis()<end)Thread.sleep(100);
                if(command.exists()){android.os.Process.killProcess(pid);throw new IOException("Recovered an orphaned server process. Review the latest world backup before restarting.");}
            }
        }
        Files.deleteIfExists(file.toPath());
    }
    private void consoleLine(String value){
        CountDownLatch saved=savedWorld;if(saved!=null&&(value.contains("Saved the game")||value.contains("Saved the world")))saved.countDown();
        append(value);if(value.contains("Done (")&&value.contains("For help")){try{MinecraftStatus.query(port);status="online";message="Connecting your SPUDZWARE address…";operations.execute(this::connectPublic);}catch(Exception e){message="Server started; checking loopback status…";}}
        if(value.contains("FAILED TO BIND TO PORT"))message="Server port is already in use.";
        if(value.contains("OutOfMemoryError"))message="Server ran out of RAM. Reduce world distance or adjust the safe RAM preset.";
        persist();
    }
    private void append(String line){
        String safe=HostProtocol.safeLog(line);synchronized(lines){lines.addLast(safe);while(lines.size()>600)lines.removeFirst();}
        if(id!=null)try{File log=new File(repository.directory(id),"logs/spudzware-console.log");log.getParentFile().mkdirs();
            if(log.length()>2*1024*1024)Files.move(log.toPath(),new File(log.getParentFile(),"spudzware-console.previous.log").toPath(),java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            try(FileOutputStream out=new FileOutputStream(log,true)){out.write((safe+"\n").getBytes(StandardCharsets.UTF_8));}
        }catch(Exception ignored){}
    }
    private void monitor(){
        try{ServerProcess child=process;
            if(child!=null){
                if(!child.isAlive()&&!stopping){status="error";message="Minecraft server exited (code "+child.exitCode()+"). Open Console for details.";operations.execute(this::finish);persist();return;}
                if(status.equals("starting")&&System.currentTimeMillis()>bootDeadline&&!stopping){message="Minecraft server startup timed out; saving and stopping.";stopAsync(true);return;}
                if(child.isAlive()){
                    try{JSONObject result=MinecraftStatus.query(port);players=result.getJSONObject("players").getInt("online");if(status.equals("starting")){status="online";message="Connecting your SPUDZWARE address…";operations.execute(this::connectPublic);}}catch(Exception ignored){}
                    readProcessStats(child.pid());JSONObject safety=HostingPolicy.detect(this);
                    if(safety.getInt("thermal")>=PowerManager.THERMAL_STATUS_CRITICAL||!safety.getBoolean("charging")&&safety.getInt("battery")>=0&&safety.getInt("battery")<5){message="Device safety limit reached; saving and stopping.";stopAsync(true);return;}
                    if(wake!=null&&!wake.isHeld())wake.acquire(60*60*1000L);
                    if(status.equals("online")&&System.currentTimeMillis()-lastAutoBackup>30*60*1000){lastAutoBackup=System.currentTimeMillis();operations.execute(()->{try{backup();}catch(Exception e){message=safeError(e);persist();}});}
                }
            }
            persist();if(child!=null&&child.isAlive())foreground(status.equals("online")&&tunnel.equals("connected")?"Online":status.equals("online")?"Connecting public address…":"Starting…");
        }catch(Exception ignored){}
    }
    private void readProcessStats(long pid){
        if(pid<1)return;try{
            for(String row:Files.readAllLines(new File("/proc/"+pid+"/status").toPath()))if(row.startsWith("VmRSS:"))usedMb=Long.parseLong(row.replaceAll("[^0-9]",""))/1024;
            String stat=new String(Files.readAllBytes(new File("/proc/"+pid+"/stat").toPath()),StandardCharsets.US_ASCII);
            String[] values=stat.substring(stat.lastIndexOf(')')+2).split(" ");long ticks=Long.parseLong(values[11])+Long.parseLong(values[12]);long rate=android.system.Os.sysconf(android.system.OsConstants._SC_CLK_TCK);
            if(lastCpu>0)cpuPercent=Math.min(100*Runtime.getRuntime().availableProcessors(),(ticks-lastCpu)*100.0/rate/5);lastCpu=ticks;
        }catch(Exception ignored){usedMb=null;}
    }
    private void stopAsync(boolean finishService){
        if(stopping)return;stopping=true;HostHttp request=preparing;if(request!=null)request.cancel();operations.execute(()->stopServer(finishService));
    }
    private void stopServer(boolean finishService){
        relayGeneration++;if(serverJob!=null)serverJob.stopped();status="stopping";persist();
        try{if(record==null&&id!=null){record=repository.read(id);recover(repository.directory(id));}if(process!=null)process.stop();if(record!=null&&new File(repository.directory(id),"world/level.dat").isFile())backup();status="offline";message="Server stopped and saved.";}
        catch(Exception e){status="error";message=safeError(e);}
        finally{
            if(process!=null){process.close();process=null;}if(agent!=null){agent.close();agent=null;}releaseWorld();tunnel="disconnected";players=0;usedMb=null;lastCpu=0;cpuPercent=0;stopping=false;
            if(finishService)finish();else{persist();if(wake!=null&&wake.isHeld())wake.release();}
        }
    }
    private void backup() throws Exception{
        if(record==null)throw new IOException("Server not selected.");File directory=repository.directory(id);
        if(!new File(directory,"world/level.dat").isFile())throw new IOException("No generated world is available to back up.");
        ServerProcess child=process;boolean live=child!=null&&child.isAlive();
        ServerWorkspace.Lease temporary=worldLease==null?ServerWorkspace.lock(directory):null;
        try{if(live){savedWorld=new CountDownLatch(1);child.command("save-off");child.command("save-all flush");}if(live&&!savedWorld.await(20,TimeUnit.SECONDS))throw new IOException("Server did not confirm a flushed world save; backup was not created.");File target=new File(directory,"backups/world-"+System.currentTimeMillis()+".zip");target.getParentFile().mkdirs();HostFiles.backup(directory,target);}
        finally{savedWorld=null;if(temporary!=null)temporary.close();if(live&&child.isAlive())child.command("save-on");}
    }
    private JSONObject snapshot() throws Exception{
        synchronized(stateLock){
            JSONObject stats=new JSONObject().put("localPort",port==0?JSONObject.NULL:port).put("players",players).put("ramUsedMb",usedMb==null?JSONObject.NULL:usedMb).put("ramLimitMb",record==null?0:record.getJSONObject("settings").getInt("ramMb")).put("serverRunning",process!=null&&process.isAlive());
            return new JSONObject().put("serverId",id==null?JSONObject.NULL:id).put("serverStatus",status).put("tunnelStatus",tunnel).put("message",message).put("telemetry",stats).put("cpuPercent",cpuPercent).put("uptimeSeconds",process!=null&&process.isAlive()?Math.max(0,(System.currentTimeMillis()-startedAt)/1000):0).put("updatedAt",System.currentTimeMillis());
        }
    }
    private void persist(){if(id==null||repository==null)return;try{HostFiles.atomic(new File(repository.directory(id),"spudzware-status.json"),snapshot().toString().getBytes(StandardCharsets.UTF_8));}catch(Exception ignored){}}
    private void foreground(String detail){
        NotificationManager manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel("hosting","SPUDZWARE Local Hosting",NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop=PendingIntent.getService(this,0,new Intent(this,LocalHostingService.class).setAction(STOP).putExtra("serverId",id),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,LauncherActivity.class).putExtra("openHost",true),PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
        String name=record==null?"Preparing server":record.optString("name","Minecraft server");
        String usage=usedMb==null?"Checking RAM":String.format(java.util.Locale.ROOT,"RAM %.1f / %.1f GB",usedMb/1024.0,record.optJSONObject("settings").optInt("ramMb")/1024.0);
        Notification notification=new Notification.Builder(this,"hosting").setContentTitle("SPUDZWARE Local Hosting · "+name).setContentText(detail+" · Players: "+players+" · "+usage)
            .setSmallIcon(R.drawable.ic_notification).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(null,"STOP",stop).build()).build();
        startForeground(25566,notification);
    }
    private void finish(){
        relayGeneration++;if(agent!=null){agent.close();agent=null;}tunnel="disconnected";if(preparing!=null){preparing.close();preparing=null;}
        if(process!=null&&!process.isAlive()){process.close();process=null;}
        releaseWorld();getSharedPreferences("hosting-service",0).edit().remove("activeServer").apply();persist();if(wake!=null&&wake.isHeld())wake.release();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    private void releaseWorld(){if(worldLease!=null)try{worldLease.close();}catch(Exception ignored){}finally{worldLease=null;}}
    private String safeError(Exception error){String value=HostProtocol.safeLog(error.getMessage()==null?"Hosting operation failed; inspect Console.":error.getMessage());return value.substring(0,Math.min(500,value.length()));}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public void onDestroy(){
        destroyed=true;relayGeneration++;if(serverJob!=null)serverJob.stopped();if(preparing!=null)preparing.cancel();if(agent!=null)agent.close();health.shutdownNow();operations.shutdownNow();
        ServerProcess child=process;if(child!=null&&child.isAlive())new Thread(()->{try{child.stop();}catch(Exception ignored){}finally{child.close();releaseWorld();}},"spudzware-safe-server-stop").start();else {if(child!=null)child.close();releaseWorld();}
        if(wake!=null&&wake.isHeld())wake.release();if(Build.VERSION.SDK_INT>=29&&thermalListener!=null)getSystemService(PowerManager.class).removeThermalStatusListener(thermalListener);if(account!=null)account.close();super.onDestroy();
    }
}
