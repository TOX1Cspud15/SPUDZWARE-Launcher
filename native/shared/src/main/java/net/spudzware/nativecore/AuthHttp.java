package net.spudzware.nativecore;

import org.json.*;
import javax.net.ssl.HttpsURLConnection;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class AuthHttp implements MicrosoftAuth.Transport {
    private static final java.util.concurrent.ScheduledExecutorService WATCHDOG=java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r->{Thread t=new Thread(r,"Microsoft request timeout");t.setDaemon(true);return t;});
    private volatile HttpsURLConnection active;
    private volatile boolean cancelled;
    @Override public MicrosoftAuth.Response request(String url, String method, String body, String contentType, String bearer) throws Exception {
        URI uri=new URI(url);
        if (!"https".equals(uri.getScheme()) || uri.getUserInfo()!=null || uri.getPort()!=-1 ||
                !Arrays.asList("login.microsoftonline.com","user.auth.xboxlive.com","xsts.auth.xboxlive.com","api.minecraftservices.com").contains(uri.getHost()))
            throw new IOException("Invalid account service endpoint.");
        if (cancelled) throw new IOException("Microsoft sign-in cancelled.");
        HttpsURLConnection connection=(HttpsURLConnection)uri.toURL().openConnection();
        active=connection;
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
        java.util.concurrent.ScheduledFuture<?> timeout=WATCHDOG.schedule(connection::disconnect,30,java.util.concurrent.TimeUnit.SECONDS);
        try {
            if (cancelled) throw new IOException("Microsoft sign-in cancelled.");
            connection.setInstanceFollowRedirects(false);connection.setRequestMethod(method);
            connection.setConnectTimeout(10000);connection.setReadTimeout(20000);
            connection.setRequestProperty("Accept","application/json");
            if (bearer!=null) connection.setRequestProperty("Authorization","Bearer "+bearer);
            if (body!=null) {
                connection.setDoOutput(true);connection.setRequestProperty("Content-Type",contentType);
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                try (OutputStream stream=connection.getOutputStream()) { stream.write(bytes); }
                finally { Arrays.fill(bytes,(byte)0); }
            }
            int status=connection.getResponseCode();
            InputStream raw=status>=400?connection.getErrorStream():connection.getInputStream();
            if (raw==null) throw new IOException("The account service returned no response.");
            try (InputStream stream=raw;ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                byte[] buffer=new byte[4096];int length;
                while ((length=stream.read(buffer))!=-1) {
                    if (cancelled) throw new IOException("Microsoft sign-in cancelled.");
                    if(System.nanoTime()>=deadline)throw new IOException("Microsoft request timed out.");
                    if (out.size()+length>128*1024) throw new IOException("Account response exceeds size limit.");
                    out.write(buffer,0,length);
                }
                try { return new MicrosoftAuth.Response(status,new JSONObject(out.toString("UTF-8"))); }
                catch (JSONException error) { throw new IOException("The account service returned an invalid response."); }
            }
        } finally { timeout.cancel(false);active=null;connection.disconnect(); }
    }
    @Override public void cancel() { cancelled=true;HttpsURLConnection connection=active;if(connection!=null)connection.disconnect(); }
    public static String form(String... pairs) throws Exception {
        StringBuilder result=new StringBuilder();
        for(int i=0;i<pairs.length;i+=2) {
            if(i>0)result.append('&');result.append(URLEncoder.encode(pairs[i],"UTF-8")).append('=').append(URLEncoder.encode(pairs[i+1],"UTF-8"));
        }
        return result.toString();
    }
}
