package net.spudzware.nativecore.runtime;
import android.content.*;import android.content.pm.*;import android.os.Build;import java.io.*;import java.nio.charset.StandardCharsets;import org.json.*;
/** Private development switch; production builds never install allocator hooks. */
public final class QuestNativeDiagnostics {
 private QuestNativeDiagnostics(){}
 private static native int nativePrepare(String directory,int profile);
 static JSONObject readConfig(File file)throws Exception{
  try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()){
   byte[] buffer=new byte[1024];int count;while((count=in.read(buffer))!=-1){if(count==0)throw new IOException("Native diagnostic config read made no progress");if(out.size()+count>4096)throw new IOException("Native diagnostic config exceeds4096bytes");out.write(buffer,0,count);}
   return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
  }
 }
 static String readProfile(File file)throws Exception{return readConfig(file).optString("profile","baseline");}
 /** Image reads are opt-in, confined to one existing session, and incompatible with color injection. */
 static String imageCaptureDirectory(File directory,JSONObject config)throws Exception{
  if(!config.optBoolean("captureEyeImages",false)||config.optBoolean("knownColorProjection",false)||config.optBoolean("copyPresentationAB",false)||config.optBoolean("copyCompletionAB",false)||config.optBoolean("copyCompositionAB",false)||!"baseline".equals(config.optString("profile","baseline")))return null;
  File canonical=directory.getCanonicalFile();
  if(!canonical.isDirectory())throw new IOException("Image diagnostics require an existing launch directory");
  return canonical.getPath();
 }
 /** Metadata only; explicit development flag, separate from image/color diagnostics. */
 static String presentationCaptureDirectory(File directory,JSONObject config)throws Exception{
  if(!config.optBoolean("capturePresentation",false)||config.optBoolean("knownColorProjection",false)||config.optBoolean("captureEyeImages",false)||config.optBoolean("copyPresentationAB",false)||config.optBoolean("copyCompletionAB",false)||config.optBoolean("copyCompositionAB",false)||!"baseline".equals(config.optString("profile","baseline")))return null;
  File canonical=directory.getCanonicalFile();
  if(!canonical.isDirectory())throw new IOException("Presentation diagnostics require an existing launch directory");
  return canonical.getPath();
 }
 static boolean copyPresentationAB(JSONObject config){
  return !config.optBoolean("copyCompositionAB",false)&&!config.optBoolean("copyCompletionAB",false)&&config.optBoolean("copyPresentationAB",false)&&"baseline".equals(config.optString("profile","baseline"))
   &&!config.optBoolean("knownColorProjection",false)&&!config.optBoolean("captureEyeImages",false)&&!config.optBoolean("capturePresentation",false);
 }
 static boolean copyCompletionAB(JSONObject config){
  return !config.optBoolean("copyCompositionAB",false)&&config.optBoolean("copyCompletionAB",false)&&!config.optBoolean("copyPresentationAB",false)&&"baseline".equals(config.optString("profile","baseline"))
   &&!config.optBoolean("knownColorProjection",false)&&!config.optBoolean("captureEyeImages",false)&&!config.optBoolean("capturePresentation",false);
 }
 static boolean copyCompositionAB(JSONObject config){
  return config.optBoolean("copyCompositionAB",false)&&!config.optBoolean("copyPresentationAB",false)&&!config.optBoolean("copyCompletionAB",false)
   &&"baseline".equals(config.optString("profile","baseline"))&&!config.optBoolean("knownColorProjection",false)&&!config.optBoolean("captureEyeImages",false)&&!config.optBoolean("capturePresentation",false);
 }
 public static int profile(String value)throws IOException{switch(value){case "baseline":return 0;case "no_stdio_tee":return 1;case "no_exit_hooks":return 2;case "no_sdl_hooks":return 3;case "no_allocator_probe":return 4;default:throw new IOException("Unknown Quest native diagnostic profile: "+value);}}
 public static boolean prepare(Context context,LaunchSession session,RuntimeLog log)throws Exception{
  android.system.Os.unsetenv(QuestGameReadyHandoffTest.ENV);
  android.system.Os.unsetenv(QuestColorProjectionTest.ENV);
  QuestSurfaceLifetimeTest.configure(new JSONObject());QuestWindowHandoffTest.configure(new JSONObject());if(session==null)return false;ApplicationInfo app=context.getPackageManager().getApplicationInfo(context.getPackageName(),PackageManager.GET_META_DATA);
  if((app.flags&ApplicationInfo.FLAG_DEBUGGABLE)==0||app.metaData==null||!app.metaData.getBoolean("spudzware.quest.nativeDiagnostics",false))return false;
  android.system.Os.setenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS","1",true);
  String selected="baseline";File root=context.getFilesDir().getCanonicalFile(),file=new File(root,"quest-native-diagnostics.json");if(!file.getCanonicalFile().getParentFile().equals(root))throw new IOException("Native diagnostic config escapes app-private storage");
  JSONObject config=file.isFile()?readConfig(file):new JSONObject();selected=config.optString("profile","baseline");
  QuestRuntimeHost.verifyConfig(config,session);
  QuestWindowHandoffTest.configure(config);QuestSurfaceLifetimeTest.configure(config);
  boolean colorProjectionAB=QuestColorProjectionTest.selection(config);
  if(colorProjectionAB)android.system.Os.setenv(QuestColorProjectionTest.ENV,"1",true);
  boolean retireLauncherActivityTest=QuestLauncherRetirementTest.selection(config);
  boolean questcraftGameReadyTest=QuestGameReadyHandoffTest.selection(config);
  if(questcraftGameReadyTest)android.system.Os.setenv(QuestGameReadyHandoffTest.ENV,"1",true);
  String eglProviderTest=QuestEglProviderTest.mode(config);
  String presentationObserverTest=QuestPresentationObserverTest.mode(config);
  if(!presentationObserverTest.equals("off")){android.system.Os.setenv(QuestPresentationObserverTest.ENV,presentationObserverTest,true);android.system.Os.unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");}
  else android.system.Os.unsetenv(QuestPresentationObserverTest.ENV);
  if(!eglProviderTest.equals("off")){android.system.Os.setenv(QuestEglProviderTest.ENV,eglProviderTest,true);android.system.Os.unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");}
  else android.system.Os.unsetenv(QuestEglProviderTest.ENV);
  boolean copyAB=copyPresentationAB(config),completionAB=copyCompletionAB(config),compositionAB=copyCompositionAB(config);
  if(compositionAB){android.system.Os.setenv("SPUDZWARE_XR_COPY_COMPOSITION_AB","1",true);android.system.Os.unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");}
  else android.system.Os.unsetenv("SPUDZWARE_XR_COPY_COMPOSITION_AB");
  if(completionAB){android.system.Os.setenv("SPUDZWARE_XR_COPY_COMPLETION_AB","1",true);android.system.Os.unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");}
  else android.system.Os.unsetenv("SPUDZWARE_XR_COPY_COMPLETION_AB");
  if(copyAB){android.system.Os.setenv("SPUDZWARE_XR_COPY_AB","1",true);android.system.Os.unsetenv("SPUDZWARE_XR_PIXEL_DIAGNOSTICS");}
  else android.system.Os.unsetenv("SPUDZWARE_XR_COPY_AB");
  boolean knownColor=config.optBoolean("knownColorProjection",false);
  String imageDirectory=null;String imageStatus="DISABLED";
  try{imageDirectory=imageCaptureDirectory(session.directory,config);if(imageDirectory!=null)imageStatus="ENABLED";}catch(IOException unavailable){imageStatus="DISABLED_INVALID_SESSION_DIRECTORY";}
  if(imageDirectory!=null)android.system.Os.setenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR",imageDirectory,true);else android.system.Os.unsetenv("SPUDZWARE_XR_IMAGE_DIAGNOSTICS_DIR");
  String presentationDirectory=null;String presentationStatus="DISABLED";
  try{presentationDirectory=presentationCaptureDirectory(session.directory,config);if(presentationDirectory!=null)presentationStatus="ENABLED";}catch(IOException unavailable){presentationStatus="DISABLED_INVALID_SESSION_DIRECTORY";}
  if(colorProjectionAB){presentationDirectory=session.directory.getCanonicalPath();presentationStatus="COLOR_AB_METADATA_ONLY";}
  if(presentationDirectory!=null)android.system.Os.setenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR",presentationDirectory,true);else android.system.Os.unsetenv("SPUDZWARE_XR_PRESENTATION_DIAGNOSTICS_DIR");
  if(knownColor)android.system.Os.setenv("SPUDZWARE_XR_KNOWN_COLOR","1",true);else android.system.Os.unsetenv("SPUDZWARE_XR_KNOWN_COLOR");
  int mode=profile(selected);boolean tagging=app.metaData.getBoolean("spudzware.quest.requestedHeapTagging",true);
  JSONObject info=new JSONObject().put("schema",1).put("profile",selected).put("profileCode",mode).put("heapPointerTaggingRequested",tagging).put("developmentOnly",true).put("knownColorProjection",knownColor).put("captureEyeImages",imageDirectory!=null).put("imageCaptureStatus",imageStatus).put("imageCapturePhase","END_OF_EYE_BEFORE_RELEASE").put("imageCaptureDoesNotProvePhysicalVisibility",true).put("androidApi",Build.VERSION.SDK_INT).put("buildFingerprint",Build.FINGERPRINT).put("abi",Build.SUPPORTED_ABIS[0]).put("signalObserver","DISABLED").put("abortWaiter","DISABLED").put("windowSeconds",60);
  info.put(QuestRuntimeHost.FLAG,QuestRuntimeHost.isSession(session.info)).put("runtimeHostStatus","EXPERIMENTAL").put("runtimeHostPhysicalVisibilityVerified",false);
  info.put(QuestSurfaceLifetimeTest.FLAG,QuestSurfaceLifetimeTest.enabled()).put("surfaceLifetimeSchedule","BASELINE20_DETACHED20_RETURN10").put("surfaceLifetimeGlfwPbufferOnly",true).put("surfaceLifetimeAutomaticRestore",true).put("surfaceLifetimePhysicalVisibilityVerified",false);
  info.put(QuestColorProjectionTest.FLAG,colorProjectionAB).put("colorABSchedule","MINECRAFT20_COLOR10_MINECRAFT20").put("colorABSameGameSessionAndSwapchains",true).put("colorABNumericPixelReadbackOnly",true).put("colorABPhysicalVisibilityVerified",false);
  info.put("capturePresentation",presentationDirectory!=null).put("presentationCaptureStatus",presentationStatus).put("presentationMetadataOnly",true).put("presentationDoesNotProveCompositorConsumption",true);
  info.put("transparentParentTest",QuestWindowHandoffTest.enabled()).put("transparentParentPhysicalVisibilityVerified",false);
  info.put(QuestLauncherRetirementTest.FLAG,retireLauncherActivityTest).put("launcherRetirementBaselineMs",QuestLauncherRetirementTest.BASELINE_MS).put("launcherRetirementPhysicalVisibilityVerified",false);
  info.put(QuestGameReadyHandoffTest.FLAG,questcraftGameReadyTest).put("gameReadyHandoffStage","VLoader.setupAndroid BEFORE_PUBLISHER_MOBILE_DELAY").put("gameReadyHandoffPhysicalVisibilityVerified",false);
  info.put("eglProviderTest",eglProviderTest).put("eglProviderChangesRequireFreshGameProcess",true).put("eglProviderVisibilityVerified",false);
  info.put("presentationObserverTest",presentationObserverTest).put("presentationRouteChangesRequireFreshGameProcess",true).put("presentationRouteStatusMetadataOnly",!presentationObserverTest.equals("off")).put("presentationRoutePhysicalVisibilityVerified",false);
  info.put("copyPresentationAB",copyAB).put("copyABRequested",config.optBoolean("copyPresentationAB",false)).put("copyABStatus",copyAB?"OPT_IN_A_B_A_20_SECONDS_EACH":"DISABLED")
   .put("copyABPixelReadsDisabled",copyAB).put("copyABPhysicalVisibilityVerified",false);
  info.put("copyCompletionAB",completionAB).put("copyCompletionABRequested",config.optBoolean("copyCompletionAB",false))
   .put("copyCompletionStatus",completionAB?"FRESH_FLUSH_FINISH_FLUSH_20_SECONDS_EACH":"DISABLED").put("copyCompletionSavesImages",false);
  info.put("copyCompositionAB",compositionAB).put("copyCompositionABRequested",config.optBoolean("copyCompositionAB",false))
   .put("copyCompositionStatus",compositionAB?"STEREO_PROJECTION_QUAD_PROJECTION_20_SECONDS_EACH":"DISABLED")
   .put("copyCompositionReadbacksDisabled",compositionAB).put("copyCompositionSavesImages",false);
  int result=nativePrepare(session.directory.getCanonicalPath(),mode);info.put("probeInitializationStatus",result);session.nativeDiagnosticInfo(info);session.fact("NATIVE_DIAGNOSTIC_PROFILE",info.toString());log.chunk("Quest native development diagnostics: "+info+"\n");return mode==1;
 }
}
