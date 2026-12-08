package net.spudzware.nativecore.runtime;
import android.content.Intent;
import java.io.IOException;
import org.json.JSONObject;
/** One immutable user-instance UUID; launch-attempt IDs are evidence directories, not instances. */
public final class QuestLaunchIdentity {
 private QuestLaunchIdentity(){}
 private static String require(String value,String expected,String stage)throws IOException{if(value==null||!value.equals(expected))throw new IOException("Quest instance identity mismatch at "+stage+": expected "+expected+", received "+value);return value;}
 public static void selected(JSONObject profile,LaunchSession session)throws Exception{String id=require(profile.optString("id"),session.info.getString("instanceId"),"PLAY selection");session.identity("selectedInstanceId",id);}
 public static void dispatch(Intent intent,LaunchSession session,int taskId)throws Exception{String id=require(intent.getStringExtra("instanceId"),session.info.getString("selectedInstanceId"),"runtime dispatch");if(taskId<0)throw new IOException("Original launcher task is unavailable");QuestRuntimeHost.dispatch(intent,session);intent.putExtra("launcherTaskId",taskId);session.task("launcherTaskId",taskId);intent.putExtra("selectedInstanceId",id).putExtra("launchInstanceId",id);session.identity("launchInstanceId",id);}
 public static JSONObject retry(LaunchSession session,net.spudzware.nativecore.NativeInstances instances)throws Exception{return instances.get(session.info.getString("instanceId"));}
 public static void runtime(Intent intent,JSONObject profile,LaunchSession session,int taskId)throws Exception{String id=session.info.getString("instanceId");require(intent.getStringExtra("selectedInstanceId"),id,"selected intent");require(intent.getStringExtra("launchInstanceId"),id,"launch intent");require(intent.getStringExtra("instanceId"),id,"runtime intent");require(profile.optString("id"),id,"runtime record");require(session.info.optString("selectedInstanceId"),id,"session selection");require(session.info.optString("launchInstanceId"),id,"session dispatch");int expected=intent.getIntExtra("launcherTaskId",-1);if(expected<0||expected!=taskId||session.info.optInt("launcherTaskId",-1)!=taskId)throw new IOException("Quest runtime task mismatch: original launcher task="+expected+", runtime task="+taskId);session.task("runtimeTaskId",taskId);session.identity("runtimeInstanceId",id);}
}
