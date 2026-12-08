package net.spudzware.launcher.mobile;
import android.app.Application;

/** Optional presence is idle in service-only processes and never owns a game Activity. */
public final class PhoneApplication extends Application {
    @Override public void onCreate(){super.onCreate();PhoneDiscordPresence.install(this);}
}
