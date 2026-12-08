package net.spudzware.nativecore.runtime;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import java.io.File;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/** Supplies Android DNS and a writable MobileGlues directory to the managed JVM. */
public final class AndroidRuntimeEnvironment {
    private AndroidRuntimeEnvironment() {}
    public static File prepare(Context context, File game) throws Exception {
        File temporary=new File(game,"tmp");
        if(!temporary.isDirectory()&&!temporary.mkdirs())throw new java.io.IOException("Game temporary storage unavailable.");
        File renderer=new File(game,"renderer-cache");
        if(!renderer.isDirectory()&&!renderer.mkdirs())throw new java.io.IOException("Renderer storage unavailable.");
        ConnectivityManager manager=(ConnectivityManager)context.getSystemService(Context.CONNECTIVITY_SERVICE);
        StringBuilder dns=new StringBuilder();
        if(manager!=null){Network network=manager.getActiveNetwork();LinkProperties link=network==null?null:manager.getLinkProperties(network);
            if(link!=null)for(InetAddress address:link.getDnsServers())dns.append("nameserver ").append(address.getHostAddress()).append('\n');}
        // Retain an earlier Android network configuration when temporarily offline.
        File config=new File(temporary,"resolv.conf");
        if(dns.length()>0)Files.write(config.toPath(),dns.toString().getBytes(StandardCharsets.US_ASCII));
        else if(!config.exists())Files.write(config.toPath(),new byte[0]);
        return renderer;
    }
}
