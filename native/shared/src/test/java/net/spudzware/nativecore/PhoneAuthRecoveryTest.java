package net.spudzware.nativecore;

import org.junit.Test;
import static org.junit.Assert.*;
import org.json.JSONObject;
import java.net.SocketTimeoutException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLHandshakeException;

public final class PhoneAuthRecoveryTest {
    @Test public void temporaryPollTimeoutRetainsCodeAndContinuesPolling() throws Exception {
        AtomicInteger polls=new AtomicInteger();CountDownLatch continued=new CountDownLatch(1);
        MicrosoftAuth.Transport transport=new MicrosoftAuth.Transport(){
            public MicrosoftAuth.Response request(String u,String m,String b,String type,String bearer)throws Exception{
                if(u.endsWith("devicecode"))return new MicrosoftAuth.Response(200,NativeAuthTest.grant("https://microsoft.com/devicelogin"));
                if(polls.incrementAndGet()==1)throw new SocketTimeoutException("PRIVATE-NETWORK-DATA");
                continued.countDown();return new MicrosoftAuth.Response(400,new JSONObject().put("error","authorization_pending"));
            }
            public void cancel(){}
        };
        try(MicrosoftAuth auth=MicrosoftAuth.forPhone(new NativeAuthTest.MemoryVault(),s->{},()->transport,System::currentTimeMillis)){
            auth.start(new MicrosoftConfig(NativeAuthTest.ID,"consumers","Fixture"));
            assertTrue("A temporary network timeout must not discard the active sign-in code",continued.await(5,TimeUnit.SECONDS));
            assertEquals("waiting",auth.snapshot().status);assertNotNull(auth.snapshot().userCode);
            assertFalse(auth.snapshot().ready());assertFalse(auth.snapshot().message.contains("PRIVATE"));
        }
    }

