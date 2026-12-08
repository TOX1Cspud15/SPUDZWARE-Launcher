package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.file.*;import org.json.*;import org.junit.*;import static org.junit.Assert.*;
public class QuestCopyPresentationAB4054Test {
 @Test public void absentOrFalseKeepsOriginalPath()throws Exception{
  assertFalse(QuestNativeDiagnostics.copyPresentationAB(new JSONObject()));
  assertFalse(QuestNativeDiagnostics.copyPresentationAB(new JSONObject("{\"copyPresentationAB\":false}")));
 }
 @Test public void explicitBaselineOptInEnablesExperiment()throws Exception{
  assertTrue(QuestNativeDiagnostics.copyPresentationAB(new JSONObject("{\"copyPresentationAB\":true}")));
  assertTrue(QuestNativeDiagnostics.copyPresentationAB(new JSONObject("{\"copyPresentationAB\":true,\"profile\":\"baseline\"}")));
 }
 @Test public void otherExperimentsCannotBeCombined()throws Exception{
  for(String suffix:new String[]{",\"knownColorProjection\":true",",\"captureEyeImages\":true",",\"capturePresentation\":true",",\"profile\":\"no_stdio_tee\""})
   assertFalse(QuestNativeDiagnostics.copyPresentationAB(new JSONObject("{\"copyPresentationAB\":true"+suffix+"}")));
 }
 @Test public void copyFlagCannotEnablePixelSavingOrMetadataRing()throws Exception{
  File directory=Files.createTempDirectory("copy-ab-gate").toFile();
  JSONObject config=new JSONObject("{\"copyPresentationAB\":true,\"captureEyeImages\":true,\"capturePresentation\":true}");
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(directory,config));
  assertNull(QuestNativeDiagnostics.presentationCaptureDirectory(directory,config));
 }
}
