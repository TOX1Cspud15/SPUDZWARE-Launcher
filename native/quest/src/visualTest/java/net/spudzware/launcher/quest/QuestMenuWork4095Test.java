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
public class QuestMenuWork4095Test {
    private Object call(Object a,String n,Class<?>[] t,Object...v)throws Exception{Method m=a.getClass().getDeclaredMethod(n,t);m.setAccessible(true);return m.invoke(a,v);}
    private void set(Object a,String n,Object v)throws Exception{Field f=a.getClass().getDeclaredField(n);f.setAccessible(true);f.set(a,v);}
    private void close(QuestActivity a)throws Exception{Field f=QuestActivity.class.getDeclaredField("worker");f.setAccessible(true);((ExecutorService)f.get(a)).shutdownNow();}
    private static class Runtime extends SpudzwareMinecraftRuntime {
        int calls;
        Runtime(android.content.Context c,NativeInstances instances)throws Exception{super(c,instances,true,new RuntimeDevice("arm64-v8a",29,0x30002,8192),RuntimeManifest.load(c),c.getFilesDir());}
        @Override public InstanceInstallState state(JSONObject item){calls++;return InstanceInstallState.NOT_INSTALLED;}
        @Override public JSONObject savedReceipt(JSONObject item){return null;}
        @Override public boolean resumable(JSONObject item){return false;}
    }
    @Test public void actionLabelReusesTheDisplayStateButAnActualActionStillReadsFreshState()throws Exception {
        QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();android.content.Context c=RuntimeEnvironment.getApplication();Runtime runtime=new Runtime(c,new NativeInstances(c));
        set(a,"gameRuntime",runtime);JSONObject item=NativeInstances.create("Display","26.3",2048);
        try {
            call(a,"beginMenuRead",new Class[]{});
            for(int i=0;i<20;i++)call(a,"launcherAction",new Class[]{JSONObject.class},item);
            assertEquals(1,runtime.calls);call(a,"endMenuRead",new Class[]{});
            call(a,"launcherAction",new Class[]{JSONObject.class},item);assertEquals(2,runtime.calls);
        }finally{call(a,"endMenuRead",new Class[]{});close(a);}
    }
    @Test public void repeatedRecipeChecksShareOnlyTheCurrentDrawAndCannotAuthorizeAMutatedRecipe()throws Exception {
        QuestActivity a=Robolectric.buildActivity(QuestActivity.class).get();android.content.Context c=RuntimeEnvironment.getApplication();
        QuestVersionManifest manifest=QuestVersionManifest.load(c);set(a,"questManifest",manifest);set(a,"creationManifest",RuntimeManifest.load(c));
        JSONObject recipe=manifest.profile("26.3","fabric");
        try {
            call(a,"beginMenuRead",new Class[]{});Object hint=call(a,"creationProblem",new Class[]{JSONObject.class},recipe);assertEquals("Checking runtime requirements…",hint);
            recipe.put("loaderVersion",""); // Display snapshot may last until this draw returns.
            assertEquals(hint,call(a,"creationProblem",new Class[]{JSONObject.class},recipe));
            call(a,"endMenuRead",new Class[]{});assertNotEquals("",call(a,"creationProblem",new Class[]{JSONObject.class},recipe));
        }finally{call(a,"endMenuRead",new Class[]{});close(a);}
    }
}
