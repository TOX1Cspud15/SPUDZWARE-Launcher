package net.spudzware.nativecore;

import org.json.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Native direct-to-Microsoft device flow. No ServerPC dependency or token forwarding. */
public final class MicrosoftAuth implements AutoCloseable {
    public static final String QUEST_IDENTITY_POLICY="QUEST_VERIFIED_PROFILE";
    public interface Transport {
        Response request(String url,String method,String body,String contentType,String bearer) throws Exception;
        void cancel();
    }
    public interface Vault { void save(JSONObject value) throws Exception; JSONObject read() throws Exception; void clear() throws Exception; }
    public interface Listener { void changed(Snapshot state); }
    public interface Clock { long millis(); }
    public static final class Response {
        public final int status;public final JSONObject json;
        public Response(int status,JSONObject json){this.status=status;this.json=json;}
        @Override public String toString(){return "Account response [redacted] HTTP "+status;}
    }
    public static final class Snapshot {
        public final String status,message,userCode,verificationUri,verificationUriComplete,username,uuid,stage,problem;
        public final long expiresAt,sessionExpiresAt;
        public final boolean microsoftConnected,javaOwned,profileVerified;
        public String skinUrl="";
        public java.util.Map<String,String> stageResults=java.util.Collections.emptyMap();
        Snapshot(String state,String text,AuthProtocol.Grant grant,long expiry,String name,String id,String stage,String problem,boolean microsoft,boolean owned,boolean verified,long sessionExpiry) {
            status=state;message=text;userCode=grant==null?null:grant.userCode;
            verificationUri=grant==null?null:grant.verificationUri;
            verificationUriComplete=grant==null?null:grant.verificationUriComplete;
            expiresAt=expiry;username=name;uuid=id;
            this.stage=stage;this.problem=problem;microsoftConnected=microsoft;javaOwned=owned;profileVerified=verified;sessionExpiresAt=sessionExpiry;
        }
        public boolean ready(){return status.equals("connected")&&microsoftConnected&&javaOwned&&profileVerified&&username!=null&&uuid!=null&&sessionExpiresAt>System.currentTimeMillis();}
        @Override public String toString(){return "Microsoft account status: "+status;}
    }
    private final Vault vault;private final Listener listener;private final Supplier<Transport> factory;private final Clock clock;private final boolean questContinuity,phoneRecovery;private int pollNetworkFailures;
    private final ScheduledExecutorService worker=Executors.newSingleThreadScheduledExecutor();
    private final Object gate=new Object();private long generation;private boolean closed;
    private volatile Transport transport;private ScheduledFuture<?> poll,expiryTask;
    private AuthProtocol.Grant grant;private MicrosoftConfig config;private long deadline,interval;
    private final java.util.Map<String,String> stages=new java.util.LinkedHashMap<>();
    private String expectedUuid,expectedSubject,skinUrl="";
    private String chainStage="idle",problem="";private boolean microsoftConnected,javaOwned,profileVerified;private long sessionExpiresAt;
    private volatile Snapshot state=new Snapshot("disconnected","Not Connected",null,0,null,null,"idle","",false,false,false,0);
    private boolean phoneForeground=true;
    public MicrosoftAuth(Vault vault,Listener listener){this(vault,listener,AuthHttp::new,System::currentTimeMillis);}
    public MicrosoftAuth(Vault vault,Listener listener,Supplier<Transport> factory,Clock clock){this(vault,listener,factory,clock,false);}
    private MicrosoftAuth(Vault vault,Listener listener,Supplier<Transport> factory,Clock clock,boolean questContinuity){this(vault,listener,factory,clock,questContinuity,false);}
    private MicrosoftAuth(Vault vault,Listener listener,Supplier<Transport> factory,Clock clock,boolean questContinuity,boolean phoneRecovery){this.vault=vault;this.listener=listener;this.factory=factory;this.clock=clock;this.questContinuity=questContinuity;this.phoneRecovery=phoneRecovery;}
    public static MicrosoftAuth forPhone(Vault vault,Listener listener){return forPhone(vault,listener,AuthHttp::new,System::currentTimeMillis);}
    public static MicrosoftAuth forPhone(Vault vault,Listener listener,Supplier<Transport> factory,Clock clock){return new MicrosoftAuth(vault,listener,factory,clock,true,true);}
    public static MicrosoftAuth forQuest(Vault vault,Listener listener){return forQuest(vault,listener,AuthHttp::new,System::currentTimeMillis);}
    public static MicrosoftAuth forQuest(Vault vault,Listener listener,Supplier<Transport> factory,Clock clock){return new MicrosoftAuth(vault,listener,factory,clock,true);}
    public Snapshot snapshot(){return state;}
    private void submit(Runnable task){synchronized(gate){if(!closed)worker.execute(task);}}
    private void publish(long attempt,String status,String text,String name,String id) {
        Snapshot next;
        synchronized(gate){if(closed||generation!=attempt)return;next=new Snapshot(status,text,grant,deadline,name,id,chainStage,problem,microsoftConnected,javaOwned,profileVerified,sessionExpiresAt);next.skinUrl=skinUrl;next.stageResults=java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(stages));state=next;}
        listener.changed(next);
    }
    private void check(long attempt) throws Exception {synchronized(gate){if(closed||generation!=attempt)throw new Exception("Microsoft sign-in cancelled.");}}
    private long reset() {
        synchronized(gate){generation++;if(transport!=null)transport.cancel();transport=null;
            if(poll!=null)poll.cancel(true);if(expiryTask!=null)expiryTask.cancel(true);
            poll=null;expiryTask=null;pollNetworkFailures=0;stages.clear();for(String stage:new String[]{"MICROSOFT OAUTH","XBOX LIVE","XSTS","MINECRAFT SERVICES LOGIN","ENTITLEMENTS","MINECRAFT PROFILE","SECURE SESSION SAVE","SECURE SESSION LOAD","TOKEN REFRESH","SECURE SESSION DELETE"})stages.put(stage,"NOT RUN");expectedUuid=null;expectedSubject=null;skinUrl="";if(grant!=null)grant.clear();grant=null;deadline=0;chainStage="idle";problem="";microsoftConnected=false;javaOwned=false;profileVerified=false;sessionExpiresAt=0;return generation;}
    }
    public void cancel(){long id=reset();publish(id,"cancelled","Microsoft sign-in cancelled.",null,null);}
    public void start(MicrosoftConfig configuration) {
        if(configuration==null){long id=reset();publish(id,"error",MicrosoftConfig.NOT_CONFIGURED,null,null);return;}
        long id=reset();config=configuration;chainStage="oauth";publish(id,"requesting","Requesting Microsoft sign-in code…",null,null);
        submit(()->{
            try {
                // A reconnect keeps the existing verified profile until the new flow
                // verifies that same Minecraft account. Explicit Sign Out remains separate.
                if(questContinuity){JSONObject existing=vault.read();if(existing!=null&&existing.optBoolean("javaOwned",true)&&existing.has("uuid"))synchronized(gate){check(id);expectedUuid=existing.getString("uuid");}}
                synchronized(gate){check(id);transport=factory.get();}
                Response response=request(id,config.endpoint("devicecode"),"POST",AuthHttp.form("client_id",config.clientId,"scope",MicrosoftConfig.SCOPE),"application/x-www-form-urlencoded",null);
                if(response.status!=200)throw new Exception("Microsoft rejected the device-code request. Check public-client registration and audience.");
                AuthProtocol.Grant received=new AuthProtocol.Grant(response.json);
                synchronized(gate){check(id);grant=received;interval=received.interval;deadline=clock.millis()+received.expiresIn*1000;}
                publish(id,"waiting","Waiting for Microsoft sign-in…",null,null);
                synchronized(gate){check(id);expiryTask=worker.schedule(()->fail(id,"Microsoft sign-in code expired."),received.expiresIn,TimeUnit.SECONDS);}
                schedule(id,interval);
            } catch(Exception error){fail(id,safeFailure(error));}
        });
    }
    private Response request(long id,String url,String method,String body,String type,String bearer) throws Exception {
        check(id);Transport active=transport;if(active==null)throw new Exception("Microsoft sign-in cancelled.");
        Response response=active.request(url,method,body,type,bearer);check(id);return response;
    }
    private void schedule(long id,long seconds){synchronized(gate){if(closed||generation!=id)return;if(phoneRecovery){if(poll!=null)poll.cancel(false);poll=null;if(!phoneForeground)return;}poll=worker.schedule(()->poll(id),seconds,TimeUnit.SECONDS);}}
    /** Phone browser handoff: retain the code/deadline, poll again when the launcher returns. */
    public void phoneForeground(boolean foreground){synchronized(gate){
        if(!phoneRecovery||closed)return;phoneForeground=foreground;
        if(!foreground){if(poll!=null)poll.cancel(false);poll=null;}
        else if(grant!=null&&chainStage.equals("oauth")&&clock.millis()<deadline)schedule(generation,Math.max(1,interval));
    }}
    private void poll(long id) {
        try {
            synchronized(gate){if(phoneRecovery&&!phoneForeground)return;}
            check(id);if(clock.millis()>=deadline)throw new Exception("Microsoft sign-in code expired.");
            Response response=request(id,config.endpoint("token"),"POST",AuthHttp.form("client_id",config.clientId,"grant_type","urn:ietf:params:oauth:grant-type:device_code","device_code",grant.deviceCode),"application/x-www-form-urlencoded",null);
            if(phoneRecovery&&response.status>=500&&response.status<=599&&!response.json.has("error"))throw new TemporaryPollResponse(response.status);
            pollNetworkFailures=0;
            if(response.json.has("error")) {interval=AuthProtocol.pollDelay(response.json.getString("error"),interval);schedule(id,interval);return;}
            if(response.status!=200)throw new Exception("Microsoft rejected sign-in. Try again.");
            String access=AuthProtocol.required(response.json,"access_token",32768), refresh=AuthProtocol.required(response.json,"refresh_token",32768);
            synchronized(gate){check(id);grant.clear();grant=null;if(expiryTask!=null)expiryTask.cancel(false);deadline=0;}
            authorize(id,access,refresh,config);
        } catch(Exception error){if(!recoverPhonePoll(id,error))fail(id,safeFailure(error));}
    }
    private static final class TemporaryPollResponse extends java.io.IOException {
        TemporaryPollResponse(int status){super("Temporary Microsoft polling response HTTP "+status);}
    }
    private boolean recoverPhonePoll(long id,Exception error) {
        long delay;
        synchronized(gate){
            if(!phoneRecovery||closed||generation!=id||!chainStage.equals("oauth")||grant==null||grant.deviceCode==null||clock.millis()>=deadline||
                !(error instanceof TemporaryPollResponse||PhoneAccountFailure.transientNetwork(error)))return false;
            if(!phoneForeground){publish(id,"waiting","Return to SPUDZWARE after Microsoft sign-in; the same code remains active until it expires.",null,null);poll=null;return true;}
            if(pollNetworkFailures>=3)return false;
            delay=Math.min(86400,Math.max(1,interval)*2);
            if(clock.millis()+delay*1000>=deadline)return false;
            interval=delay;pollNetworkFailures++;
        }
        publish(id,"waiting","Microsoft connection interrupted. Retrying this sign-in ("+pollNetworkFailures+"/3); keep the same code.",null,null);
        schedule(id,delay);return true;
    }
    private String safeFailure(Exception error){return phoneRecovery&&error instanceof java.io.IOException?PhoneAccountFailure.message("Microsoft",stageName(chainStage),error):safe(error);}
    private JSONObject json(long id,String endpoint,JSONObject payload) throws Exception {
        Response response=request(id,endpoint,"POST",payload.toString(),"application/json",null);
        if(response.status!=200)throw new Exception(AuthProtocol.serviceError(endpoint,response.status,response.json));return response.json;
    }
    private void authorize(long id,String microsoft,String refresh,MicrosoftConfig origin) throws Exception {
        long chainDeadline=clock.millis()+150000;
        synchronized(gate){check(id);microsoftConnected=true;stages.put("MICROSOFT OAUTH","PASS");chainStage="xbox";}
        publish(id,"authorizing","Microsoft connected · Connecting to Xbox Live…",null,null);
        JSONObject xbox=json(id,MicrosoftConfig.XBOX,new JSONObject().put("Properties",new JSONObject().put("AuthMethod","RPS").put("SiteName","user.auth.xboxlive.com").put("RpsTicket","d="+microsoft)).put("RelyingParty","http://auth.xboxlive.com").put("TokenType","JWT"));
        String xboxToken=AuthProtocol.required(xbox,"Token",32768);
        stage(id,"xsts","Checking Xbox security permissions…");
        JSONObject xsts=json(id,MicrosoftConfig.XSTS,new JSONObject().put("Properties",new JSONObject().put("SandboxId","RETAIL").put("UserTokens",new JSONArray().put(xboxToken))).put("RelyingParty","rp://api.minecraftservices.com/").put("TokenType","JWT"));
        String xstsToken=AuthProtocol.required(xsts,"Token",32768),uhs=AuthProtocol.required(xsts.getJSONObject("DisplayClaims").getJSONArray("xui").getJSONObject(0),"uhs",128);
        // Microsoft documents uhs as specific to this token, not a stable account ID.
        // Quest retains continuity through the verified Minecraft profile below.
        String subject=questContinuity?null:subject(uhs);if(!questContinuity&&expectedSubject!=null&&!expectedSubject.equals(subject)){vault.clear();throw new Exception("Microsoft Account Needs Reauthentication: refreshed Microsoft account changed.");}
        stage(id,"minecraft","Connecting to Minecraft Services…");
        JSONObject mc=json(id,MicrosoftConfig.MINECRAFT,new JSONObject().put("identityToken","XBL3.0 x="+uhs+";"+xstsToken));
        String minecraft=AuthProtocol.required(mc,"access_token",32768);long lifetime=mc.getLong("expires_in");
        if(lifetime<1||lifetime>86400)throw new Exception("Minecraft returned invalid session timing.");
        stage(id,"entitlements","Verifying Minecraft Java ownership…");
        Response ownership=request(id,MicrosoftConfig.ENTITLEMENTS,"GET",null,null,minecraft);
        if(ownership.status!=200)throw new Exception(ownership.status==401?"Microsoft Account Needs Reauthentication":"Minecraft Services could not verify ownership. Try again later.");
        boolean owns=AuthProtocol.ownsJava(ownership.json);
        if(!owns){
            // A restored Java profile must not be replaced by an unowned account record.
            // Keep its rotated credential for a later ownership retry; Play stays blocked.
            if(expectedUuid!=null)throw new Exception("Minecraft Java not owned. Ownership verification failed; saved account retained. Check ownership again.");
            stage(id,"save","Saving Microsoft account securely…");
            JSONObject saved=new JSONObject().put("refresh",refresh).put("minecraft",minecraft).put("expiresAt",clock.millis()+lifetime*1000).put("clientId",origin.clientId).put("authority",origin.authority).put("microsoftSubject",subject).put("javaOwned",false).put("profileVerified",false).put("method","Device Code");
            if(questContinuity)saved.put("microsoftIdentityPolicy",QUEST_IDENTITY_POLICY);
            synchronized(gate){check(id);vault.save(saved);stages.put("ENTITLEMENTS","PASS");stages.put("SECURE SESSION SAVE","PASS");javaOwned=false;profileVerified=false;problem="not_owned";sessionExpiresAt=saved.getLong("expiresAt");chainStage="complete";}
            publish(id,"connected","Microsoft connected. Minecraft: Java Edition ownership is required to play.",null,null);return;
        }
        synchronized(gate){check(id);javaOwned=true;problem="";}
        stage(id,"profile","Loading your Minecraft profile…");
        Response profile=request(id,MicrosoftConfig.PROFILE,"GET",null,null,minecraft);
        if(profile.status!=200)throw new Exception(profile.status==401?"Microsoft Account Needs Reauthentication":"Minecraft Services could not load this Java Edition profile.");
        AuthProtocol.profile(profile.json);
        if(expectedUuid!=null){String expected=expectedUuid.replace("-",""),received=profile.json.getString("id").replace("-","");boolean same=questContinuity?expected.equalsIgnoreCase(received):expected.equals(received);if(!same){if(!questContinuity)vault.clear();throw new Exception("Microsoft Account Needs Reauthentication: refreshed profile changed.");}}
        if(clock.millis()>chainDeadline)throw new Exception("Microsoft sign-in verification timed out.");
        JSONArray skins=profile.json.optJSONArray("skins");if(skins!=null&&skins.length()>0){JSONObject skin=skins.optJSONObject(0);for(int n=0;n<skins.length();n++){JSONObject candidate=skins.optJSONObject(n);if(candidate!=null&&"ACTIVE".equals(candidate.optString("state"))){skin=candidate;break;}}if(skin!=null)skinUrl=publicSkin(skin.optString("url"));}
        stage(id,"save","Saving the verified account securely…");
        JSONObject saved=new JSONObject().put("refresh",refresh).put("minecraft",minecraft).put("expiresAt",clock.millis()+lifetime*1000)
            .put("clientId",origin.clientId).put("authority",origin.authority).put("microsoftSubject",subject).put("javaOwned",true).put("profileVerified",true).put("skinUrl",skinUrl).put("username",profile.json.getString("name")).put("uuid",profile.json.getString("id")).put("method","Device Code");
        if(questContinuity)saved.put("microsoftIdentityPolicy",QUEST_IDENTITY_POLICY);
        synchronized(gate){check(id);vault.save(saved);stages.put("SECURE SESSION SAVE","PASS");profileVerified=true;sessionExpiresAt=saved.getLong("expiresAt");chainStage="complete";}
        publish(id,"connected","Minecraft Java ownership and profile verified",saved.getString("username"),saved.getString("uuid"));
    }
    private void stage(long id,String value,String message) throws Exception {synchronized(gate){check(id);String previous=stageName(chainStage);if(stages.containsKey(previous))stages.put(previous,"PASS");chainStage=value;}publish(id,"authorizing",message,null,null);}
    public void restore(){restore(false);}
    public void checkOwnershipAgain(){restore(true);}
    private void restore(boolean force) {
        long id=reset();chainStage="load";publish(id,"restoring","Restoring secure Microsoft account…",null,null);
        submit(()->{try{
            check(id);JSONObject stored=vault.read();check(id);
            if(stored==null){stages.put("SECURE SESSION LOAD","PASS");publish(id,"disconnected","Not Connected",null,null);return;}
            boolean owned=stored.optBoolean("javaOwned",true);skinUrl=publicSkin(stored.optString("skinUrl"));
            if(owned)AuthProtocol.profile(new JSONObject().put("id",stored.getString("uuid")).put("name",stored.getString("username")));
            if(!owned&&!force&&stored.optLong("expiresAt")>clock.millis()+180000){synchronized(gate){check(id);microsoftConnected=true;javaOwned=false;profileVerified=false;problem="not_owned";sessionExpiresAt=stored.getLong("expiresAt");chainStage="complete";stages.put("SECURE SESSION LOAD","PASS");}publish(id,"connected","Microsoft connected. Minecraft Java not owned.",null,null);return;}
            if(!force&&stored.has("minecraft")&&stored.getLong("expiresAt")>clock.millis()+180000){synchronized(gate){check(id);microsoftConnected=true;javaOwned=true;profileVerified=true;sessionExpiresAt=stored.getLong("expiresAt");stages.put("SECURE SESSION LOAD","PASS");chainStage="complete";}publish(id,"connected","Minecraft Java ownership and profile verified",stored.getString("username"),stored.getString("uuid"));return;}
            stage(id,"refresh","Refreshing the secure Microsoft session…");expectedUuid=owned?stored.getString("uuid"):null;expectedSubject=!questContinuity&&stored.has("microsoftSubject")?stored.getString("microsoftSubject"):null;
            synchronized(gate){check(id);transport=factory.get();}MicrosoftConfig origin=new MicrosoftConfig(stored.getString("clientId"),stored.getString("authority"),"Stored Account");
            Response reply=request(id,origin.endpoint("token"),"POST",AuthHttp.form("client_id",origin.clientId,"grant_type","refresh_token","refresh_token",stored.getString("refresh"),"scope",MicrosoftConfig.SCOPE),"application/x-www-form-urlencoded",null);
            if(reply.json.has("error")){String code=reply.json.getString("error");if(!questContinuity&&java.util.Arrays.asList("invalid_grant","interaction_required","consent_required","login_required").contains(code))vault.clear();AuthProtocol.pollDelay(code,5);}
            if(reply.status!=200)throw new Exception("Microsoft Account Needs Reauthentication");
            String rotated=reply.json.has("refresh_token")?AuthProtocol.required(reply.json,"refresh_token",32768):stored.getString("refresh");
            stage(id,"save","Saving the refreshed credential securely…");
            synchronized(gate){check(id);stored.put("refresh",rotated);if(questContinuity){stored.remove("microsoftSubject");stored.put("microsoftIdentityPolicy",QUEST_IDENTITY_POLICY);}vault.save(stored);stages.put("SECURE SESSION SAVE","PASS");}
            authorize(id,AuthProtocol.required(reply.json,"access_token",32768),rotated,origin);
        }catch(Exception error){fail(id,safeFailure(error));}});
    }
    private static String subject(String uhs)throws Exception{byte[] digest=java.security.MessageDigest.getInstance("SHA-256").digest(uhs.getBytes(java.nio.charset.StandardCharsets.UTF_8));StringBuilder out=new StringBuilder();for(byte b:digest)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();}
    private static String publicSkin(String value){return ContentArtwork.skinUrl(value);}
    public void signOut(){long id=reset();chainStage="delete";submit(()->{try{synchronized(gate){check(id);vault.clear();stages.put("SECURE SESSION DELETE","PASS");}publish(id,"disconnected","Not Connected",null,null);}catch(Exception error){fail(id,"Secure account removal failed. Try again.");}});}
    private void fail(long id,String message){synchronized(gate){if(generation!=id||closed)return;String failed=stageName(chainStage);if(stages.containsKey(failed))stages.put(failed,"FAIL");if(grant!=null)grant.clear();grant=null;deadline=0;if(poll!=null)poll.cancel(false);if(expiryTask!=null)expiryTask.cancel(false);if(transport!=null)transport.cancel();transport=null;String lower=message.toLowerCase(java.util.Locale.ROOT);problem=lower.startsWith("secure session")?"storage":lower.contains("approval")?"approval":lower.contains("not owned")?"not_owned":lower.contains("expired")||lower.contains("reauthentication")?"expired":lower.contains("network")?"network":"services";}publish(id,message.contains("Reauthentication")?"reauthentication":"error",message,null,null);}
    private static String safe(Exception error){
        if(error instanceof SecureVault.StorageFailure)return error.getMessage();
        if(error instanceof java.io.IOException)return "Microsoft network request failed. Check your connection and generate a new code.";
        if(error instanceof JSONException || error instanceof IllegalArgumentException)return "The account service returned an invalid response. Check configuration.";
        String message=error.getMessage();
        if(message!=null&&(message.startsWith("Microsoft")||message.startsWith("Minecraft")||message.startsWith("Xbox")||message.startsWith("The account")))return message;
        return "Microsoft authentication failed. Retry or check secure storage.";
    }
    public static String stageName(String stage){switch(stage){case "oauth":return "MICROSOFT OAUTH";case "xbox":return "XBOX LIVE";case "xsts":return "XSTS";case "minecraft":return "MINECRAFT SERVICES LOGIN";case "entitlements":return "ENTITLEMENTS";case "profile":return "MINECRAFT PROFILE";case "save":return "SECURE SESSION SAVE";case "load":return "SECURE SESSION LOAD";case "refresh":return "TOKEN REFRESH";case "delete":return "SECURE SESSION DELETE";default:return stage.toUpperCase(java.util.Locale.ROOT);}}
    /** Read-only shutdown receipt for an embedded host; never initiates sign-out or alters credentials. */
    public boolean awaitClosed(long timeoutMs)throws InterruptedException{return worker.isShutdown()&&worker.awaitTermination(timeoutMs,TimeUnit.MILLISECONDS);}
    @Override public void close(){reset();synchronized(gate){closed=true;}worker.shutdownNow();}
}
