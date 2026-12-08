package net.spudzware.launcher.mobile.hosting;

import org.json.JSONObject;
import java.io.*;
import java.net.*;

/** Reads real Java server-list status over the owned loopback port. */
public final class MinecraftStatus {
    public static JSONObject query(int port) throws Exception {
        try(Socket socket=new Socket()){socket.connect(new InetSocketAddress("127.0.0.1",port),1500);socket.setSoTimeout(1500);ByteArrayOutputStream handshake=new ByteArrayOutputStream();varint(handshake,0);varint(handshake,-1);string(handshake,"localhost");handshake.write((port>>8)&255);handshake.write(port&255);varint(handshake,1);OutputStream out=socket.getOutputStream();varint(out,handshake.size());out.write(handshake.toByteArray());out.write(new byte[]{1,0});out.flush();InputStream in=socket.getInputStream();int size=varint(in);if(size<3||size>65536||varint(in)!=0)throw new IOException("Invalid server status packet.");int length=varint(in);if(length<2||length>size||length>65536)throw new IOException("Server status exceeds limit.");byte[] data=new byte[length];new DataInputStream(in).readFully(data);return new JSONObject(new String(data,java.nio.charset.StandardCharsets.UTF_8));}
    }
    private static void string(OutputStream out,String value) throws IOException {byte[] data=value.getBytes(java.nio.charset.StandardCharsets.UTF_8);varint(out,data.length);out.write(data);}
    public static void varint(OutputStream out,int value) throws IOException {do{int next=value&127;value>>>=7;out.write(value==0?next:next|128);}while(value!=0);}
    public static int varint(InputStream in) throws IOException {int value=0;for(int i=0;i<5;i++){int b=in.read();if(b<0)throw new EOFException();value|=(b&127)<<(i*7);if((b&128)==0)return value;}throw new IOException("Malformed server VarInt.");}
}
