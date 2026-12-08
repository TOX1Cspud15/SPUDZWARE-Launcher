package net.spudzware.nativecore.runtime;
import org.json.*;
import java.io.*;
public final class GameRunState {
    private final File path;private final JSONObject value;private boolean terminal;
    public GameRunState(File dir)throws Exception {path=new File(dir,"last-run.json");value=new JSONObject().put("startedAt",System.currentTimeMillis()).put("pid",android.os.Process.myPid()).put("firstFrame",false).put("gameStartupVerified",false);stage("STARTING");}
    public synchronized void stage(String stage)throws Exception {value.put("stage",stage);RuntimeFiles.write(path,value);}
    public synchronized void frame()throws Exception {if(terminal)return;value.put("firstFrame",true).put("firstFrameAt",System.currentTimeMillis());stage("RENDERING_EXPERIMENTAL");}
    public synchronized void openxr(int flags,int frames)throws Exception{if(terminal)return;value.put("openxrFlags",flags).put("stereoFrames",frames).put("openxrSession",(flags&1)!=0).put("leftControllerTracked",(flags&4)!=0).put("rightControllerTracked",(flags&8)!=0);stage((flags&31)==31&&frames>=30?"OPENXR_STEREO_AND_INPUT":"OPENXR_INITIALIZING");}
    public synchronized void exited(int code,boolean signal)throws Exception {exited(code,signal,signal?"NATIVE_SIGNAL":"JAVA_EXIT");}
    public synchronized void exited(int code,boolean signal,String source)throws Exception {if(terminal)return;terminal=true;value.put("exitSource",source).put("exitKind",signal?"NATIVE_SIGNAL":"JAVA_EXIT").put(signal?"signalNumber":"javaExitCode",code).put("exitCode",code).put("signal",signal).put("finishedAt",System.currentTimeMillis());stage(code==0&&!signal?"STOPPED":"CRASHED");}
    public synchronized void failed(String kind,String message)throws Exception {if(terminal)return;terminal=true;value.put("exitKind",kind).put("error",RuntimeLog.safe(message)).put("finishedAt",System.currentTimeMillis());stage("CRASHED");}
    public synchronized void shutdown(String kind)throws Exception {value.put("shutdownKind",kind).put("shutdownAt",System.currentTimeMillis());if(terminal){RuntimeFiles.write(path,value);return;}terminal=true;value.put("exitKind",kind).put("finishedAt",System.currentTimeMillis());stage("STOPPED");}
    public synchronized void cleanup(String kind)throws Exception{value.put("cleanupKind",kind).put("cleanupAt",System.currentTimeMillis());RuntimeFiles.write(path,value);}
    public synchronized void launchSession(String id)throws Exception{value.put("launchSessionId",id);RuntimeFiles.write(path,value);}
    public synchronized void returnRequested(String reason)throws Exception{value.put("returnRequestedReason",reason).put("returnRequestedAt",System.currentTimeMillis());RuntimeFiles.write(path,value);}
    public synchronized void stop()throws Exception {if(!ArraysContains(value.optString("stage"),"CRASHED","STOPPED"))stage("STOP_REQUESTED");}
    private static boolean ArraysContains(String s,String a,String b){return s.equals(a)||s.equals(b);}
}
