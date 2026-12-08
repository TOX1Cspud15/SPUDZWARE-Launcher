package net.spudzware.nativecore;

import org.junit.Test;
import org.json.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import javax.crypto.*;
import static org.junit.Assert.*;

/** Real JCA AES-GCM envelope and production vault logic; only OS Keystore/file adapters are injected. */
public class SecureVaultTest {
    static final String ID="bc47c2df-bfa1-4ae4-8968-51e5a424ac21", UUID="12345678123412341234123456789abc";
    static JSONObject session() throws Exception {return new JSONObject().put("refresh","PRIVATE-REFRESH-FIXTURE").put("minecraft","PRIVATE-MINECRAFT-FIXTURE").put("expiresAt",System.currentTimeMillis()+3600000).put("clientId",ID).put("authority","consumers").put("username","Player_1").put("uuid",UUID);}
    static class Disk implements SecureVault.Storage {
        byte[] bytes;boolean fail;int deletes;
        public byte[] read(){return bytes==null?null:bytes.clone();}
        public void write(byte[] value)throws Exception {if(fail)throw new java.io.IOException("PRIVATE-ERROR-MUST-NOT-BE-LOGGED");bytes=value.clone();}
        public void delete(){bytes=null;deletes++;}
    }
    static class Keys implements SecureVault.Keys {
        SecretKey key;boolean unavailable;int creations;
        Keys()throws Exception {KeyGenerator g=KeyGenerator.getInstance("AES");g.init(256);key=g.generateKey();}
        public SecretKey existing()throws Exception {if(unavailable)throw new GeneralSecurityException("PRIVATE-ERROR-MUST-NOT-BE-LOGGED");return key;}
        public SecretKey forWrite()throws Exception {if(unavailable)throw new GeneralSecurityException("PRIVATE-ERROR-MUST-NOT-BE-LOGGED");if(key==null){key=KeyGenerator.getInstance("AES").generateKey();creations++;}return key;}
    }
    @Test public void restartOnlyRestoresReusableCredentialsAndUpgradeRetainsKeyIdentity()throws Exception {
        Disk disk=new Disk();Keys keys=new Keys();SecureVault vault=new SecureVault(disk,keys,new SecureVault.Memory());vault.save(session());assertEquals(2,disk.bytes[0]);assertFalse(new String(disk.bytes,StandardCharsets.UTF_8).contains("PRIVATE"));assertEquals("PRIVATE-MINECRAFT-FIXTURE",vault.read().getString("minecraft"));
        SecureVault restarted=new SecureVault(disk,keys,new SecureVault.Memory());JSONObject persisted=restarted.read();assertEquals("PRIVATE-REFRESH-FIXTURE",persisted.getString("refresh"));assertFalse(persisted.has("minecraft"));assertEquals(0,persisted.getLong("expiresAt"));assertEquals(0,keys.creations);
        JSONObject rotated=session().put("refresh","ROTATED-PRIVATE-FIXTURE");restarted.save(rotated);assertEquals("ROTATED-PRIVATE-FIXTURE",new SecureVault(disk,keys,new SecureVault.Memory()).read().getString("refresh"));restarted.clear();assertNull(disk.bytes);assertNull(restarted.read());assertNotNull(keys.key);
    }
    @Test public void missingRestoredKeyClearsOnlyInvalidSessionWithoutCreatingNewKey()throws Exception {
        Disk disk=new Disk();Keys keys=new Keys();new SecureVault(disk,keys,new SecureVault.Memory()).save(session());keys.key=null;SecureVault v=new SecureVault(disk,keys,new SecureVault.Memory());SecureVault.StorageFailure e=assertThrows(SecureVault.StorageFailure.class,v::read);assertEquals("MissingKeystoreKey",e.type);assertNull(disk.bytes);assertEquals(0,keys.creations);v.save(session());assertEquals(1,keys.creations);
    }
    @Test public void corruptedTagInvalidEnvelopeAndOversizeRequireSignInWithoutPlaintextFallback()throws Exception {
        for(int kind=0;kind<3;kind++) {Disk disk=new Disk();Keys keys=new Keys();new SecureVault(disk,keys,new SecureVault.Memory()).save(session());if(kind==0)disk.bytes[disk.bytes.length-1]^=1;else if(kind==1)disk.bytes=new byte[]{9};else disk.bytes=new byte[128*1024+1];SecureVault v=new SecureVault(disk,keys,new SecureVault.Memory());assertThrows(SecureVault.StorageFailure.class,v::read);assertNull(disk.bytes);}
    }
    @Test public void unavailableKeystorePreservesEncryptedSessionAndSanitizesErrors()throws Exception {
        Disk disk=new Disk();Keys keys=new Keys();new SecureVault(disk,keys,new SecureVault.Memory()).save(session());byte[] old=disk.bytes.clone();keys.unavailable=true;SecureVault v=new SecureVault(disk,keys,new SecureVault.Memory());SecureVault.StorageFailure e=assertThrows(SecureVault.StorageFailure.class,v::read);assertFalse(e.getMessage().contains("PRIVATE"));assertArrayEquals(old,disk.bytes);keys.unavailable=false;assertNotNull(v.read());
    }
    @Test public void failedSaveCannotPublishUnpersistedNewBearer()throws Exception {
        Disk disk=new Disk();Keys keys=new Keys();SecureVault.Memory memory=new SecureVault.Memory();SecureVault vault=new SecureVault(disk,keys,memory);vault.save(session());byte[] old=disk.bytes.clone();disk.fail=true;SecureVault.StorageFailure e=assertThrows(SecureVault.StorageFailure.class,()->vault.save(session().put("minecraft","UNSAVED-BEARER-FIXTURE")));assertEquals("SAVE",e.operation);assertFalse(e.getMessage().contains("PRIVATE"));assertArrayEquals(old,disk.bytes);assertEquals("PRIVATE-MINECRAFT-FIXTURE",vault.read().getString("minecraft"));
    }
    @Test public void legacyEnvelopeMigratesWithoutTrustingItsBearerAfterRestart()throws Exception {
        Disk disk=new Disk();Keys keys=new Keys();Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,keys.key);byte[] encrypted=c.doFinal(session().toString().getBytes(StandardCharsets.UTF_8));disk.bytes=new byte[14+encrypted.length];disk.bytes[0]=1;disk.bytes[1]=12;System.arraycopy(c.getIV(),0,disk.bytes,2,12);System.arraycopy(encrypted,0,disk.bytes,14,encrypted.length);SecureVault v=new SecureVault(disk,keys,new SecureVault.Memory());assertFalse(v.read().has("minecraft"));v.save(session());assertEquals(2,disk.bytes[0]);
    }
    static MicrosoftAuth.Transport transport(boolean revoked,boolean owned,AtomicInteger calls)throws Exception {
        return new MicrosoftAuth.Transport(){public MicrosoftAuth.Response request(String url,String method,String body,String type,String bearer)throws Exception {calls.incrementAndGet();JSONObject v=new JSONObject();if(url.endsWith("devicecode"))v.put("device_code","PRIVATE-DEVICE-FIXTURE").put("user_code","TEST-CODE").put("verification_uri","https://microsoft.com/devicelogin").put("interval",1).put("expires_in",60);
            else if(url.endsWith("/token")){if(revoked)return new MicrosoftAuth.Response(400,v.put("error","invalid_grant"));v.put("access_token","PRIVATE-MS-FIXTURE").put("refresh_token","ROTATED-PRIVATE-FIXTURE");}
            else if(url.equals(MicrosoftConfig.XBOX))v.put("Token","PRIVATE-XBOX-FIXTURE");else if(url.equals(MicrosoftConfig.XSTS))v.put("Token","PRIVATE-XSTS-FIXTURE").put("DisplayClaims",new JSONObject().put("xui",new JSONArray().put(new JSONObject().put("uhs","123"))));
            else if(url.equals(MicrosoftConfig.MINECRAFT))v.put("access_token","PRIVATE-MC-FIXTURE").put("expires_in",3600);
            else if(url.equals(MicrosoftConfig.ENTITLEMENTS))v.put("items",owned?new JSONArray().put(new JSONObject().put("name","game_minecraft")):new JSONArray());else if(url.equals(MicrosoftConfig.PROFILE))v.put("id",UUID).put("name","Player_1");else throw new AssertionError(url);return new MicrosoftAuth.Response(200,v);}
            public void cancel(){}};
    }
    @Test public void deviceCodeRestartRefreshOwnershipAndSignOutUseSameVaultForPhoneAndQuest()throws Exception {
        for(String platform:new String[]{"Android","Quest"}) {
            Disk disk=new Disk();Keys keys=new Keys();SecureVault first=new SecureVault(disk,keys,new SecureVault.Memory());AtomicInteger calls=new AtomicInteger();MicrosoftAuth.Transport t=transport(false,true,calls);CountDownLatch connected=new CountDownLatch(1);MicrosoftAuth a=new MicrosoftAuth(first,s->{if(s.status.equals("connected"))connected.countDown();},()->t,System::currentTimeMillis);
            a.start(new MicrosoftConfig(ID,"consumers","Publisher"));assertTrue(platform,connected.await(4,TimeUnit.SECONDS));assertTrue(a.snapshot().ready());assertEquals("PASS",a.snapshot().stageResults.get("SECURE SESSION SAVE"));a.close();
            SecureVault restarted=new SecureVault(disk,keys,new SecureVault.Memory());CountDownLatch restored=new CountDownLatch(1);MicrosoftAuth b=new MicrosoftAuth(restarted,s->{if(s.status.equals("connected"))restored.countDown();},()->t,System::currentTimeMillis);b.restore();assertTrue(platform,restored.await(3,TimeUnit.SECONDS));assertEquals("PASS",b.snapshot().stageResults.get("SECURE SESSION LOAD"));assertEquals("PASS",b.snapshot().stageResults.get("TOKEN REFRESH"));assertEquals("PASS",b.snapshot().stageResults.get("ENTITLEMENTS"));assertEquals("PASS",b.snapshot().stageResults.get("MINECRAFT PROFILE"));assertEquals("ROTATED-PRIVATE-FIXTURE",restarted.read().getString("refresh"));
            b.signOut();for(int i=0;i<100&&disk.bytes!=null;i++)Thread.yield();CountDownLatch removed=new CountDownLatch(1);MicrosoftAuth c=new MicrosoftAuth(new SecureVault(disk,keys,new SecureVault.Memory()),s->{if(s.status.equals("disconnected"))removed.countDown();},()->t,System::currentTimeMillis);
            long end=System.currentTimeMillis()+2000;while(disk.bytes!=null&&System.currentTimeMillis()<end)Thread.sleep(5);assertNull(disk.bytes);c.restore();assertTrue(removed.await(2,TimeUnit.SECONDS));b.close();c.close();
        }
    }
    @Test public void revokedRefreshRemovesOnlySessionAndOwnershipFailureCannotConnect()throws Exception {
        for(boolean revoked:new boolean[]{true,false}) {Disk disk=new Disk();Keys keys=new Keys();SecureVault v=new SecureVault(disk,keys,new SecureVault.Memory());v.save(session());SecureVault restarted=new SecureVault(disk,keys,new SecureVault.Memory());AtomicInteger calls=new AtomicInteger();MicrosoftAuth.Transport t=transport(revoked,false,calls);CountDownLatch failed=new CountDownLatch(1);MicrosoftAuth a=new MicrosoftAuth(restarted,s->{if(s.status.equals("error")||s.status.equals("reauthentication"))failed.countDown();},()->t,System::currentTimeMillis);a.restore();assertTrue(failed.await(3,TimeUnit.SECONDS));assertFalse(a.snapshot().ready());assertEquals("FAIL",a.snapshot().stageResults.get(revoked?"TOKEN REFRESH":"ENTITLEMENTS"));if(revoked)assertNull(disk.bytes);else assertNotNull(disk.bytes);a.close();}
    }
    @Test public void storageFailureIsReportedAsSaveFailureAndNeverAsLoginSuccess()throws Exception {
        Disk disk=new Disk();Keys keys=new Keys();disk.fail=true;SecureVault v=new SecureVault(disk,keys,new SecureVault.Memory());MicrosoftAuth.Transport t=transport(false,true,new AtomicInteger());CountDownLatch failed=new CountDownLatch(1);MicrosoftAuth a=new MicrosoftAuth(v,s->{if(s.status.equals("error"))failed.countDown();},()->t,System::currentTimeMillis);a.start(new MicrosoftConfig(ID,"consumers","Publisher"));assertTrue(failed.await(4,TimeUnit.SECONDS));assertFalse(a.snapshot().ready());assertEquals("storage",a.snapshot().problem);assertEquals("FAIL",a.snapshot().stageResults.get("SECURE SESSION SAVE"));assertTrue(AccountPresentation.technicalDetail(a.snapshot()).contains("SECURE SESSION SAVE"));assertTrue(AccountPresentation.detail(a.snapshot()).contains("could not be saved securely"));assertFalse(AccountPresentation.detail(a.snapshot()).contains("PRIVATE"));assertFalse(a.snapshot().message.contains("PRIVATE"));a.close();
    }
}
