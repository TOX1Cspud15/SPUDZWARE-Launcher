package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.lang.reflect.*;
import java.util.concurrent.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestLoaderMenu4094Test {
 private void set(Object a,String n,Object v)throws Exception{Field f=a.getClass().getDeclaredField(n);f.setAccessible(true);f.set(a,v);}
 private Object get(Object a,String n)throws Exception{Field f=a.getClass().getDeclaredField(n);f.setAccessible(true);return f.get(a);}
 @Test public void clickingAReviewedRecipeUsesExactlyItsListedVersionWithoutStartingNetworkWork()throws Exception{
  for(String mc:new String[]{"26.1","26.1.1"})for(String loader:new String[]{"fabric","quilt","forge","neoforge"}){
   QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();
   try{QuestVersionManifest m=QuestVersionManifest.load(RuntimeEnvironment.getApplication());JSONArray choices=m.loaders(mc);set(a,"questManifest",m);set(a,"loaderVersion",mc);set(a,"loaderChoices",choices);set(a,"creationManifest",RuntimeManifest.load(RuntimeEnvironment.getApplication()));
    int index=-1;for(int i=0;i<choices.length();i++)if(loader.equals(choices.getJSONObject(i).getString("type")))index=i;assertTrue(index>=0);
    Method choose=QuestActivity.class.getDeclaredMethod("chooseLoader",int.class);choose.setAccessible(true);choose.invoke(a,index);
    JSONObject candidate=(JSONObject)get(a,"loaderCandidateProfile");assertNotNull(mc+" "+loader,candidate);assertEquals(m.profile(mc,loader).getString("loaderVersion"),candidate.getString("loaderVersion"));assertEquals("EXPERIMENTAL",candidate.getString("status"));assertFalse((Boolean)get(a,"busy"));assertNull(get(a,"operation"));
    if(loader.equals("neoforge"))assertTrue(((String)get(a,"notice")).contains("Prerelease"));
   }finally{((ExecutorService)get(a,"worker")).shutdownNow();}
  }
 }
}
