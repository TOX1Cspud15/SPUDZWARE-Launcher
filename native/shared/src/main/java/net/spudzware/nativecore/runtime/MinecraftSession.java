package net.spudzware.nativecore.runtime;
import net.spudzware.nativecore.*;
import org.json.*;
import java.io.IOException;
/** The existing Microsoft flow/vault remains the sole game ownership authority. */
public final class MinecraftSession {
    public final String username,uuid,accessToken;public final long expiry;
    private MinecraftSession(JSONObject value)throws Exception {username=value.getString("username");uuid=value.getString("uuid").replace("-","");accessToken=value.getString("minecraft");expiry=value.getLong("expiresAt");if(!username.matches("[A-Za-z0-9_]{1,16}")||!uuid.matches("[a-fA-F0-9]{32}")||accessToken.isEmpty()||accessToken.length()>32768||expiry<=System.currentTimeMillis())throw new IOException("Minecraft session expired. Connect Microsoft again.");}
    public static MinecraftSession from(MicrosoftAuth.Snapshot state,MicrosoftAuth.Vault vault)throws Exception {if(!state.ready())throw new IOException("Connect Microsoft and verify Minecraft Java ownership first.");JSONObject value=vault.read();if(value==null)throw new IOException("Minecraft session unavailable.");MinecraftSession session=new MinecraftSession(value);if(!session.username.equals(state.username)||!session.uuid.equals(state.uuid.replace("-","")))throw new IOException("Minecraft account changed; verify it again.");return session;}
    public String redact(String text){return text.replace(accessToken,"[REDACTED]");}
}
