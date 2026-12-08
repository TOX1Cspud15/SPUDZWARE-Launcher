package net.spudzware.launcher.mobile.hosting;

import org.json.JSONObject;
import java.io.IOException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Exact Desktop/ServerPC v1 framing, never a Microsoft transport. */
public final class HostProtocol {
    public static final int VERSION=1, MAX_FRAME=8*1024*1024, MAX_ID=256;
    public static String id(String value) throws IOException {
        try {if(!UUID.fromString(value).toString().equals(value))throw new Exception();return value;}
        catch(Exception e){throw new IOException("Invalid local server identity.");}
    }
    public static String connection(String value) throws IOException {
        if(value==null || value.isEmpty() || value.getBytes(StandardCharsets.UTF_8).length>MAX_ID || value.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid tunnel connection identity.");
        return value;
    }
    public static String hostname(String value) throws IOException {
        if(value==null || !value.matches("[a-z0-9](?:[a-z0-9-]{0,22}[a-z0-9])?\\.spudzware\\.net"))throw new IOException("Invalid SPUDZWARE server address.");return value;
    }
    public static String tunnel(String base,int protocol) throws IOException {
        try {URI uri=new URI(base);if(protocol!=VERSION || !"wss".equals(uri.getScheme()) || !"api.spudzware.net".equals(uri.getHost()) || (uri.getPort()!=-1&&uri.getPort()!=443) || uri.getUserInfo()!=null || uri.getFragment()!=null || !uri.getPath().startsWith("/api/launcher/local-host/") || uri.getPath().endsWith("/") || (uri.getQuery()!=null&&!uri.getQuery().matches("token=[^&]*")))throw new Exception();return base;}
        catch(Exception e){throw new IOException("Untrusted or incompatible SPUDZWARE tunnel.");}
    }
    public static byte[] encode(String id,byte[] bytes,int count) throws IOException {
        byte[] key=connection(id).getBytes(StandardCharsets.UTF_8);if(count<0||count>bytes.length||count+key.length+2>MAX_FRAME)throw new IOException("Tunnel frame exceeds limit.");
        return ByteBuffer.allocate(2+key.length+count).putShort((short)key.length).put(key).put(bytes,0,count).array();
    }
    public static final class Frame {public final String id;public final byte[] bytes;Frame(String id,byte[] bytes){this.id=id;this.bytes=bytes;}}
    public static Frame decode(byte[] frame) throws IOException {
        if(frame.length<3||frame.length>MAX_FRAME)throw new IOException("Malformed binary tunnel frame.");ByteBuffer input=ByteBuffer.wrap(frame);int size=Short.toUnsignedInt(input.getShort());
        if(size<1||size>MAX_ID||size>input.remaining())throw new IOException("Malformed tunnel identity length.");byte[] key=new byte[size];input.get(key);
        String id=new String(key,StandardCharsets.UTF_8);if(!java.util.Arrays.equals(key,id.getBytes(StandardCharsets.UTF_8)))throw new IOException("Invalid UTF-8 tunnel identity.");connection(id);byte[] bytes=new byte[input.remaining()];input.get(bytes);return new Frame(id,bytes);
    }
    public static void control(JSONObject value,String serverId,String host) throws Exception {
        if(!serverId.equals(value.optString("serverId"))||!host.equals(hostname(value.optString("hostname"))))throw new IOException("Tunnel control belongs to another server.");
    }
    public static long reconnectDelay(int attempt){return new long[]{1000,2000,4000,8000,15000,30000}[Math.min(5,Math.max(0,attempt))];}
    public static String safeLog(String line) {
        return line.replaceAll("(?i)(authorization|bearer|access_token|refresh_token|sessionToken|agentToken|token|password)([=:\\s]+)[^\\s,;]+","$1$2[REDACTED]")
            .replaceAll("(?i)([?&]token=)[^\\s&]+","$1[REDACTED]");
    }
}
