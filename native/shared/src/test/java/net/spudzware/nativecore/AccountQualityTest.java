package net.spudzware.nativecore;
import org.junit.Test;
import static org.junit.Assert.*;
import org.json.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;

public final class AccountQualityTest {
    @Test public void expiredOrIncompleteSavedSessionCannotBecomeReady() {
        MicrosoftAuth.Snapshot expired=new MicrosoftAuth.Snapshot("connected","Previously verified",null,0,"QualityPlayer","12345678123412341234123456789abc","complete","",true,true,true,1);
        assertFalse(expired.ready());assertEquals("Authentication expired",AccountPresentation.title(expired));assertTrue(AccountPresentation.detail(expired).contains("Sign in again"));
        MicrosoftAuth.Snapshot incomplete=new MicrosoftAuth.Snapshot("connected","Incomplete",null,0,"QualityPlayer","12345678123412341234123456789abc","complete","",false,true,true,System.currentTimeMillis()+60000);
        assertFalse(incomplete.ready());
    }
    private MicrosoftAuth run(String fault, List<MicrosoftAuth.Snapshot> states) throws Exception {
        NativeAuthTest.MemoryVault vault=new NativeAuthTest.MemoryVault();
        vault.value=new JSONObject().put("refresh","FIXTURE-REFRESH").put("minecraft","FIXTURE-MC").put("expiresAt",0).put("clientId",NativeAuthTest.ID).put("authority","consumers").put("username","QualityPlayer").put("uuid","12345678123412341234123456789abc");
        CountDownLatch finished=new CountDownLatch(1);
        MicrosoftAuth.Transport transport=new MicrosoftAuth.Transport(){
            public MicrosoftAuth.Response request(String u,String method,String body,String contentType,String bearer) throws Exception {
                if(fault.equals("network")&&u.equals(MicrosoftConfig.ENTITLEMENTS))throw new IOException("fixture network offline");
                JSONObject json=new JSONObject();int status=200;
                if(u.endsWith("/token"))json.put("access_token","FIXTURE-MS").put("refresh_token","FIXTURE-ROTATED");
                else if(u.equals(MicrosoftConfig.XBOX))json.put("Token","FIXTURE-XBOX");
                else if(u.equals(MicrosoftConfig.XSTS))json.put("Token","FIXTURE-XSTS").put("DisplayClaims",new JSONObject().put("xui",new JSONArray().put(new JSONObject().put("uhs","42"))));
                else if(u.equals(MicrosoftConfig.MINECRAFT)){if(fault.equals("approval"))status=403;else json.put("access_token","FIXTURE-MC").put("expires_in",3600);}
                else if(u.equals(MicrosoftConfig.ENTITLEMENTS)){if(fault.equals("services"))status=503;else json.put("items",new JSONArray().put(new JSONObject().put("name",fault.equals("not_owned")?"unrelated":"game_minecraft")));}
                else if(u.equals(MicrosoftConfig.PROFILE)){if(fault.equals("profile"))status=404;else json.put("id","12345678123412341234123456789abc").put("name","QualityPlayer");}
                else throw new AssertionError(u);
                return new MicrosoftAuth.Response(status,json);
            }
            public void cancel(){}
        };
        MicrosoftAuth auth=new MicrosoftAuth(vault,s->{states.add(s);if(s.status.equals("connected")||s.status.equals("error")||s.status.equals("reauthentication"))finished.countDown();},()->transport,System::currentTimeMillis);
        auth.restore();assertTrue(finished.await(5,TimeUnit.SECONDS));return auth;
    }
    @Test public void successRequiresBothEntitlementAndRealProfile() throws Exception {
        List<MicrosoftAuth.Snapshot> states=new CopyOnWriteArrayList<>();try(MicrosoftAuth auth=run("success",states)){
            assertTrue(auth.snapshot().ready());assertEquals("QualityPlayer",auth.snapshot().username);assertEquals("12345678-1234-1234-1234-123456789abc",AccountPresentation.uuid(auth.snapshot().uuid));
            List<String> stages=new ArrayList<>();for(MicrosoftAuth.Snapshot s:states){if(!s.stage.equals("complete"))assertFalse(s.ready());if(s.status.equals("authorizing"))stages.add(s.stage);}
            assertEquals(Arrays.asList("refresh","save","xbox","xsts","minecraft","entitlements","profile","save"),stages);
        }
    }
    @Test public void nonOwnerNeverGetsConnectedOrProfile() throws Exception {List<MicrosoftAuth.Snapshot> states=new CopyOnWriteArrayList<>();try(MicrosoftAuth auth=run("not_owned",states)){assertEquals("not_owned",auth.snapshot().problem);assertTrue(auth.snapshot().microsoftConnected);assertFalse(auth.snapshot().javaOwned);assertNull(auth.snapshot().username);assertFalse(auth.snapshot().ready());assertFalse(states.stream().anyMatch(s->s.status.equals("connected")));}}
    @Test public void failedProfileKeepsAccountUnready() throws Exception {try(MicrosoftAuth auth=run("profile",new CopyOnWriteArrayList<>())){assertTrue(auth.snapshot().javaOwned);assertFalse(auth.snapshot().profileVerified);assertFalse(auth.snapshot().ready());assertNull(auth.snapshot().uuid);}}
    @Test public void appidRejectionPreservesMicrosoftConnection() throws Exception {try(MicrosoftAuth auth=run("approval",new CopyOnWriteArrayList<>())){assertTrue(auth.snapshot().microsoftConnected);assertFalse(auth.snapshot().ready());assertEquals("approval",auth.snapshot().problem);assertTrue(AccountPresentation.detail(auth.snapshot()).contains("may still be pending"));}}
    @Test public void networkErrorIsNotNonOwnership() throws Exception {try(MicrosoftAuth auth=run("network",new CopyOnWriteArrayList<>())){assertEquals("network",auth.snapshot().problem);assertFalse(auth.snapshot().ready());assertFalse(AccountPresentation.title(auth.snapshot()).contains("not owned"));}}
    @Test public void serviceOutageIsNotNonOwnership() throws Exception {try(MicrosoftAuth auth=run("services",new CopyOnWriteArrayList<>())){assertEquals("services",auth.snapshot().problem);assertFalse(auth.snapshot().javaOwned);}}
    @Test public void musicHonorsAllFocusAndLifecycleBoundaries(){assertTrue(AudioPolicy.audible(true,true,true,true,false));assertFalse(AudioPolicy.audible(false,true,true,true,false));assertFalse(AudioPolicy.audible(true,false,true,true,false));assertFalse(AudioPolicy.audible(true,true,false,true,false));assertFalse(AudioPolicy.audible(true,true,true,false,false));assertFalse(AudioPolicy.audible(true,true,true,true,true));}
    @Test public void volumesAreBoundedAndCanBeSilent(){assertEquals(0,AudioPolicy.volume(-10),0);assertEquals(0,AudioPolicy.volume(0),0);assertEquals(.25,AudioPolicy.volume(25),.001);assertEquals(1,AudioPolicy.volume(1000),0);}
    @Test public void playlistCannotReadOutsideAudioAssets(){assertEquals("audio/violet_valley.wav",AudioPolicy.track("violet_valley.wav"));for(String value:new String[]{"../track.wav","https://example.test/track.wav","/track.wav","track.mp3","a\\b.ogg","track.ogg?x=1"})assertThrows(IllegalArgumentException.class,()->AudioPolicy.track(value));}
}
