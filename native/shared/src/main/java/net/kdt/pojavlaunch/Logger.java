package net.kdt.pojavlaunch;
public final class Logger {
    public interface eventLogListener {void onEventLogged(String chunk);}
    public static native void begin(String unusedPath);
    /** Quest capture is native-only: no ART attachment or Java callback on the reader. */
    public static native void beginCapture(String path,String exitPath,String[] secrets);
    public static native boolean drainCapture(int timeoutMs);
    public static native void setLogListener(eventLogListener listener);
    public static native void appendToLog(String text);
}
