package net.spudzware.launcher.quest;

import android.graphics.*;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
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

/** Production Canvas diagnostics only; no headset or live account claim. */
@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29)
public final class QuestReceiptDetailsRenderTest {
    private static java.net.ProxySelector originalProxy;
    @org.junit.AfterClass public static void restoreNetworkProxy(){java.net.ProxySelector.setDefault(originalProxy);}

    private Object get(Object o,String name)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(o);}
    private void set(Object o,String name,Object value)throws Exception{Field f=o.getClass().getDeclaredField(name);f.setAccessible(true);f.set(o,value);}
    @BeforeClass public static void offline(){originalProxy=java.net.ProxySelector.getDefault();java.net.ProxySelector.setDefault(new java.net.ProxySelector(){public List<java.net.Proxy> select(java.net.URI u){if("localhost".equals(u.getHost())||"127.0.0.1".equals(u.getHost()))return Collections.singletonList(java.net.Proxy.NO_PROXY);throw new IllegalStateException("Offline diagnostic UI fixture");}public void connectFailed(java.net.URI u,java.net.SocketAddress a,IOException e){}});}
    private void capture(QuestActivity a,String page,String name)throws Exception {
        set(a,"page",page);Method draw=a.getClass().getDeclaredMethod("draw");draw.setAccessible(true);draw.invoke(a);
        Bitmap source=(Bitmap)get(a,"panelBitmap"),out=Bitmap.createBitmap(source.getWidth(),source.getHeight()+32,Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(out);canvas.drawColor(0xff14101e);canvas.drawBitmap(source,0,0,null);Paint p=new Paint(3);p.setColor(0xffb9aecb);p.setTextSize(16);canvas.drawText("API 29 HOST CANVAS · DIAGNOSTIC FIXTURE · NOT A HEADSET TEST",20,source.getHeight()+23,p);
        File file=new File(System.getProperty("spudzware.evidence.dir"),name);file.getParentFile().mkdirs();try(OutputStream stream=new FileOutputStream(file)){assertTrue(out.compress(Bitmap.CompressFormat.PNG,100,stream));}
    }
    @Test public void persistedFailureShowsReasonBeforeLongPrivateStoragePath()throws Exception {
        RuntimeEnvironment.getApplication().getApplicationInfo().nativeLibraryDir=RuntimeEnvironment.getApplication().getCacheDir().toString();
        try(ActivityController<QuestActivity> c=Robolectric.buildActivity(QuestActivity.class).create()){
            QuestActivity a=c.get();((NativeStartup)get(a,"startup")).close();set(a,"startupVisible",false);
            NativeInstances instances=(NativeInstances)get(a,"instances");JSONObject item=NativeInstances.create("Existing Quest install","1.21.8",2048).put("loader","fabric");instances.add(item);instances.select(item.getString("id"));
            SpudzwareMinecraftRuntime runtime=(SpudzwareMinecraftRuntime)get(a,"gameRuntime");InstallProgress j=new InstallProgress(new File(runtime.runtimeBase(item),"install-progress.json"),item,true,UUID.randomUUID().toString());
            JSONArray steps=InstallProgress.steps(true,"fabric");for(int i=0;i<steps.length()-1;i++){String id=steps.getJSONObject(i).getString("id");j.begin(id);j.complete(id,false);}j.begin("validate");
            j.failed(new IOException("Receipt missing required field: runtimeConfig\nValidation step: Receipt / instance configuration [/data/user/0/net.spudzware.launcher.quest/files/native-content/0cf98e3b-5279-4c45-9dde-8e241a6cce74/runtime4010/generations/87b946a3-ce35-4a51-81df-8055ef2b9b31/installed.json]"));
            set(a,"installationError","");assertEquals(10,runtime.progressSnapshot(item).getInt("completedSteps"));capture(a,"Install Details","quest-receipt-details-reason-and-path.png");
        }
    }
}
