package net.spudzware.nativecore.runtime;

import org.json.*;
import java.io.*;
import java.util.*;

/** Actual installer events, persisted for recovery; overall percentage counts verified steps, not guessed bytes. */
public final class InstallProgress {
    private final File file;
    private final JSONObject value;
    private long written,wireBytes,sampledBytes,sampledAt=System.nanoTime(),speed;
    private final Map<String,long[]> transfers=new LinkedHashMap<>();
    private String current = "";private boolean terminal;private long revision;

    public static JSONArray steps(boolean quest, String loader) throws Exception {
        JSONArray rows = new JSONArray();
        String[][] all = {{"prepare","Prepare installation"},{"java","Java runtime"},{"natives","Native libraries"},
            {"minecraft","Minecraft client"},{"libraries","Minecraft libraries"},{"assets","Game assets"},
            {"loader",loader.equals("vanilla")?"Vanilla runtime":loader.substring(0,1).toUpperCase(Locale.ROOT)+loader.substring(1)},
            {"vr","Vivecraft and controller configuration"},{"renderer","Mobile renderer"},{"openxr","OpenXR"},
            {"validate","Validate installation"}};
        for (String[] row : all) if (quest || !row[0].equals("vr") && !row[0].equals("openxr"))
            rows.put(new JSONObject().put("id",row[0]).put("name",row[1]).put("status","QUEUED"));
        return rows;
    }

