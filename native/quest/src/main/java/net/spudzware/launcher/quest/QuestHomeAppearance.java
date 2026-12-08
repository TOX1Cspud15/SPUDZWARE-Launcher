package net.spudzware.launcher.quest;

import android.content.SharedPreferences;

/** Cosmetic launcher preferences only; no instance, game or runtime configuration. */
final class QuestHomeAppearance {
    static final String SIDE="launcherCharacterSide",POSE="launcherCharacterPose";
    static int side(SharedPreferences p){return Math.max(0,Math.min(1,p.getInt(SIDE,1)));}
    static int pose(SharedPreferences p){return Math.max(0,Math.min(2,p.getInt(POSE,0)));}
    static String poseLabel(int value){return new String[]{"Standing on deck","Sitting on deck","Standing on fence"}[Math.max(0,Math.min(2,value))];}
    static void saveSide(SharedPreferences p,int value){p.edit().putInt(SIDE,Math.max(0,Math.min(1,value))).apply();}
    static void savePose(SharedPreferences p,int value){p.edit().putInt(POSE,Math.max(0,Math.min(2,value))).apply();}
}
