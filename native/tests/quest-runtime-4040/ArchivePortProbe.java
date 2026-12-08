import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.TimeUnit;
import org.json.*;
import net.spudzware.nativecore.runtime.*;
/** Host probe of the actual archive transformation. No Minecraft/GPU is executed. */
public class ArchivePortProbe {
    public static void main(String[] args)throws Exception {
        Class<?> port=Class.forName("net.spudzware.nativecore.runtime.vr."+args[0]);File input=new File(args[2]),output=new File(args[3]);long deadline=System.nanoTime()+TimeUnit.MINUTES.toNanos(2);
        if(args[1].equals("real")){
            JSONObject component=RuntimeFiles.object(new File(args[4])).getJSONArray("components").getJSONObject(0);
            File artifact=(File)port.getMethod("install",File.class,File.class,JSONObject.class,JSONObject.class,long.class).invoke(null,input,output,component.getJSONObject("artifact"),component.getJSONObject("adapterContract"),deadline);
            System.out.println("ARTIFACT "+artifact+" SHA256 "+RuntimeFiles.sha256(artifact,deadline));return;
        }
        if(args[1].equals("cancel"))Thread.currentThread().interrupt();
        try {
            if(args[0].endsWith("4039")){
                Method method=port.getDeclaredMethod("rewrite",File.class,long.class,JSONArray.class,boolean.class);method.setAccessible(true);byte[] data=(byte[])method.invoke(null,input,deadline,new JSONArray(),false);try(OutputStream out=new FileOutputStream(output)){out.write(data);}
            }else{
                Method method=port.getDeclaredMethod("rewrite",File.class,File.class,long.class,JSONArray.class,boolean.class);method.setAccessible(true);method.invoke(null,input,output,deadline,new JSONArray(),false);
            }
        }catch(InvocationTargetException failure){if(args[1].equals("cancel")&&failure.getCause() instanceof InterruptedIOException){System.out.println("CANCELLATION_PASS");return;}throw failure;}
        System.out.println("STREAM_PASS "+output.length()+" SHA256 "+RuntimeFiles.sha256(output,deadline));
    }
}
