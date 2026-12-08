package net.spudzware.launcher.mobile;

import android.app.*;
import android.graphics.*;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import net.spudzware.launcher.mobile.hosting.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.io.*;
import java.lang.reflect.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
// Android 10's AtomicFile implementation uses the same atomic replacement
// semantics on this Windows host. Android 14's renameTo overwrite assumes a
// POSIX filesystem and silently retains the old file in Windows Robolectric.
// The actual UI is additionally rendered at API 34 below. No app workaround.
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29,qualifiers="w360dp-h780dp-xhdpi")
public class PhoneContent4039Test {
    private ActivityController<Activity> controller;private Activity activity;private File work;
    private NativeInstances instances;private JSONObject instance;private PhoneContentLibrary library;
    @BeforeClass public static void offline(){java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI uri){if(uri.getHost()!=null&&(uri.getHost().equals("127.0.0.1")||uri.getHost().equals("localhost")))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Local content fixture prohibits external requests.");}public void connectFailed(java.net.URI u,java.net.SocketAddress a,IOException e){}});}
    @Before public void setup()throws Exception{controller=Robolectric.buildActivity(Activity.class).setup().visible();activity=controller.get();work=new File(activity.getCacheDir(),"content-fixture-"+UUID.randomUUID());work.mkdirs();instances=new NativeInstances(work);instance=NativeInstances.create("My Minecraft","26.3",1024).put("loader","fabric").put("loaderVersion","0.19.5");instances.add(instance);library=new PhoneContentLibrary(activity,instances);}
    @After public void close()throws Exception{library.close();controller.close();net.spudzware.launcher.mobile.hosting.HostFiles.deleteTree(work);}
    private File zip(String name,String entry,String value)throws Exception{File file=new File(work,name);try(ZipOutputStream out=new ZipOutputStream(new FileOutputStream(file))){out.putNextEntry(new ZipEntry(entry));out.write(value.getBytes(StandardCharsets.UTF_8));out.closeEntry();}return file;}
    private File mod(String id,String dependency)throws Exception{return zip(id+".jar","fabric.mod.json",new JSONObject().put("schemaVersion",1).put("id",id).put("version","1.0.0").put("name",id).put("depends",dependency.isEmpty()?new JSONObject():new JSONObject().put(dependency,"*")).toString());}
    private File world()throws Exception{File f=new File(instances.gameDirectory(instance.getString("id")),"saves/Keep Me/level.dat");f.getParentFile().mkdirs();Files.write(f.toPath(),new byte[]{7,8,9});return f;}
    private void unchanged(File file)throws Exception{assertArrayEquals(new byte[]{7,8,9},Files.readAllBytes(file.toPath()));}
    private static void fails(Throwing task)throws Exception{try{task.run();fail("Expected content operation refusal");}catch(IOException expected){assertNotNull(expected.getMessage());}}
    private interface Throwing{void run()throws Exception;}
    @Test public void importedModsCanBeDisabledEnabledAndRemovedWithoutTouchingWorlds()throws Exception{
        File world=world(),source=mod("example_tools","");library.importFile(PhoneContentLibrary.Kind.MODS,instance,source,"example-tools.jar");
        assertEquals("import metadata: "+instances.get(instance.getString("id")),1,instances.get(instance.getString("id")).getJSONArray("mods").length());JSONArray rows=library.inventory(PhoneContentLibrary.Kind.MODS,instance);assertEquals(1,rows.length());JSONObject row=rows.getJSONObject(0);assertTrue(row.getBoolean("manual"));
        try(NativeCatalog catalog=new NativeCatalog(activity,instances)){assertEquals("catalog constructor metadata: "+instances.get(instance.getString("id")),1,instances.get(instance.getString("id")).getJSONArray("mods").length());catalog.toggle(instance.getString("id"),row.getString("projectId"));rows=library.inventory(PhoneContentLibrary.Kind.MODS,instance);assertEquals(instances.get(instance.getString("id")).toString(),1,rows.length());assertFalse(rows.getJSONObject(0).getBoolean("enabled"));catalog.toggle(instance.getString("id"),row.getString("projectId"));assertTrue(new File(instances.gameDirectory(instance.getString("id")),"mods/example-tools.jar").isFile());catalog.uninstall(instance.getString("id"),row.getString("projectId"));}
        assertEquals(0,library.inventory(PhoneContentLibrary.Kind.MODS,instance).length());unchanged(world);assertTrue(source.isFile());
    }
    @Test public void missingModDependencyIsReportedBeforeImportChangesAnything()throws Exception{
        File world=world(),source=mod("needs_library","missing_library");fails(()->library.importFile(PhoneContentLibrary.Kind.MODS,instance,source,"needs-library.jar"));assertEquals(0,library.inventory(PhoneContentLibrary.Kind.MODS,instance).length());unchanged(world);
    }
    @Test public void gameLeasePreventsModAndShaderChanges()throws Exception{
        File source=mod("example_tools","");try(RuntimeLease held=RuntimeLease.acquire(instances.directory(instance.getString("id")))){fails(()->library.importFile(PhoneContentLibrary.Kind.MODS,instance,source,"tools.jar"));File shader=zip("shader.zip","shaders/main.fsh","void main() {}");fails(()->library.importFile(PhoneContentLibrary.Kind.SHADERS,instance,shader,"shader.zip"));}
    }
    @Test public void shaderDisableAndRemovalKeepOtherFilesAndRejectStaleSelections()throws Exception{
        File world=world(),source=zip("shader.zip","shaders/main.fsh","void main() {}");library.importFile(PhoneContentLibrary.Kind.SHADERS,instance,source,"shader.zip");JSONObject row=library.inventory(PhoneContentLibrary.Kind.SHADERS,instance).getJSONObject(0);library.change(PhoneContentLibrary.Kind.SHADERS,instance,row,false);row=library.inventory(PhoneContentLibrary.Kind.SHADERS,instance).getJSONObject(0);assertFalse(row.getBoolean("enabled"));
        File disabled=new File(instances.gameDirectory(instance.getString("id")),"shaderpacks/shader.zip.disabled");Files.write(disabled.toPath(),new byte[]{1});final JSONObject stale=row;fails(()->library.change(PhoneContentLibrary.Kind.SHADERS,instance,stale,true));assertTrue(disabled.exists());
        library.change(PhoneContentLibrary.Kind.SHADERS,instance,library.inventory(PhoneContentLibrary.Kind.SHADERS,instance).getJSONObject(0),true);assertFalse(disabled.exists());unchanged(world);
    }
    @Test public void serverPluginsUseOnlyThePaperServerAndRespectItsLease()throws Exception{
        HostRepository repo=new HostRepository(activity,null);String id=UUID.randomUUID().toString();JSONObject server=new JSONObject().put("id",id).put("name","Local test server").put("hostname","fixture.spudzware.net").put("subdomain","fixture").put("settings",HostRepository.settings("26.3","paper",1024,10,4,4));repo.save(server);
        try{File plugin=zip("plugin.jar","plugin.yml","name: TestPlugin\nversion: 1\nmain: example.Test\n"),config=new File(repo.directory(id),"plugins/TestPlugin/config.yml");config.getParentFile().mkdirs();Files.write(config.toPath(),new byte[]{7,8,9});
            try(ServerWorkspace.Lease held=ServerWorkspace.lock(repo.directory(id))){fails(()->library.importFile(PhoneContentLibrary.Kind.PLUGINS,server,plugin,"plugin.jar"));}
            library.importFile(PhoneContentLibrary.Kind.PLUGINS,server,plugin,"plugin.jar");assertFalse(new File(instances.gameDirectory(instance.getString("id")),"mods/plugin.jar").exists());JSONObject row=library.inventory(PhoneContentLibrary.Kind.PLUGINS,server).getJSONObject(0);library.change(PhoneContentLibrary.Kind.PLUGINS,server,row,false);row=library.inventory(PhoneContentLibrary.Kind.PLUGINS,server).getJSONObject(0);assertFalse(row.getBoolean("enabled"));library.change(PhoneContentLibrary.Kind.PLUGINS,server,row,true);unchanged(config);
        }finally{HostFiles.deleteTree(repo.directory(id));}
    }
    @Test public void wrongTypesAndTraversalCannotOverwriteOtherContent()throws Exception{
        File shader=zip("shader.zip","shaders/main.fsh","void main() {}");fails(()->library.importFile(PhoneContentLibrary.Kind.SHADERS,instance,shader,"../level.dat"));fails(()->PhoneContentLibrary.inspect(shader,PhoneContentLibrary.Kind.PLUGINS));File plugin=zip("plugin.jar","plugin.yml","name: Fixture");fails(()->PhoneContentLibrary.inspect(plugin,PhoneContentLibrary.Kind.SHADERS));File traversal=zip("bad.zip","../saves/world/level.dat","bad");fails(()->PhoneContentLibrary.inspect(traversal,PhoneContentLibrary.Kind.SHADERS));
    }
    private static void field(Object object,String name,Object value)throws Exception{Field f=object.getClass().getDeclaredField(name);f.setAccessible(true);f.set(object,value);}
    private static View find(View view,String text){if(view instanceof TextView&&((TextView)view).getText().toString().equals(text))return view;if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++){View found=find(g.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private static View description(View view,String text){if(text.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View found=description(group.getChildAt(i),text);if(found!=null)return found;}}return null;}
    private void draw(ContentScreen screen)throws Exception{Method method=ContentScreen.class.getDeclaredMethod("draw");method.setAccessible(true);method.invoke(screen);}
    @Test @Config(sdk=34,qualifiers="w360dp-h780dp-xhdpi") public void contentPreviewHasFourCategoriesAndTheOfficialCubeLogo()throws Exception{
        LinearLayout outer=PhoneUi.form(activity);outer.addView(PhoneBranding.logo(activity),new LinearLayout.LayoutParams(104,104));LinearLayout body=new LinearLayout(activity);body.setOrientation(1);outer.addView(body);ScrollView scroll=PhoneUi.scrolled(activity,outer);activity.setContentView(scroll);
        try(ContentScreen screen=new ContentScreen(activity,instances,()->instance,s->{},s->{})){
            field(screen,"root",body);field(screen,"minecraft","26.3");field(screen,"loader","fabric");field(screen,"hits",new JSONArray().put(new JSONObject().put("project_id","fixture").put("title","Example Tools").put("description","A local preview of a content project card.").put("versions",new JSONArray().put("26.3"))));draw(screen);
            for(String title:new String[]{"Content Manager","Mods","Plugins","Shaders","Modpacks","Discover","Installed","Filters","Sort","Import file"})assertNotNull(title,find(body,title));
            assertEquals("SPUDZWARE logo",outer.getChildAt(0).getContentDescription());assertTrue(((ImageView)outer.getChildAt(0)).getDrawable() instanceof android.graphics.drawable.VectorDrawable);
            capture(scroll,"DISCOVER.png");field(screen,"installed",true);field(screen,"inventory",new JSONArray().put(new JSONObject().put("projectId","fixture").put("name","Example Tools").put("enabled",true).put("version","1.0.0").put("manual",true)));draw(screen);assertNotNull(find(body,"Disable"));assertNotNull(find(body,"Remove"));capture(scroll,"INSTALLED.png");
        }
    }
    @Test public void installedRemoveButtonRequiresConfirmationAndRemovesOnlyChosenMod()throws Exception{
        File world=world();library.importFile(PhoneContentLibrary.Kind.MODS,instance,mod("example_tools",""),"tools.jar");LinearLayout body=PhoneUi.form(activity);activity.setContentView(body);
        try(ContentScreen screen=new ContentScreen(activity,instances,()->instance,s->{},s->{})){
            field(screen,"root",body);field(screen,"installed",true);field(screen,"inventory",library.inventory(PhoneContentLibrary.Kind.MODS,instance));draw(screen);find(body,"Remove").performClick();AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();assertNotNull(dialog);assertEquals(1,library.inventory(PhoneContentLibrary.Kind.MODS,instance).length());dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            long end=System.currentTimeMillis()+5000;while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();if(instances.get(instance.getString("id")).getJSONArray("mods").length()==0)break;Thread.sleep(20);}assertEquals(0,instances.get(instance.getString("id")).getJSONArray("mods").length());unchanged(world);
        }
    }
    @Test public void returningFromFilePickerCancelsOnlyTheOldSearchAndReviewsBeforeImport()throws Exception{
        File source=zip("chosen.zip","shaders/main.fsh","void main() {}"),world=world();android.net.Uri uri=android.net.Uri.parse("content://spudzware.content.fixture/chosen");
        android.content.ContentProvider provider=new android.content.ContentProvider(){
            public boolean onCreate(){return true;}
            public android.database.Cursor query(android.net.Uri u,String[] p,String s,String[] a,String o){android.database.MatrixCursor c=new android.database.MatrixCursor(new String[]{android.provider.OpenableColumns.DISPLAY_NAME});c.addRow(new Object[]{"shader.zip"});return c;}
            public String getType(android.net.Uri u){return "application/zip";}
            public android.os.ParcelFileDescriptor openFile(android.net.Uri u,String mode)throws FileNotFoundException{return android.os.ParcelFileDescriptor.open(source,android.os.ParcelFileDescriptor.MODE_READ_ONLY);}
            public android.net.Uri insert(android.net.Uri u,android.content.ContentValues v){throw new UnsupportedOperationException();}
            public int update(android.net.Uri u,android.content.ContentValues v,String s,String[] a){throw new UnsupportedOperationException();}
            public int delete(android.net.Uri u,String s,String[] a){throw new UnsupportedOperationException();}
        };
        android.content.pm.ProviderInfo info=new android.content.pm.ProviderInfo();info.authority="spudzware.content.fixture";provider.attachInfo(activity,info);org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("spudzware.content.fixture",provider);
        LinearLayout body=PhoneUi.form(activity);activity.setContentView(body);File installed=new File(instances.gameDirectory(instance.getString("id")),"shaderpacks/shader.zip");
        try(ContentScreen screen=new ContentScreen(activity,instances,()->instance,s->{},s->{})){
            field(screen,"root",body);field(screen,"busy",true);field(screen,"pendingKind","SHADERS");field(screen,"pendingTarget",instance.getString("id"));field(screen,"pendingFingerprint",SpudzwareMinecraftRuntime.selectionFingerprint(instance));
            android.os.Bundle saved=new android.os.Bundle();screen.save(saved);field(screen,"pendingKind","");screen.restore(saved);
            assertTrue(screen.result(744,Activity.RESULT_OK,new android.content.Intent().setData(uri)));
            AlertDialog dialog=null;long end=System.currentTimeMillis()+5000;
            while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();if(dialog!=null)break;Thread.sleep(20);}
            Field status=ContentScreen.class.getDeclaredField("status");status.setAccessible(true);assertNotNull("File picker review missing: "+status.get(screen),dialog);assertFalse(installed.exists());dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            end=System.currentTimeMillis()+5000;while(System.currentTimeMillis()<end){Shadows.shadowOf(Looper.getMainLooper()).idle();if(installed.exists())break;Thread.sleep(20);}assertTrue(installed.isFile());unchanged(world);
        }
    }
    @Test @Config(sdk=34,qualifiers="w360dp-h780dp-xhdpi") public void productionContentPageKeepsOfficialHeaderAndFiveNavigationTabs()throws Exception{
        try(ActivityController<LauncherActivity> launcher=Robolectric.buildActivity(LauncherActivity.class).setup().visible()){
            LauncherActivity phone=launcher.get();Method navigate=LauncherActivity.class.getDeclaredMethod("navigate",String.class);navigate.setAccessible(true);navigate.invoke(phone,"Mods");
            View decor=phone.getWindow().getDecorView();assertNotNull(find(decor,"Content Manager"));View logo=description(decor,"SPUDZWARE logo");assertNotNull("Content redraw removed the official brand header",logo);assertTrue(logo.isShown());
            for(String tab:new String[]{"Home","Instances","Content","Host","Account"})assertNotNull(tab,find(decor,tab));
            Field selected=LauncherActivity.class.getDeclaredField("contentScreen");selected.setAccessible(true);ContentScreen screen=(ContentScreen)selected.get(phone);Method cancel=ContentScreen.class.getDeclaredMethod("cancel");cancel.setAccessible(true);cancel.invoke(screen);
            field(screen,"hits",new JSONArray().put(new JSONObject().put("project_id","fixture").put("title","Example Tools").put("description","Local preview project").put("versions",new JSONArray().put("26.3"))));field(screen,"totalHits",1);draw(screen);capture(decor,"CONTENT-PHONE.png");
        }
    }
    private static void scrollTop(View view){if(view instanceof ScrollView)((ScrollView)view).scrollTo(0,0);if(view instanceof ViewGroup){ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)scrollTop(group.getChildAt(i));}}
    private void capture(View view,String name)throws Exception{
        view.measure(View.MeasureSpec.makeMeasureSpec(720,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(1560,View.MeasureSpec.EXACTLY));view.layout(0,0,720,1560);Shadows.shadowOf(Looper.getMainLooper()).idle();scrollTop(view);Bitmap bitmap=Bitmap.createBitmap(720,1600,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);canvas.drawColor(PhoneUi.BACK);view.draw(canvas);Paint paint=new Paint(3);paint.setColor(PhoneUi.MUTED);paint.setTextSize(20);canvas.drawText("LOCAL UI PREVIEW - FIXTURE CONTENT",16,1586,paint);File out=new File(System.getProperty("spudzware.content.evidence.dir"),name);out.getParentFile().mkdirs();try(FileOutputStream stream=new FileOutputStream(out)){bitmap.compress(Bitmap.CompressFormat.PNG,100,stream);}bitmap.recycle();
    }
}
