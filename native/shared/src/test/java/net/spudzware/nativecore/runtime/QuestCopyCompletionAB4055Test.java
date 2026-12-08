package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.file.*;import org.json.*;import org.junit.*;import static org.junit.Assert.*;
public class QuestCopyCompletionAB4055Test {
 @Test public void disabledByDefaultAndFalse()throws Exception{
  assertFalse(QuestNativeDiagnostics.copyCompletionAB(new JSONObject()));
  assertFalse(QuestNativeDiagnostics.copyCompletionAB(new JSONObject("{\"copyCompletionAB\":false}")));
 }
 @Test public void explicitBaselineOnly()throws Exception{
  assertTrue(QuestNativeDiagnostics.copyCompletionAB(new JSONObject("{\"copyCompletionAB\":true}")));
  for(String suffix:new String[]{",\"copyPresentationAB\":true",",\"knownColorProjection\":true",",\"captureEyeImages\":true",",\"capturePresentation\":true",",\"profile\":\"no_stdio_tee\""})
   assertFalse(QuestNativeDiagnostics.copyCompletionAB(new JSONObject("{\"copyCompletionAB\":true"+suffix+"}")));
 }
 @Test public void modesCannotRunTogether()throws Exception{
  JSONObject config=new JSONObject("{\"copyCompletionAB\":true,\"copyPresentationAB\":true}");
  assertFalse(QuestNativeDiagnostics.copyCompletionAB(config));assertFalse(QuestNativeDiagnostics.copyPresentationAB(config));
 }
 @Test public void completionCannotSaveImagesOrEnableRing()throws Exception{
  File directory=Files.createTempDirectory("completion-gate").toFile();
  JSONObject config=new JSONObject("{\"copyCompletionAB\":true,\"captureEyeImages\":true,\"capturePresentation\":true}");
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(directory,config));assertNull(QuestNativeDiagnostics.presentationCaptureDirectory(directory,config));
 }
}
