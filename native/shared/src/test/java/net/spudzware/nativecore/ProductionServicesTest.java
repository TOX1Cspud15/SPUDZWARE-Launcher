package net.spudzware.nativecore;

import org.junit.Test;
import static org.junit.Assert.*;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.*;

public final class ProductionServicesTest {
    @Test public void publicConfigIsExactAndConsumerOnly(){
        ProductionConfig.validate();
        assertEquals("https://api.spudzware.net",ProductionConfig.API_ORIGIN);
        assertEquals("bc47c2df-bfa1-4ae4-8968-51e5a424ac21",ProductionConfig.MICROSOFT_CLIENT_ID);
        assertEquals("consumers",ProductionConfig.MICROSOFT_AUTHORITY);
        assertEquals("/api/launcher/local-host/servers",ProductionConfig.SERVERS_PATH);
    }
    @Test public void invalidProductionEndpointsAndTenantAreRejected(){
        for(String origin:new String[]{"http://localhost","http://127.0.0.1","http://10.0.2.2","https://old.example"})assertThrows(IllegalArgumentException.class,()->ProductionConfig.validate(origin,ProductionConfig.MICROSOFT_CLIENT_ID,"consumers"));
        assertThrows(IllegalArgumentException.class,()->ProductionConfig.validate(ProductionConfig.API_ORIGIN,"","consumers"));
        assertThrows(IllegalArgumentException.class,()->ProductionConfig.validate(ProductionConfig.API_ORIGIN,ProductionConfig.MICROSOFT_CLIENT_ID,"16fcfbc6-c00d-4543-b591-889965427c49"));
    }
    @Test public void onlyValidRealRouteResponseCanBeConnected(){
        assertEquals(ServiceConnection.State.CONNECTED,ServiceConnection.classify(new ServiceConnection.Result(200,true,false)));
        for(int code:new int[]{200,302,403,404,500,503})assertEquals(ServiceConnection.State.UNAVAILABLE,ServiceConnection.classify(new ServiceConnection.Result(code,false,false)));
        assertEquals(ServiceConnection.State.SIGN_IN_REQUIRED,ServiceConnection.classify(new ServiceConnection.Result(401,false,true)));
        assertEquals(ServiceConnection.State.SIGN_IN_REQUIRED,ServiceConnection.classify(new ServiceConnection.Result(403,false,true)));
    }
    @Test public void retryBackoffIsBounded(){long[] expected={5000,10000,20000,40000,80000,120000,120000};for(int i=0;i<expected.length;i++)assertEquals(expected[i],ServiceConnection.backoff(i+1));assertEquals(120000,ServiceConnection.backoff(Integer.MAX_VALUE));}
    @Test public void actualServerPCAuthPhraseIsNotFalseConnected(){assertEquals(ServiceConnection.State.SIGN_IN_REQUIRED,ServiceConnection.classify(ServiceConnection.response(401,"application/json; charset=utf-8","{\"error\":\"Please log in first.\"}")));assertEquals(ServiceConnection.State.UNAVAILABLE,ServiceConnection.classify(ServiceConnection.response(403,"text/html","<html>Blocked</html>")));assertEquals(ServiceConnection.State.CONNECTED,ServiceConnection.classify(ServiceConnection.response(200,"application/json","{\"servers\":[]}")));}
    @Test public void offlineCanReconnectWithoutRestart()throws Exception{
        AtomicInteger calls=new AtomicInteger();CountDownLatch offline=new CountDownLatch(1),online=new CountDownLatch(1);
        ServiceConnection.Transport transport=new ServiceConnection.Transport(){public ServiceConnection.Result probe(String token)throws Exception{assertEquals("SPUDZWARE-SESSION-FIXTURE",token);if(calls.incrementAndGet()==1)throw new IOException("offline fixture");return new ServiceConnection.Result(200,true,false);}public void cancel(){}};
        try(ServiceConnection connection=new ServiceConnection(()->"SPUDZWARE-SESSION-FIXTURE",(s,c,d)->{if(s==ServiceConnection.State.OFFLINE)offline.countDown();if(s==ServiceConnection.State.CONNECTED)online.countDown();},transport)){
            connection.resume();assertTrue(offline.await(3,TimeUnit.SECONDS));assertEquals(ServiceConnection.State.OFFLINE,connection.state());connection.retry();assertTrue(online.await(3,TimeUnit.SECONDS));assertEquals(2,calls.get());assertEquals(60000,connection.retryMs());
        }
    }
    @Test public void pauseCancelsAndRejectsLateSuccess()throws Exception{
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicBoolean cancelled=new AtomicBoolean();List<ServiceConnection.State> states=new CopyOnWriteArrayList<>();
        ServiceConnection.Transport transport=new ServiceConnection.Transport(){public ServiceConnection.Result probe(String token)throws Exception{entered.countDown();try{release.await(2,TimeUnit.SECONDS);}catch(InterruptedException ignored){}return new ServiceConnection.Result(200,true,false);}public void cancel(){cancelled.set(true);release.countDown();}};
        try(ServiceConnection connection=new ServiceConnection(()->null,(s,c,d)->states.add(s),transport)){
            connection.resume();assertTrue(entered.await(3,TimeUnit.SECONDS));connection.pause();assertTrue(cancelled.get());assertEquals(ServiceConnection.State.PAUSED,connection.state());assertFalse(states.contains(ServiceConnection.State.CONNECTED));
        }
    }
}
