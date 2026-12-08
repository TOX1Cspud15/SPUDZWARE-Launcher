package net.spudzware.nativecore.runtime;
import java.io.IOException;
import org.json.JSONObject;
/** One game-session content comparison; metadata only, no new XR object or saved image. */
public final class QuestColorProjectionTest {
 static final String FLAG="colorProjectionAB",ENV="SPUDZWARE_XR_COLOR_AB";
 private QuestColorProjectionTest(){}
 static boolean selection(JSONObject config)throws IOException{
  Object v=config.opt(FLAG);
  if(v!=null&&v!=JSONObject.NULL&&!(v instanceof Boolean))throw new IOException(FLAG+" must be boolean");
  if(!Boolean.TRUE.equals(v))return false;
  if(!"baseline".equals(config.optString("profile","baseline")))throw new IOException("Colour comparison requires baseline diagnostics");
  for(String mode:new String[]{"eglProviderTest","presentationObserverTest"})if(!"off".equals(config.optString(mode,"off")))throw new IOException("Colour comparison cannot combine with "+mode);
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","copyPresentationAB","copyCompletionAB","copyCompositionAB","questcraftGameReadyTest","retireLauncherActivityTest","transparentParentTest"})
   if(config.optBoolean(flag,false))throw new IOException("Colour comparison cannot combine with "+flag);
  return true;
 }
}
