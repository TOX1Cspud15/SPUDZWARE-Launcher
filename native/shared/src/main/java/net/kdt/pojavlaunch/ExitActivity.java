package net.kdt.pojavlaunch;
import android.content.Context;
import net.spudzware.nativecore.runtime.RuntimeGameActivity;
public final class ExitActivity {public static void showExitMessage(Context context,int code,boolean signal){if(context instanceof RuntimeGameActivity)((RuntimeGameActivity)context).onNativeExit(code,signal);else if(context instanceof net.spudzware.nativecore.runtime.loader.LoaderProcessorService)((net.spudzware.nativecore.runtime.loader.LoaderProcessorService)context).onNativeExit(code,signal);}}
