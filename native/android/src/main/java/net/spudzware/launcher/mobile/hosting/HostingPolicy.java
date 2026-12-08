package net.spudzware.launcher.mobile.hosting;
import android.app.ActivityManager;
import android.content.*;
import android.os.*;
import org.json.JSONObject;
import java.io.IOException;
public final class HostingPolicy {
    public static int safeMaximum(long total,long available){return (int)Math.max(0,Math.min(4096,Math.min(total*40/100,Math.min(total-2048,available-768))));}
    public static void check(int ram,long total,long available,long storage,int battery,boolean charging,int thermal) throws IOException {
        if(total<3072||ram<512||ram>safeMaximum(total,available))throw new IOException("Not enough available RAM. Server RAM: "+ram+" MB; available: "+available+" MB; safe server limit: "+safeMaximum(total,available)+" MB. Keep at least 2 GB for Android and leave 768 MB available beyond the server budget. Minecraft has not started.");
        if(storage<2048)throw new IOException("Not enough storage. Keep at least 2 GB free before hosting.");
        if(thermal>=3)throw new IOException("Device temperature is too high to start hosting. Let it cool down.");
        if(!charging&&battery>=0&&battery<10)throw new IOException("Battery is below 10%. Connect power before hosting.");
    }
    public static JSONObject detect(Context context) throws Exception {
        ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();context.getSystemService(ActivityManager.class).getMemoryInfo(m);Intent b=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        boolean charging=b!=null&&b.getIntExtra(BatteryManager.EXTRA_PLUGGED,0)!=0;int battery=b==null?-1:b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)*100/Math.max(1,b.getIntExtra(BatteryManager.EXTRA_SCALE,100));int thermal=Build.VERSION.SDK_INT>=29?context.getSystemService(PowerManager.class).getCurrentThermalStatus():-1;
        long total=m.totalMem/1048576,free=m.availMem/1048576;return new JSONObject().put("totalMb",total).put("availableMb",free).put("storageMb",new StatFs(context.getFilesDir().getPath()).getAvailableBytes()/1048576).put("battery",battery).put("charging",charging).put("thermal",thermal).put("safeMaximumMb",safeMaximum(total,free));
    }
    /** Reconnecting an existing server allocates no new Java heap. Start safety remains enforced. */
    public static void checkForAction(Context context,String action,int ram) throws Exception {
        if(net.spudzware.launcher.mobile.LocalHostingService.RETRY_CONNECTION.equals(action))return;
        if(!net.spudzware.launcher.mobile.LocalHostingService.START.equals(action)&&!net.spudzware.launcher.mobile.LocalHostingService.RESTART.equals(action))throw new IOException("Unsupported hosting admission action.");
        check(context,ram);
    }
    public static void check(Context c,int ram) throws Exception {JSONObject d=detect(c);check(ram,d.getLong("totalMb"),d.getLong("availableMb"),d.getLong("storageMb"),d.getInt("battery"),d.getBoolean("charging"),d.getInt("thermal"));}
}
