package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.file.*;import org.json.*;import org.junit.*;import static org.junit.Assert.*;
public class QuestCopyCompositionAB4056Test {
 @Test public void absentOrFalseIsOff()throws Exception{
  assertFalse(QuestNativeDiagnostics.copyCompositionAB(new JSONObject()));
  assertFalse(QuestNativeDiagnostics.copyCompositionAB(new JSONObject("{\"copyCompositionAB\":false}")));
 }
 @Test public void explicitBaselineOptIn()throws Exception{
  assertTrue(QuestNativeDiagnostics.copyCompositionAB(new JSONObject("{\"copyCompositionAB\":true}")));
  assertTrue(QuestNativeDiagnostics.copyCompositionAB(new JSONObject("{\"copyCompositionAB\":true,\"profile\":\"baseline\"}")));
 }
 @Test public void experimentalModesAreExclusive()throws Exception{
  for(String suffix:new String[]{",\"copyPresentationAB\":true",",\"copyCompletionAB\":true",",\"knownColorProjection\":true",",\"captureEyeImages\":true",",\"capturePresentation\":true",",\"profile\":\"no_stdio_tee\""})
   assertFalse(QuestNativeDiagnostics.copyCompositionAB(new JSONObject("{\"copyCompositionAB\":true"+suffix+"}")));
  for(String old:new String[]{"copyPresentationAB","copyCompletionAB"}){
   JSONObject config=new JSONObject("{\"copyCompositionAB\":true,\""+old+"\":true}");
   assertFalse(QuestNativeDiagnostics.copyCompositionAB(config));assertFalse(QuestNativeDiagnostics.copyCompletionAB(config));assertFalse(QuestNativeDiagnostics.copyPresentationAB(config));
  }
 }
 @Test public void cannotEnablePixelSavingOrRing()throws Exception{
  File dir=Files.createTempDirectory("composition-gate").toFile();JSONObject config=new JSONObject("{\"copyCompositionAB\":true,\"captureEyeImages\":true,\"capturePresentation\":true}");
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(dir,config));assertNull(QuestNativeDiagnostics.presentationCaptureDirectory(dir,config));
 }
}
