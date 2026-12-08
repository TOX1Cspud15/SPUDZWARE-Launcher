package net.spudzware.launcher.quest;
import android.app.Application;
/** Optional application services; does not participate in the game handoff. */
public final class QuestApplication extends Application {
    @Override public void onCreate(){super.onCreate();if(getPackageName().equals(Application.getProcessName()))QuestDiscordPresence.install(this);}
}
