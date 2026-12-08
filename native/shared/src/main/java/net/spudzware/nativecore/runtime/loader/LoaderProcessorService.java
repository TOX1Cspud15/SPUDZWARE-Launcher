package net.spudzware.nativecore.runtime.loader;

import android.app.Service;
import android.content.*;
import android.os.*;
import android.system.Os;
import com.oracle.dalvik.VMLauncher;
import net.kdt.pojavlaunch.Logger;
import net.kdt.pojavlaunch.utils.JREUtils;
import net.spudzware.nativecore.runtime.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** A separate ART/JVM process for programmatic installers, never a desktop installer UI. */
public final class LoaderProcessorService extends Service {
    private volatile String activeJob;
    public void onNativeExit(int code,boolean signal){String job=activeJob;if(job!=null&&!new File(job+".result").isFile())try{Properties p=new Properties();p.setProperty("success","false");p.setProperty("message","Installer JVM exited before verified result ("+code+", signal="+signal+")");try(OutputStream out=new FileOutputStream(job+".worker-failure")){p.store(out,"Loader worker terminated");}}catch(Exception ignored){}stopSelf();android.os.Process.killProcess(android.os.Process.myPid());}
    @Override public IBinder onBind(Intent intent){return null;}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        final String job=intent.getStringExtra("job"),home=intent.getStringExtra("javaHome");activeJob=job;
        new Thread(()->{try{execute(new File(job),new File(home));}catch(Throwable e){try{Properties p=new Properties();p.setProperty("message",RuntimeLog.safe(e.toString()));p.setProperty("success","false");try(OutputStream out=new FileOutputStream(job+".worker-failure")){p.store(out,"Bounded isolated loader worker failure");}}catch(Exception ignored){}}finally{stopSelf();android.os.Process.killProcess(android.os.Process.myPid());}},"Spudzware-loader-JVM").start();
        return START_NOT_STICKY;
    }
    private File owned(File file)throws Exception{
        File f=file.getCanonicalFile();if(!f.getPath().startsWith(getFilesDir().getCanonicalPath()+File.separator))throw new IOException("Installer path outside app storage");return f;
    }
    private static void load(File file)throws IOException{if(file==null||!file.isFile()||!JREUtils.dlopen(file.getAbsolutePath()))throw new IOException("Installer Java component unavailable");}
    private void execute(File input,File runtime)throws Exception{
        File job=owned(input),home=owned(runtime),dir=job.getParentFile(),tmp=new File(dir,"tmp");tmp.mkdirs();AndroidRuntimeEnvironment.prepare(this,dir);
        File bootstrap=new File(dir,"loader-processor-bootstrap.jar");
        try(InputStream in=getAssets().open("runtime/loader-processor-bootstrap.jar");OutputStream out=new FileOutputStream(bootstrap)){byte[] b=new byte[32768];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}
        String pin;try(InputStream in=getAssets().open("runtime/loader-processor-bootstrap.jar.sha256")){ByteArrayOutputStream b=new ByteArrayOutputStream();byte[] bytes=new byte[1024];int n;while((n=in.read(bytes))!=-1)b.write(bytes,0,n);pin=b.toString("UTF-8").trim();}
        long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.MINUTES.toNanos(15);
        if(!RuntimeFiles.sha256(bootstrap,deadline).equals(pin))throw new IOException("Packaged processor bootstrap integrity mismatch");
        File jvm=SpudzwareJavaRuntimeManager.find(home,"libjvm.so"),jli=SpudzwareJavaRuntimeManager.find(home,"libjli.so");if(jvm==null||jli==null)throw new IOException("Managed Java incomplete");
        String lib=getApplicationInfo().nativeLibraryDir,paths=jvm.getParent()+":"+jli.getParent()+":"+home+"/lib:"+home+"/lib/aarch64:"+home+"/lib/amd64:"+lib;
        for(String key:new String[]{"JAVA_HOME","JRE_HOME","POJAV_JAVA_HOME"})Os.setenv(key,home.toString(),true);
        Os.setenv("POJAV_NATIVEDIR",lib,true);Os.setenv("LD_LIBRARY_PATH",paths,true);Os.setenv("HOME",dir.toString(),true);Os.setenv("TMPDIR",tmp.toString(),true);
        System.loadLibrary("pojavexec");System.loadLibrary("exithook");JREUtils.setupExitMethod(this);JREUtils.setLdLibraryPath(paths);JREUtils.initializeHooks();
        Logger.setLogListener(value->{try(OutputStream out=new FileOutputStream(new File(dir,"loader-processors.log"),true)){out.write(RuntimeLog.safe(value).getBytes(StandardCharsets.UTF_8));}catch(Exception ignored){}});Logger.begin("");
        load(jli);load(jvm);for(String name:new String[]{"libverify.so","libjava.so","libnet.so","libnio.so","libzip.so","libjimage.so"}){File f=SpudzwareJavaRuntimeManager.find(home,name);if(f!=null)load(f);}
        if(JREUtils.chdir(dir.getAbsolutePath())!=0)throw new IOException("Installer stage directory unavailable");
        String[] args=LoaderProcessorJvmArguments.create(home,lib,dir,tmp,bootstrap,job);
        int code=VMLauncher.launchJVM(args);if(code!=0)throw new IOException("Installer JVM exited with code "+code);
    }
    @Override public void onDestroy(){super.onDestroy();android.os.Process.killProcess(android.os.Process.myPid());}
    public static void run(Context context,File job,File javaHome,LoaderMetadata metadata)throws Exception{
        Properties request=new Properties();try(InputStream in=new FileInputStream(job)){request.load(in);}
        File result=new File(job+".result"),failure=new File(job+".worker-failure"),progress=new File(job+".progress");result.delete();failure.delete();progress.delete();
        Intent intent=new Intent(context,LoaderProcessorService.class).putExtra("job",job.getAbsolutePath()).putExtra("javaHome",javaHome.getAbsolutePath());
        context.startService(intent);
        try{while(!result.isFile()){
            metadata.files.check(metadata.deadline);if(failure.isFile()){Properties p=new Properties();try(InputStream in=new FileInputStream(failure)){p.load(in);}throw new IOException(p.getProperty("message","Installer worker failed"));}
            if(progress.isFile())try(InputStream in=new FileInputStream(progress)){Properties p=new Properties();p.load(in);metadata.files.stage("Loader client processors",Long.parseLong(p.getProperty("step","0")),Long.parseLong(p.getProperty("total","0")));}catch(IOException ignored){}
            Thread.sleep(100);
        }
        Properties p=new Properties();try(InputStream in=new FileInputStream(result)){p.load(in);}
        if(!request.getProperty("nonce").equals(p.getProperty("nonce"))||!Boolean.parseBoolean(p.getProperty("success")))throw new IOException(p.getProperty("message","Client processor result missing or invalid"));
        }finally{context.stopService(intent);}
    }
}
