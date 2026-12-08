package net.spudzware.launcher.mobile.hosting;

import okhttp3.*;
import okio.ByteString;
import org.json.JSONObject;
import java.util.*;
import java.util.concurrent.*;

/** Matches the desktop authenticated v1 welcome/control/heartbeat/binary protocol. */
public final class TunnelAgent implements AutoCloseable {
    public interface Owner {JSONObject credential() throws Exception;JSONObject telemetry() throws Exception;String serverStatus();boolean serverRunning();void status(String status,String message);String command(String action,JSONObject settings) throws Exception;}
    private final String id,hostname;private final int port,capacity;private final Owner owner;
    private final OkHttpClient client=new OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).writeTimeout(10,TimeUnit.SECONDS).readTimeout(0,TimeUnit.SECONDS).pingInterval(15,TimeUnit.SECONDS).followRedirects(false).build();
    private final ScheduledExecutorService work=Executors.newScheduledThreadPool(2);private final ExecutorService commands=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,new ArrayBlockingQueue<>(16));
    private volatile WebSocket socket;private volatile TunnelMultiplexer players;private volatile boolean closed,welcomed;private int attempt;private ScheduledFuture<?> welcomeTimeout,heartbeat;
    private final LinkedHashSet<String> remembered=new LinkedHashSet<>();private long generation;
    public TunnelAgent(String id,String hostname,int port,int capacity,Owner owner){this.id=id;this.hostname=hostname;this.port=port;this.capacity=capacity;this.owner=owner;}
    public void start(){work.execute(this::connect);}
    private void connect(){if(closed)return;long current;synchronized(this){current=++generation;}owner.status(attempt==0?"connecting":"reconnecting","");
        try{JSONObject credential=owner.credential();JSONObject server=credential.getJSONObject("server");if(!id.equals(server.getString("id"))||!hostname.equals(server.getString("hostname")))throw new Exception();String token=credential.getString("token");HostHttp.credential(token);String base=HostProtocol.tunnel(credential.getString("websocketUrl"),credential.getInt("protocolVersion"));
            HttpUrl url=HttpUrl.get(base.replaceFirst("^wss://","https://")).newBuilder().query(null).addQueryParameter("token",token).build();
            if(closed)return;socket=client.newWebSocket(new Request.Builder().url(url).header("User-Agent",HostHttp.USER_AGENT).build(),new WebSocketListener(){
                @Override public void onOpen(WebSocket opened,Response response){synchronized(TunnelAgent.this){if(closed||current!=generation){opened.cancel();return;}socket=opened;welcomed=false;players=new TunnelMultiplexer(port,capacity,new TunnelMultiplexer.Wire(){public boolean binary(byte[] value){return !closed&&opened.send(ByteString.of(value));}public boolean control(JSONObject value){return !closed&&opened.send(value.toString());}public long queued(){return opened.queueSize();}});welcomeTimeout=work.schedule(()->failed(current,"Tunnel authentication timed out.",false),20,TimeUnit.SECONDS);}}
                @Override public void onMessage(WebSocket opened,String text){if(closed||current!=generation)return;try{if(text.length()>65536)throw new Exception();JSONObject value=new JSONObject(text);String kind=value.getString("type");
                    if(kind.equals("welcome")){if(welcomed)throw new Exception();HostProtocol.control(value,id,hostname);if(value.getInt("protocolVersion")!=1)throw new Exception();applySettings(value);welcomed=true;attempt=0;if(welcomeTimeout!=null)welcomeTimeout.cancel(false);owner.status("connected","");heartbeat=work.scheduleAtFixedRate(()->{try{if(!closed&&welcomed){opened.send(new JSONObject().put("type","heartbeat").put("telemetry",owner.telemetry()).toString());opened.send(new JSONObject().put("type","server_state").put("status",owner.serverStatus()).put("telemetry",owner.telemetry()).toString());}}catch(Exception ignored){}},0,15,TimeUnit.SECONDS);}
                    else if(kind.equals("tcp_open")){if(!welcomed)throw new Exception();String key=HostProtocol.connection(value.getString("connectionId"));try{if(!owner.serverRunning())throw new Exception();players.open(key);}catch(Exception e){opened.send(new JSONObject().put("type","tcp_close").put("connectionId",key).toString());}}
                    else if(kind.equals("tcp_close")){if(!welcomed)throw new Exception();players.close(HostProtocol.connection(value.getString("connectionId")));}
                    else if(kind.equals("settings_update")){if(!welcomed)throw new Exception();HostProtocol.control(value,id,hostname);applySettings(value);}
                    else if(kind.equals("command")){if(!welcomed)throw new Exception();HostProtocol.control(value,id,hostname);String commandId=HostProtocol.connection(value.getString("commandId"));synchronized(remembered){if(remembered.contains(commandId))return;remembered.add(commandId);while(remembered.size()>128)remembered.remove(remembered.iterator().next());}commands.execute(()->execute(opened,value,commandId));}
                    else if(!kind.equals("notice"))throw new Exception();
                }catch(Exception e){failed(current,"Invalid or unauthorized tunnel control.",false);}}
                @Override public void onMessage(WebSocket opened,ByteString bytes){if(closed||current!=generation)return;try{if(!welcomed||bytes.size()>HostProtocol.MAX_FRAME)throw new Exception();players.data(bytes.toByteArray());}catch(Exception e){try{HostProtocol.Frame frame=HostProtocol.decode(bytes.toByteArray());players.close(frame.id);opened.send(new JSONObject().put("type","tcp_close").put("connectionId",frame.id).toString());}catch(Exception bad){failed(current,"Malformed tunnel traffic rejected.",false);}}}
                @Override public void onClosing(WebSocket opened,int code,String reason){opened.close(code,null);failed(current,code==4000?"A newer launcher replaced this tunnel.":code==4001?"ServerPC removed this public route.":"Tunnel disconnected.",code==4000||code==4001);}
                @Override public void onFailure(WebSocket opened,Throwable error,Response response){failed(current,"Tunnel disconnected; reconnecting.",response!=null&&(response.code()==401||response.code()==403||response.code()==404));}
            });
        }catch(Exception e){failed(current,"Tunnel could not connect. Check your SPUDZWARE account/network.",e instanceof HostHttp.ServiceError&&java.util.Arrays.asList(401,403,404).contains(((HostHttp.ServiceError)e).status));}}
    private void applySettings(JSONObject control) throws Exception {JSONObject settings=control.optJSONObject("settings");if(settings!=null&&settings.length()>0){HostRepository.validateSettings(settings);owner.command("settings",settings);}}
    private void execute(WebSocket opened,JSONObject value,String commandId){String action=value.optString("action");boolean ok=false;String message;
        try{JSONObject settings=value.optJSONObject("settings");if(settings!=null&&settings.length()>0)HostRepository.validateSettings(settings);message=owner.command(action,settings);ok=true;}catch(Exception e){message="Hosting command failed safely; inspect the server console.";}
        try{opened.send(new JSONObject().put("type","command_result").put("commandId",commandId).put("action",action).put("ok",ok).put("message",message).toString());}catch(Exception ignored){}}
    private synchronized void failed(long expected,String message,boolean terminal){if(closed||expected!=generation)return;++generation;welcomed=false;if(welcomeTimeout!=null)welcomeTimeout.cancel(false);if(heartbeat!=null)heartbeat.cancel(false);if(players!=null){players.close();players=null;}if(socket!=null){socket.cancel();socket=null;}owner.status(terminal?"unauthorized":"reconnecting",message);if(!terminal)work.schedule(this::connect,HostProtocol.reconnectDelay(attempt++)+ThreadLocalRandom.current().nextInt(500),TimeUnit.MILLISECONDS);}
    @Override public synchronized void close(){closed=true;++generation;welcomed=false;if(welcomeTimeout!=null)welcomeTimeout.cancel(false);if(heartbeat!=null)heartbeat.cancel(false);if(players!=null)players.close();if(socket!=null){socket.close(1000,null);socket.cancel();}work.shutdownNow();commands.shutdownNow();client.dispatcher().executorService().shutdown();client.connectionPool().evictAll();}
}
