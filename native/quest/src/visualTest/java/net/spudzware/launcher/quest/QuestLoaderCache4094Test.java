package net.spudzware.launcher.quest;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import java.io.*;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class QuestLoaderCache4094Test {
 private static class Probe extends NativeCatalog {
  int refreshes;
  Probe(android.content.Context c){super(c,new NativeInstances(c));}
  @Override public MinecraftVersions versionIndex(boolean force)throws Exception{refreshes++;throw new IOException("REFRESH_EXPECTED");}
 }
 @Test public void matchingCacheIsFastButOldRecipeRevisionAndPlatformMustRefresh()throws Exception{
  android.content.Context c=RuntimeEnvironment.getApplication();RuntimeManifest m=RuntimeManifest.load(c);String revision=QuestVersionManifest.current(c).revision;
  File file=new File(c.getFilesDir(),"runtime-compatibility-index/"+Integer.toHexString("26.1.1".hashCode())+".json");
  try(Probe catalog=new Probe(c)){
   JSONObject cache=new JSONObject().put("minecraftVersion","26.1.1").put("platform","quest").put("catalogueRevision",m.data.getInt("revision")).put("questProfilesRevision",revision).put("updatedAt",System.currentTimeMillis()).put("loaders",new JSONArray().put(new JSONObject().put("type","quilt").put("status","EXPERIMENTAL")));
   RuntimeFiles.write(file,cache);assertEquals("quilt",catalog.loaderAvailability("26.1.1").getJSONObject(0).getString("type"));assertEquals(0,catalog.refreshes);
   for(String field:new String[]{"questProfilesRevision","platform"}){JSONObject old=new JSONObject(cache.toString()).put(field,"old");RuntimeFiles.write(file,old);assertEquals("REFRESH_EXPECTED",assertThrows(IOException.class,()->catalog.loaderAvailability("26.1.1")).getMessage());}assertEquals(2,catalog.refreshes);
   cache.remove("questProfilesRevision");RuntimeFiles.write(file,cache);assertThrows(IOException.class,()->catalog.loaderAvailability("26.1.1"));assertEquals(3,catalog.refreshes);
  }
 }
}
