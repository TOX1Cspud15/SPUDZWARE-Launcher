package net.spudzware.launcher.quest;

import android.graphics.*;
import net.spudzware.nativecore.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29)
public class QuestVisual4077Test {
    private final List<QuestActivity> fixtures=new ArrayList<>();
    private static Object get(Object o,String key)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);return f.get(o);}
    private static void set(Object o,String key,Object value)throws Exception{Field f=o.getClass().getDeclaredField(key);f.setAccessible(true);f.set(o,value);}
    private static Object call(Object o,String name,Class<?>[] types,Object... args)throws Exception{Method m=o.getClass().getDeclaredMethod(name,types);m.setAccessible(true);return m.invoke(o,args);}
    private QuestActivity fixture()throws Exception{
        QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();
        set(a,"settings",new NativeSettings(a,true));set(a,"instances",new NativeInstances(a));
        set(a,"comfort",a.getSharedPreferences("visual-only-fixture",0));
        set(a,"auth",MicrosoftAuth.forQuest(new SecureVault(a),s->{}));
        ((QuestRuntimeOwnership)get(a,"gameOwner")).reconcile(false,false);
        fixtures.add(a);return a;
    }
    @After public void cleanup()throws Exception{for(QuestActivity a:fixtures){((MicrosoftAuth)get(a,"auth")).close();((java.util.concurrent.ExecutorService)get(a,"worker")).shutdownNow();}}

    @Test public void startupAndEveryLoadingOrHandoffPageRetainOriginalPainting(){
        assertTrue(QuestLauncherVisuals.applies("Home",false));
        for(String page:new String[]{"Minecraft Launch","Installation","Install Plan","Install Details","Experimental Review","Downloads","Runtime Summary"}) assertFalse(page,QuestLauncherVisuals.applies(page,false));
        assertFalse(QuestLauncherVisuals.applies("Home",true));
    }
    @Test public void visualButtonKeepsExactActionRectangleAndDisabledBehavior()throws Exception{
        QuestActivity a=fixture();Bitmap bitmap=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(bitmap);
        @SuppressWarnings("unchecked") ArrayList<Integer> buttons=(ArrayList<Integer>)get(a,"buttons");
        Class<?>[] types={Canvas.class,int.class,String.class,float.class,float.class,float.class,float.class,boolean.class};
        set(a,"page","Installation");call(a,"button",types,c,1,"PLAY MINECRAFT",828f,394f,370f,82f,true);
        ArrayList<Integer> original=new ArrayList<>(buttons);buttons.clear();
        set(a,"page","Home");call(a,"button",types,c,1,"PLAY MINECRAFT",828f,394f,370f,82f,true);
        assertEquals(Arrays.asList(1,828,394,370,82),buttons);assertEquals(original,buttons);
        buttons.clear();call(a,"enabledButton",new Class<?>[]{Canvas.class,int.class,String.class,float.class,float.class,float.class,float.class,boolean.class,boolean.class},c,1,"PLAY MINECRAFT",828f,394f,370f,82f,true,false);
        assertTrue(buttons.isEmpty());
    }
    @Test public void cardArtworkDoesNotPaintOutsideOriginalPanelFootprint(){
        Bitmap bitmap=Bitmap.createBitmap(1280,720,Bitmap.Config.ARGB_8888);Paint p=new Paint(3);
        QuestLauncherVisuals.card(new Canvas(bitmap),p,58,308,724,232,true);
        assertEquals(0,bitmap.getPixel(40,300));assertEquals(0,bitmap.getPixel(782,540));
        assertTrue(Color.alpha(bitmap.getPixel(100,350))>0);assertNull(p.getShader());assertEquals(Paint.Style.FILL,p.getStyle());
    }
    @Test public void actualHomeInstancesAndSettingsRenderWithOriginalNavigation()throws Exception{
        QuestActivity a=fixture();NativeInstances instances=(NativeInstances)get(a,"instances");
        JSONObject item=NativeInstances.create("Violet Valley","1.21.11",2048);instances.add(item);instances.select(item.getString("id"));
        set(a,"artwork",new ContentArtwork(a));
        set(a,"page","Home");drawAndSave(a,"quest4082-home.png");
        @SuppressWarnings("unchecked") ArrayList<Integer> buttons=(ArrayList<Integer>)get(a,"buttons");
        for(int id:new int[]{2,3,4,5,6,7})assertTrue("Existing navigation "+id,buttons.contains(id));
        set(a,"page","Instances");drawAndSave(a,"quest4082-instances.png");assertTrue(buttons.contains(20));assertTrue(buttons.contains(94));
        set(a,"page","VR Settings");drawAndSave(a,"quest4082-settings.png");assertTrue(buttons.contains(300));assertTrue(buttons.contains(318));
        set(a,"page","Minecraft Memory");drawAndSave(a,"quest4082-memory.png");
        assertEquals(2048,instances.get(item.getString("id")).getInt("ramMb"));
    }
    private static void drawAndSave(QuestActivity a,String name)throws Exception{
        call(a,"draw",new Class<?>[0]);Bitmap bitmap=(Bitmap)get(a,"panelBitmap");
        File target=new File(System.getProperty("spudzware.evidence.dir"),name);target.getParentFile().mkdirs();
        try(FileOutputStream out=new FileOutputStream(target)){assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,out));}
    }
}
