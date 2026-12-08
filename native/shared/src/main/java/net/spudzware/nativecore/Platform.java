package net.spudzware.nativecore;

public enum Platform {
    ANDROID(true), QUEST(false);
    public final boolean localHostingSupported;
    Platform(boolean host) { localHostingSupported = host; }
    public void requireLocalHosting() {
        if (!localHostingSupported) throw new IllegalStateException("Local Hosting is unavailable on Meta Quest. Use SPUDZWARE Launcher on Windows or Android to host your server.");
    }
    public static Platform detect(String packageName) {
        if ("net.spudzware.launcher.quest".equals(packageName)) return QUEST;
        if ("net.spudzware.launcher.mobile".equals(packageName)) return ANDROID;
        throw new IllegalArgumentException("Unknown native application platform");
    }
}
