package net.spudzware.launcher.quest;
import org.junit.Test;
import static org.junit.Assert.*;
public class QuestDiscord4107Test {
    @Test public void noActivityNeverPublishes(){assertFalse(new QuestDiscordPolicy().visible(0));}
    @Test public void gameHandoffRetainsPresenceAndChangesOnlyPlatformState(){QuestDiscordPolicy p=new QuestDiscordPolicy();p.resumed(1,false);p.paused(1,100);assertTrue(p.visible(200));p.resumed(2,true);assertTrue(p.visible(10000));assertTrue(p.playing());}
    @Test public void lateLauncherPauseCannotClearTheNewGameActivity(){QuestDiscordPolicy p=new QuestDiscordPolicy();p.resumed(1,false);p.resumed(2,true);p.paused(1,100);assertTrue(p.visible(10000));}
    @Test public void leavingTheApplicationClearsAfterBoundedHandoffGrace(){QuestDiscordPolicy p=new QuestDiscordPolicy();p.resumed(2,true);p.paused(2,100);assertTrue(p.visible(5099));assertFalse(p.visible(5100));}
    @Test public void launcherReturnReplacesGameState(){QuestDiscordPolicy p=new QuestDiscordPolicy();p.resumed(2,true);p.paused(2,100);p.resumed(1,false);assertTrue(p.visible(10000));assertFalse(p.playing());}
}
