package net.spudzware.nativecore;
import org.junit.Test;
import static org.junit.Assert.*;
public final class PhoneLaunchStatusTest {
    private MicrosoftAuth.Snapshot state(String status,String stage,boolean owned,long expiry){return new MicrosoftAuth.Snapshot(status,"fixture",null,0,"Player_1","12345678123412341234123456789abc",stage,"",true,owned,owned,expiry);}
    @Test public void silentRefreshIsProgressAndNotALaunchFailure(){MicrosoftAuth.Snapshot s=state("authorizing","xsts",false,0);assertFalse(PhoneLaunchStatus.terminal(s));assertTrue(PhoneLaunchStatus.text(s).contains("XSTS"));}
    @Test public void expiredOrReauthenticationIsTerminalInsteadOfHanging(){assertTrue(PhoneLaunchStatus.terminal(state("reauthentication","refresh",true,0)));assertTrue(PhoneLaunchStatus.terminal(state("connected","complete",true,0)));}
    @Test public void accountWithoutOwnershipCannotRemainOnCheckingScreen(){assertTrue(PhoneLaunchStatus.terminal(state("connected","entitlements",false,System.currentTimeMillis()+60000)));}
    @Test public void verifiedAccountWaitsForDisplayWithoutPretendingJavaHasStarted(){MicrosoftAuth.Snapshot s=state("connected","complete",true,System.currentTimeMillis()+60000);assertFalse(PhoneLaunchStatus.terminal(s));assertTrue(PhoneLaunchStatus.text(s).contains("Waiting for the game display"));}
}
