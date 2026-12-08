package net.spudzware.nativecore.runtime;
import android.graphics.Color;
import android.widget.FrameLayout;
import org.json.JSONObject;
import java.io.IOException;
/** One-variable Android parent background test. No EGL, XR, surface or input operations. */
public final class QuestWindowHandoffTest {
 private QuestWindowHandoffTest(){}
 private static volatile boolean selected;
 static boolean selection(JSONObject config)throws IOException {
  Object value=config.opt("transparentParentTest");
  if(value!=null&&value!=JSONObject.NULL&&!(value instanceof Boolean))throw new IOException("transparentParentTest must be boolean");
  boolean enabled=config.optBoolean("transparentParentTest",false);if(!enabled)return false;
  if(!config.optString("profile","baseline").equals("baseline"))throw new IOException("Transparent parent test requires baseline diagnostics");
  for(String mode:new String[]{"eglProviderTest","presentationObserverTest"})if(!config.optString(mode,"off").equals("off"))throw new IOException("Transparent parent test cannot combine with "+mode);
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})if(config.optBoolean(flag,false))throw new IOException("Transparent parent test cannot combine with "+flag);
  return true;
 }
 static void configure(JSONObject config)throws IOException{selected=selection(config);}
 static boolean enabled(){return selected;}
 static int parentColor(boolean quest,boolean takeover,boolean enabled){return quest&&takeover&&enabled?Color.TRANSPARENT:Color.BLACK;}
 static void apply(FrameLayout parent,boolean quest,boolean takeover,boolean enabled){if(parent!=null&&quest&&enabled)parent.setBackgroundColor(parentColor(quest,takeover,enabled));}
}
