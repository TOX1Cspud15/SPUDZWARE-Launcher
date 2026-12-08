package net.spudzware.nativecore;
import android.content.Context;
import android.content.SharedPreferences;
public final class NativeSettings {
    private final SharedPreferences prefs;private final boolean development;
    public NativeSettings(Context context,boolean development){prefs=context.getSharedPreferences("public-config",Context.MODE_PRIVATE);this.development=development;}
    public MicrosoftConfig microsoft(){ProductionConfig.validate();return MicrosoftConfig.resolve(development&&developerMode(),prefs.getBoolean("microsoft_development_override_enabled",false),prefs.getString("microsoft_client_id",""),prefs.getString("microsoft_authority","consumers"),ProductionConfig.MICROSOFT_CLIENT_ID,ProductionConfig.MICROSOFT_AUTHORITY);}
    public boolean developerMode(){return prefs.getBoolean("developer_mode",false);}
    public String updateChannel(){String value=prefs.getString("update_channel","stable");return java.util.Arrays.asList("stable","beta").contains(value)?value:"stable";}
    public void updateChannel(String value){net.spudzware.nativecore.update.UpdatePolicy.channel(value);prefs.edit().putString("update_channel",value).apply();}
    public void developerMode(boolean enabled){prefs.edit().putBoolean("developer_mode",enabled).apply();if(!enabled)clearOverride();}
    public void saveOverride(boolean enabled,String id,String authority){if(!development||!developerMode())throw new IllegalStateException("Development settings are unavailable in production.");if(enabled)new MicrosoftConfig(id,authority,"Development Override");prefs.edit().putBoolean("microsoft_development_override_enabled",enabled).putString("microsoft_client_id",id).putString("microsoft_authority",authority).apply();}
    public String overrideId(){return prefs.getString("microsoft_client_id","");}
    public boolean snapshotsEnabled(){return prefs.getBoolean("snapshots_enabled",false);}
    public void snapshotsEnabled(boolean enabled){prefs.edit().putBoolean("snapshots_enabled",enabled).apply();}
    public void clearOverride(){prefs.edit().remove("microsoft_client_id").remove("microsoft_authority").putBoolean("microsoft_development_override_enabled",false).apply();}
}
