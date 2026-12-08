package net.kdt.pojavlaunch.utils;
import android.content.Context;
/** Public JNI ABI for the licensed Pojav JLI/GLFW bridge; no upstream launcher UI. */
public final class JREUtils {
    public static native int chdir(String path);
    public static native boolean dlopen(String path);
    public static native void setLdLibraryPath(String paths);
    public static native void setupBridgeWindow(Object surface);
    public static native void releaseBridgeWindow();
    public static native void initializeHooks();
    public static native void setupExitMethod(Context context);
}
