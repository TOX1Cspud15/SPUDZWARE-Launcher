package net.spudzware.nativecore.runtime;

import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.TimeUnit;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.*;
import static org.junit.Assert.*;

/** Reproduce the lock retained by the phone after a real JLI return, without a native JVM. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=29)
public class PhoneRuntimeExit4037Test {
    @Rule public TemporaryFolder temp=new TemporaryFolder();
    private void field(RuntimeGameActivity a,String key,Object value)throws Exception {
        Field f=RuntimeGameActivity.class.getDeclaredField(key);f.setAccessible(true);f.set(a,value);
    }
    private void destroy(RuntimeGameActivity a)throws Exception {
        Method m=RuntimeGameActivity.class.getDeclaredMethod("onDestroy");m.setAccessible(true);m.invoke(a);
    }
    private void waitUntil(java.util.function.BooleanSupplier predicate)throws Exception {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!predicate.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(10);
        assertTrue("Cleanup did not reach the expected terminal state",predicate.getAsBoolean());
    }
    private void returned(String state,boolean isolated)throws Exception {
        ShadowProcess.clearKilledProcesses();ShadowLog.clear();
        RuntimeGameActivity a=Robolectric.buildActivity(RuntimeGameActivity.class).get();
        ShadowApplication.setProcessName(a.getPackageName()+(isolated?":minecraft":""));
        File instance=temp.newFolder(),cache=temp.newFolder();
        RuntimeLease one=RuntimeLease.acquire(instance),two=RuntimeLease.acquire(cache);
        field(a,"instanceLease",one);field(a,"cacheLease",two);field(a,"jliState",state);
        try {
            assertThrows(IOException.class,()->RuntimeLease.acquire(instance));
            assertThrows(IOException.class,()->RuntimeLease.acquire(cache));
            destroy(a);
            waitUntil(()->ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(x->x.msg.contains("cleanup END completed preparation lease release")));
            try(RuntimeLease nextInstance=RuntimeLease.acquire(instance);RuntimeLease nextCache=RuntimeLease.acquire(cache)) {
                assertNotNull(nextInstance);assertNotNull(nextCache);
            }
            if(isolated)waitUntil(()->ShadowProcess.wasKilled(android.os.Process.myPid()));
            else assertFalse("Launcher process must remain alive",ShadowProcess.wasKilled(android.os.Process.myPid()));
        } finally {
            try{one.close();}catch(IOException ignored){}try{two.close();}catch(IOException ignored){}
        }
    }
    @Test public void normalPhoneQuitReleasesInstanceAndSharedCacheForNextVersion()throws Exception {returned("RETURNED code=0",true);}
    @Test public void failedReturnedJvmAlsoReleasesItsLocksAfterAcknowledgedClose()throws Exception {returned("RETURNED code=1",true);}
    @Test public void completedCleanupNeverKillsLauncherProcess()throws Exception {returned("RETURNED code=0",false);}
    @Test public void runningOrUnconfirmedJvmKeepsItsLocksAndProcess()throws Exception {
        for(String state:new String[]{"ENTERING","JVM_EXIT_HOOK 0","LAUNCH_EXCEPTION"}) {
            ShadowProcess.clearKilledProcesses();ShadowLog.clear();
            RuntimeGameActivity a=Robolectric.buildActivity(RuntimeGameActivity.class).get();
            ShadowApplication.setProcessName(a.getPackageName()+":minecraft");
            File instance=temp.newFolder(),cache=temp.newFolder();
            try(RuntimeLease one=RuntimeLease.acquire(instance);RuntimeLease two=RuntimeLease.acquire(cache)) {
                field(a,"instanceLease",one);field(a,"cacheLease",two);field(a,"jliState",state);destroy(a);
                waitUntil(()->ShadowLog.getLogsForTag("SPUDZWARE-LIFECYCLE").stream().anyMatch(x->x.msg.contains("cleanup END runtime close")));
                assertThrows(state,IOException.class,()->RuntimeLease.acquire(instance));
                assertThrows(state,IOException.class,()->RuntimeLease.acquire(cache));
                assertFalse(state,ShadowProcess.wasKilled(android.os.Process.myPid()));
            }
        }
    }
}
