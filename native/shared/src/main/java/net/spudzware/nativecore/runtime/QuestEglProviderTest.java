package net.spudzware.nativecore.runtime;
import java.io.*;import org.json.JSONObject;
/** Explicit development-only startup selection. Does not switch a live XR context. */
public final class QuestEglProviderTest {
 private QuestEglProviderTest(){}
 static final String ENV="SPUDZWARE_QUEST_EGL_PROVIDER_TEST";
 static String mode(JSONObject config)throws IOException{
  String mode=config.optString("eglProviderTest","off");
  if(!mode.equals("off")&&!mode.equals("system")&&!mode.equals("mobileglues"))throw new IOException("Unknown EGL provider test arm");
  if(!mode.equals("off")){
   if(!config.optString("profile","baseline").equals("baseline"))throw new IOException("EGL provider test requires baseline diagnostics");
   for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})
    if(config.optBoolean(flag,false))throw new IOException("EGL provider test cannot combine with "+flag);
  }
  return mode;
 }
 static String provider(String mode,boolean quest,String generation,File natives)throws IOException{
  if(mode==null||mode.equals("off"))return null;
  if(!quest||!"ANDROID_GLFW_LWJGL33".equals(generation))throw new IOException("EGL provider test is limited to Quest GLFW");
  if(mode.equals("system"))return "libEGL.so";
  if(!mode.equals("mobileglues"))throw new IOException("Unknown EGL provider test arm");
  File lib=new File(natives,"libmobileglues.so").getCanonicalFile();
  if(!lib.isFile()||!lib.getParentFile().equals(natives.getCanonicalFile()))throw new IOException("Managed EGL test provider unavailable");
  return lib.getPath();
 }
}
