package net.spudzware.nativecore.runtime;
import android.graphics.Color;import android.graphics.drawable.ColorDrawable;import android.widget.*;import android.view.*;
import org.json.JSONObject;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.Config;import java.lang.reflect.*;import java.io.IOException;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestWindowHandoff4060Test {
 @After public void reset()throws Exception{QuestWindowHandoffTest.configure(new JSONObject());}
 @Test public void absentFalseAndMalformedSelectionsFailSafely()throws Exception{
  assertFalse(QuestWindowHandoffTest.selection(new JSONObject()));assertFalse(QuestWindowHandoffTest.selection(new JSONObject().put("transparentParentTest",false)));
  assertThrows(IOException.class,()->QuestWindowHandoffTest.selection(new JSONObject().put("transparentParentTest","true")));
 }
 @Test public void otherExperimentsCannotBeCombined()throws Exception{
  for(String flag:new String[]{"knownColorProjection","captureEyeImages","capturePresentation","copyPresentationAB","copyCompletionAB","copyCompositionAB"})assertThrows(IOException.class,()->QuestWindowHandoffTest.selection(new JSONObject().put("transparentParentTest",true).put(flag,true)));
  for(String key:new String[]{"eglProviderTest","presentationObserverTest","profile"})assertThrows(IOException.class,()->QuestWindowHandoffTest.selection(new JSONObject().put("transparentParentTest",true).put(key,"different")));
 }
 private void field(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
 @Test public void actualHideCallbackDiffersOnlyInParentAndOnlyAfterQuestTakeover()throws Exception{
  for(boolean quest:new boolean[]{false,true})for(boolean takeover:new boolean[]{false,true})for(boolean enabled:new boolean[]{false,true}){
   QuestWindowHandoffTest.configure(new JSONObject().put("transparentParentTest",enabled));
   RuntimeGameActivity a=Robolectric.buildActivity(RuntimeGameActivity.class).get();FrameLayout root=new FrameLayout(a);root.setBackgroundColor(Color.BLACK);SurfaceView surface=new SurfaceView(a);TextView status=new TextView(a);root.addView(surface);root.addView(status);
   field(a,"quest",quest);field(a,"questTakeover",takeover);field(a,"runtimeRoot",root);field(a,"surface",surface);field(a,"status",status);
   Method hide=a.getClass().getDeclaredMethod("hideLaunchWindow");hide.setAccessible(true);hide.invoke(a);
   assertEquals(quest&&takeover&&enabled?Color.TRANSPARENT:Color.BLACK,((ColorDrawable)root.getBackground()).getColor());
   assertEquals(0f,surface.getAlpha(),0f);assertEquals(View.GONE,status.getVisibility());assertEquals(Color.TRANSPARENT,((ColorDrawable)a.getWindow().getDecorView().getBackground()).getColor());assertEquals(2,root.getChildCount());assertFalse(a.isFinishing());
  }
 }
 @Test public void suspensionRestoresTestParentAndDefaultDoesNotChangeParent(){FrameLayout root=new FrameLayout(RuntimeEnvironment.getApplication());root.setBackgroundColor(Color.BLACK);QuestWindowHandoffTest.apply(root,true,true,true);assertEquals(Color.TRANSPARENT,((ColorDrawable)root.getBackground()).getColor());QuestWindowHandoffTest.apply(root,true,false,true);assertEquals(Color.BLACK,((ColorDrawable)root.getBackground()).getColor());}
}
