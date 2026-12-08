package net.spudzware.launcher.mobile.hosting;

import android.content.Context;
import org.json.JSONObject;
import java.io.IOException;
import java.util.UUID;

/** Existing SPUDZWARE email/session API and encrypted storage; independent of Microsoft. */
public final class ServiceAccount implements AutoCloseable {
    // The production website has no device-link approval page. Keep old protocol
    // source for continuation, but never request a code or assume an approval URL.
    public static final boolean WEBSITE_LINK_AVAILABLE=false;
    private final ServiceCredentials store;private final String device;private final String deviceName;private HostHttp http=new HostHttp();
    private final boolean phone;private String secret;private long expires,next;private int interval=5;private boolean closed;
    public ServiceAccount(Context context){phone=net.spudzware.nativecore.Platform.detect(context.getPackageName())==net.spudzware.nativecore.Platform.ANDROID;store=new ServiceCredentials(context);deviceName=net.spudzware.nativecore.Platform.detect(context.getPackageName())==net.spudzware.nativecore.Platform.QUEST?"Meta Quest SPUDZWARE":"Android SPUDZWARE";android.content.SharedPreferences prefs=context.getSharedPreferences("spudzware-services",0);String id=prefs.getString("deviceId",null);if(id==null){id=UUID.randomUUID().toString();prefs.edit().putString("deviceId",id).apply();}device=id;}
    public String deviceId(){return device;}
    public JSONObject account() throws Exception {JSONObject value=store.read();return value==null?null:value.getJSONObject("account");}
    public String token() throws Exception {JSONObject value=store.read();if(value==null)throw new IOException("Connect your SPUDZWARE account to use launcher services.");String token=value.getString("token");HostHttp.credential(token);return token;}
    public JSONObject request(String path,String method,JSONObject value) throws Exception {try(HostHttp request=new HostHttp()){return request.api(path,method,value,token());}}
    public JSONObject login(String address,char[] password) throws Exception {
        JSONObject body=null,response=null;HostHttp request=null;String phase="request";
        try {
            String email=net.spudzware.nativecore.ServiceLoginPolicy.email(address);net.spudzware.nativecore.ServiceLoginPolicy.password(password);
            synchronized(this){if(closed||Thread.currentThread().isInterrupted())throw new IOException("SPUDZWARE sign-in cancelled.");cancelLink();http=new HostHttp();request=http;}
            body=new JSONObject().put("email",email).put("password",new String(password));
            response=request.api(net.spudzware.nativecore.ServiceLoginPolicy.LOGIN_PATH,"POST",body,null);
            phase="response";String token=response.getString("token");HostHttp.credential(token);JSONObject user=response.getJSONObject("user");
            String id=net.spudzware.nativecore.ServiceLoginPolicy.identity(user.getString("id"));
            String name=email;for(String key:new String[]{"displayName","name","username"})if(user.has(key)&&!user.isNull(key)){name=user.getString(key);break;}
            JSONObject safe=new JSONObject().put("id",id).put("name",net.spudzware.nativecore.ServiceLoginPolicy.name(name)).put("email",email).put("deviceName",deviceName);
            phase="save";synchronized(this){if(closed||request!=http||Thread.currentThread().isInterrupted())throw new IOException("SPUDZWARE sign-in cancelled.");store.save(new JSONObject().put("token",token).put("account",safe));}
            return safe;
        }catch(HostHttp.ServiceError e){throw new IOException(e.status==401||e.status==403?"SPUDZWARE sign-in was refused. Check your SPUDZWARE email and password.":"SPUDZWARE sign-in unavailable (HTTP "+e.status+").");}
        catch(Exception e){String failure="SPUDZWARE sign-in failed or timed out. No plaintext session was saved.";
            if(phone)failure=phase.equals("save")?"SPUDZWARE secure session save failed. Android could not save the account securely. No plaintext session was saved.":phase.equals("response")?"SPUDZWARE returned an invalid account response. No new session was saved.":net.spudzware.nativecore.PhoneAccountFailure.message("SPUDZWARE","SIGN IN",e);
            throw new IOException(Thread.currentThread().isInterrupted()?"SPUDZWARE sign-in cancelled.":failure);}
        finally{if(password!=null)java.util.Arrays.fill(password,'\0');if(body!=null)body.remove("password");if(response!=null)response.remove("token");if(request!=null)request.close();}
    }
    public synchronized void cancelLogin(){cancelLink();http=new HostHttp();}
    public JSONObject startLink() throws Exception {
        if(!WEBSITE_LINK_AVAILABLE)throw new IOException("SPUDZWARE website linking is unavailable. Use SPUDZWARE account sign-in.");
        cancelLink();HostHttp request; synchronized(this){if(closed)throw new IOException("Account page closed.");http=new HostHttp();request=http;}
        JSONObject response=request.api("/api/launcher/link/start","POST",new JSONObject().put("deviceId",device).put("deviceName",deviceName),null);
        String pending=response.getString("linkId"),code=response.getString("code");long seconds=response.getLong("expiresInSeconds");
        String verification=response.getString("verificationUrl");java.net.URI uri=new java.net.URI(verification);
        if(!response.optBoolean("ok")||!pending.matches("[A-Za-z0-9_-]{32,512}")||!code.matches("SPUD-[A-Z0-9-]{3,19}")||!"https".equals(uri.getScheme())||!"spudzware.net".equals(uri.getHost())||uri.getUserInfo()!=null||uri.getFragment()!=null||(uri.getPort()!=-1&&uri.getPort()!=443)||seconds<1||seconds>600)throw new IOException("Invalid SPUDZWARE device-link response.");
        synchronized(this){if(closed||http!=request)throw new IOException("SPUDZWARE link cancelled.");secret=pending;interval=Math.max(5,Math.min(30,response.optInt("interval",5)));expires=System.currentTimeMillis()+seconds*1000;next=0;}
        return new JSONObject().put("code",code).put("verificationUrl",verification).put("expiresAt",expires).put("interval",interval);
    }
    public JSONObject pollLink() throws Exception {
        String pending;HostHttp request;synchronized(this){if(secret==null)throw new IOException("No SPUDZWARE link is pending.");if(System.currentTimeMillis()>=expires){secret=null;return new JSONObject().put("status","expired");}if(System.currentTimeMillis()<next)return new JSONObject().put("status","pending");pending=secret;request=http;next=System.currentTimeMillis()+interval*1000L;}
        JSONObject response;try{response=request.api("/api/launcher/link/status","POST",new JSONObject().put("linkId",pending),null);}catch(HostHttp.ServiceError e){if(e.status==429){synchronized(this){interval=Math.min(30,interval+5);next=System.currentTimeMillis()+interval*1000L;}return new JSONObject().put("status","pending");}throw e;}
        synchronized(this){if(secret==null||!pending.equals(secret)||request!=http||closed)throw new IOException("SPUDZWARE link cancelled.");String status=response.getString("status");
            if(status.equals("approved")){JSONObject account=response.getJSONObject("account");String email=account.getString("email");if(email.length()>254||!email.contains("@")||email.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid linked account.");String id=account.optString("id",email.toLowerCase(java.util.Locale.ROOT));if(id.isEmpty()||id.length()>254||id.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid linked account identity.");String name=account.optString("displayName",email);if(name.length()>128||name.chars().anyMatch(Character::isISOControl))throw new IOException("Invalid linked account name.");JSONObject safe=new JSONObject().put("id",id).put("name",name).put("email",email);store.save(new JSONObject().put("token",response.getString("sessionToken")).put("account",safe));secret=null;return new JSONObject().put("status","approved").put("account",safe);}
            if(status.equals("expired")||status.equals("cancelled")){secret=null;return new JSONObject().put("status",status);}if(!status.equals("pending"))throw new IOException("Unknown SPUDZWARE link state.");return new JSONObject().put("status","pending");}
    }
    public synchronized void cancelLink(){secret=null;http.close();}
    public synchronized void signOut(){cancelLink();store.clear();}
    @Override public synchronized void close(){closed=true;cancelLink();}
}
