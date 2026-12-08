package net.spudzware.nativecore;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;

/** Production auth/vault with real AES-GCM; account endpoints and OS key/file adapters are synthetic. */
public class QuestAccountContinuity4051Test {
    private static final String UUID=SecureVaultTest.UUID;
    private static final String OTHER_UUID="abcdefab12341234123456789abcdefa";
    private static final String OLD_REFRESH="PRIVATE-EXISTING-REFRESH-FIXTURE";
    private static final String NEW_REFRESH="PRIVATE-ROTATED-REFRESH-FIXTURE";
    private static final String NEW_UHS="new-token-instance-hash";

    private static String hash(String value)throws Exception {
        byte[] bytes=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format("%02x",b&255));return out.toString();
    }
    private static JSONObject legacy()throws Exception {
        return SecureVaultTest.session().put("refresh",OLD_REFRESH).put("microsoftSubject",hash("old-token-instance-hash"))
            .put("javaOwned",true).put("profileVerified",true);
    }
    private static final class Fixture {
        final SecureVaultTest.Disk disk=new SecureVaultTest.Disk();
        final SecureVaultTest.Keys keys=new SecureVaultTest.Keys();
        final Endpoints endpoints=new Endpoints();
        Fixture()throws Exception {new SecureVault(disk,keys,new SecureVault.Memory()).save(legacy());}
        SecureVault restart(){return new SecureVault(disk,keys,new SecureVault.Memory());}
        JSONObject persisted()throws Exception {return restart().read();}
    }
    private static final class Endpoints implements MicrosoftAuth.Transport {
        String profileId=UUID,tokenError;
        boolean owned=true;
        int ownershipStatus=200;
        String identityToken;
        final List<String> calls=Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch profileEntered=new CountDownLatch(1),profileRelease=new CountDownLatch(1);
        boolean holdProfile;
        @Override public MicrosoftAuth.Response request(String url,String method,String body,String type,String bearer)throws Exception {
            calls.add(url);JSONObject json=new JSONObject();
            if(url.endsWith("devicecode"))json.put("device_code","PRIVATE-DEVICE-FIXTURE").put("user_code","TEST-CODE")
                .put("verification_uri","https://microsoft.com/devicelogin").put("interval",1).put("expires_in",60);
            else if(url.endsWith("/token")) {
                if(tokenError!=null)return new MicrosoftAuth.Response(400,json.put("error",tokenError));
                json.put("access_token","PRIVATE-MICROSOFT-FIXTURE").put("refresh_token",NEW_REFRESH);
            }
            else if(url.equals(MicrosoftConfig.XBOX))json.put("Token","PRIVATE-XBOX-FIXTURE");
            else if(url.equals(MicrosoftConfig.XSTS))json.put("Token","PRIVATE-XSTS-FIXTURE")
                .put("DisplayClaims",new JSONObject().put("xui",new JSONArray().put(new JSONObject().put("uhs",NEW_UHS))));
            else if(url.equals(MicrosoftConfig.MINECRAFT)) {
                identityToken=new JSONObject(body).getString("identityToken");
                json.put("access_token","PRIVATE-MINECRAFT-FIXTURE").put("expires_in",3600);
            }
            else if(url.equals(MicrosoftConfig.ENTITLEMENTS)) {
                if(ownershipStatus!=200)return new MicrosoftAuth.Response(ownershipStatus,json);
                json.put("items",owned?new JSONArray().put(new JSONObject().put("name","game_minecraft")):new JSONArray());
            }
            else if(url.equals(MicrosoftConfig.PROFILE)) {
                profileEntered.countDown();
                if(holdProfile&&!profileRelease.await(5,TimeUnit.SECONDS))throw new AssertionError("Synthetic profile not released");
                json.put("id",profileId).put("name","Player_1");
            }
            else throw new AssertionError("Unexpected synthetic endpoint");
            return new MicrosoftAuth.Response(200,json);
        }
        @Override public void cancel(){profileRelease.countDown();}
    }
    private static final class States implements MicrosoftAuth.Listener {
        final List<MicrosoftAuth.Snapshot> seen=Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch waiting=new CountDownLatch(1),terminal=new CountDownLatch(1);
        @Override public void changed(MicrosoftAuth.Snapshot value) {
            seen.add(value);if(value.status.equals("waiting"))waiting.countDown();
            if(value.status.equals("connected")||value.status.equals("reauthentication")||value.status.equals("error"))terminal.countDown();
        }
        void finished()throws Exception {assertTrue("Synthetic auth must reach a terminal state",terminal.await(5,TimeUnit.SECONDS));}
        void neverReady(){synchronized(seen){assertTrue(seen.stream().noneMatch(MicrosoftAuth.Snapshot::ready));}}
    }
    private static void assertProfileAndCredential(Fixture fixture,String refresh)throws Exception {
        JSONObject persisted=fixture.persisted();assertNotNull(persisted);assertEquals(UUID,persisted.getString("uuid"));
        assertEquals("Player_1",persisted.getString("username"));assertEquals(refresh,persisted.getString("refresh"));
        assertTrue(persisted.getBoolean("javaOwned"));assertEquals(0,fixture.disk.deletes);
        assertFalse("A restarted vault must not trust the previous game bearer",persisted.has("minecraft"));
    }
    @Test public void newUhsWithSameVerifiedProfileRefreshesAndMigratesLegacyMetadata()throws Exception {
        Fixture fixture=new Fixture();States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.restore();states.finished();assertTrue(auth.snapshot().ready());assertEquals(UUID,auth.snapshot().uuid);
            assertEquals("PASS",auth.snapshot().stageResults.get("XSTS"));
            assertEquals("PASS",auth.snapshot().stageResults.get("ENTITLEMENTS"));
            assertEquals("PASS",auth.snapshot().stageResults.get("MINECRAFT PROFILE"));
            assertEquals("XBL3.0 x="+NEW_UHS+";PRIVATE-XSTS-FIXTURE",fixture.endpoints.identityToken);
            assertProfileAndCredential(fixture,NEW_REFRESH);
            JSONObject saved=fixture.persisted();assertEquals(MicrosoftAuth.QUEST_IDENTITY_POLICY,saved.getString("microsoftIdentityPolicy"));
            assertFalse(saved.has("microsoftSubject"));assertEquals(0,fixture.keys.creations);
        }
    }
    @Test public void changedVerifiedMinecraftUuidIsBlockedAndRetainsOriginalProfileAndRotatedRefresh()throws Exception {
        Fixture fixture=new Fixture();fixture.endpoints.profileId=OTHER_UUID;States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.restore();states.finished();states.neverReady();assertFalse(auth.snapshot().profileVerified);
            assertEquals("reauthentication",auth.snapshot().status);assertNull(auth.snapshot().uuid);
            assertEquals("FAIL",auth.snapshot().stageResults.get("MINECRAFT PROFILE"));
            assertProfileAndCredential(fixture,NEW_REFRESH);
        }
    }
    @Test public void questProfileContinuityTreatsHexCaseAndHyphensAsTheSameUuid()throws Exception {
        Fixture fixture=new Fixture();fixture.endpoints.profileId="12345678-1234-1234-1234-123456789ABC";States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.restore();states.finished();assertTrue(auth.snapshot().ready());
            assertEquals(UUID,auth.snapshot().uuid.replace("-","").toLowerCase(java.util.Locale.ROOT));
            assertEquals(0,fixture.disk.deletes);
        }
    }
    @Test public void entitlementDenialOrServiceFailureNeverPublishesReadyOrReplacesOwnedProfile()throws Exception {
        for(int status:new int[]{200,401,503}) {
            Fixture fixture=new Fixture();fixture.endpoints.owned=false;fixture.endpoints.ownershipStatus=status;States states=new States();
            try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
                auth.restore();states.finished();states.neverReady();assertFalse(auth.snapshot().javaOwned);assertFalse(auth.snapshot().profileVerified);
                assertEquals("FAIL",auth.snapshot().stageResults.get("ENTITLEMENTS"));
                assertFalse(fixture.endpoints.calls.contains(MicrosoftConfig.PROFILE));assertProfileAndCredential(fixture,NEW_REFRESH);
            }
        }
    }
    @Test public void rejectedQuestRefreshRetainsEncryptedAccountAndStopsBeforeXbox()throws Exception {
        for(String error:new String[]{"invalid_grant","interaction_required","consent_required","login_required"}) {
            Fixture fixture=new Fixture();byte[] previous=fixture.disk.bytes.clone();fixture.endpoints.tokenError=error;States states=new States();
            try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
                auth.restore();states.finished();states.neverReady();assertEquals("reauthentication",auth.snapshot().status);
                assertEquals("FAIL",auth.snapshot().stageResults.get("TOKEN REFRESH"));assertEquals(1,fixture.endpoints.calls.size());
                assertArrayEquals(previous,fixture.disk.bytes);assertProfileAndCredential(fixture,OLD_REFRESH);
            }
        }
    }
    @Test public void defaultPolicyStillRejectsChangedSubjectAndClearsRevokedRefresh()throws Exception {
        for(boolean revoked:new boolean[]{false,true}) {
            Fixture fixture=new Fixture();if(revoked)fixture.endpoints.tokenError="invalid_grant";States states=new States();
            try(MicrosoftAuth auth=new MicrosoftAuth(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
                auth.restore();states.finished();states.neverReady();assertEquals("reauthentication",auth.snapshot().status);
                assertEquals("FAIL",auth.snapshot().stageResults.get(revoked?"TOKEN REFRESH":"XSTS"));
                assertNull(fixture.disk.bytes);assertEquals(1,fixture.disk.deletes);
            }
        }
    }
    @Test public void explicitReconnectRetainsAccountUntilSameProfileIsFullyVerified()throws Exception {
        Fixture fixture=new Fixture();byte[] previous=fixture.disk.bytes.clone();fixture.endpoints.holdProfile=true;States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.start(new MicrosoftConfig(SecureVaultTest.ID,"consumers","Synthetic Publisher"));
            assertTrue(states.waiting.await(3,TimeUnit.SECONDS));assertArrayEquals(previous,fixture.disk.bytes);
            assertTrue(fixture.endpoints.profileEntered.await(4,TimeUnit.SECONDS));assertFalse(auth.snapshot().ready());
            assertArrayEquals(previous,fixture.disk.bytes);assertProfileAndCredential(fixture,OLD_REFRESH);
            fixture.endpoints.profileRelease.countDown();states.finished();assertTrue(auth.snapshot().ready());
            assertProfileAndCredential(fixture,NEW_REFRESH);
        }
    }
    @Test public void reconnectToAnotherProfileCannotSilentlyReplaceExistingAccount()throws Exception {
        Fixture fixture=new Fixture();byte[] previous=fixture.disk.bytes.clone();fixture.endpoints.profileId=OTHER_UUID;States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.start(new MicrosoftConfig(SecureVaultTest.ID,"consumers","Synthetic Publisher"));states.finished();states.neverReady();
            assertEquals("FAIL",auth.snapshot().stageResults.get("MINECRAFT PROFILE"));
            assertArrayEquals(previous,fixture.disk.bytes);assertProfileAndCredential(fixture,OLD_REFRESH);
        }
    }
    @Test public void reconnectWithoutEntitlementRetainsExistingEncryptedAccount()throws Exception {
        Fixture fixture=new Fixture();byte[] previous=fixture.disk.bytes.clone();fixture.endpoints.owned=false;States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.start(new MicrosoftConfig(SecureVaultTest.ID,"consumers","Synthetic Publisher"));states.finished();states.neverReady();
            assertEquals("FAIL",auth.snapshot().stageResults.get("ENTITLEMENTS"));
            assertArrayEquals(previous,fixture.disk.bytes);assertProfileAndCredential(fixture,OLD_REFRESH);
        }
    }
    @Test public void cancelledReconnectRetainsExistingEncryptedAccount()throws Exception {
        Fixture fixture=new Fixture();byte[] previous=fixture.disk.bytes.clone();States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.start(new MicrosoftConfig(SecureVaultTest.ID,"consumers","Synthetic Publisher"));
            assertTrue(states.waiting.await(3,TimeUnit.SECONDS));auth.cancel();assertEquals("cancelled",auth.snapshot().status);
            states.neverReady();assertArrayEquals(previous,fixture.disk.bytes);assertProfileAndCredential(fixture,OLD_REFRESH);
        }
    }
    @Test public void explicitSignOutRemainsTheOnlyQuestAuthActionThatRemovesValidAccount()throws Exception {
        Fixture fixture=new Fixture();CountDownLatch removed=new CountDownLatch(1);
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),s->{if(s.status.equals("disconnected"))removed.countDown();},()->fixture.endpoints,System::currentTimeMillis)) {
            auth.signOut();assertTrue(removed.await(3,TimeUnit.SECONDS));assertNull(fixture.disk.bytes);assertEquals(1,fixture.disk.deletes);
        }
    }
    @Test public void firstQuestNonOwnerPersistsWithoutEphemeralIdentityAndRemainsUnplayable()throws Exception {
        Fixture fixture=new Fixture();fixture.disk.bytes=null;fixture.endpoints.owned=false;States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.start(new MicrosoftConfig(SecureVaultTest.ID,"consumers","Synthetic Publisher"));states.finished();states.neverReady();
            assertEquals("connected",auth.snapshot().status);assertTrue(auth.snapshot().microsoftConnected);assertFalse(auth.snapshot().javaOwned);
            JSONObject saved=fixture.persisted();assertFalse(saved.getBoolean("javaOwned"));assertFalse(saved.has("uuid"));assertFalse(saved.has("username"));
            assertFalse(saved.has("microsoftSubject"));assertEquals(MicrosoftAuth.QUEST_IDENTITY_POLICY,saved.getString("microsoftIdentityPolicy"));
        }
    }
    @Test public void legacyNonOwnerMigratesAcrossEncryptedRestartWithoutInventingProfile()throws Exception {
        Fixture fixture=new Fixture();fixture.endpoints.owned=false;
        JSONObject nonowner=legacy().put("javaOwned",false).put("profileVerified",false);nonowner.remove("uuid");nonowner.remove("username");
        new SecureVault(fixture.disk,fixture.keys,new SecureVault.Memory()).save(nonowner);States states=new States();
        try(MicrosoftAuth auth=MicrosoftAuth.forQuest(fixture.restart(),states,()->fixture.endpoints,System::currentTimeMillis)) {
            auth.restore();states.finished();states.neverReady();assertEquals("connected",auth.snapshot().status);
            assertTrue(auth.snapshot().microsoftConnected);assertFalse(auth.snapshot().javaOwned);assertFalse(auth.snapshot().profileVerified);
            JSONObject migrated=fixture.persisted();assertEquals(MicrosoftAuth.QUEST_IDENTITY_POLICY,migrated.getString("microsoftIdentityPolicy"));
            assertEquals(NEW_REFRESH,migrated.getString("refresh"));assertFalse(migrated.has("microsoftSubject"));
            assertFalse(migrated.has("uuid"));assertFalse(migrated.has("username"));assertFalse(migrated.has("minecraft"));
            assertEquals(0,fixture.disk.deletes);assertEquals(0,fixture.keys.creations);
        }
    }
    @Test public void questMarkerDoesNotBypassRefreshConfigurationOrProfileValidation()throws Exception {
        Fixture fixture=new Fixture();SecureVault vault=fixture.restart();byte[] previous=fixture.disk.bytes.clone();
        for(int kind=0;kind<5;kind++) {
            JSONObject invalid=legacy().put("microsoftIdentityPolicy",MicrosoftAuth.QUEST_IDENTITY_POLICY);invalid.remove("microsoftSubject");
            if(kind==0)invalid.put("refresh","");else if(kind==1)invalid.put("clientId","not-a-public-client-id");
            else if(kind==2)invalid.put("uuid","invalid-profile-id");else if(kind==3)invalid.put("microsoftIdentityPolicy","UNKNOWN_POLICY");
            else invalid.put("microsoftSubject","malformed-legacy-subject");
            assertThrows(SecureVault.StorageFailure.class,()->vault.save(invalid));assertArrayEquals(previous,fixture.disk.bytes);
        }
        JSONObject unowned=new JSONObject().put("refresh",OLD_REFRESH).put("clientId",SecureVaultTest.ID).put("authority","consumers").put("javaOwned",false);
        assertThrows("Default-policy nonowner metadata still requires its original subject",SecureVault.StorageFailure.class,()->vault.save(unowned));
        assertArrayEquals(previous,fixture.disk.bytes);assertProfileAndCredential(fixture,OLD_REFRESH);
    }
    @Test public void questUiUsesOptInPolicyAndReconnectDoesNotSignOut()throws Exception {
        String root=System.getProperty("spudzware.project.root");assertNotNull(root);
        String source=new String(Files.readAllBytes(Paths.get(root,"native/quest/src/main/java/net/spudzware/launcher/quest/QuestActivity.java")),StandardCharsets.UTF_8);
        assertTrue(source.contains("auth=MicrosoftAuth.forQuest(new SecureVault(this)"));
        int start=source.indexOf("case 332:"),end=source.indexOf("break;",start);assertTrue(start>=0&&end>start);
        String action=source.substring(start,end);assertTrue(action.contains("auth.start(settings.microsoft())"));
        assertFalse(action.contains("signOut"));assertFalse(action.contains("clear("));
        assertTrue(source.contains("button(c,332,\"RECONNECT MICROSOFT\""));
        assertTrue(source.contains("case 11:auth.signOut()"));assertTrue(source.contains("\"SIGN OUT OF MICROSOFT\""));
    }
}
