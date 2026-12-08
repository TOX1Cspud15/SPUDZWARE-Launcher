package net.spudzware.nativecore.runtime;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
/** Raw native chunks never reach disk. Secrets split across chunks are redacted as complete lines. */
public final class RuntimeLog implements AutoCloseable {
    private final File path;private final OutputStream output;private final List<String> secrets;private final StringBuilder pending=new StringBuilder();private long size;private boolean dropping,closed;
    public RuntimeLog(File path,List<String> secrets)throws IOException {path.getParentFile().mkdirs();this.path=path;new FileOutputStream(path).close();output=new FileOutputStream(path,true);this.secrets=new ArrayList<>(secrets);}
    public File path(){return path;}
    public synchronized String[] secretsForCapture(){return secrets.stream().filter(s->s!=null&&!s.isEmpty()).toArray(String[]::new);}
    public static String safe(String input){
        if(input==null)return "";
        return input.replaceAll("(?i)(\"(?:access[_ -]?token|refresh[_ -]?token|xbox[_ -]?token|xsts[_ -]?token|device[_ -]?code|client[_ -]?secret|password|token|authorization)\"\s*:\s*\")[^\"]*", "$1[REDACTED]")
            .replaceAll("(?i)(authorization\s*[:=]\s*)(?:Bearer\s+|Basic\s+)?[^\s,;]+","$1[REDACTED]")
            .replaceAll("(?i)Bearer\s+[^\s,;]+","Bearer [REDACTED]")
            .replaceAll("(?i)((?:access[_ -]?token|refresh[_ -]?token|xbox[_ -]?token|xsts[_ -]?token|device[_ -]?code|client[_ -]?secret|password|token|session id)[\s=:]+)[^\s,;&]+","$1[REDACTED]");
    }
    public synchronized void chunk(String text){if(closed||text==null)return;try{for(int i=0;i<text.length();i++){char c=text.charAt(i);if(c=='\n'){if(dropping){line("[oversized runtime line omitted]");dropping=false;}else line(pending.toString());pending.setLength(0);}else if(!dropping){pending.append(c);if(pending.length()>65536){pending.setLength(0);dropping=true;}}}}catch(IOException ignored){}}
    private void line(String text)throws IOException {for(String secret:secrets)if(secret!=null&&!secret.isEmpty())text=text.replace(secret,"[REDACTED]");text=safe(text);for(int at=0;at<text.length();at+=3000)android.util.Log.i("SPUDZWARE-JVM",text.substring(at,Math.min(text.length(),at+3000)));byte[] bytes=(text+"\n").getBytes(StandardCharsets.UTF_8);if(size+bytes.length<=4*1024*1024){output.write(bytes);output.flush();size+=bytes.length;}}
    public static String cause(String text){String s=text.toLowerCase(Locale.ROOT);return s.contains("outofmemory")?"Game memory exhausted":s.contains("mixin")||s.contains("mod resolution")?"Mod or loader conflict":s.contains("opengl")||s.contains("egl")||s.contains("openxr")?"Renderer or OpenXR initialization failed":s.contains("unsupportedclassversion")?"Java version mismatch":"Game launch failed; inspect the runtime log";}
    public synchronized void close()throws IOException {if(closed)return;closed=true;if(pending.length()>0)line(dropping?"[oversized runtime line omitted]":pending.toString());pending.setLength(0);output.close();secrets.clear();}
}
