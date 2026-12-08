package net.spudzware.launcher.quest;

import android.graphics.*;
import android.os.Looper;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.RuntimeFiles;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34)
public final class QuestRuntimeFlowRenderTest {
    private static java.net.ProxySelector originalProxy;
    @org.junit.AfterClass public static void restoreNetworkProxy(){java.net.ProxySelector.setDefault(originalProxy);}

    @BeforeClass public static void offline(){originalProxy=java.net.ProxySelector.getDefault();java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI uri){if("localhost".equals(uri.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline UI fixture");}public void connectFailed(java.net.URI uri,java.net.SocketAddress address,IOException e){}});}
    private Object get(Object o,String key)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String key,Object value)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);}
    private void draw(QuestActivity activity)throws Exception{Method m=activity.getClass().getDeclaredMethod("draw");m.setAccessible(true);m.invoke(activity);}
    @SuppressWarnings("unchecked") private boolean enabled(QuestActivity a,int code)throws Exception{ArrayList<Integer> buttons=(ArrayList<Integer>)get(a,"buttons");for(int i=0;i<buttons.size();i+=5)if(buttons.get(i)==code)return true;return false;}
    private void capture(QuestActivity a,String name)throws Exception{
        draw(a);File out=new File(System.getProperty("spudzware.project.root"),"tests/runtime-4016/screenshots/"+name);out.getParentFile().mkdirs();
        Bitmap bitmap=(Bitmap)get(a,"panelBitmap");try(OutputStream stream=new FileOutputStream(out)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));}
    }
    @Test public void nextReviewsVanillaRuntimeAndKeepsTheCurrentInstanceUntilInstall()throws Exception{
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir",RuntimeEnvironment.getApplication().getCacheDir().toString());
        try(ActivityController<QuestActivity> controller=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=controller.get();((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);
            NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject original=NativeInstances.create("Existing world","1.21.11",1536).put("loader","fabric");instances.add(original);instances.select(original.getString("id"));
            File source=new File(System.getProperty("spudzware.project.root"),"tests/runtime-4016/generated-recipes.json");JSONObject profile=null;JSONArray recipes=RuntimeFiles.object(source).getJSONArray("profiles");for(int i=0;i<recipes.length();i++){JSONObject p=recipes.getJSONObject(i);if(p.optString("minecraftVersion").equals("1.21.11")&&p.optString("loaderType").equals("vanilla"))profile=p;}
            assertNotNull("Real generated Vanilla runtime recipe",profile);
            profile.put("storageEstimate",new JSONObject().put("requiredBytesUpperBound",1600000000));
            set(a,"loaderVersion","1.21.11");set(a,"loaderOrigin","Home");set(a,"loaderSelection","vanilla");set(a,"loaderChoices",QuestVersionManifest.load(a).loaders("1.21.11"));set(a,"page","Loader Picker");
            draw(a);assertFalse(enabled(a,5200));Method stage=a.getClass().getDeclaredMethod("stageLoaderCandidate",JSONObject.class);stage.setAccessible(true);stage.invoke(a,profile);capture(a,"quest-loader-next.png");assertTrue(enabled(a,5200));
            a.onVrAction(5200);Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals("Runtime Summary",get(a,"page"));capture(a,"quest-runtime-summary.png");assertTrue(enabled(a,5201));
            assertEquals(original.getString("id"),instances.selected("").getString("id"));assertEquals("fabric",instances.selected("").getString("loader"));
            assertEquals("vanilla",((JSONObject)get(a,"loaderCandidateProfile")).getString("loaderType"));
        }
    }
}
