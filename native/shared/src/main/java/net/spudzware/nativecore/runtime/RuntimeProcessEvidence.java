package net.spudzware.nativecore.runtime;
import android.app.*;import android.content.Context;import android.os.Build;import org.json.*;import java.io.*;
/** Android exit facts are independent from Java status. Never attribute a stale PID/run. */
public final class RuntimeProcessEvidence {
 private RuntimeProcessEvidence(){}
 public static JSONObject matching(JSONArray records,int pid,long started,String process){JSONObject best=null;for(int i=0;i<records.length();i++){JSONObject row=records.optJSONObject(i);if(row==null||row.optInt("pid")!=pid||!process.equals(row.optString("process"))||row.optLong("time")<started)continue;if(best==null||row.optLong("time")>best.optLong("time"))best=row;}return best;}
 /** Android status is a signal number only for a signaled/native-crash reason.
  * SIGKILL/SIGTERM do not establish an allocator crash. No Java code is inferred. */
 public static JSONObject nativeSignalEvidence(JSONObject record)throws JSONException{
  int reason=record.optInt("reason"),signal=record.optInt("status");
  if(reason!=ApplicationExitInfo.REASON_SIGNALED&&reason!=ApplicationExitInfo.REASON_CRASH_NATIVE)return null;
  if(signal!=4&&signal!=6&&signal!=7&&signal!=8&&signal!=11)return null;
  return new JSONObject().put("type","ANDROID_NATIVE_CRASH").put("code",signal).put("origin","Android ApplicationExitInfo reason="+reason+" status="+signal).put("detail","Android recorded native fatal signal "+signal+"; Java exit code unknown");
 }
 public static String observed(Context context,LaunchSession session){if(Build.VERSION.SDK_INT<30)return "Android confirmed runtime process absence; exit history requires API30+. Java exit status is unknown.";
  try{JSONArray records=new JSONArray();ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);java.util.List<ApplicationExitInfo> exits=manager.getHistoricalProcessExitReasons(context.getPackageName(),session.info.optInt("pid"),16);for(ApplicationExitInfo exit:exits)records.put(new JSONObject().put("pid",exit.getPid()).put("process",exit.getProcessName()).put("time",exit.getTimestamp()).put("reason",exit.getReason()).put("status",exit.getStatus()).put("description",exit.getDescription()));JSONObject found=matching(records,session.info.optInt("pid"),session.info.optLong("startedAt"),context.getPackageName()+":minecraft");
   if(found!=null){
    if(found.optInt("reason")==ApplicationExitInfo.REASON_LOW_MEMORY)session.fact("ANDROID_LOW_MEMORY","Android terminated Minecraft for low memory (reason=3), PID "+found.getInt("pid")+", exit timestamp "+found.getLong("time")+". Java return status was not observed. Lowering Xmx alone does not establish a fix; export memory phase samples.");
    session.fact(new JSONObject().put("type","PROCESS_STATUS").put("code",found.getInt("status")).put("detail","Android exit history reason="+found.getInt("reason")+" (not a Java exit code)"));
    JSONObject nativeSignal=nativeSignalEvidence(found);if(nativeSignal!=null)session.fact(nativeSignal);
    if(nativeSignal!=null&&found.optInt("reason")==ApplicationExitInfo.REASON_SIGNALED)session.nativeCrashUnavailable("Android recorded a fatal signal via ApplicationExitInfo REASON_SIGNALED; no debuggerd tombstone was supplied by this exit record. Export the allocator-entry trace and capture adb logcat -b crash. A recorded pre-call stack is distinct from a signal-context tombstone.");
    if(found.optInt("reason")==ApplicationExitInfo.REASON_CRASH_NATIVE){
     if(Build.VERSION.SDK_INT<31)session.nativeCrashUnavailable("Native tombstone requires Android API31+. Capture adb logcat -b crash for this run.");
     else for(ApplicationExitInfo exit:exits)if(exit.getPid()==found.getInt("pid")&&exit.getTimestamp()==found.getLong("time")&&exit.getProcessName().equals(found.getString("process"))){
      if(!new File(session.directory,"native-crash.json").isFile())try(InputStream trace=exit.getTraceInputStream()){
       if(trace==null)session.nativeCrashUnavailable("Android returned no tombstone for the matching native crash; it may not yet be available or may have been overwritten. Capture adb logcat -b crash.");
       else session.nativeCrash(NativeCrashTrace.read(trace,found.getInt("pid"),found.getString("process")));
      }catch(Exception error){session.nativeCrashUnavailable("Matching native tombstone could not be read: "+error.getClass().getSimpleName()+": "+error.getMessage());}
      break;
     }
    }
   }
   return found==null?"Android confirmed runtime process absence; no matching Android exit-history record was available. Java exit status is unknown.":"Android process exit evidence (not Java return code): "+found;
  }catch(Exception error){return "Android confirmed runtime process absence; exit history unavailable: "+error.getClass().getSimpleName()+". Java exit status is unknown.";}
 }
}
