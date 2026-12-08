package net.spudzware.launcher.mobile.hosting;

import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Bounded opaque TCP transport. Each player socket has independent failure/cleanup. */
public final class TunnelMultiplexer implements AutoCloseable {
    public interface Wire {boolean binary(byte[] frame);boolean control(JSONObject value);long queued();}
    private final Wire wire;private final int port,capacity;private final Map<String,Peer> peers=new ConcurrentHashMap<>();
    private final ExecutorService workers=Executors.newCachedThreadPool();private final ScheduledExecutorService deadlines=Executors.newSingleThreadScheduledExecutor();
    private final AtomicLong incoming=new AtomicLong();private volatile boolean closed;
    public TunnelMultiplexer(int port,int capacity,Wire wire){if(port<1024||port>65535)throw new IllegalArgumentException("Invalid owned loopback port");this.port=port;this.capacity=Math.min(128,Math.max(1,capacity));this.wire=wire;}
    public synchronized void open(String id) throws Exception {
        HostProtocol.connection(id);if(closed||peers.containsKey(id)||peers.size()>=capacity)throw new IOException("Tunnel player capacity reached.");
        Socket socket=new Socket();try{socket.connect(new InetSocketAddress("127.0.0.1",port),3000);socket.setTcpNoDelay(true);socket.setSoTimeout(1000);socket.setReceiveBufferSize(65536);socket.setSendBufferSize(65536);Peer peer=new Peer(id,socket);peers.put(id,peer);workers.execute(peer::read);workers.execute(peer::write);}catch(Exception e){socket.close();throw e;}
    }
    public void data(byte[] frame) throws Exception {HostProtocol.Frame value=HostProtocol.decode(frame);Peer peer=peers.get(value.id);if(peer==null)throw new IOException("Unknown tunnel player.");if(value.bytes.length>0)peer.receive(value.bytes);}
    public void close(String id){Peer peer=peers.get(id);if(peer!=null)peer.close();}
    public int connections(){return peers.size();}
    private final class Peer {
        final String id;final Socket socket;final BlockingQueue<byte[]> received=new ArrayBlockingQueue<>(8);volatile boolean ended;
        Peer(String id,Socket socket){this.id=id;this.socket=socket;}
        synchronized void receive(byte[] bytes) throws IOException {if(ended||closed)throw new IOException("Tunnel player closed.");long queued=incoming.addAndGet(bytes.length);if(queued>8*1024*1024||!received.offer(bytes)){incoming.addAndGet(-bytes.length);close();throw new IOException("Player traffic exceeded bounded backpressure.");}}
        void read(){try{byte[] buffer=new byte[16384];InputStream in=socket.getInputStream();while(!closed&&!ended){int n;try{n=in.read(buffer);}catch(SocketTimeoutException retry){continue;}if(n<0)break;byte[] frame=HostProtocol.encode(id,buffer,n);long limit=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);while(wire.queued()+frame.length>4*1024*1024){if(closed||ended||System.nanoTime()>limit)throw new IOException("Tunnel writer backpressure timeout.");Thread.sleep(10);}if(!wire.binary(frame))break;}}catch(Exception ignored){}finally{close();}}
        void write(){try{OutputStream out=socket.getOutputStream();while(!closed&&!ended){byte[] bytes=received.poll(1,TimeUnit.SECONDS);if(bytes==null)continue;ScheduledFuture<?> timeout=deadlines.schedule(this::close,10,TimeUnit.SECONDS);try{out.write(bytes);out.flush();}finally{timeout.cancel(false);incoming.addAndGet(-bytes.length);}}}catch(Exception ignored){}finally{close();}}
        synchronized void close(){if(ended)return;ended=true;peers.remove(id,this);try{socket.close();}catch(IOException ignored){}byte[] pending;while((pending=received.poll())!=null)incoming.addAndGet(-pending.length);try{wire.control(new JSONObject().put("type","tcp_close").put("connectionId",id));}catch(Exception ignored){}}
    }
    @Override public synchronized void close(){closed=true;for(Peer peer:new ArrayList<>(peers.values()))peer.close();workers.shutdownNow();deadlines.shutdownNow();}
}
