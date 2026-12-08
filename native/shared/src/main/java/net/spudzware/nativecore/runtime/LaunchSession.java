package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.charset.StandardCharsets;import java.text.SimpleDateFormat;import java.util.*;import java.util.zip.*;
import org.json.*;
/** Per-attempt bounded evidence. Native writers append facts; one reducer drives every launch UI. */
public final class LaunchSession {
 public final File directory;public final JSONObject info;
 private final List<String> secrets;private final Set<String> outputFacts=new HashSet<>();
 private final Set<String> memoryPhases=new HashSet<>();
 private long eventOffset,outputOffset,visualSavedAt;private boolean visualWatchdogRecorded;private String eventPending="",outputPending="";private final LaunchStateMachine state=new LaunchStateMachine();
 private LaunchSession(File dir,JSONObject metadata,List<String> credentials){directory=dir;info=metadata;secrets=new ArrayList<>(credentials);}
 public static LaunchSession create(File instance,JSONObject profile,List<String> secrets)throws Exception{
  return create(instance,profile,secrets,-1);
 }
 public static LaunchSession create(File instance,JSONObject profile,List<String> secrets,int bootCount)throws Exception{
  File root=child(instance,"launches");if(!root.isDirectory()&&!root.mkdirs())throw new IOException("Cannot create launch history directory");
  String id=new SimpleDateFormat("yyyyMMdd-HHmmss",Locale.ROOT).format(new Date())+"-"+UUID.randomUUID();File dir=child(root,id);if(!dir.mkdir())throw new IOException("Cannot create launch session");
  JSONObject info=new JSONObject().put("schema",1).put("sessionId",id).put("startedAt",System.currentTimeMillis()).put("pid",android.os.Process.myPid()).put("instanceId",profile.getString("id")).put("instanceName",profile.optString("name","My VR World")).put("minecraftVersion",profile.optString("minecraftVersion")).put("loader",profile.optString("loader")).put("loaderVersion",profile.optString("loaderVersion")).put("platform","Quest ARM64 · Vivecraft / OpenXR");
  info.put("startedAtMonotonicMs",android.os.SystemClock.elapsedRealtime()).put("monotonicClock","CLOCK_BOOTTIME");
  if(bootCount>=0)info.put("bootCount",bootCount).put("bootCountSource","Settings.Global.BOOT_COUNT");
  writeAtomic(new File(dir,"instance.json"),info);LaunchSession session=new LaunchSession(dir,info,secrets);session.fact("PREPARING","Preparing launch");session.fact("XR_VISUAL_PROTOCOL","Quest visual observation protocol4035; audio is not frame proof");writeAtomic(new File(root,"current.json"),new JSONObject().put("sessionId",id));try{session.prune(root);}catch(IOException error){android.util.Log.w("SPUDZWARE-LAUNCH","Old history could not be pruned; keeping it and continuing the new launch",error);}return session;
 }
 public static LaunchSession open(File instance,String id,List<String> secrets)throws Exception{
  if(id==null||!id.matches("[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}"))throw new IOException("Invalid launch session ID");
  File dir=child(child(instance,"launches"),id);if(!dir.isDirectory())throw new IOException("Launch session is unavailable");JSONObject info=RuntimeFiles.object(child(dir,"instance.json"));if(info.optInt("schema")!=1||!id.equals(info.optString("sessionId"))||!instance.getName().equals(info.optString("instanceId")))throw new IOException("Launch session ownership/schema mismatch");return new LaunchSession(dir,info,secrets);
 }
 public static LaunchSession latest(File instance,List<String> secrets)throws Exception{
  File root=child(instance,"launches");File pointer=child(root,"current.json");if(pointer.isFile()){try{return open(instance,RuntimeFiles.object(pointer).getString("sessionId"),secrets);}catch(Exception error){android.util.Log.w("SPUDZWARE-LAUNCH","Current launch pointer invalid; inspecting retained sessions",error);}}File[] dirs=root.listFiles(f->f.isDirectory()&&!java.nio.file.Files.isSymbolicLink(f.toPath())&&f.getName().matches("[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}"));if(dirs==null||dirs.length==0)return null;
  Arrays.sort(dirs,Comparator.comparingLong(LaunchSession::createdAt).reversed());return open(instance,dirs[0].getName(),secrets);
 }
 public String id(){return info.optString("sessionId");}
 public synchronized void attachRuntime(int pid)throws Exception{info.put("launcherPid",info.optInt("pid")).put("pid",pid).put("runtimePid",pid);writeAtomic(new File(directory,"instance.json"),info);}
 public synchronized void task(String field,int id)throws Exception{if(!Arrays.asList("launcherTaskId","runtimeTaskId").contains(field)||id<0)throw new IOException("Invalid launch task identity");info.put(field,id);writeAtomic(new File(directory,"instance.json"),info);fact("TASK_IDENTITY",field+"="+id);}
 public synchronized void identity(String field,String id)throws Exception{if(!Arrays.asList("selectedInstanceId","launchInstanceId","runtimeInstanceId").contains(field)||!info.getString("instanceId").equals(id))throw new IOException("Launch instance identity mismatch: "+field);info.put(field,id);writeAtomic(new File(directory,"instance.json"),info);fact("INSTANCE_IDENTITY",field+"="+id);}
 public synchronized void addSecrets(List<String> values){for(String value:values)if(value!=null&&!value.isEmpty()&&!secrets.contains(value))secrets.add(value);}
 public File runtimeLog(){return new File(directory,"runtime.log");}
 private synchronized String clean(String text){for(String secret:secrets)if(secret!=null&&!secret.isEmpty())text=text.replace(secret,"[REDACTED]");return RuntimeLog.safe(text);}
 public synchronized void fact(String type,String detail)throws Exception{fact(new JSONObject().put("type",type).put("detail",clean(detail==null?"":detail)));}
 public synchronized void fact(JSONObject event)throws Exception{
  String phase=event.optString("type");if(Arrays.asList("PREPARING","RUNTIME_PREPARE","JLI_ENTERED","FABRIC_STARTED","MINECRAFT_STARTED","RESOURCES_LOADING","AUDIO_READY","VIVECRAFT_STARTED","OPENXR_STARTED","GAME_FRAME","JLI_RETURN","PROCESS_ENDED").contains(phase))memory(phase);
  if(event.optString("type").equals("PREPARATION_FAILED")||event.optString("type").equals("PROCESS_ENDED")){for(StackTraceElement frame:new Throwable().getStackTrace())if(!frame.getClassName().equals(LaunchSession.class.getName())){event.put("origin",frame.getClassName()+"."+frame.getMethodName()+":"+frame.getLineNumber());break;}}
  event.put("time",System.currentTimeMillis()).put("monotonicMs",android.os.SystemClock.elapsedRealtime()).put("clock","CLOCK_BOOTTIME").put("sessionId",id()).put("pid",info.optInt("pid")).put("writerPid",android.os.Process.myPid()).put("tid",android.os.Process.myTid()).put("source","SPUDZWARE");append(new File(directory,"events.ndjson"),clean(event.toString())+"\n",512*1024);
  String line="["+new SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date())+"] [SPUDZWARE-LAUNCH] sessionId="+id()+" monotonicMs="+event.optLong("monotonicMs")+" clock=CLOCK_BOOTTIME writerPid="+android.os.Process.myPid()+" tid="+android.os.Process.myTid()+" "+event.optString("type")+" "+event.optString("detail")+"\n";
  append(new File(directory,"launch.log"),clean(line),1024*1024);append(new File(directory,"console.log"),clean(line),4*1024*1024);android.util.Log.i("SPUDZWARE-LAUNCH",clean(line.trim()));
 }
 public synchronized void lifecycle(String facet,String value){try{fact(new JSONObject().put("type","LIFECYCLE").put("facet",facet).put("detail",value));}catch(Exception e){android.util.Log.e("SPUDZWARE-LAUNCH","Lifecycle evidence unavailable",e);}}
 public synchronized void config(String redactedPlan)throws Exception{writeText(new File(directory,"launch-configuration.txt"),clean(redactedPlan));}
 public synchronized void receipt(String generation)throws Exception{if(!generation.matches("[a-f0-9-]{36}"))throw new IOException("Invalid receipt generation");info.put("receiptGeneration",generation);writeAtomic(new File(directory,"instance.json"),info);fact("RECEIPT_VALIDATED","Managed installation verification completed; receipt generation="+generation);}
 public synchronized void memory(String phase){
  if(memoryPhases.size()>=48||!memoryPhases.add(phase))return;
  try{String role=android.os.Process.myPid()==info.optInt("runtimePid")?"minecraft":"launcher";append(new File(directory,role+"-memory.ndjson"),clean(RuntimeMemorySnapshot.capture(phase,info).toString())+"\n",256*1024);}catch(Exception error){android.util.Log.w("SPUDZWARE-MEMORY","Memory sample unavailable: "+error.getClass().getSimpleName());}
 }
 public synchronized void visual(JSONObject observed)throws Exception{
  if(observed.optInt("schema")!=1||observed.optInt("pid")!=info.optInt("runtimePid",info.optInt("pid")))return;
  long now=System.currentTimeMillis();boolean warning=QuestVisualWatchdog.needsAttention(observed);
  if(now-visualSavedAt>=1000||warning&&!visualWatchdogRecorded){JSONObject correlated=new JSONObject(clean(observed.toString())).put("sessionId",id()).put("receivedAtMonotonicMs",android.os.SystemClock.elapsedRealtime()).put("receivedClock","CLOCK_BOOTTIME");writeAtomic(new File(directory,"xr-visual-state.json"),correlated);visualSavedAt=now;}
  if(warning&&!visualWatchdogRecorded){visualWatchdogRecorded=true;JSONObject attention=new JSONObject(clean(observed.toString())).put("recordedAt",now).put("action","Diagnostic only: runtime left alive; view/export on next launcher start");writeAtomic(new File(directory,"xr-visual-attention.json"),attention);fact("XR_VISUAL_ATTENTION","No qualified stereo frame after20s of running session. Last milestone="+observed.optString("lastSuccessfulMilestone")+"; "+observed.optString("reason")+"; inFlight="+observed.optJSONArray("callsInFlight"));}
 }
 public synchronized JSONObject refresh()throws Exception{
  JSONObject disk=RuntimeFiles.object(new File(directory,"instance.json"));if(!id().equals(disk.optString("sessionId"))||!info.getString("instanceId").equals(disk.optString("instanceId")))throw new IOException("Launch identity changed on disk");for(String key:new String[]{"pid","runtimePid","launcherPid","selectedInstanceId","launchInstanceId","runtimeInstanceId","launcherTaskId","runtimeTaskId","receiptGeneration"})if(disk.has(key))info.put(key,disk.get(key));
  File output=runtimeLog();if(output.isFile()){
   Read read=readNew(output,outputOffset,outputPending,256*1024);outputOffset=read.offset;outputPending=read.pending;
   for(String line:read.lines){if(android.os.Process.myPid()==info.optInt("runtimePid")&&line.contains("MenuWorlds: Building geometry"))memory("MENU_WORLD_GEOMETRY_START");String fact=LaunchStateMachine.outputFact(line);if(fact!=null&&outputFacts.add(fact)){fact(fact,line);if((fact.equals("FABRIC_STARTED")||fact.equals("MINECRAFT_STARTED"))&&outputFacts.add("JAVA_MAIN_REACHED")){fact("JAVA_MAIN_STARTING","Observed real loader/client Java output");fact("JAVA_MAIN_REACHED",line);}}}
  }
  Read read=readNew(new File(directory,"events.ndjson"),eventOffset,eventPending,1024*1024);eventOffset=read.offset;eventPending=read.pending;
  for(String line:read.lines)try{JSONObject original=new JSONObject(line),owned=LaunchStateMachine.ownedEvent(original,info.optInt("runtimePid",info.optInt("pid")));if(owned!=original||owned.optString("type").equals("CHILD_PROCESS_EXIT"))android.util.Log.i("SPUDZWARE-CHILD-PROCESS",owned.toString());state.apply(owned);}catch(JSONException error){android.util.Log.w("SPUDZWARE-LAUNCH","Malformed launch fact ignored with diagnostic",error);}
  File journal=new File(directory,"native-exit.json");if(journal.isFile()){try{JSONObject exit=RuntimeFiles.object(journal);if(exit.optInt("schema")==1&&exit.optInt("pid")==info.optInt("pid")&&exit.optLong("finishedAt")>=info.optLong("startedAt")&&exit.opt("javaExitCode") instanceof Number){state.apply(new JSONObject().put("type","PROCESS_STATUS").put("code",exit.getInt("javaExitCode")).put("detail","Observed libc "+exit.optString("method","exit")+" status; native signal classification takes precedence"));if(!state.snapshot().optString("classification").equals("NATIVE_SIGNAL"))state.apply(new JSONObject().put("type","JVM_EXIT").put("code",exit.getInt("javaExitCode")));}}catch(Exception error){android.util.Log.w("SPUDZWARE-LAUNCH","Native exit journal malformed",error);}}
  JSONObject snapshot=state.snapshot().put("session",new JSONObject(info.toString()));String full=tail(output,128*1024);String console=tail(new File(directory,"console.log"),64*1024);
  String nativeAbort=RuntimeDiagnostics.nativeAbortMessage(tail(new File(directory,"native-fatal.log"),64*1024));if(nativeAbort.isEmpty())nativeAbort=RuntimeDiagnostics.nativeAbortMessage(tail(new File(directory,"stderr.log"),64*1024));if(!nativeAbort.isEmpty()&&snapshot.getJSONObject("facets").optString("NativeAbortMessage").isEmpty())snapshot.getJSONObject("facets").put("NativeAbortMessage",clean(nativeAbort));
  String first=tail(new File(directory,"first-error.log"),64*1024);String excerpt=RuntimeDiagnostics.excerpt(first.isEmpty()?full:first,snapshot.isNull("exitCode")?null:snapshot.getInt("exitCode"));if(excerpt.startsWith("No Java exception")&&!snapshot.optString("error").isEmpty())excerpt="Runtime error: "+snapshot.getString("error")+"\n"+excerpt;if(!snapshot.optBoolean("terminal")&&excerpt.startsWith("No Java exception"))excerpt="No Java exception has been captured yet.";if(snapshot.optJSONObject("failure")!=null)writeAtomic(new File(directory,"failure-transition.json"),snapshot.getJSONObject("failure"));snapshot.put("console",console).put("firstError",clean(excerpt));
  File visual=new File(directory,"xr-visual-state.json");if(visual.isFile())snapshot.put("visual",RuntimeFiles.object(visual));
  boolean attention=QuestVisualWatchdog.previousNeedsAttention(snapshot,new File(directory,"xr-visual-attention.json").isFile());snapshot.put("needsAttention",attention);
  JSONObject persisted=new JSONObject(snapshot.toString());persisted.remove("console");writeAtomic(new File(directory,"runtime.json"),persisted);return snapshot;
 }
 /** Only call after AM confirms the matching process ended, never because focus changed. */
 public synchronized void processEnded(String evidence)throws Exception{JSONObject current=refresh();if(!current.optJSONObject("facets").optString("MinecraftProcess").equals("ENDED")){fact("PROCESS_ENDED",evidence);refresh();}}
 public static String failureText(JSONObject state){
  JSONObject visual=state.optJSONObject("visual");String visualText=visual==null?"Visual pipeline: no game XR snapshot captured.":"Last visual milestone: "+visual.optString("lastSuccessfulMilestone")+"\n"+visual.optString("reason")+"\nLast API: "+visual.optString("lastApi")+" XrResult="+visual.optInt("latestXrResult")+"\nCalls in flight: "+visual.optJSONArray("callsInFlight");
  if(state.optBoolean("needsAttention")&&!state.optBoolean("terminal"))return visualText+"\nMinecraft was not killed by the visual watchdog.\n"+state.optString("firstError");
  if(!state.optString("classification").equals("NATIVE_SIGNAL"))return visualText+"\n"+state.optString("classification")+(state.isNull("exitCode")?"":" · exit "+state.optInt("exitCode"))+"\n"+state.optString("failureReason")+"\n"+state.optString("firstError","No Java exception was captured.");
  JSONObject facets=state.optJSONObject("facets");if(facets==null)facets=new JSONObject();int signal=facets.optInt("NativeSignal");String first=state.optString("firstError");
  String java=first.startsWith("No Java exception")?(facets.has("JavaMain")?"None captured before the native abort.":"None captured — native abort before any observed Java main/bootstrap output."):first;
  return "Stage: "+(state.optString("stage").equals("JLI_Launch entered")?"Starting JVM / JLI_Launch":state.optString("stage"))+"\nClassification: NATIVE_SIGNAL\nSignal: "+(signal==6?"SIGABRT (6)":Integer.toString(signal))+"\nProcess status: "+(facets.has("ProcessStatus")?facets.optInt("ProcessStatus")+" ("+facets.optString("ProcessStatusSource")+")":"not captured")+"\n"+(facets.has("JavaMain")?"Earlier Java diagnostics (not established native-crash cause): ":"Java exception: ")+java+"\nAbort message: "+facets.optString("NativeAbortMessage","not yet captured; export native crash details");
 }
 public synchronized void nativeCrash(JSONObject crash)throws Exception{
  JSONObject safe=new JSONObject(clean(crash.toString()));writeAtomic(child(directory,"native-crash.json"),safe);writeText(child(directory,"native-crash.txt"),clean(NativeCrashTrace.text(safe)));JSONObject signal=safe.optJSONObject("signal");
  // fact() stamps the writer's tid; retain the original crashing thread separately.
  if(signal!=null&&signal.optInt("number")>0)fact(new JSONObject().put("type","ANDROID_NATIVE_CRASH").put("code",signal.getInt("number")).put("origin","Android debuggerd original-thread tombstone").put("abortMessage",safe.optString("abortMessage")).put("crashingTid",safe.optInt("tid")).put("threadName",safe.optString("threadName")));
  writeText(child(directory,"native-crash-status.txt"),"CAPTURED: matching Android native tombstone; see native-crash.txt.\n");
  for(String line:clean(NativeCrashTrace.text(safe)).split("\n"))for(int at=0;at<line.length();at+=3000)android.util.Log.e("SPUDZWARE-NATIVE-CRASH",line.substring(at,Math.min(at+3000,line.length())));
 }
 public synchronized void nativeCrashUnavailable(String reason)throws Exception{writeText(child(directory,"native-crash-status.txt"),clean(reason));android.util.Log.w("SPUDZWARE-NATIVE-CRASH",clean(reason));}
 public synchronized void nativeDiagnosticInfo(JSONObject value)throws Exception{writeAtomic(child(directory,"native-diagnostic-profile.json"),new JSONObject(clean(value.toString())));}
 public synchronized void nativeAllocatorEvidence()throws Exception{File ring=child(directory,"native-allocator.ring");if(!ring.isFile())return;String value;try{value=NativeAllocatorEvidence.read(ring,info.optInt("pid"));}catch(IOException error){value="Native allocator trace unavailable: "+error.getMessage()+"\n";}writeText(child(directory,"native-allocator-trace.txt"),clean(value));}
 public synchronized void androidExitEvidence(String value)throws Exception{writeText(new File(directory,"android-exit-history.txt"),clean(value));}
 public File export(File game,File destination)throws Exception{
  refresh();nativeAllocatorEvidence();if(!destination.isDirectory()&&!destination.mkdirs())throw new IOException("Cannot create log export directory");
  File zip=new File(destination,"SPUDZWARE-QUEST-LOGS-"+id()+"-"+UUID.randomUUID()+".zip");long[] budget={16*1024*1024};
  try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(zip))){
   for(String name:new String[]{"xr-visual-state.json","xr-visual-attention.json","native-diagnostic-profile.json","native-openxr-trace.txt","native-allocator-trace.txt","native-modules.txt","native-crash.txt","native-crash.json","native-crash-status.txt","native-fatal.log","runtime.log","launch.log","first-error.log","stdout.log","stderr.log","console.log","events.ndjson","runtime.json","instance.json","launch-configuration.txt","failure-transition.json","native-exit.json","android-exit-history.txt","launcher-memory.ndjson","minecraft-memory.ndjson"})zipText(out,child(directory,name),name,budget);
   File[] fatal=directory.listFiles(f->f.isFile()&&f.getName().matches("hs_err_pid[0-9]+\\.log"));if(fatal!=null)for(File file:fatal)zipText(out,child(directory,file.getName()),"jvm/"+file.getName(),budget);
   if(game!=null){JSONArray sources=new JSONArray();for(String name:new String[]{"latest.log","vivecraft.log","openxr.log","mobileglues.log"}){File source=child(child(game,"logs"),name);boolean historical=info.optInt("runtimePid")<=0||source.lastModified()<info.optLong("startedAt");String path=(historical?"HISTORICAL/":"")+"minecraft/"+name;sources.put(new JSONObject().put("file",path).put("present",source.isFile()).put("lastModified",source.lastModified()).put("classification",historical?"HISTORICAL: predates this attempt or Java never dispatched":"CURRENT_SESSION_CANDIDATE: mtime only, correlate session/PID"));zipText(out,source,path,budget);}out.putNextEntry(new ZipEntry("log-sources.json"));out.write(clean(sources.toString()).getBytes(StandardCharsets.UTF_8));out.closeEntry();File crash=child(game,"crash-reports");File[] reports=crash.listFiles(f->f.isFile()&&f.getName().endsWith(".txt"));if(reports!=null){Arrays.sort(reports,Comparator.comparingLong(File::lastModified).reversed());for(int i=0;i<Math.min(3,reports.length);i++)zipText(out,child(crash,reports[i].getName()),"crash-reports/"+reports[i].getName(),budget);}}
   out.putNextEntry(new ZipEntry("README.txt"));out.write("SPUDZWARE Quest launch evidence. Capture files are redacted before writing; exported text is sanitized again. Maximum16MiB of source text,4MiB per file; truncation is labelled. HISTORICAL/ contains pre-existing game logs, not evidence that this attempt entered Java. log-sources.json records classification and timestamps. Memory files distinguish process PSS/RSS, ART heap and unmeasured embedded-JVM/GPU categories. No vault, environment, signing keys or other app files are exported.\n".getBytes(StandardCharsets.UTF_8));out.closeEntry();
  }return zip;
 }
 private void zipText(ZipOutputStream out,File file,String name,long[] budget)throws Exception{
  if(!file.isFile()||budget[0]<=0)return;int length=(int)Math.min(4*1024*1024,budget[0]);String text=readPrefix(file,length);budget[0]-=Math.min(file.length(),length);if(file.length()>length)text+="\n[SPUDZWARE: export truncated at configured size limit]\n";
  out.putNextEntry(new ZipEntry(name));out.write(clean(text).getBytes(StandardCharsets.UTF_8));out.closeEntry();
 }
 static File child(File root,String name)throws IOException{File base=root.getCanonicalFile(),path=new File(root,name);if(!path.getCanonicalFile().getParentFile().equals(base))throw new IOException("Launch path escapes its managed directory: "+name);return path;}
 private static void append(File file,String value,long limit)throws IOException{byte[] data=value.getBytes(StandardCharsets.UTF_8);if(file.length()+data.length>limit)return;try(OutputStream out=new FileOutputStream(file,true)){out.write(data);}}
 private static void writeAtomic(File file,JSONObject value)throws IOException{File partial=new File(file.getParentFile(),file.getName()+"."+UUID.randomUUID()+".partial");try{writeText(partial,value.toString());RuntimeFiles.move(partial,file);}finally{partial.delete();}}
 private static void writeText(File file,String text)throws IOException{try(OutputStream out=new FileOutputStream(file)){out.write(text.getBytes(StandardCharsets.UTF_8));}}
 private static String readPrefix(File file,int max)throws IOException{try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] data=new byte[8192];int n;while(out.size()<max&&(n=in.read(data,0,Math.min(data.length,max-out.size())))>0)out.write(data,0,n);return new String(out.toByteArray(),StandardCharsets.UTF_8);}}
 public static String tail(File file,int max)throws IOException{if(!file.isFile())return "";try(RandomAccessFile in=new RandomAccessFile(file,"r")){long start=Math.max(0,in.length()-max);in.seek(start);byte[] bytes=new byte[(int)(in.length()-start)];in.readFully(bytes);String text=new String(bytes,StandardCharsets.UTF_8);if(start>0){int end=text.indexOf('\n');if(end>=0)text=text.substring(end+1);}return text;}}
 private static final class Read{long offset;String pending;List<String> lines=new ArrayList<>();}
 private static Read readNew(File file,long offset,String pending,int max)throws IOException{
  Read out=new Read();out.offset=offset;out.pending="";if(!file.isFile())return out;
  try(RandomAccessFile in=new RandomAccessFile(file,"r")){if(in.length()<offset)offset=0;in.seek(offset);byte[] bytes=new byte[(int)Math.min(max,in.length()-offset)];in.readFully(bytes);
   int last=-1;for(int i=bytes.length-1;i>=0;i--)if(bytes[i]=='\n'){last=i;break;}
   if(last>=0){out.lines=Arrays.asList(new String(bytes,0,last,StandardCharsets.UTF_8).split("\n"));out.offset=offset+last+1;}
   else if(bytes.length>65536){out.lines=Collections.singletonList("[oversized launch evidence line omitted]");out.offset=offset+bytes.length;}
  }return out;
 }
 private static long createdAt(File dir){try{return RuntimeFiles.object(new File(dir,"instance.json")).getLong("startedAt");}catch(Exception ignored){return dir.lastModified();}}
 private void prune(File root)throws IOException{File[] dirs=root.listFiles(f->f.isDirectory()&&!java.nio.file.Files.isSymbolicLink(f.toPath())&&f.getName().matches("[0-9]{8}-[0-9]{6}-[0-9a-f-]{36}"));if(dirs==null)return;Arrays.sort(dirs,Comparator.comparingLong(LaunchSession::createdAt).reversed());long bytes=0;for(int i=0;i<dirs.length;i++){bytes+=size(dirs[i]);if((i>=10||bytes>64L*1024*1024)&&!dirs[i].getCanonicalFile().equals(directory.getCanonicalFile()))removeOwned(root,dirs[i]);}}
 private static long size(File dir)throws IOException{long total=0;File[] files=dir.listFiles();if(files!=null)for(File f:files){File safe=child(dir,f.getName());if(safe.isFile())total+=safe.length();}return total;}
 private static void removeOwned(File root,File dir)throws IOException{File safe=child(root,dir.getName());File[] files=safe.listFiles();if(files!=null)for(File f:files){File item=child(safe,f.getName());if(item.isFile()&&!item.delete())throw new IOException("Cannot prune old launch evidence");}if(!safe.delete())throw new IOException("Cannot prune old launch directory");}
}
