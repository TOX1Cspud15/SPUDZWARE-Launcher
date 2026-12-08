package net.spudzware.launcher.quest;

import android.graphics.*;
import android.os.Looper;
import net.spudzware.nativecore.*;
import net.spudzware.nativecore.runtime.*;
import org.json.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import java.lang.reflect.*;
import java.io.*;
import java.util.*;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @LooperMode(LooperMode.Mode.PAUSED) @Config(sdk=29)
public class QuestMemoryUi4060Test {
 private final java.util.List<QuestActivity> fixtures=new java.util.ArrayList<>();
 @After public void cleanup()throws Exception{for(QuestActivity a:fixtures){((MicrosoftAuth)get(a,"auth")).close();((java.util.concurrent.ExecutorService)get(a,"worker")).shutdownNow();}}

 private Object get(Object o,String key)throws Exception{Field f=o.getClass().getDeclaredField(key);
f.setAccessible(true);
return f.get(o);
}
 private void set(Object o,String key,Object v)throws Exception{Field f=o.getClass().getDeclaredField(key);
f.setAccessible(true);
f.set(o,v);
}
 private QuestActivity fixture()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();
set(a,"settings",new NativeSettings(a,true));
set(a,"instances",new NativeInstances(a));
set(a,"comfort",a.getSharedPreferences("quest-ui-fixture",0));
set(a,"auth",MicrosoftAuth.forQuest(new SecureVault(a),s->{}));
((QuestRuntimeOwnership)get(a,"gameOwner")).reconcile(false,false);
set(a,"page","VR Settings");
fixtures.add(a);return a;

 }
 @SuppressWarnings("unchecked") private boolean enabled(QuestActivity a,int action)throws Exception{ArrayList<Integer> list=(ArrayList<Integer>)get(a,"buttons");
for(int i=0;i<list.size();i+=5)if(list.get(i)==action)return true;
return false;
}
 private void draw(QuestActivity a)throws Exception{Method m=a.getClass().getDeclaredMethod("draw");
m.setAccessible(true);
m.invoke(a);
}
 private void action(QuestActivity a,int code)throws Exception{a.onVrAction(code);
Shadows.shadowOf(Looper.getMainLooper()).idle();
}
 @Test public void developerToggleGatesMemoryNavigationAndOffKeepsSavedLimit()throws Exception{
  QuestActivity a=fixture();
NativeInstances all=(NativeInstances)get(a,"instances");
JSONObject p=NativeInstances.create("My Quest world","1.21.11",2048);
all.add(p);
all.select(p.getString("id"));
NativeSettings settings=(NativeSettings)get(a,"settings");
assertFalse(settings.developerMode());
set(a,"offset",13);
draw(a);
assertTrue(enabled(a,314));
assertFalse(enabled(a,5800));
action(a,5800);
assertEquals("VR Settings",get(a,"page"));
action(a,314);
assertTrue(settings.developerMode());
set(a,"offset",14);
draw(a);
assertTrue(enabled(a,5800));
action(a,5800);
assertEquals("Minecraft Memory",get(a,"page"));
assertTrue(enabled(a,5801));
assertTrue(enabled(a,5802));
assertTrue(enabled(a,5803));

  QuestMemoryLimit.save(all,p.getString("id"),3072,true);
assertEquals("saved override before toggle",3072,QuestMemoryLimit.megabytes(all.get(p.getString("id"))));
set(a,"page","VR Settings");
action(a,314);
assertFalse(settings.developerMode());
assertEquals("override after disabling developer mode",3072,QuestMemoryLimit.megabytes(all.get(p.getString("id"))));
set(a,"page","Minecraft Memory");
draw(a);
assertFalse(enabled(a,5801));
assertFalse(enabled(a,5802));
action(a,5803);
assertEquals("disabled reset cannot change override",3072,QuestMemoryLimit.megabytes(all.get(p.getString("id"))));
((MicrosoftAuth)get(a,"auth")).close();

 }
 @Test public void productionMemoryPageRendersAndBusyOrNoInstanceBlocksEdits()throws Exception{
  QuestActivity a=fixture();
NativeSettings settings=(NativeSettings)get(a,"settings");
settings.developerMode(true);
set(a,"page","Minecraft Memory");
draw(a);
assertFalse(enabled(a,5803));
NativeInstances all=(NativeInstances)get(a,"instances");
JSONObject p=NativeInstances.create("My Quest world","1.21.11",2048);
all.add(p);
all.select(p.getString("id"));
draw(a);
assertTrue(enabled(a,5803));

  Bitmap panel=(Bitmap)get(a,"panelBitmap");
File out=new File(System.getProperty("spudzware.evidence.dir"),"quest-memory-4060.png");
out.getParentFile().mkdirs();
try(FileOutputStream f=new FileOutputStream(out)){assertTrue(panel.compress(Bitmap.CompressFormat.PNG,100,f));
}
  set(a,"busy",true);
draw(a);
assertFalse(enabled(a,5803));
action(a,5802);
assertEquals(2048,QuestMemoryLimit.megabytes(all.get(p.getString("id"))));
((MicrosoftAuth)get(a,"auth")).close();

 }
}
