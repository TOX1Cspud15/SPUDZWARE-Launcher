package net.spudzware.nativecore;
import java.util.*;
/** Manifest release order plus actual resolver results, never a version-number fallback. */
public final class QuestVersionPolicy {
    public static int latestCompatible(List<VRCompatibilityResolver.Result> results){for(int i=0;i<results.size();i++)if(results.get(i)==VRCompatibilityResolver.Result.QUEST_OPENXR_COMPATIBLE)return i;return -1;}
    public static boolean usable(VRCompatibilityResolver.Result result){return result==VRCompatibilityResolver.Result.QUEST_OPENXR_COMPATIBLE;}
}
