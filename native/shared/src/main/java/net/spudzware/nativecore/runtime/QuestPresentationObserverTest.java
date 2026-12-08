package net.spudzware.nativecore.runtime;
import java.io.IOException;
import org.json.JSONObject;
/** Explicit fresh-process comparison; never changes the production default. */
public final class QuestPresentationObserverTest {
 private QuestPresentationObserverTest(){}
 static final String ENV="SPUDZWARE_XR_PRESENTATION_ROUTE_TEST";
 static String mode(JSONObject config)throws IOException{
  String mode=config.optString("presentationObserverTest","off");
  if(!mode.equals("off")&&!mode.equals("observed")&&!mode.equals("passthrough"))throw new IOException("Unknown presentation observer test arm");
  if(!mode.equals("off")){
   if(!config.optString("profile","baseline").equals("baseline"))throw new IOException("Presentation observer test requires baseline diagnostics");
   if(!config.optString("eglProviderTest","off").equals("off"))throw new IOException("Presentation observer test requires unchanged system EGL route");
   for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})
    if(config.optBoolean(flag,false))throw new IOException("Presentation observer test cannot combine with "+flag);
  }
  return mode;
 }
 static void requireSelection(String mode,boolean quest,String generation)throws IOException{
  if(mode==null||mode.equals("off"))return;
  if(!mode.equals("observed")&&!mode.equals("passthrough"))throw new IOException("Unknown presentation observer test arm");
  if(!quest||!"ANDROID_GLFW_LWJGL33".equals(generation))throw new IOException("Presentation observer test is limited to Quest GLFW");
 }
}
