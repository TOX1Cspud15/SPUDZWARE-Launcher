package net.spudzware.nativecore;

import okhttp3.*;
import org.json.JSONObject;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Foreground-only, read-only checks of an existing ServerPC route, with bounded requests/backoff. */
public final class ServiceConnection implements AutoCloseable {
    public enum State { CONNECTING,CONNECTED,SIGN_IN_REQUIRED,OFFLINE,UNAVAILABLE,PAUSED }
    public static final class Result {
        public final int code;public final boolean valid,authenticationResponse;
        public Result(int code,boolean valid,boolean authenticationResponse){this.code=code;this.valid=valid;this.authenticationResponse=authenticationResponse;}
    }
    public interface Transport extends AutoCloseable {Result probe(String token)throws Exception;void cancel();default void close(){cancel();}}
    public interface Listener {void changed(State state,int httpStatus,long retryMs);}
    private final Transport transport;private final Supplier<String> token;private final Listener listener;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private ScheduledFuture<?> pending;private boolean resumed,closed;private int failures,epoch;
    private volatile State state=State.CONNECTING;private volatile int status;private volatile long retry;
    public ServiceConnection(Supplier<String> token,Listener listener){this(token,listener,new HttpTransport());}
    public ServiceConnection(Supplier<String> token,Listener listener,Transport transport){this.token=token;this.listener=listener;this.transport=transport;}
    public static State classify(Result result){
        if(result.code>=200&&result.code<300&&result.valid)return State.CONNECTED;
        if((result.code==401||result.code==403)&&result.authenticationResponse)return State.SIGN_IN_REQUIRED;
        return State.UNAVAILABLE;
    }
    public static long backoff(int failures){return Math.min(120000L,5000L*(1L<<Math.min(5,Math.max(0,failures-1))));}
    public static Result response(int code,String contentType,String payload){
        boolean valid=false,auth=false;
        if(contentType.toLowerCase(java.util.Locale.ROOT).contains("json"))try{
            JSONObject body=new JSONObject(payload);valid=body.optJSONArray("servers")!=null;
            String reason=body.optString("error",body.optString("message","")).toLowerCase(java.util.Locale.ROOT);
            auth=(code==401||code==403)&&reason.matches(".*(unauthori[sz]ed|unauthenticated|authentication|sign.?in|log.?in|token|session|forbidden).*" );
        }catch(Exception ignored){}
        return new Result(code,valid,auth);
    }
    public State state(){return state;}public int httpStatus(){return status;}public long retryMs(){return retry;}
    public String label(){switch(state){case CONNECTED:return "Connected ✓";case CONNECTING:return "Connecting…";case SIGN_IN_REQUIRED:return "Sign in to verify services";case OFFLINE:return "Offline · retrying";case UNAVAILABLE:return "Service unavailable · retrying";default:return "Paused in background";}}
    private void emit(State value,int code,long delay){state=value;status=code;retry=delay;listener.changed(value,code,delay);}
    public synchronized void resume(){if(closed||resumed)return;resumed=true;epoch++;queue(0,epoch);}
    public synchronized void retry(){if(closed||!resumed)return;epoch++;if(pending!=null)pending.cancel(true);transport.cancel();queue(0,epoch);}
    private synchronized void queue(long delay,int ticket){if(!closed&&resumed&&ticket==epoch)pending=worker.schedule(()->check(ticket),delay,TimeUnit.MILLISECONDS);}
    private void check(int ticket){
        synchronized(this){if(closed||!resumed||ticket!=epoch)return;if(failures==0)emit(State.CONNECTING,0,0);}
        State next;int code=0;
        try{String session=null;try{session=token.get();}catch(Exception ignored){}Result result=transport.probe(session);code=result.code;next=classify(result);}
        catch(Exception failure){next=State.OFFLINE;}
        synchronized(this){if(closed||!resumed||ticket!=epoch)return;failures=next==State.CONNECTED?0:failures+1;long delay=next==State.CONNECTED?60000:backoff(failures);emit(next,code,delay);queue(delay,ticket);}
    }
    public synchronized void pause(){resumed=false;epoch++;if(pending!=null)pending.cancel(true);transport.cancel();state=State.PAUSED;}
    @Override public void close(){
        synchronized(this){if(closed)return;closed=true;resumed=false;epoch++;state=State.PAUSED;if(pending!=null)pending.cancel(true);}
        worker.shutdownNow();
        AsyncCleanup.execute("service transport",transport::close);
    }
    public static final class HttpTransport implements Transport {
        private final OkHttpClient http=new OkHttpClient.Builder().connectTimeout(5,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(12,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).build();
        private volatile Call active;private boolean closed;
        public Result probe(String token)throws Exception{
            ProductionConfig.validate();Request.Builder request=new Request.Builder().url(ProductionConfig.API_ORIGIN+ProductionConfig.SERVERS_PATH).header("User-Agent","SPUDZWARE-Launcher/4007 (https://spudzware.net)").header("Accept","application/json");
            if(token!=null&&!token.isEmpty()){if(token.length()>16384||token.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid service session.");request.header("Authorization","Bearer "+token);}
            Call call=http.newCall(request.build());synchronized(this){if(closed)throw new IOException("Service transport closed.");active=call;}
            try(Response response=call.execute()){
                if(response.body()!=null&&response.body().contentLength()<=2*1024*1024)return ServiceConnection.response(response.code(),response.header("Content-Type",""),response.peekBody(2*1024*1024).string());
                return new Result(response.code(),false,false);
            }finally{synchronized(this){if(active==call)active=null;}}
        }
        public void cancel(){Call call=active;if(call!=null)AsyncCleanup.execute("service call",call::cancel);}
        @Override public void close(){
            final Call call;synchronized(this){if(closed)return;closed=true;call=active;}
            AsyncCleanup.execute("HTTPS pool",()->{try{if(call!=null)call.cancel();http.dispatcher().cancelAll();}finally{try{http.connectionPool().evictAll();}finally{http.dispatcher().executorService().shutdown();}}});
        }
    }
}
