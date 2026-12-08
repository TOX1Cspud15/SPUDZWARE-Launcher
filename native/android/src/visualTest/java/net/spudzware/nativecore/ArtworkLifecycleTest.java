package net.spudzware.nativecore;

import android.app.Activity;
import android.os.NetworkOnMainThreadException;
import android.os.Looper;
import android.widget.LinearLayout;
import okhttp3.*;
import okhttp3.mockwebserver.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import java.lang.reflect.Field;
import java.net.*;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import javax.net.SocketFactory;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=34)
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.LEGACY)
public final class ArtworkLifecycleTest {
    private static final class GuardedSockets extends SocketFactory {
        final Thread ui=Thread.currentThread();final CountDownLatch closed=new CountDownLatch(1);
        final AtomicReference<Thread> closeThread=new AtomicReference<>();
        public Socket createSocket(){return new Socket(){@Override public synchronized void close()throws IOException{
            if(Thread.currentThread()==ui)throw new NetworkOnMainThreadException();
            try{super.close();}finally{closeThread.set(Thread.currentThread());closed.countDown();}
        }};}
        public Socket createSocket(String h,int p)throws IOException{return connect(new InetSocketAddress(h,p),null);}
        public Socket createSocket(InetAddress h,int p)throws IOException{return connect(new InetSocketAddress(h,p),null);}
        public Socket createSocket(String h,int p,InetAddress local,int lp)throws IOException{return connect(new InetSocketAddress(h,p),new InetSocketAddress(local,lp));}
        public Socket createSocket(InetAddress h,int p,InetAddress local,int lp)throws IOException{return connect(new InetSocketAddress(h,p),new InetSocketAddress(local,lp));}
        private Socket connect(SocketAddress remote,SocketAddress local)throws IOException{Socket socket=createSocket();if(local!=null)socket.bind(local);socket.connect(remote);return socket;}
    }
    private static Object field(Object owner,String name)throws Exception{Field f=owner.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(owner);}
    private static <T>T await(Future<T> task)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
        while(!task.isDone()&&System.nanoTime()<deadline){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(10);}
        return task.get(1,TimeUnit.SECONDS);
    }
    @Test public void removingVerifiedAccountAvatarClosesIdleSocketAwayFromUiThread()throws Exception{
        ExecutorService io=Executors.newSingleThreadExecutor();GuardedSockets sockets=new GuardedSockets();
        try(MockWebServer server=new MockWebServer();ActivityController<Activity> activity=Robolectric.buildActivity(Activity.class).setup().visible()){
            server.start();server.enqueue(new MockResponse().setBody("local artwork connection fixture"));
            MicrosoftAuth.Snapshot state=new MicrosoftAuth.Snapshot("connected","Verified",null,0,"FixturePlayer","12345678123412341234123456789abc","complete","",true,true,true,System.currentTimeMillis()+60000);
            LinearLayout root=new LinearLayout(activity.get());activity.get().setContentView(root);
            ContentArtwork.Avatar avatar=new ContentArtwork.Avatar(activity.get(),state);root.addView(avatar);
            assertTrue(avatar.isAttachedToWindow());ContentArtwork loader=(ContentArtwork)field(avatar,"loader");
            OkHttpClient client=new OkHttpClient.Builder().socketFactory(sockets).build();Field http=ContentArtwork.class.getDeclaredField("http");http.setAccessible(true);http.set(loader,client);
            try{
                await(io.submit(()->{try(Response response=client.newCall(new Request.Builder().url(server.url("/artwork")).build()).execute()){assertEquals(200,response.code());assertNotNull(response.body());response.body().string();}return null;}));
                assertEquals(1,client.connectionPool().idleConnectionCount());
                root.removeAllViews(); // Exact avatar-detach path recorded on the physical phone.
                assertTrue((Boolean)field(loader,"closed"));assertTrue(sockets.closed.await(3,TimeUnit.SECONDS));assertNotSame(sockets.ui,sockets.closeThread.get());
                assertEquals(0,client.connectionPool().connectionCount());loader.close();
            }finally{await(io.submit(()->{client.dispatcher().cancelAll();client.connectionPool().evictAll();loader.close();}));}
        }finally{io.shutdownNow();}
    }
}
