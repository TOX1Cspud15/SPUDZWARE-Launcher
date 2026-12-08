package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.file.*;import org.json.*;import org.junit.*;import static org.junit.Assert.*;
public class QuestPresentationDiagnostics4053Test {
 @Test public void absentAndFalseAreDisabled()throws Exception{
  File root=Files.createTempDirectory("presentation-off").toFile();
  assertNull(QuestNativeDiagnostics.presentationCaptureDirectory(root,new JSONObject()));
  assertNull(QuestNativeDiagnostics.presentationCaptureDirectory(root,new JSONObject("{\"capturePresentation\":false}")));
 }
 @Test public void colorsImagesAndIsolationCannotEnableMetadataCapture()throws Exception{
  File root=Files.createTempDirectory("presentation-isolation").toFile();
  for(String suffix:new String[]{",\"knownColorProjection\":true",",\"captureEyeImages\":true",",\"profile\":\"no_stdio_tee\""})
   assertNull(QuestNativeDiagnostics.presentationCaptureDirectory(root,new JSONObject("{\"capturePresentation\":true"+suffix+"}")));
 }
 @Test public void enabledUsesExistingCanonicalSessionDirectory()throws Exception{
  File root=Files.createTempDirectory("presentation-on").toFile().getCanonicalFile();JSONObject enabled=new JSONObject("{\"capturePresentation\":true}");
  assertEquals(root.getPath(),QuestNativeDiagnostics.presentationCaptureDirectory(root,enabled));
  try{QuestNativeDiagnostics.presentationCaptureDirectory(new File(root,"missing"),enabled);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("existing launch"));}
 }
 @Test public void metadataFlagDoesNotEnableExistingPixelCapture()throws Exception{
  File root=Files.createTempDirectory("presentation-no-pixels").toFile();
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(root,new JSONObject("{\"capturePresentation\":true}")));
 }
}
