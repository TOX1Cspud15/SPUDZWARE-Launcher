package net.spudzware.nativecore;
/** Pure lifecycle policy. Device focus and actual MediaPlayer execution require headset acceptance. */
public final class AudioPolicy {
    private AudioPolicy(){}
    public static boolean audible(boolean enabled,boolean resumed,boolean xrFocused,boolean focus,boolean launching){return enabled&&resumed&&xrFocused&&focus&&!launching;}
    public static float volume(int percent){return Math.max(0,Math.min(100,percent))/100f;}
    public static String track(String value){if(value==null||!value.matches("[a-z0-9_-]{1,64}\\.(wav|ogg)"))throw new IllegalArgumentException("Invalid ambient track name.");return "audio/"+value;}
}