    public InstallProgress(File file, JSONObject instance, boolean quest, String generation) throws Exception {
        this.file=file;
        value=new JSONObject().put("schemaVersion",2).put("started",System.currentTimeMillis()).put("instanceId",instance.getString("id")).put("selectionFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance))
            .put("generation",generation).put("name",instance.optString("name")).put("minecraftVersion",instance.optString("minecraftVersion"))
            .put("loader",instance.optString("loader")).put("loaderVersion",instance.optString("loaderVersion"))
            .put("status","PREPARING").put("steps",steps(quest,instance.optString("loader","vanilla"))).put("resumable",true);
        save(true);
    }
    public InstallProgress(File file,JSONObject saved)throws Exception {this.file=file;value=new JSONObject(saved.toString());current="";value.put("current","").put("status","INSTALLING");save(true);}
    public synchronized boolean finished(){return terminal;}
    public synchronized String phase(){return value.optString("status","INSTALLING");}
    public synchronized void validationPlan()throws Exception {
        value.remove("error");value.remove("stage"); // A retried validator owns fresh diagnostics.
        if(value.optInt("schemaVersion")<2)throw new IOException("Legacy progress is not a component proof. Choose Repair.");
        JSONArray rows=value.getJSONArray("steps");for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(r.getString("id").equals("validate"))r.put("status","QUEUED");else if(!r.optString("status").equals("COMPLETE"))throw new IOException("Required components are incomplete. Choose Repair.");}begin("validate");
    }
    public synchronized void repairPlan()throws Exception {JSONArray rows=new JSONArray();for(String[] r:new String[][]{{"prepare","Prepare repair"},{"repair","Repair managed files"},{"validate","Validate installation"}})rows.put(new JSONObject().put("id",r[0]).put("name",r[1]).put("status","QUEUED"));value.put("steps",rows);save(true);}
    private void save(boolean force) throws Exception {
        value.put("revision",++revision);long now=System.nanoTime();if(force||now-written>500_000_000L){RuntimeFiles.write(file,value);written=now;}
    }
    private JSONObject row(String id) throws Exception {
        JSONArray rows=value.getJSONArray("steps");for(int i=0;i<rows.length();i++)if(id.equals(rows.getJSONObject(i).getString("id")))return rows.getJSONObject(i);return null;
    }
    public synchronized void begin(String id)throws Exception {
        if(!current.isEmpty())throw new IOException("A required component is still active.");
        JSONArray rows=value.getJSONArray("steps");JSONObject target=null;
        for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(id.equals(r.getString("id"))){target=r;break;}if(!r.optString("status").equals("COMPLETE"))throw new IOException("Required component "+r.getString("name")+" must finish first.");}
        if(target==null||target.optString("status").equals("COMPLETE"))throw new IOException("Invalid component transition.");
        current=id;target.put("status",id.equals("validate")?"VERIFYING":"INSTALLING");value.put("status",id.equals("validate")?"VALIDATING":id.equals("prepare")?"PREPARING":"INSTALLING").put("component",target.getString("name")).put("current",id);save(true);
    }
    public synchronized void complete(String id,boolean reused)throws Exception {
        if(!id.equals(current))throw new IOException("Only active work may complete.");row(id).put("status","COMPLETE").put("reused",reused);current="";value.put("current","");save(true);
    }
    public synchronized void ready()throws Exception {
        JSONArray rows=value.getJSONArray("steps");for(int i=0;i<rows.length();i++)if(!rows.getJSONObject(i).optString("status").equals("COMPLETE"))throw new IOException("Required installation work is incomplete.");
        value.put("status","READY").put("resumable",false);terminal=true;save(true);
    }
    public synchronized void wire(long bytes){if(terminal)return;try{transferring(true);wireBytes+=Math.max(0,bytes);long now=System.nanoTime();if(now-sampledAt>500_000_000L){speed=(long)((wireBytes-sampledBytes)/((now-sampledAt)/1e9));sampledBytes=wireBytes;sampledAt=now;}JSONObject d=value.optJSONObject("downloads");if(d==null)d=new JSONObject();value.put("downloads",d.put("received",wireBytes).put("speed",speed));save(false);}catch(Exception ignored){}}
    public synchronized void transfer(String id,long network,long size,boolean reused,boolean complete){
        if(terminal)return;try {long[] old=transfers.get(id);long actual=Math.max(0,network);if(old!=null){actual=Math.max(old[0],actual);if(old[0]>0)reused=false;}transfers.put(id,new long[]{actual,Math.max(0,size),reused?1:0,complete?1:0});long received=0,total=0,cached=0,cachedBytes=0,done=0;
            for(long[] row:transfers.values()){received+=row[0];if(row[2]==1){cached++;cachedBytes+=row[1];}else total+=row[1];done+=row[3];}
            transferring(transfers.values().stream().anyMatch(v->v[2]==0&&v[3]==0));value.put("downloads",new JSONObject().put("received",Math.max(wireBytes,received)).put("speed",speed).put("knownTotal",total).put("reusedFiles",cached).put("reusedBytes",cachedBytes).put("filesComplete",done).put("filesTotal",transfers.size()));save(false);
        }catch(Exception ignored){}
    }
    public synchronized void update(String event,long done,long total) {
        if(terminal)return;try {value.put("stage",RuntimeLog.safe(event)).put("done",Math.max(0,done)).put("total",total);
            if(current.equals("validate"))value.put("validationDone",Math.max(0,done)).put("validationTotal",total);save(false);
        } catch(Exception ignored) {}
    }
    private void transferring(boolean active)throws Exception {
        if(current.isEmpty()||current.equals("validate"))return;
        row(current).put("status",active?"DOWNLOADING":"INSTALLING");
        value.put("status",active?"DOWNLOADING":current.equals("prepare")?"PREPARING":"INSTALLING");
    }
    public synchronized void stopping(boolean pause){try{if(!terminal){value.put("controlRequested",pause?"PAUSING":"CANCELLING");save(true);}}catch(Exception ignored){}}
    public synchronized void failed(Exception error){failed(error,"");}
    public synchronized void failed(Exception error,String requested) {
        if(terminal)return;
        try {
            boolean interrupted=error instanceof InterruptedIOException||error instanceof InterruptedException||Thread.currentThread().isInterrupted();
            String state=!requested.isEmpty()?requested:interrupted?"INTERRUPTED":current.equals("validate")?"REPAIR REQUIRED":"FAILED";
            JSONObject item=row(current);if(item!=null)item.put("status",state);terminal=true;current="";
            value.put("status",state).put("resumable",true).put("current","").put("error",RuntimeLog.safe(error.getMessage()==null?error.getClass().getSimpleName():error.getMessage()));value.remove("controlRequested");
            JSONObject downloads=value.optJSONObject("downloads");if(downloads!=null)downloads.put("speed",0);save(true);
        } catch(Exception ignored) {}
    }
    public synchronized JSONObject snapshot(boolean running){try{return summary(new JSONObject(value.toString()),running);}catch(Exception e){return null;}}
    private static JSONObject summary(JSONObject saved,boolean running)throws Exception {
        if(!running&&Arrays.asList("PREPARING","RESUMING","DOWNLOADING","INSTALLING","VALIDATING").contains(saved.optString("status"))){saved.put("status","INTERRUPTED").put("current","");JSONArray stale=saved.getJSONArray("steps");for(int i=0;i<stale.length();i++){JSONObject r=stale.getJSONObject(i);if(Arrays.asList("INSTALLING","VERIFYING","DOWNLOADING").contains(r.optString("status")))r.put("status","INTERRUPTED");}}
        int complete=0;JSONArray rows=saved.getJSONArray("steps");for(int i=0;i<rows.length();i++)if(rows.getJSONObject(i).optString("status").equals("COMPLETE"))complete++;
        return saved.put("workerActive",running).put("completedSteps",complete).put("totalSteps",rows.length()).put("overallPercent",complete*100/Math.max(1,rows.length()));
    }
    public static String component(String event,String fallback) {
        String s=event.toLowerCase(Locale.ROOT);
        if(s.startsWith("ready")||s.contains("all installed")||s.contains("checking managed"))return "validate";
        if(s.contains("renderer"))return "renderer";
        if(s.contains("openxr"))return "openxr";
        if(s.contains("vivecraft")||s.contains("quest vr component")||s.contains("controller"))return "vr";
        if(s.contains("openxr"))return "openxr";
        if(s.contains("java runtime")||s.contains("android java")||s.contains("extracting java"))return "java";
        if(s.contains("native")||s.contains("lwjgl"))return "natives";
        if(s.contains("assets")||s.contains("asset object"))return "assets";
        if(s.contains("library")||s.contains("libraries"))return "libraries";
        if(s.contains("minecraft client"))return "minecraft";
        if(s.contains("loader")||s.contains("fabric")||s.contains("quilt")||s.contains("forge"))return "loader";
        if(s.contains("prepar")||s.contains("resolving minecraft"))return "prepare";
        return fallback;
    }
    public static JSONObject read(File file,JSONObject instance,boolean running) {
        try {
            JSONObject saved=RuntimeFiles.object(file);
            if(!SpudzwareMinecraftRuntime.selectionFingerprint(instance).equals(saved.optString("selectionFingerprint")))return null;
            return summary(saved,running);
        } catch(Exception absent) {return null;}
    }
}
