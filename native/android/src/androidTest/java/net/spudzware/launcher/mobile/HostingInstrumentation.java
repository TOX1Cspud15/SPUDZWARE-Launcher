package net.spudzware.launcher.mobile;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.view.*;
import android.widget.TextView;
import net.spudzware.launcher.mobile.hosting.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.*;

/** Explicit physical-device probe. Downloads pinned Java; never accepts EULA or touches worlds/accounts. */
public final class HostingInstrumentation extends Instrumentation {
    @Override public void onCreate(Bundle arguments){super.onCreate(arguments);start();}
    @Override public void onStart(){Bundle result=new Bundle();File work=null;ServerProcess child=null;
        try{
            Activity app=startActivitySync(new Intent(getTargetContext(),LauncherActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));waitForIdleSync();
            runOnMainSync(()->{for(String label:new String[]{"Home","Instances","Mods","Host","Servers","Account"})if(find(app.getWindow().getDecorView(),label)==null)throw new AssertionError("Missing navigation "+label);View host=find(app.getWindow().getDecorView(),"Host");host.getParent();((View)host.getParent()).performClick();if(find(app.getWindow().getDecorView(),"Local Hosting")==null)throw new AssertionError("Host page missing");((LauncherActivity)app).onBackPressed();});
            work=new File(getTargetContext().getCacheDir(),"hosting-probe-"+UUID.randomUUID());if(!work.mkdirs())throw new IllegalStateException("Probe storage unavailable.");new File(work,"tmp").mkdirs();
            File runtime;RuntimeManager manager;try(HostHttp http=new HostHttp()){manager=new RuntimeManager(getTargetContext(),http,message->{Bundle update=new Bundle();update.putString("stream",message+"\n");sendStatus(0,update);});runtime=manager.ensure(17);}
            List<String> command=Arrays.asList(manager.runner().getAbsolutePath(),"--runtime",runtime.getAbsolutePath(),"--workdir",work.getAbsolutePath(),"-version");
            StringBuilder stdout=new StringBuilder();CountDownLatch version=new CountDownLatch(1);child=new ServerProcess(line->{synchronized(stdout){stdout.append(line).append('\n');}if(line.contains("version \"17"))version.countDown();});child.start(command,work,manager.environment(runtime));
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(45);while(child.isAlive()&&System.nanoTime()<deadline)Thread.sleep(50);
            if(child.isAlive())throw new AssertionError("Android Java version probe timed out.");if(child.exitCode()!=0||!version.await(3,TimeUnit.SECONDS))throw new AssertionError("Android Java failed; inspect safe probe output: "+stdout);
            result.putString("stream","Android startup, 6 navigation destinations, Host/Back, and actual Android OpenJDK 17 child process passed. Production tunnel/server acceptance is separate.\n"+stdout);finish(Activity.RESULT_OK,result);
        }catch(Throwable failure){result.putString("stream","FAILED: "+HostProtocol.safeLog(failure.getMessage()==null?failure.getClass().getSimpleName():failure.getMessage()));finish(Activity.RESULT_CANCELED,result);}
        finally{if(child!=null)child.close();if(work!=null)try{HostFiles.deleteTree(work);}catch(Exception ignored){}}
    }
    private View find(View root,String text){if(root instanceof TextView&&((TextView)root).getText().toString().equals(text))return root;if(root instanceof ViewGroup){ViewGroup g=(ViewGroup)root;for(int i=0;i<g.getChildCount();i++){View match=find(g.getChildAt(i),text);if(match!=null)return match;}}return null;}
}
