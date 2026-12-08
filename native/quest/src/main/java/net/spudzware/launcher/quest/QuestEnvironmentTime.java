package net.spudzware.launcher.quest;

import android.content.SharedPreferences;

/** Home scenery only. Never part of a Minecraft instance or launch recipe. */
final class QuestEnvironmentTime {
    static final String KEY="launcherEnvironmentTime";
    static final int DAY=0,SUNSET=1,NIGHT=2;
    static int normalize(int value){return value>=DAY&&value<=NIGHT?value:SUNSET;}
    static int preset(SharedPreferences p){
        try{return normalize(p.getInt(KEY,SUNSET));}catch(ClassCastException ignored){return SUNSET;}
    }
    static String label(int value){return new String[]{"Day","Sunset","Night"}[normalize(value)];}
    static void save(SharedPreferences p,int value){p.edit().putInt(KEY,normalize(value)).apply();}
}
