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
public class QuestMenu4094Test {
 private Object call(Object a,String n,Class<?>[] t,Object...v)throws Exception{Method m=a.getClass().getDeclaredMethod(n,t);m.setAccessible(true);return m.invoke(a,v);}
 private void set(Object a,String n,Object v)throws Exception{Field f=a.getClass().getDeclaredField(n);f.setAccessible(true);f.set(a,v);}
 private void close(QuestActivity a)throws Exception{Field f=QuestActivity.class.getDeclaredField("worker");f.setAccessible(true);((ExecutorService)f.get(a)).shutdownNow();}
 private static class CountingRuntime extends SpudzwareMinecraftRuntime {
  int calls;
  CountingRuntime(android.content.Context c,NativeInstances i)throws Exception{super(c,i,true,new RuntimeDevice("arm64-v8a",29,0x30002,8192),RuntimeManifest.load(c),c.getFilesDir());}
  @Override public InstanceInstallState state(JSONObject i){calls++;return InstanceInstallState.INSTALLED;}
 }
 @Test public void repeatedDisplayReadsShareOneSnapshotButFollowingActionReadsUpdatedSelection()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();NativeInstances instances=new NativeInstances(RuntimeEnvironment.getApplication());JSONObject one=NativeInstances.create("Before","26.2",2048),two=NativeInstances.create("After","26.3",2048);instances.add(one);instances.add(two);instances.select(one.getString("id"));set(a,"instances",instances);
  try{call(a,"beginMenuRead",new Class[]{});JSONObject first=(JSONObject)call(a,"selected",new Class[]{});instances.select(two.getString("id"));for(int i=0;i<20;i++)assertSame(first,call(a,"selected",new Class[]{}));call(a,"endMenuRead",new Class[]{});assertEquals(two.getString("id"),((JSONObject)call(a,"selected",new Class[]{})).getString("id"));}finally{call(a,"endMenuRead",new Class[]{});close(a);}
 }
 @Test public void displayStateChecksAreCoalescedAndActionChecksAreNeverCached()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();NativeInstances instances=new NativeInstances(RuntimeEnvironment.getApplication());CountingRuntime runtime=new CountingRuntime(RuntimeEnvironment.getApplication(),instances);JSONObject item=NativeInstances.create("State","26.2",2048);set(a,"gameRuntime",runtime);
  try{call(a,"beginMenuRead",new Class[]{});for(int i=0;i<20;i++)assertEquals(InstanceInstallState.INSTALLED,call(a,"runtimeState",new Class[]{JSONObject.class},item));assertEquals(1,runtime.calls);call(a,"endMenuRead",new Class[]{});for(int i=0;i<2;i++)call(a,"runtimeState",new Class[]{JSONObject.class},item);assertEquals(3,runtime.calls);}finally{call(a,"endMenuRead",new Class[]{});close(a);}
 }
 @Test public void earlyReturnFromDrawAlwaysDropsTheDisplaySnapshot()throws Exception{
  QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();try{call(a,"beginMenuRead",new Class[]{});call(a,"draw",new Class[]{});Field f=QuestActivity.class.getDeclaredField("menuReading");f.setAccessible(true);assertFalse(f.getBoolean(a));}finally{close(a);}
 }
}
