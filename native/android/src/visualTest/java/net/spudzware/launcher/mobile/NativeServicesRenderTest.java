package net.spudzware.launcher.mobile;

import android.app.Activity;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import java.io.*;
import java.nio.file.*;
import java.lang.reflect.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** Production View/Canvas rendering with replayed public responses; no device or account acceptance. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=34,qualifiers="w360dp-h720dp-xhdpi")
public final class NativeServicesRenderTest {
    @org.junit.BeforeClass public static void offlineChecks(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public java.util.List<java.net.Proxy> select(java.net.URI uri){String h=uri.getHost();if(h!=null&&(h.equals("localhost")||h.equals("127.0.0.1")||h.equals("::1")))return java.util.Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline fixture prohibits external network requests.");}public void connectFailed(java.net.URI uri,java.net.SocketAddress address,java.io.IOException problem){}});}

    @org.junit.Before public void runtimeFixtureDirectory(){org.robolectric.RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=System.getProperty("spudzware.runtime.native.dir",org.robolectric.RuntimeEnvironment.getApplication().getCacheDir().getAbsolutePath());}

    private File fixture(String name){return new File(System.getProperty("spudzware.fixture.dir"),name);}
    private void set(Object target,String name,Object value)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,value);}
    private String hash(String value)throws Exception{StringBuilder s=new StringBuilder();for(byte b:MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)))s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}
    private void seed(Activity activity,String address,String name)throws Exception{File root=new File(activity.getCacheDir(),"content-artwork-v1");root.mkdirs();Files.copy(fixture(name).toPath(),new File(root,hash(address)+".image").toPath(),StandardCopyOption.REPLACE_EXISTING);}
    private Bitmap awaitImage(ContentArtwork loader,JSONObject item,boolean pack)throws Exception{AtomicReference<Bitmap> image=new AtomicReference<>();loader.request(item,pack,image::set);long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);while(image.get()==null&&System.nanoTime()<end){Thread.sleep(20);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertNotNull("Public artwork disk cache did not decode",image.get());return image.get();}
    private void capture(View view,String name,int width,int height)throws Exception{if(view instanceof LinearLayout){view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));height=Math.max(height,view.getMeasuredHeight());}view.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(height,View.MeasureSpec.EXACTLY));view.layout(0,0,width,height);Bitmap bitmap=Bitmap.createBitmap(width,height+40,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(bitmap);c.drawColor(PhoneUi.BACK);view.draw(c);Paint p=new Paint(3);p.setColor(PhoneUi.MUTED);p.setTextSize(13);c.drawText("NATIVE LOCAL RENDER · REPLAYED PUBLIC DATA · NO DEVICE",12,height+26,p);File file=new File(System.getProperty("spudzware.evidence.dir"),name);file.getParentFile().mkdirs();try(FileOutputStream stream=new FileOutputStream(file)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,stream));}bitmap.recycle();}
    @Test public void bothNativePackagesResolveProductionDefaultsWithoutManualEntry()throws Exception{try(ActivityController<LauncherActivity> controller=Robolectric.buildActivity(LauncherActivity.class).create().start().visible()){LauncherActivity activity=controller.get();for(Platform platform:new Platform[]{Platform.ANDROID,Platform.QUEST}){MicrosoftConfig config=new NativeSettings(activity,false).microsoft();assertEquals(ProductionConfig.MICROSOFT_CLIENT_ID,config.clientId);assertEquals("consumers",config.authority);assertEquals(platform==Platform.ANDROID,platform.localHostingSupported);}capture(activity.getWindow().getDecorView(),"android-startup-native-render.png",720,1440);}}
    @Test public void realModAndPackArtworkDecodeFromDiskThenMemory()throws Exception{try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup()){
        Activity activity=controller.get();for(String kind:new String[]{"mod","pack"}){boolean pack=kind.equals("pack");JSONObject item=new JSONObject(new String(Files.readAllBytes(fixture(kind+"-search.json").toPath()),java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("hits").getJSONObject(0);String address=ContentArtwork.image(item,pack);assertFalse(address.isEmpty());seed(activity,address,kind+"-artwork.image");try(ContentArtwork loader=new ContentArtwork(activity)){assertNull(loader.cached(item,pack));Bitmap first=awaitImage(loader,item,pack);assertSame(first,loader.cached(item,pack));assertTrue(first.getWidth()<=512&&first.getHeight()<=512);}try(ContentArtwork loader=new ContentArtwork(activity)){assertNotNull(awaitImage(loader,item,pack));}}
    }}
    @Test public void visualModAndModpackCardsUseReplayedProviderMetadata()throws Exception{try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup()){
        Activity activity=controller.get();for(String kind:new String[]{"mod","pack"}){boolean pack=kind.equals("pack");JSONObject hit=new JSONObject(new String(Files.readAllBytes(fixture(kind+"-search.json").toPath()),java.nio.charset.StandardCharsets.UTF_8)).getJSONArray("hits").getJSONObject(0);seed(activity,ContentArtwork.image(hit,pack),kind+"-artwork.image");LinearLayout root=new LinearLayout(activity);root.setOrientation(1);root.setPadding(24,20,24,20);activity.setContentView(root);try(ContentScreen screen=new ContentScreen(activity,new NativeInstances(activity),()->null,s->{},s->{})){set(screen,"root",root);set(screen,"packs",pack);set(screen,"hits",new JSONArray().put(hit));Field art=ContentScreen.class.getDeclaredField("artwork");art.setAccessible(true);awaitImage((ContentArtwork)art.get(screen),hit,pack);Method draw=ContentScreen.class.getDeclaredMethod("draw");draw.setAccessible(true);draw.invoke(screen);capture(root,"android-"+kind+"-cards-native-render.png",720,pack?1950:1800);}}
    }}
    @Test public void missingArtworkDrawsOriginalCubeFallback()throws Exception{try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup()){Activity activity=controller.get();try(ContentArtwork loader=new ContentArtwork(activity)){LinearLayout root=new LinearLayout(activity);root.setOrientation(1);PhoneUi.heading(root,"Artwork unavailable");root.addView(new ContentArtwork.Tile(activity,loader,new JSONObject().put("title","Original fallback"),false),new LinearLayout.LayoutParams(320,320));root.addView(new ContentArtwork.Tile(activity,loader,new JSONObject().put("title","Original pack fallback"),true),new LinearLayout.LayoutParams(640,320));capture(root,"android-artwork-fallback-native-render.png",720,800);}}}
    @Test public void realCachedOfficialAndVivecraftMetadataCannotCreateUnsupportedQuestChoice()throws Exception{try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup()){
        Activity activity=controller.get();PublicMetadataCache cache=new PublicMetadataCache(new File(activity.getFilesDir(),"public-metadata-cache"));long now=System.currentTimeMillis();cache.write(ProductionConfig.MINECRAFT_MANIFEST,Files.readAllBytes(fixture("minecraft-manifest.json").toPath()),now);cache.write(ProductionConfig.VIVECRAFT_VERSIONS,Files.readAllBytes(fixture("vivecraft-versions.json").toPath()),now);
        MinecraftVersions expected=new MinecraftVersions(new JSONObject(new String(Files.readAllBytes(fixture("minecraft-manifest.json").toPath()),java.nio.charset.StandardCharsets.UTF_8)));try(NativeCatalog catalog=new NativeCatalog(activity,new NativeInstances(activity))){JSONObject result=catalog.questVersions("fabric","Quest 3","arm64-v8a",true,false,false);assertEquals(expected.latestRelease,result.getString("latestOfficialRelease"));assertEquals(expected.latestSnapshot,result.getString("latestSnapshot"));assertTrue(result.getInt("matchingPcVersions")>0);assertEquals(0,result.getJSONArray("compatible").length());assertFalse(result.getBoolean("runtimeAvailable"));}
    }}
    @Test public void failedManualRefreshRetainsAndLabelsLastValidMetadata()throws Exception{try(ActivityController<Activity> controller=Robolectric.buildActivity(Activity.class).setup()){
        Activity activity=controller.get();byte[] bytes=Files.readAllBytes(fixture("minecraft-manifest.json").toPath());MinecraftVersions expected=new MinecraftVersions(new JSONObject(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)));PublicMetadataCache cache=new PublicMetadataCache(new File(activity.getFilesDir(),"public-metadata-cache"));long now=System.currentTimeMillis();cache.write(ProductionConfig.MINECRAFT_MANIFEST,bytes,now-700000);
        try(NativeCatalog catalog=new NativeCatalog(activity,new NativeInstances(activity));CatalogHttp failed=new CatalogHttp()){
            failed.cancel();Method read=NativeCatalog.class.getDeclaredMethod("publicMetadata",CatalogHttp.class,String.class,boolean.class);read.setAccessible(true);JSONObject cached=(JSONObject)read.invoke(catalog,failed,ProductionConfig.MINECRAFT_MANIFEST,true);assertEquals(expected.latestRelease,new MinecraftVersions(cached).latestRelease);assertTrue(catalog.metadataStatus().contains("may be outdated"));assertArrayEquals(bytes,cache.read(ProductionConfig.MINECRAFT_MANIFEST,System.currentTimeMillis(),Long.MAX_VALUE));
        }
    }}
}
