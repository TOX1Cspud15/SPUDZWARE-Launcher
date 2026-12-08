package net.spudzware.nativecore;

import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
import java.net.SocketTimeoutException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** Real encrypted vault restarted with a new in-memory cache; synthetic account endpoints. */
public final class PhoneSessionRestoreTest {
    private static final String UUID=SecureVaultTest.UUID;
    private static final class Fixture {
        final SecureVaultTest.Disk disk=new SecureVaultTest.Disk();final SecureVaultTest.Keys keys=new SecureVaultTest.Keys();
        final AtomicInteger codes=new AtomicInteger(),refreshes=new AtomicInteger();String mode="ok";
        Fixture()throws Exception{new SecureVault(disk,keys,new SecureVault.Memory()).save(SecureVaultTest.session().put("microsoftSubject","0".repeat(64)).put("javaOwned",true));}
        SecureVault restart(){return new SecureVault(disk,keys,new SecureVault.Memory());}
        MicrosoftAuth.Response request(String u,String m,String b,String t,String bearer)throws Exception{
            JSONObject value=new JSONObject();int status=200;
            if(u.endsWith("devicecode")){codes.incrementAndGet();throw new AssertionError("Reopening must use the saved refresh credential");}
            if(u.endsWith("token")){
                refreshes.incrementAndGet();assertTrue(b.contains("refresh_token"));
                if(mode.equals("network"))throw new SocketTimeoutException("PRIVATE-NETWORK");
                if(mode.equals("revoked"))return new MicrosoftAuth.Response(400,value.put("error","invalid_grant"));
                value.put("access_token","FIXTURE-MS").put("refresh_token","FIXTURE-ROTATED-"+refreshes.get());
            }else if(u.equals(MicrosoftConfig.XBOX))value.put("Token","FIXTURE-XBOX");
            else if(u.equals(MicrosoftConfig.XSTS))value.put("Token","FIXTURE-XSTS").put("DisplayClaims",new JSONObject().put("xui",new JSONArray().put(new JSONObject().put("uhs","different-token-hash-"+refreshes.get()))));
            else if(u.equals(MicrosoftConfig.MINECRAFT))value.put("access_token","FIXTURE-MC").put("expires_in",3600);
            else if(u.equals(MicrosoftConfig.ENTITLEMENTS))value.put("items",mode.equals("unowned")?new JSONArray():new JSONArray().put(new JSONObject().put("name","game_minecraft")));
            else if(u.equals(MicrosoftConfig.PROFILE))value.put("id",mode.equals("changed")?"abcdefab12341234123456789abcdefa":UUID).put("name","Player_1");
            else throw new AssertionError("Unexpected account stage");
            return new MicrosoftAuth.Response(status,value);
        }
        MicrosoftAuth.Transport transport(){return new MicrosoftAuth.Transport(){public MicrosoftAuth.Response request(String u,String m,String b,String t,String bearer)throws Exception{return Fixture.this.request(u,m,b,t,bearer);}public void cancel(){}};}
        MicrosoftAuth restore(boolean ready)throws Exception{
            CountDownLatch terminal=new CountDownLatch(1);MicrosoftAuth auth=MicrosoftAuth.forPhone(restart(),s->{if(s.status.equals("connected")||s.status.equals("error")||s.status.equals("reauthentication"))terminal.countDown();},this::transport,System::currentTimeMillis);
            auth.restore();assertTrue(terminal.await(5,TimeUnit.SECONDS));assertEquals(ready,auth.snapshot().ready());assertEquals(0,codes.get());return auth;
        }
    }
    @Test public void repeatedAppRestartsRefreshSilentlyEvenWhenXboxHashChanges()throws Exception{
        Fixture f=new Fixture();for(int n=1;n<=3;n++)try(MicrosoftAuth auth=f.restore(true)){
            assertEquals(UUID,auth.snapshot().uuid);assertEquals("PASS",auth.snapshot().stageResults.get("MINECRAFT PROFILE"));
            JSONObject persisted=f.restart().read();assertEquals("FIXTURE-ROTATED-"+n,persisted.getString("refresh"));assertFalse(persisted.has("minecraft"));assertEquals(0,f.disk.deletes);
        }
    }
    @Test public void temporaryRefreshNetworkFailureKeepsSavedSessionAndNextReopenWorks()throws Exception{
        Fixture f=new Fixture();f.mode="network";try(MicrosoftAuth auth=f.restore(false)){assertEquals("network",auth.snapshot().problem);assertNotNull(f.disk.bytes);assertEquals(0,f.disk.deletes);}
        f.mode="ok";try(MicrosoftAuth auth=f.restore(true)){assertEquals(UUID,auth.snapshot().uuid);}
    }
    @Test public void revokedSessionRequiresReconnectWithoutDeletingProfile()throws Exception{
        Fixture f=new Fixture();f.mode="revoked";try(MicrosoftAuth auth=f.restore(false)){assertEquals("reauthentication",auth.snapshot().status);assertNotNull(f.disk.bytes);assertEquals(0,f.disk.deletes);assertEquals(UUID,f.restart().read().getString("uuid"));}
    }
    @Test public void refreshedDifferentMinecraftAccountIsBlockedAndOriginalRetained()throws Exception{
        Fixture f=new Fixture();f.mode="changed";try(MicrosoftAuth auth=f.restore(false)){assertEquals("reauthentication",auth.snapshot().status);assertFalse(auth.snapshot().profileVerified);assertEquals(UUID,f.restart().read().getString("uuid"));assertEquals(0,f.disk.deletes);}
    }
    @Test public void restoredAccountWithoutOwnershipCannotLaunch()throws Exception{
        Fixture f=new Fixture();f.mode="unowned";try(MicrosoftAuth auth=f.restore(false)){assertFalse(auth.snapshot().profileVerified);assertEquals(UUID,f.restart().read().getString("uuid"));assertEquals(0,f.disk.deletes);}
    }
    @Test public void explicitSignOutStillRemovesSavedSession()throws Exception{
        Fixture f=new Fixture();try(MicrosoftAuth auth=f.restore(true)){auth.signOut();long until=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);while(f.disk.bytes!=null&&System.nanoTime()<until)Thread.sleep(10);assertNull(f.restart().read());}
    }
}
