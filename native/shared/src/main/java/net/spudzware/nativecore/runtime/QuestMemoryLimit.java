package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.NativeInstances;
import org.json.JSONObject;
import java.io.IOException;
/** Quest launch-only JVM heap preference; immutable installation fingerprints stay valid. */
public final class QuestMemoryLimit {
 public static final int DEFAULT_MB=2048,MIN_MB=512,MAX_MB=4096,STEP_MB=256;
 private QuestMemoryLimit(){}
 public static int megabytes(JSONObject instance)throws IOException {
  JSONObject options=instance.optJSONObject("questLaunchOptions");
  int value=options!=null&&options.has("heapLimitMb")?options.optInt("heapLimitMb",-1):instance.optInt("ramMb",DEFAULT_MB);
  if(value<256||value>MAX_MB)throw new IOException("Invalid Minecraft memory limit");return value;
 }
 public static String argument(JSONObject instance)throws IOException{return "-Xmx"+megabytes(instance)+"m";}
 public static JSONObject save(NativeInstances instances,String id,int mb,boolean developerMode)throws Exception {
  if(!developerMode)throw new IOException("Enable Developer Mode to change Minecraft memory");
  if(mb<MIN_MB||mb>MAX_MB||mb%STEP_MB!=0)throw new IOException("Choose 512–4096 MB in 256 MB steps");
  try(RuntimeLease lease=RuntimeLease.acquire(instances.directory(id))){
   JSONObject current=instances.get(id),options=current.optJSONObject("questLaunchOptions");
   if(options==null)options=new JSONObject();options.put("heapLimitMb",mb);current.put("questLaunchOptions",options);
   instances.replace(id,current);JSONObject persisted=instances.get(id);if(megabytes(persisted)!=mb)throw new IOException("Minecraft memory preference was not saved; previous settings preserved");return persisted;
  }
 }
}
