package net.spudzware.nativecore;
import java.util.*;
/** Focused actual navigation/version/config policy, no authentication fixtures rerun. */
public final class QuestFlowProbe {
    private static int count;private static void check(boolean value){if(!value)throw new AssertionError("Check "+(count+1));count++;}
    public static void main(String[] args){
        QuestNavigation nav=new QuestNavigation();check(nav.back().equals("Home"));check(nav.go("Account").equals("Account"));nav.go("SPUDZWARE Account");nav.go("SPUDZWARE Keyboard");check(nav.back().equals("SPUDZWARE Account"));check(nav.back().equals("Account"));check(nav.back().equals("Home"));nav.go("Mod Manager");nav.go("Review Downloads");check(nav.back().equals("Mod Manager"));nav.go("Home");check(nav.back().equals("Home"));
        check(QuestVersionPolicy.latestCompatible(Collections.emptyList())==-1);check(QuestVersionPolicy.latestCompatible(Arrays.asList(VRCompatibilityResolver.Result.VIVECRAFT_PC_COMPATIBLE,VRCompatibilityResolver.Result.QUEST_RUNTIME_REQUIRED))==-1);check(QuestVersionPolicy.latestCompatible(Arrays.asList(VRCompatibilityResolver.Result.QUEST_RUNTIME_REQUIRED,VRCompatibilityResolver.Result.QUEST_OPENXR_COMPATIBLE,VRCompatibilityResolver.Result.QUEST_OPENXR_COMPATIBLE))==1);check(!QuestVersionPolicy.usable(VRCompatibilityResolver.Result.VIVECRAFT_PC_COMPATIBLE));check(QuestVersionPolicy.usable(VRCompatibilityResolver.Result.QUEST_OPENXR_COMPATIBLE));
        MicrosoftConfig c=MicrosoftConfig.resolve(false,false,"","consumers","bc47c2df-bfa1-4ae4-8968-51e5a424ac21","consumers");check(c.clientId.equals("bc47c2df-bfa1-4ae4-8968-51e5a424ac21"));check(c.endpoint("devicecode").equals("https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"));check(c.endpoint("token").equals("https://login.microsoftonline.com/consumers/oauth2/v2.0/token"));
        System.out.println("PASS: "+count+" Quest navigation/usable-version/public-config checks; physical headset acceptance not run.");
    }
}
