package net.spudzware.nativecore.runtime;
import org.junit.Test;import org.json.JSONObject;import java.io.*;import java.nio.file.Files;
import static org.junit.Assert.*;
public class QuestEglProvider4057Test {
 @Test public void defaultsStayOff()throws Exception{assertEquals("off",QuestEglProviderTest.mode(new JSONObject()));assertNull(QuestEglProviderTest.provider(null,false,"ANDROID_LWJGL34",new File(".")));assertNull(QuestEglProviderTest.provider("off",true,"ANDROID_GLFW_LWJGL33",new File(".")));}
 @Test public void explicitArmsAndManagedPath()throws Exception{
  File dir=Files.createTempDirectory("egl4057-").toFile(),lib=new File(dir,"libmobileglues.so");
  try{assertTrue(lib.createNewFile());assertEquals("system",QuestEglProviderTest.mode(new JSONObject().put("eglProviderTest","system")));assertEquals("libEGL.so",QuestEglProviderTest.provider("system",true,"ANDROID_GLFW_LWJGL33",dir));assertEquals(lib.getCanonicalPath(),QuestEglProviderTest.provider("mobileglues",true,"ANDROID_GLFW_LWJGL33",dir));}finally{lib.delete();dir.delete();}
 }
 @Test public void rejectsOtherPlatformsAndMissingProvider()throws Exception{
  for(String generation:new String[]{"ANDROID_LWJGL34","","GLFW"})try{QuestEglProviderTest.provider("mobileglues",true,generation,new File("."));fail();}catch(IOException expected){}
  try{QuestEglProviderTest.provider("system",false,"ANDROID_GLFW_LWJGL33",new File("."));fail();}catch(IOException expected){}
  File dir=Files.createTempDirectory("egl4057-missing-").toFile();try{try{QuestEglProviderTest.provider("mobileglues",true,"ANDROID_GLFW_LWJGL33",dir);fail();}catch(IOException expected){}}finally{dir.delete();}
 }
 @Test public void rejectsUnknownAndConflictingExperiments()throws Exception{
  for(String mode:new String[]{"ltw","MOBILEGLUES","","../lib.so"})try{QuestEglProviderTest.mode(new JSONObject().put("eglProviderTest",mode));fail();}catch(IOException expected){}
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})try{QuestEglProviderTest.mode(new JSONObject().put("eglProviderTest","mobileglues").put(flag,true));fail();}catch(IOException expected){}
  try{QuestEglProviderTest.mode(new JSONObject().put("eglProviderTest","system").put("profile","no_stdio_tee"));fail();}catch(IOException expected){}
 }
}
