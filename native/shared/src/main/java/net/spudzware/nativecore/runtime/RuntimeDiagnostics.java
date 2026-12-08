package net.spudzware.nativecore.runtime;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
/** Read-only evidence, never guesses a mod from an exit code. Call on an IO worker. */
public final class RuntimeDiagnostics {
    private RuntimeDiagnostics() {}
    private static final java.util.regex.Pattern THROWABLE=java.util.regex.Pattern.compile("^(?:(?:[a-zA-Z_$][\\w$]*\\.)*[a-zA-Z_$][\\w$]*(?:Exception|Error))(?:[:\\s]|$)");
    private static boolean metadata(String line){
        String s=line.stripLeading(),lower=s.toLowerCase(Locale.ROOT);
        return s.startsWith("-X")||s.startsWith("-D")||s.startsWith("-cp ")||s.startsWith("-classpath ")||lower.startsWith("runtime environment ")||lower.startsWith("runtime game directory=")||lower.startsWith("java arguments")||lower.startsWith("jvm arguments")||lower.startsWith("launch arguments")||lower.startsWith("launch command")||lower.startsWith("spudzware launch failure:")||lower.startsWith("spudzware 40")||s.startsWith("/")||s.startsWith("\\");
    }
    private static boolean actualError(String line){
        if(metadata(line))return false;
        String s=line.stripLeading();
        // Remove conventional timestamp/thread/logger prefixes, retaining the message.
        s=s.replaceFirst("^(?:\\[[^\\]\\r\\n]*\\]\\s*)+", "");
        String lower=s.toLowerCase(Locale.ROOT);
        return s.startsWith("Exception in thread ")||s.startsWith("Caused by:")||THROWABLE.matcher(s).find()||lower.startsWith("the game failed to start because the currently active lwjgl version is not compatible")||lower.startsWith("error:")||lower.startsWith("fatal error:")||lower.startsWith("error occurred during initialization of vm")||lower.startsWith("unrecognized vm option")||lower.startsWith("could not create the java virtual machine")||lower.startsWith("could not find or load main class")||lower.startsWith("incompatible mods found!")||lower.startsWith("mod resolution encountered an incompatible mod set")||lower.startsWith("a fatal error has been detected by the java runtime")||lower.startsWith("error loading class:")||lower.startsWith("failed to load class ");
    }
    public static String excerpt(String text){return excerpt(text,null);}
    public static String nativeAbortMessage(String text){for(String line:text.split("\n")){String value=line.stripLeading().toLowerCase(Locale.ROOT);if(value.startsWith("pointer tag for ")||value.startsWith("abort message:")||value.startsWith("fortify:")||value.startsWith("scudo error:")||value.startsWith("jni detected error"))return line;}return "";}
    public static String excerpt(String text,Integer exitCode){
        text=text.replace("<log4j:Message><![CDATA[","").replace("]]></log4j:Message>","");String[] lines=text.split("\n");int first=-1;
        for(int i=0;i<lines.length;i++)if(actualError(lines[i])){first=i;break;}
        if(first<0)return exitCode==null?"No Java exception was captured.":"No Java exception was captured before JVM exit "+exitCode+".";
        StringBuilder out=new StringBuilder("First error / exception excerpt:\n");
        for(int i=first;i<Math.min(lines.length,first+45)&&out.length()<12000;i++)if(!metadata(lines[i]))out.append(lines[i]).append('\n');
        return out.toString();
    }
    private static String read(File file,int max)throws IOException {
        try(InputStream in=new FileInputStream(file);ByteArrayOutputStream out=new ByteArrayOutputStream()) {byte[] bytes=new byte[8192];int n;while(out.size()<max&&(n=in.read(bytes,0,Math.min(bytes.length,max-out.size())))>0)out.write(bytes,0,n);return new String(out.toByteArray(),StandardCharsets.UTF_8);}
    }
    public static String report(JSONObject instance,File run,File game)throws Exception {
        StringBuilder out=new StringBuilder("Minecraft "+instance.optString("minecraftVersion")+" · "+instance.optString("loader")+" "+instance.optString("loaderVersion")+"\n");
        for(String name:new String[]{"last-run.json","native-exit.json","installed.json"}) {File file=new File(run,name);if(file.isFile()){JSONObject data=new JSONObject(read(file,16*1024*1024));if(!name.equals("installed.json"))out.append(data).append('\n');else out.append("Java home: ").append(data.optString("javaHome")).append("\nMain class: ").append(data.optString("mainClass")).append("\nProfile: ").append(data.optJSONObject("profile")).append('\n');}}
        JSONObject exit=RuntimeExitEvidence.read(run);Integer code=exit==null?null:exit.getInt("javaExitCode");
        List<File> files=new ArrayList<>(Arrays.asList(new File(run,"runtime.log"),new File(game,"logs/latest.log")));
        File[] crashes=new File(game,"crash-reports").listFiles(f->f.isFile()&&f.getName().endsWith(".txt"));if(crashes!=null&&crashes.length>0){Arrays.sort(crashes,Comparator.comparingLong(File::lastModified).reversed());files.add(crashes[0]);}
        for(File file:files){out.append("\n=== ").append(file.getName()).append(" ===\n");if(file.isFile()){String text=read(file,4*1024*1024);out.append(excerpt(text,code));out.append("\nCaptured output tail (context, not an exception):\n").append(text.substring(Math.max(0,text.length()-6000)));}else out.append("Not created / not available.\n");}
        out.append("\nRepair action: use the first concrete error above to identify the exact component. Preserve completed downloads; no mod is implicated by an exit code alone.\n");return RuntimeLog.safe(out.toString());
    }
    public static String androidExitHistory(android.content.Context context){
        if(android.os.Build.VERSION.SDK_INT<30)return "Android process-exit history requires API 30+.\n";
        StringBuilder out=new StringBuilder("\n=== Android process-exit evidence (separate from Java exit) ===\n");
        try{android.app.ActivityManager manager=(android.app.ActivityManager)context.getSystemService(android.content.Context.ACTIVITY_SERVICE);
            for(android.app.ApplicationExitInfo exit:manager.getHistoricalProcessExitReasons(context.getPackageName(),0,8)){
                String process=exit.getProcessName();if(!process.equals(context.getPackageName())&&!process.equals(context.getPackageName()+":minecraft"))continue;
                String kind=exit.getReason()==android.app.ApplicationExitInfo.REASON_SIGNALED?"ANDROID_SIGNAL_OR_FORCED_KILL":exit.getReason()==android.app.ApplicationExitInfo.REASON_CRASH?"ANDROID_ACTIVITY_OR_JAVA_CRASH":exit.getReason()==android.app.ApplicationExitInfo.REASON_ANR?"ANDROID_ANR_OR_DESTROY_TIMEOUT":"ANDROID_PROCESS_EXIT";
                out.append(process).append(" pid=").append(exit.getPid()).append(" time=").append(exit.getTimestamp()).append(" kind=").append(kind).append(" reason=").append(exit.getReason()).append(" status=").append(exit.getStatus()).append(" description=").append(exit.getDescription()).append('\n');}
        }catch(Exception error){out.append("Exit history unavailable: ").append(error.getClass().getSimpleName()).append('\n');}return RuntimeLog.safe(out.toString());
    }
}
