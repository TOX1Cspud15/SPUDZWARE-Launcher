package net.spudzware.nativecore.runtime;
import android.content.pm.ApplicationInfo;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Collections;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestColorProjection4064Test {
 @Test public void defaultOffStrictBooleanAndMetadataOnlySelection()throws Exception{
  assertFalse(QuestColorProjectionTest.selection(new JSONObject()));
  assertFalse(QuestColorProjectionTest.selection(new JSONObject().put(QuestColorProjectionTest.FLAG,false)));
  for(Object v:new Object[]{1,"1","true"})assertThrows(IOException.class,()->QuestColorProjectionTest.selection(new JSONObject().put(QuestColorProjectionTest.FLAG,v)));
  assertTrue(QuestColorProjectionTest.selection(new JSONObject().put(QuestColorProjectionTest.FLAG,true).put("capturePresentation",true)));
 }
 @Test public void incompatibleRendererHandoffImagesAndColourModesAreRejected()throws Exception{
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","copyPresentationAB","copyCompletionAB","copyCompositionAB","questcraftGameReadyTest","retireLauncherActivityTest","transparentParentTest"})
   assertThrows(IOException.class,()->QuestColorProjectionTest.selection(new JSONObject().put(QuestColorProjectionTest.FLAG,true).put(flag,true)));
  for(String mode:new String[]{"profile","eglProviderTest","presentationObserverTest"})
   assertThrows(IOException.class,()->QuestColorProjectionTest.selection(new JSONObject().put(QuestColorProjectionTest.FLAG,true).put(mode,"other")));
 }
 @Test public void productionGateClearsInheritedColourEnvironmentWithoutWritingProfile()throws Exception{
  android.content.Context context=RuntimeEnvironment.getApplication();
  ApplicationInfo info=Shadows.shadowOf(context.getPackageManager()).getInternalMutablePackageInfo(context.getPackageName()).applicationInfo;
  int flags=info.flags;android.system.Os.setenv(QuestColorProjectionTest.ENV,"1",true);
  try{
   info.flags&=~ApplicationInfo.FLAG_DEBUGGABLE;
   File dir=Files.createTempDirectory("colour-comparison").toFile();
   LaunchSession session=LaunchSession.create(dir,new JSONObject().put("id",dir.getName()).put("minecraftVersion","fixture"),Collections.emptyList());
   assertFalse(QuestNativeDiagnostics.prepare(context,session,null));
   assertNull(android.system.Os.getenv(QuestColorProjectionTest.ENV));
   assertFalse(new File(session.directory,"native-diagnostic-profile.json").exists());
  }finally{info.flags=flags;android.system.Os.unsetenv(QuestColorProjectionTest.ENV);}
 }
}
