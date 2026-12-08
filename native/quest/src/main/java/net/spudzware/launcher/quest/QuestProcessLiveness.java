package net.spudzware.launcher.quest;
import android.app.ActivityManager;import android.content.Context;import android.system.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;
/** An omitted AM row is not process-death proof. Signal0 checks existence without sending a signal. */
final class QuestProcessLiveness {
 enum State{ALIVE,ENDED,UNKNOWN,NONE}
 static final class Result{final State state;final int pid;final String evidence;final boolean previousBoot;Result(State s,int p,String why){this(s,p,why,false);}Result(State s,int p,String why,boolean oldBoot){state=s;pid=p;evidence=why;previousBoot=oldBoot;}}
 interface Probe{State probe(int pid,String expected,boolean listed);}
 static Result evaluate(List<ActivityManager.RunningAppProcessInfo> rows,String name,int knownPid,Probe kernel){
  return evaluate(rows,name,knownPid,kernel,false);
 }
 static Result evaluate(List<ActivityManager.RunningAppProcessInfo> rows,String name,int knownPid,Probe kernel,boolean historicalPidFromPriorBoot){
  if(rows!=null)for(ActivityManager.RunningAppProcessInfo row:rows)if(name.equals(row.processName)){State s=kernel.probe(row.pid,name,true);return new Result(s,row.pid,"AM identity plus kernel liveness: "+s);}
  // PIDs are scoped to a boot. Never probe an earlier boot's saved PID as current ownership.
  // An unavailable AM list still cannot rule out a different, currently running Minecraft PID.
  if(historicalPidFromPriorBoot)return new Result(rows==null?State.UNKNOWN:knownPid>0?State.ENDED:State.NONE,0,"Saved runtime PID belongs to a previous boot; "+(rows==null?"current process list unavailable":"no current Minecraft process listed"),true);
  if(knownPid>0){State s=kernel.probe(knownPid,name,false);return new Result(s,knownPid,"AM omitted runtime; known PID kernel evidence: "+s);}
  return new Result(rows==null?State.UNKNOWN:State.NONE,0,"No runtime PID has been identified; process-list omission does not prove termination");
 }
 static int currentBootCount(Context context){try{return android.provider.Settings.Global.getInt(context.getContentResolver(),android.provider.Settings.Global.BOOT_COUNT,-1);}catch(RuntimeException unavailable){return -1;}}
 static boolean priorBoot(org.json.JSONObject info,long elapsedNow,int bootCountNow){
  if(info==null)return false;
  int saved=info.optInt("bootCount",-1);
  if("Settings.Global.BOOT_COUNT".equals(info.optString("bootCountSource"))&&saved>=0&&bootCountNow>=0)return saved!=bootCountNow;
  long started=info.optLong("startedAtMonotonicMs",-1);
  // Legacy records have no boot count. A known boot clock decreasing proves a reboot;
  // absence of that evidence must remain inconclusive, not an arbitrary timeout.
  return "CLOCK_BOOTTIME".equals(info.optString("monotonicClock"))&&elapsedNow>=0&&started>elapsedNow;
 }
 static Result inspect(Context context,int knownPid){return inspect(context,knownPid,null);}
 static Result inspect(Context context,int knownPid,org.json.JSONObject historicalSession){
  if(net.spudzware.nativecore.runtime.QuestRuntimeHost.isSession(historicalSession)){
   int host=historicalSession.optInt(net.spudzware.nativecore.runtime.QuestRuntimeHost.PID);
   boolean old=priorBoot(historicalSession,android.os.SystemClock.elapsedRealtime(),currentBootCount(context));
   if(old)return new Result(State.ENDED,0,"Hosted attempt belongs to a previous boot",true);
   if(host==android.os.Process.myPid())return new Result(net.spudzware.nativecore.runtime.QuestRuntimeHost.ownsRecordedAttempt(historicalSession)?State.ALIVE:State.ENDED,host,"Hosted attempt registry; launcher PID alone is not game liveness");
   return evaluate(Collections.emptyList(),context.getPackageName(),host,(pid,name,listed)->probeHost(pid,name));
  }
  List<ActivityManager.RunningAppProcessInfo> rows=null;try{rows=((ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE)).getRunningAppProcesses();}catch(Exception ignored){}return evaluate(rows,context.getPackageName()+":minecraft",knownPid,(pid,name,listed)->{
  try{Os.kill(pid,0);}catch(ErrnoException error){return error.errno==OsConstants.ESRCH?State.ENDED:State.UNKNOWN;}catch(Throwable unavailable){return State.UNKNOWN;}
  try(InputStream in=new FileInputStream("/proc/"+pid+"/cmdline")){byte[] bytes=new byte[512];int count=in.read(bytes);if(count<=0)return listed?State.ALIVE:State.UNKNOWN;int end=0;while(end<count&&bytes[end]!=0)end++;String actual=new String(bytes,0,end,StandardCharsets.UTF_8);return name.equals(actual)?State.ALIVE:State.ENDED;}catch(IOException unavailable){return listed?State.ALIVE:State.UNKNOWN;}
 },priorBoot(historicalSession,android.os.SystemClock.elapsedRealtime(),currentBootCount(context)));}
 private static State probeHost(int pid,String expected){
  try{Os.kill(pid,0);}catch(ErrnoException error){return error.errno==OsConstants.ESRCH?State.ENDED:State.UNKNOWN;}catch(Throwable error){return State.UNKNOWN;}
  try(InputStream in=new FileInputStream("/proc/"+pid+"/cmdline")){byte[] b=new byte[512];int n=in.read(b),end=0;while(end<n&&b[end]!=0)end++;return n>0&&!expected.equals(new String(b,0,end,StandardCharsets.UTF_8))?State.ENDED:State.UNKNOWN;}catch(IOException unavailable){return State.UNKNOWN;}
 }
 static int sessionPid(net.spudzware.nativecore.runtime.LaunchSession session){return session==null?0:session.info.optInt("runtimePid",session.info.has("launcherPid")?session.info.optInt("pid"):0);}
}
