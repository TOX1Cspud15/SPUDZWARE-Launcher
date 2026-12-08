package net.spudzware.launcher.mobile;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhoneStartup4044Test {
    @Test public void restoreAndOwnershipRefreshKeepOnlyInitialScreen(){PhoneStartupPolicy p=new PhoneStartupPolicy();assertTrue(p.waiting());assertFalse(p.accountState("restoring"));assertFalse(p.accountState("authorizing"));assertTrue(p.waiting());assertTrue(p.accountState("connected"));assertFalse(p.waiting());assertFalse(p.accountState("authorizing"));assertFalse(p.waiting());}
    @Test public void noAccountOfflineExpiredAndCancelledAlwaysReleaseNavigation(){for(String s:new String[]{"disconnected","error","reauthentication","cancelled"}){PhoneStartupPolicy p=new PhoneStartupPolicy();assertTrue(s,p.accountState(s));assertFalse(p.waiting());}}
    @Test public void openingAccountNeverRecordsAuthentication(){PhoneStartupPolicy p=new PhoneStartupPolicy();p.accountState("authorizing");p.openAccount();assertFalse(p.waiting());assertFalse(p.accountState("connected"));}
    @Test public void noVisibleActivityNeverPublishes(){assertFalse(new PhoneDiscordPolicy().visible(0));}
    @Test public void handoffAndStalePauseCannotClearResumedActivity(){PhoneDiscordPolicy p=new PhoneDiscordPolicy();p.resumed(1,false);p.paused(1,50);assertTrue(p.visible(1549));assertFalse(p.visible(1550));p.resumed(2,true);p.paused(1,100);assertTrue(p.visible(9000));assertTrue(p.playing());}
    @Test public void destroyWithoutPauseExpiresAndReturnReplacesGameLabel(){PhoneDiscordPolicy p=new PhoneDiscordPolicy();p.resumed(2,true);p.destroyed(2,100);assertFalse(p.visible(100));p.resumed(3,false);assertTrue(p.visible(9000));assertFalse(p.playing());}
}
