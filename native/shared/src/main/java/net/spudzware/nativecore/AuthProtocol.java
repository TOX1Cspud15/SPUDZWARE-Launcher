package net.spudzware.nativecore;

import org.json.*;
import java.net.URI;
import java.util.UUID;

/** Pure protocol validation; provider prose and tokens never become diagnostics. */
public final class AuthProtocol {
    public static final class Grant {
        public String deviceCode;
        public final String userCode, verificationUri, verificationUriComplete;
        public final long interval, expiresIn;
        public Grant(JSONObject response) throws Exception {
            deviceCode = required(response, "device_code", 8192);
            userCode = required(response, "user_code", 64);
            verificationUri = verification(response.getString("verification_uri"));
            verificationUriComplete = response.has("verification_uri_complete") ? verification(response.getString("verification_uri_complete")) : null;
            interval = response.optLong("interval", 5); expiresIn = response.getLong("expires_in");
            if (interval < 1 || interval > 86400 || expiresIn < 1 || expiresIn > 86400) throw new Exception("Microsoft returned invalid sign-in timing.");
        }
        public void clear() { deviceCode = null; }
        @Override public String toString() { return "Microsoft Device Code [private data redacted]"; }
    }
    public static String verification(String value) throws Exception {
        URI uri = new URI(value);
        String host = uri.getHost();
        if (!"https".equals(uri.getScheme()) || uri.getUserInfo()!=null || uri.getPort()!=-1 || uri.getFragment()!=null ||
            !("microsoft.com".equals(host) || "www.microsoft.com".equals(host) || "login.microsoftonline.com".equals(host)))
            throw new Exception("Microsoft returned an unexpected device verification address.");
        return value;
    }
    public static long pollDelay(String error, long interval) throws Exception {
        if ("authorization_pending".equals(error)) return interval;
        if ("slow_down".equals(error)) return Math.addExact(interval, 5);
        if ("expired_token".equals(error)) throw new Exception("Microsoft sign-in code expired.");
        if ("authorization_declined".equals(error) || "access_denied".equals(error)) throw new Exception("Microsoft sign-in was declined.");
        if ("invalid_grant".equals(error) || "interaction_required".equals(error) || "consent_required".equals(error) || "login_required".equals(error))
            throw new Exception("Microsoft Account Needs Reauthentication");
        throw new Exception("Microsoft rejected sign-in. Check the public application registration.");
    }
    public static boolean ownsJava(JSONObject value) throws Exception {
        JSONArray items=value.optJSONArray("items");if(items==null)throw new Exception("Minecraft Services returned an invalid entitlement response.");
        for(int i=0;i<items.length();i++){String name=items.getJSONObject(i).optString("name");if(name.equals("game_minecraft")||name.equals("product_minecraft"))return true;}return false;
    }
    public static void ownership(JSONObject value)throws Exception{if(!ownsJava(value))throw new Exception("Minecraft Java is not owned by this Microsoft account.");}
    public static void profile(JSONObject value) throws Exception {
        String id=required(value,"id",36), name=required(value,"name",16);
        if (id.matches("[0-9a-fA-F]{32}")) id=id.substring(0,8)+"-"+id.substring(8,12)+"-"+id.substring(12,16)+"-"+id.substring(16,20)+"-"+id.substring(20);
        UUID parsed=UUID.fromString(id);
        if (parsed.equals(new UUID(0,0)) || !name.matches("[A-Za-z0-9_]{1,16}")) throw new Exception("Minecraft returned an invalid profile.");
    }
    public static String required(JSONObject value,String key,int max) throws Exception {
        String text=value.getString(key);
        if (text.isEmpty() || text.length()>max || text.chars().anyMatch(Character::isISOControl)) throw new Exception("The account service returned an invalid response.");
        return text;
    }
    public static String serviceError(String endpoint,int status,JSONObject body) {
        long code=body.optLong("XErr",0);
        if (endpoint.equals(MicrosoftConfig.XBOX)) return "Xbox Live authentication failed (HTTP "+status+(code>0?", error "+code:"")+"). Check your Xbox profile.";
        if (endpoint.equals(MicrosoftConfig.XSTS)) return "Xbox security authorization failed (XSTS, HTTP "+status+(code>0?", error "+code:"")+"). Check family permissions, age and region.";
        if (endpoint.equals(MicrosoftConfig.MINECRAFT) && status==403) return "Microsoft sign-in succeeded, but Minecraft Services rejected SPUDZWARE Launcher. Minecraft Application ID approval may still be pending. Try again after publisher approval.";
        return "Minecraft Services authentication failed (HTTP "+status+").";
    }
}
