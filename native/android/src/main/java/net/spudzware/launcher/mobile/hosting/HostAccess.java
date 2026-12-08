package net.spudzware.launcher.mobile.hosting;

import java.io.*;
import java.util.Properties;

/** Local Minecraft access choice; no account or public-route credentials. */
public final class HostAccess {
    private HostAccess() {}
    public static void defaults(Properties properties) {
        properties.putIfAbsent("white-list","false");
        properties.putIfAbsent("enforce-whitelist","false");
    }
    public static boolean enabled(File directory) throws IOException {
        Properties properties=read(directory);
        return Boolean.parseBoolean(properties.getProperty("white-list","false"));
    }
    private static Properties read(File directory) throws IOException {
        Properties properties=new Properties();File config=HostFiles.child(directory,"server.properties");
        if(config.isFile())try(InputStream in=new FileInputStream(config)){properties.load(in);}
        return properties;
    }
    /** Caller holds the stopped-server workspace lease. Existing player entries remain untouched. */
    public static void set(File directory,boolean enabled) throws IOException {
        Properties properties=read(directory);
        properties.setProperty("white-list",Boolean.toString(enabled));
        properties.setProperty("enforce-whitelist",Boolean.toString(enabled));
        ByteArrayOutputStream out=new ByteArrayOutputStream();properties.store(out,"SPUDZWARE server access");
        HostFiles.atomic(HostFiles.child(directory,"server.properties"),out.toByteArray());
    }
}
