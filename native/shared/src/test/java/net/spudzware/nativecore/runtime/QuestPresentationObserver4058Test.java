package net.spudzware.nativecore.runtime;
import org.json.JSONObject;
import org.junit.Test;
import java.io.IOException;
import static org.junit.Assert.*;
public class QuestPresentationObserver4058Test {
 interface Check {void run()throws Exception;}
 void rejects(Check c)throws Exception{try{c.run();fail("Must reject incompatible experiment");}catch(IOException expected){}}
 @Test public void absentAndOffLeaveOriginalRouteAvailable()throws Exception{
  assertEquals("off",QuestPresentationObserverTest.mode(new JSONObject()));
  assertEquals("off",QuestPresentationObserverTest.mode(new JSONObject().put("presentationObserverTest","off").put("captureEyeImages",true)));
  QuestPresentationObserverTest.requireSelection(null,false,"ANDROID_LWJGL34");
 }
 @Test public void bothExplicitArmsRequireFreshQuestGlfwSelection()throws Exception{
  for(String arm:new String[]{"observed","passthrough"}){
   assertEquals(arm,QuestPresentationObserverTest.mode(new JSONObject().put("presentationObserverTest",arm)));
   QuestPresentationObserverTest.requireSelection(arm,true,"ANDROID_GLFW_LWJGL33");
  }
 }
 @Test public void otherPlatformsAndGenerationsAreRejected()throws Exception{
  rejects(()->QuestPresentationObserverTest.requireSelection("passthrough",false,"ANDROID_GLFW_LWJGL33"));
  rejects(()->QuestPresentationObserverTest.requireSelection("observed",true,"ANDROID_LWJGL34"));
 }
 @Test public void unknownModeCannotSilentlyFallBack()throws Exception{
  rejects(()->QuestPresentationObserverTest.mode(new JSONObject().put("presentationObserverTest","typo")));
  rejects(()->QuestPresentationObserverTest.requireSelection("typo",true,"ANDROID_GLFW_LWJGL33"));
 }
 @Test public void pixelAndPriorRenderingExperimentsCannotBeCombined()throws Exception{
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})
   rejects(()->QuestPresentationObserverTest.mode(new JSONObject().put("presentationObserverTest","passthrough").put(flag,true)));
 }
 @Test public void eglProviderArmIsHeldConstant()throws Exception{
  for(String egl:new String[]{"system","mobileglues"})rejects(()->QuestPresentationObserverTest.mode(new JSONObject().put("presentationObserverTest","observed").put("eglProviderTest",egl)));
 }
 @Test public void nonBaselineProfilesCannotConfoundTheTest()throws Exception{
  rejects(()->QuestPresentationObserverTest.mode(new JSONObject().put("presentationObserverTest","passthrough").put("profile","no_stdio_tee")));
 }
 @Test public void metadataOnlyStatusDoesNotTriggerANewAttentionOverlay()throws Exception{
  JSONObject v=new JSONObject().put("schema",1).put("metadataOnly",true).put("sessionRunning",true).put("runningForMs",30000).put("acceptedStereoFrames",35).put("contextMatches",JSONObject.NULL).put("physicalVisibilityVerified",false);
  assertFalse(QuestVisualWatchdog.needsAttention(v));assertFalse(v.getBoolean("physicalVisibilityVerified"));assertTrue(v.isNull("contextMatches"));
  v.put("acceptedStereoFrames",0);assertTrue(QuestVisualWatchdog.needsAttention(v));
 }
}