    private static final class Script implements MicrosoftAuth.Transport {
        final String mode;final AtomicInteger polls=new AtomicInteger();
        Script(String mode){this.mode=mode;}
        public MicrosoftAuth.Response request(String u,String m,String b,String type,String bearer)throws Exception {
            if(u.endsWith("devicecode"))return new MicrosoftAuth.Response(200,NativeAuthTest.grant("https://microsoft.com/devicelogin").put("expires_in",mode.equals("deadline")?4:60));
            if(u.endsWith("token")){
                int count=polls.incrementAndGet();
                if(mode.equals("tls"))throw new SSLHandshakeException("PRIVATE-CERTIFICATE-DATA");
                if(mode.equals("declined"))return new MicrosoftAuth.Response(400,new JSONObject().put("error","authorization_declined"));
                if(mode.equals("always")||mode.equals("deadline")||count==1&&!mode.equals("http"))throw new SocketTimeoutException("PRIVATE-NETWORK-DATA");
                if(count==1)return new MicrosoftAuth.Response(503,new JSONObject());
                return new MicrosoftAuth.Response(200,new JSONObject().put("access_token","FIXTURE-MS").put("refresh_token","FIXTURE-REFRESH"));
            }
            if(u.equals(MicrosoftConfig.XBOX))return new MicrosoftAuth.Response(200,new JSONObject().put("Token","FIXTURE-XBOX"));
            if(u.equals(MicrosoftConfig.XSTS))return new MicrosoftAuth.Response(200,new JSONObject().put("Token","FIXTURE-XSTS").put("DisplayClaims",new JSONObject().put("xui",new org.json.JSONArray().put(new JSONObject().put("uhs","42")))));
            if(u.equals(MicrosoftConfig.MINECRAFT))return new MicrosoftAuth.Response(200,new JSONObject().put("access_token","FIXTURE-MC").put("expires_in",3600));
            if(u.equals(MicrosoftConfig.ENTITLEMENTS))return new MicrosoftAuth.Response(200,new JSONObject().put("items",new org.json.JSONArray().put(new JSONObject().put("name","game_minecraft"))));
            if(u.equals(MicrosoftConfig.PROFILE))return new MicrosoftAuth.Response(200,new JSONObject().put("id","12345678123412341234123456789abc").put("name","PhonePlayer"));
            throw new AssertionError("Unexpected account stage");
        }
        public void cancel(){}
    }
    private void finish(String mode,boolean phone,boolean ready,int expectedPolls,int seconds)throws Exception{
        Script script=new Script(mode);CountDownLatch terminal=new CountDownLatch(1);NativeAuthTest.MemoryVault vault=new NativeAuthTest.MemoryVault();
        MicrosoftAuth.Listener listener=s->{if(s.status.equals("connected")||s.status.equals("error")||s.status.equals("reauthentication"))terminal.countDown();};
        try(MicrosoftAuth auth=phone?MicrosoftAuth.forPhone(vault,listener,()->script,System::currentTimeMillis):new MicrosoftAuth(vault,listener,()->script,System::currentTimeMillis)){
            auth.start(new MicrosoftConfig(NativeAuthTest.ID,"consumers","Fixture"));
            assertTrue("Timed out waiting for "+mode,terminal.await(seconds,TimeUnit.SECONDS));
            assertEquals(ready,auth.snapshot().ready());assertEquals(expectedPolls,script.polls.get());
            assertFalse(auth.snapshot().message.contains("PRIVATE"));
            if(ready){assertEquals("PhonePlayer",auth.snapshot().username);assertNotNull(vault.value);}
            else {assertNull(vault.value);assertNull(auth.snapshot().userCode);}
        }
    }
    @Test public void phoneCompletesRealVerificationChainAfterTransientTimeout()throws Exception{finish("timeout",true,true,2,7);}
    @Test public void phoneRetriesTemporaryHttpWithoutTreatingItAsRejection()throws Exception{finish("http",true,true,2,7);}
    @Test public void phoneDoesNotRetryCertificateFailure()throws Exception{finish("tls",true,false,1,4);}
    @Test public void phoneDoesNotRetryUserRejection()throws Exception{finish("declined",true,false,1,4);}
    @Test public void phoneRetryLimitIsThreeAndCannotClaimOwnership()throws Exception{finish("always",true,false,4,22);}
    @Test public void phoneRetriesCannotExtendProviderDeadline()throws Exception{finish("deadline",true,false,2,7);}
    @Test public void existingDefaultAuthKeepsItsPreviousFailurePolicy()throws Exception{finish("timeout",false,false,1,4);}
    @Test public void cancellationStopsScheduledRecovery()throws Exception{
        Script script=new Script("always");CountDownLatch retry=new CountDownLatch(1);
        try(MicrosoftAuth auth=MicrosoftAuth.forPhone(new NativeAuthTest.MemoryVault(),s->{if(s.message.contains("Retrying"))retry.countDown();},()->script,System::currentTimeMillis)){
            auth.start(new MicrosoftConfig(NativeAuthTest.ID,"consumers","Fixture"));assertTrue(retry.await(4,TimeUnit.SECONDS));auth.cancel();
            Thread.sleep(2300);assertEquals(1,script.polls.get());assertEquals("cancelled",auth.snapshot().status);assertNull(auth.snapshot().userCode);
        }
    }
    @Test public void errorsExposeOnlyFixedCategoriesAndNeverExceptionProse(){
        assertEquals("TLS_CERTIFICATE",PhoneAccountFailure.category(new java.io.IOException("PRIVATE",new SSLHandshakeException("PRIVATE"))));
        assertTrue(PhoneAccountFailure.transientNetwork(new java.io.IOException("PRIVATE",new SocketTimeoutException("PRIVATE"))));
        assertFalse(PhoneAccountFailure.transientNetwork(new SSLHandshakeException("PRIVATE")));
        assertFalse(PhoneAccountFailure.message("Microsoft","MICROSOFT OAUTH",new SocketTimeoutException("PRIVATE-TOKEN https://secret.test")).contains("PRIVATE"));
        assertEquals("DNS",PhoneAccountFailure.category(new java.net.UnknownHostException("PRIVATE")));
        assertFalse(PhoneAccountFailure.transientNetwork(new java.net.SocketException("PRIVATE").initCause(new SSLHandshakeException("PRIVATE"))));
    }
    @Test public void browserPauseKeepsCodeAndDeadlineAndResumesVerification()throws Exception{
        Script script=new Script("timeout");CountDownLatch waiting=new CountDownLatch(1),done=new CountDownLatch(1);
        try(MicrosoftAuth auth=MicrosoftAuth.forPhone(new NativeAuthTest.MemoryVault(),s->{if(s.status.equals("waiting"))waiting.countDown();if(s.ready())done.countDown();},()->script,System::currentTimeMillis)){
            auth.start(new MicrosoftConfig(NativeAuthTest.ID,"consumers","Fixture"));assertTrue(waiting.await(3,TimeUnit.SECONDS));
            String code=auth.snapshot().userCode;long expiry=auth.snapshot().expiresAt;auth.phoneForeground(false);
            Thread.sleep(1600);assertEquals(0,script.polls.get());assertEquals(code,auth.snapshot().userCode);assertEquals(expiry,auth.snapshot().expiresAt);
            auth.phoneForeground(true);assertTrue(done.await(7,TimeUnit.SECONDS));assertTrue(auth.snapshot().ready());assertEquals(2,script.polls.get());
        }
    }
    @Test public void codeStillExpiresWhileBrowserIsOpen()throws Exception{
        CountDownLatch waiting=new CountDownLatch(1),failed=new CountDownLatch(1);AtomicInteger polls=new AtomicInteger();
        MicrosoftAuth.Transport script=new MicrosoftAuth.Transport(){public MicrosoftAuth.Response request(String u,String m,String b,String t,String bearer)throws Exception{
            if(u.endsWith("devicecode"))return new MicrosoftAuth.Response(200,NativeAuthTest.grant("https://microsoft.com/devicelogin").put("expires_in",2));
            polls.incrementAndGet();throw new AssertionError("Polling must be paused");
        }public void cancel(){}};
        try(MicrosoftAuth auth=MicrosoftAuth.forPhone(new NativeAuthTest.MemoryVault(),s->{if(s.status.equals("waiting"))waiting.countDown();if(s.status.equals("error"))failed.countDown();},()->script,System::currentTimeMillis)){
            auth.start(new MicrosoftConfig(NativeAuthTest.ID,"consumers","Fixture"));assertTrue(waiting.await(3,TimeUnit.SECONDS));auth.phoneForeground(false);
            assertTrue(failed.await(4,TimeUnit.SECONDS));assertNull(auth.snapshot().userCode);assertEquals(0,polls.get());assertFalse(auth.snapshot().ready());
        }
    }
    @Test public void timeoutNeverShortensAnUnusuallyLongProviderInterval()throws Exception{
        checkPollingDelay(45,true,90);
    }
    @Test public void http429SlowDownUsesTheProviderProtocolInsteadOfGenericRetry()throws Exception{
        checkPollingDelay(1,false,6);
    }
    private void checkPollingDelay(long initial,boolean timeout,long expected)throws Exception{
        CountDownLatch waiting=new CountDownLatch(1);
        MicrosoftAuth.Transport script=new MicrosoftAuth.Transport(){public MicrosoftAuth.Response request(String u,String m,String b,String t,String bearer)throws Exception{
            if(u.endsWith("devicecode"))return new MicrosoftAuth.Response(200,NativeAuthTest.grant("https://microsoft.com/devicelogin").put("interval",initial).put("expires_in",600));
            if(timeout)throw new SocketTimeoutException("PRIVATE");
            return new MicrosoftAuth.Response(429,new JSONObject().put("error","slow_down"));
        }public void cancel(){}};
        try(MicrosoftAuth auth=MicrosoftAuth.forPhone(new NativeAuthTest.MemoryVault(),s->{if(s.status.equals("waiting"))waiting.countDown();},()->script,System::currentTimeMillis)){
            auth.start(new MicrosoftConfig(NativeAuthTest.ID,"consumers","Fixture"));assertTrue(waiting.await(3,TimeUnit.SECONDS));
            java.lang.reflect.Field worker=MicrosoftAuth.class.getDeclaredField("worker");worker.setAccessible(true);
            ((ScheduledExecutorService)worker.get(auth)).submit(()->{}).get(3,TimeUnit.SECONDS);
            java.lang.reflect.Method poll=MicrosoftAuth.class.getDeclaredMethod("poll",long.class);poll.setAccessible(true);
            java.lang.reflect.Field generation=MicrosoftAuth.class.getDeclaredField("generation");generation.setAccessible(true);poll.invoke(auth,generation.getLong(auth));
            java.lang.reflect.Field interval=MicrosoftAuth.class.getDeclaredField("interval");interval.setAccessible(true);assertEquals(expected,interval.getLong(auth));
            java.lang.reflect.Field scheduled=MicrosoftAuth.class.getDeclaredField("poll");scheduled.setAccessible(true);
            assertTrue(((ScheduledFuture<?>)scheduled.get(auth)).getDelay(TimeUnit.MILLISECONDS)>=(expected-1)*1000);
            assertEquals("waiting",auth.snapshot().status);assertNotNull(auth.snapshot().userCode);assertFalse(auth.snapshot().ready());
        }
    }
}
