package net.spudzware.nativecore.runtime;
import java.io.*;import java.nio.charset.StandardCharsets;import java.nio.file.*;import org.json.*;import org.junit.*;import static org.junit.Assert.*;
public class QuestEyeImageDiagnostics4052Test {
 @Test public void existingAndMissingFlagsNeverEnableImageCapture()throws Exception{
  File directory=Files.createTempDirectory("quest-images-off").toFile().getCanonicalFile();
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(directory,new JSONObject()));
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(directory,new JSONObject("{\"profile\":\"baseline\",\"captureEyeImages\":false}")));
 }
 @Test public void colorAndIsolationProfilesCannotCaptureGameImages()throws Exception{
  File directory=Files.createTempDirectory("quest-images-isolation").toFile().getCanonicalFile();
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(directory,new JSONObject("{\"captureEyeImages\":true,\"knownColorProjection\":true}")));
  assertNull(QuestNativeDiagnostics.imageCaptureDirectory(directory,new JSONObject("{\"captureEyeImages\":true,\"profile\":\"no_stdio_tee\"}")));
 }
 @Test public void enabledCaptureUsesOnlyTheExistingCanonicalDirectory()throws Exception{
  File directory=Files.createTempDirectory("quest-images-on").toFile().getCanonicalFile();JSONObject enabled=new JSONObject("{\"captureEyeImages\":true}");
  assertEquals(directory.getPath(),QuestNativeDiagnostics.imageCaptureDirectory(directory,enabled));
  try{QuestNativeDiagnostics.imageCaptureDirectory(new File(directory,"absent"),enabled);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("existing launch"));}
  assertEquals(directory.getPath(),QuestNativeDiagnostics.imageCaptureDirectory(new File(directory,"../"+directory.getName()),enabled));
 }
 @Test public void singleBoundedConfigReadRetainsFlagsAndRejectsOversize()throws Exception{
  File file=Files.createTempFile("quest-images-config",".json").toFile();
  Files.write(file.toPath(),"{\"profile\":\"baseline\",\"captureEyeImages\":true}".getBytes(StandardCharsets.UTF_8));
  JSONObject config=QuestNativeDiagnostics.readConfig(file);assertTrue(config.getBoolean("captureEyeImages"));assertEquals("baseline",config.getString("profile"));
  Files.write(file.toPath(),new byte[4097]);try{QuestNativeDiagnostics.readConfig(file);fail();}catch(IOException expected){assertTrue(expected.getMessage().contains("4096"));}
 }
}
