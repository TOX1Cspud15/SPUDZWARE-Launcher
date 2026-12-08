package net.spudzware.nativecore;

import java.util.UUID;

/** Native adapter for the existing publisher variables; no client-secret configuration. */
public final class MicrosoftConfig {
    public static final String NOT_CONFIGURED = "Microsoft authentication is not configured in this build.";
    public static final String SCOPE = "XboxLive.signin offline_access";
    public static final String XBOX = "https://user.auth.xboxlive.com/user/authenticate";
    public static final String XSTS = "https://xsts.auth.xboxlive.com/xsts/authorize";
    public static final String MINECRAFT = "https://api.minecraftservices.com/authentication/login_with_xbox";
    public static final String ENTITLEMENTS = "https://api.minecraftservices.com/entitlements/mcstore";
    public static final String PROFILE = "https://api.minecraftservices.com/minecraft/profile";
    public final String clientId, authority, source;
    public MicrosoftConfig(String id, String audience, String source) {
        if (id == null || id.trim().isEmpty()) throw new IllegalArgumentException(NOT_CONFIGURED);
        UUID uuid = UUID.fromString(id.trim());
        if (uuid.getMostSignificantBits() == 0 && uuid.getLeastSignificantBits() == 0) throw new IllegalArgumentException(NOT_CONFIGURED);
        if (!("consumers".equals(audience) || "common".equals(audience))) throw new IllegalArgumentException("Choose consumers or common for personal Microsoft accounts.");
        this.clientId = uuid.toString(); this.authority = audience; this.source = source;
    }
    public static MicrosoftConfig resolve(boolean development, boolean enabled, String override, String audience, String publisher, String publisherAudience) {
        return development && enabled ? new MicrosoftConfig(override, audience, "Development Override")
                : new MicrosoftConfig(publisher, publisherAudience, "Publisher");
    }
    public String endpoint(String action) {
        if (!(action.equals("devicecode") || action.equals("token"))) throw new IllegalArgumentException("Invalid Microsoft endpoint");
        return "https://login.microsoftonline.com/" + authority + "/oauth2/v2.0/" + action;
    }
}
