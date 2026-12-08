package net.spudzware.nativecore;

/** Bundled public production configuration; Microsoft credentials never visit ServerPC. */
public final class ProductionConfig {
    private ProductionConfig() {}
    public static final String API_ORIGIN="https://api.spudzware.net";
    public static final String MICROSOFT_CLIENT_ID="bc47c2df-bfa1-4ae4-8968-51e5a424ac21";
    public static final String MICROSOFT_AUTHORITY="consumers";
    public static final String SERVERS_PATH="/api/launcher/local-host/servers";
    public static final String MINECRAFT_MANIFEST="https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    public static final String VIVECRAFT_VERSIONS="https://api.modrinth.com/v2/project/wGoQDPN5/version";
    public static void validate(String origin,String clientId,String authority) {
        if(!API_ORIGIN.equals(origin)||!MICROSOFT_CLIENT_ID.equals(clientId)||!MICROSOFT_AUTHORITY.equals(authority))
            throw new IllegalArgumentException("Bundled application configuration is invalid. Install a current SPUDZWARE build.");
        new MicrosoftConfig(clientId,authority,"Bundled production");
    }
    public static void validate(){validate(API_ORIGIN,MICROSOFT_CLIENT_ID,MICROSOFT_AUTHORITY);}
}
