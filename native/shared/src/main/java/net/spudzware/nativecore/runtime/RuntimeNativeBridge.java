package net.spudzware.nativecore.runtime;
import android.app.Activity;
import android.system.Os;
import android.view.Surface;
import com.oracle.dalvik.VMLauncher;
import net.kdt.pojavlaunch.utils.JREUtils;
import net.kdt.pojavlaunch.Logger;
import org.lwjgl.glfw.CallbackBridge;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.*;
import net.spudzware.nativecore.runtime.vr.VrRuntimeFailure;
public final class RuntimeNativeBridge {
    private static volatile boolean loaded;
    private static android.content.Context applicationContext;
    private static native void bindActivity(Activity activity);
    private static native String nativeXrVisualSnapshot();
    public static String xrVisualSnapshot(){return loaded?nativeXrVisualSnapshot():"{}";}
    private static native boolean bindQuestHandoff(long address);
    private static native void validateQuestEglProvider()throws IOException;
    public static synchronized void registerQuestHandoff(long address){
        if(!loaded){System.loadLibrary("pojavexec");System.loadLibrary("exithook");loaded=true;}
        if(!bindQuestHandoff(address))throw new IllegalStateException("Quest OpenXR bootstrap ownership callback is missing or belongs to another runtime process");
    }
    public static synchronized void load(Activity activity){applicationContext=activity.getApplicationContext();if(!loaded){System.loadLibrary("pojavexec");System.loadLibrary("exithook");loaded=true;}bindActivity(activity);CallbackBridge.context=new WeakReference<>(activity);JREUtils.setupExitMethod(activity);}
    public static void surface(Surface surface){JREUtils.setupBridgeWindow(surface);}
    public static void resize(int w,int h){CallbackBridge.nativeSendScreenSize(w,h);}
    public static int launch(RuntimeLaunchPlan plan,RuntimeLog log)throws Exception{return launch(plan,log,null);}
    public interface BeforeJvm{void check()throws Exception;}
    public static int launch(RuntimeLaunchPlan plan,RuntimeLog log,LaunchSession launchSession)throws Exception{return launch(plan,log,launchSession,null);}
    public static int launch(RuntimeLaunchPlan plan,RuntimeLog log,LaunchSession launchSession,BeforeJvm gate)throws Exception {
        if(plan.questSdlRenderer!=null){if(applicationContext==null)throw new IOException("Quest SDL shader asset context unavailable");QuestSdlRenderer.prepare(plan.questSdlRenderer,new File(applicationContext.getFilesDir(),"minecraft-runtime-cache"),plan.graphicsLibrary,path->applicationContext.getAssets().open(path),System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30));if(launchSession!=null)launchSession.fact("QUEST_SDL_SHADER_REPAIR","Verified token-boundary repair; sha256="+plan.questSdlRenderer.getString("checksum")+"; provider="+plan.graphicsLibrary+"; physical gameplay unverified");}
        if(plan.phoneSdlRenderer!=null){if(applicationContext==null)throw new IOException("Phone SDL shader asset context unavailable");PhoneSdlRenderer.prepare(plan.phoneSdlRenderer,new File(applicationContext.getFilesDir(),"minecraft-runtime-cache"),plan.graphicsLibrary,path->applicationContext.getAssets().open(path),System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30));log.chunk("Phone SDL shader provider verified; sha256="+plan.phoneSdlRenderer.getString("checksum")+"; provider="+plan.graphicsLibrary+"; gameplay unverified\n");}
        if(plan.quest){org.json.JSONObject checked=QuestLaunchPreflight.verify(plan.arguments,plan.expectedMainClass,plan.javaHome,plan.game,plan.lwjglNativeDir,plan.assetRoot,plan.assetIndex);if(launchSession!=null)launchSession.fact("LAUNCH_PREFLIGHT",checked.toString());log.chunk("Quest final launch preflight: "+checked+"\n");}
        File home=plan.javaHome,jvm=SpudzwareJavaRuntimeManager.find(home,"libjvm.so"),jli=SpudzwareJavaRuntimeManager.find(home,"libjli.so");String lib=plan.nativeDir.getAbsolutePath();if(jli==null||jvm==null)throw new IOException("Validated Java runtime is missing "+(jli==null?"libjli.so":"libjvm.so"));File tmp=new File(plan.game,"tmp");tmp.mkdirs();
        Map<String,String> env=new LinkedHashMap<>();env.put("JAVA_HOME",home.toString());env.put("JRE_HOME",home.toString());env.put("POJAV_JAVA_HOME",home.toString());env.put("POJAV_NATIVEDIR",lib);env.put("POJAV_RENDERER","opengles3");env.put("LIBGL_ES","3");env.put("LIBGL_NORMALIZE","1");env.put("FORCE_VSYNC","false");env.put("POJAVEXEC_EGL","libEGL.so");env.put("TMPDIR",tmp.toString());env.put("LD_LIBRARY_PATH",jvm.getParent()+":"+jli.getParent()+":"+home+"/lib:"+home+"/lib/"+(android.os.Build.SUPPORTED_ABIS[0].equals("arm64-v8a")?"aarch64":"amd64")+":"+lib);for(Map.Entry<String,String> e:env.entrySet())Os.setenv(e.getKey(),e.getValue(),true);
        if(plan.quest)Os.setenv("SPUDZWARE_JLI_LIBRARY",jli.getCanonicalPath(),true);
        boolean questOffscreen=plan.quest&&plan.nativeGeneration.equals("ANDROID_GLFW_LWJGL33");
        Os.setenv("SPUDZWARE_QUEST_EGL_PBUFFER",questOffscreen?"1":"0",true);
        if(plan.quest){String mode=questOffscreen?"GLFW_PBUFFER; Vivecraft owns XR presentation":"SDL_EXISTING_PATH";log.chunk("Quest graphics bridge="+mode+"; physical visibility NOT VERIFIED\n");if(launchSession!=null)launchSession.fact("GRAPHICS_BRIDGE_MODE",mode);}

        Os.setenv("HOME",plan.game.toString(),true);Os.setenv("POJLIB_NATIVEDIR",lib,true);Os.setenv("POJLIB_RENDERER","MobileGLUES",true);Os.setenv("MG_DIR_PATH",new File(plan.game,"renderer-cache").toString(),true);
        Os.setenv("SPUDZWARE_NATIVE_GENERATION",plan.nativeGeneration,true);
        if(plan.nativeGeneration.equals("ANDROID_LWJGL34")){
            env.put("LD_LIBRARY_PATH",sdlLibraryPath(plan.quest,jvm,plan.lwjglNativeDir,env.get("LD_LIBRARY_PATH")));Os.setenv("LD_LIBRARY_PATH",env.get("LD_LIBRARY_PATH"),true);
            Os.setenv("SDL_OPENGL_LIBRARY",plan.graphicsLibrary.getAbsolutePath(),true);Os.setenv("SDL_EGL_LIBRARY",plan.graphicsLibrary.getAbsolutePath(),true);Os.setenv("POJAVEXEC_EGL",plan.graphicsLibrary.getAbsolutePath(),true);Os.setenv("POJAV_SDL_REUSE_WINDOW","1",true);
            require(new File(plan.lwjglNativeDir,"libshaderc.so"));require(new File(plan.lwjglNativeDir,"libspirv-cross-c-shared.so"));
        }
        for(Map.Entry<String,String> entry:env.entrySet())log.chunk("Runtime environment "+entry.getKey()+"="+entry.getValue()+"\n");
        log.chunk("Runtime game directory="+plan.game+"; native directory="+plan.nativeDir+"; generation="+plan.nativeGeneration+"\n");
        JREUtils.setLdLibraryPath(env.get("LD_LIBRARY_PATH"));Logger.setLogListener(log::chunk);
        if(plan.quest)Os.unsetenv(QuestEglProviderTest.ENV);
        if(plan.quest)Os.unsetenv(QuestPresentationObserverTest.ENV);
        boolean teeIsolated=plan.quest&&applicationContext!=null&&QuestNativeDiagnostics.prepare(applicationContext,launchSession,log);
        if(plan.quest)QuestPresentationObserverTest.requireSelection(Os.getenv(QuestPresentationObserverTest.ENV),plan.quest,plan.nativeGeneration);
        String eglTest=plan.quest?Os.getenv(QuestEglProviderTest.ENV):null;
        String eglProvider=QuestEglProviderTest.provider(eglTest,plan.quest,plan.nativeGeneration,plan.nativeDir);
        if(eglProvider!=null){Os.setenv("POJAVEXEC_EGL",eglProvider,true);if(launchSession!=null)launchSession.fact("EGL_PROVIDER_TEST","arm="+eglTest+" provider="+eglProvider+"; no visibility claim");log.chunk("Explicit Quest EGL startup test: "+eglTest+" provider="+eglProvider+"; OpenGL provider unchanged\n");}
        if(!plan.quest){Logger.begin("");JREUtils.initializeHooks();CallbackBridge.nativeSetUseInputStackQueue(true);}
        requireLogged(jli,launchSession);requireLogged(jvm,launchSession);requireLogged(new File(plan.lwjglNativeDir,"libfreetype.so"),launchSession);
        // The real JRE headless AWT libraries are optional. The upstream Cacio GUI bridge is not loaded.
        for(String name:new String[]{"libverify.so","libjava.so","libnet.so","libnio.so","libzip.so","libjimage.so","libawt.so","libawt_headless.so","libfontmanager.so"}){File f=SpudzwareJavaRuntimeManager.find(home,name);if(f!=null)requireLogged(f,launchSession);}
        requireLogged(new File(lib,"libopenal.so"),launchSession);requireLogged(plan.graphicsLibrary,launchSession);if(plan.quest){requireLogged(new File(lib,"libopenxr_loader.so"),launchSession);requireLogged(new File(lib,"libvloader.so"),launchSession);}
        if(eglProvider!=null)validateQuestEglProvider();
        if(JREUtils.chdir(plan.game.getAbsolutePath())!=0)throw new IOException("Game directory unavailable.");log.chunk("SPUDZWARE: preparing JLI_Launch call\n");android.util.Log.i("SPUDZWARE-RUNTIME","before JLI_Launch; native library loading complete");if(launchSession!=null)launchSession.fact("JVM_PREPARE","Calling the verified JLI_Launch entry point");if(gate!=null)gate.check();if(plan.quest){android.util.Log.i("SPUDZWARE-RUNTIME","Starting native stdout/stderr tee before JLI");Logger.beginCapture(log.path().getAbsolutePath(),new File(log.path().getParentFile(),"native-exit.json").getAbsolutePath(),log.secretsForCapture());if(launchSession!=null)launchSession.fact("JVM_PREPARE","Native stdout/stderr armed; initializing JVM exit and SDL hooks");JREUtils.initializeHooks();CallbackBridge.nativeSetUseInputStackQueue(true);if(launchSession!=null)launchSession.fact("JVM_PREPARE","JVM exit and SDL hooks initialized; entering JLI_Launch");android.util.Log.i("SPUDZWARE-RUNTIME","Java stdout/stderr capture armed before JLI");}int code=VMLauncher.launchJVM(plan.arguments);if(plan.quest&&!teeIsolated&&!Logger.drainCapture(750))log.chunk("Java capture drain deadline exceeded after JLI returned; output may be incomplete.\n");log.chunk("SPUDZWARE: JLI_Launch actually returned "+code+"\n");return code;
    }
    // Keep the selected JVM first: OpenJDK otherwise tries to re-exec java to repair its path.
    static String sdlLibraryPath(boolean quest,File jvm,File natives,String existing){return jvm.getParent()+":"+natives+":"+existing;}
    public static boolean isLoaded(){return loaded;}
    public static native boolean resumeQuest();
    public static native void suspendQuest();
    private static native void quitQuest();
    public static void requestQuit(){if(!loaded)return;quitQuest();if(QuestSdlRuntime.enabled)org.libsdl.app.SDLActivity.nativeSendQuit();else requestGlfwQuit();}
    private static native void requestGlfwQuit();
    private static void requireLogged(File lib,LaunchSession session)throws Exception{if(session!=null)session.fact("RUNTIME_PREPARE","Loading managed library "+(lib==null?"missing":lib.getName()));require(lib);if(session!=null)session.fact("RUNTIME_PREPARE","Loaded "+lib.getName());}
    private static void require(File lib)throws IOException {if(lib==null||!lib.isFile()||!JREUtils.dlopen(lib.getAbsolutePath())){String name=lib==null?"missing":lib.getName();VrRuntimeFailure.Stage stage=name.contains("openxr")?VrRuntimeFailure.Stage.OPENXR:name.contains("mobileglues")?VrRuntimeFailure.Stage.RENDERER:name.contains("vloader")?VrRuntimeFailure.Stage.QUEST_NATIVE:VrRuntimeFailure.Stage.JAVA;throw new VrRuntimeFailure(stage,"BROKEN","Unable to load managed native component: "+name);}}
}
