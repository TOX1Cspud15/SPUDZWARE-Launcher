package net.spudzware.nativecore.runtime;
import android.app.ActivityManager;
import android.content.Context;
import android.os.Build;
public final class RuntimeDevice {
    public final String abi;public final int api,gles;public final long ramMb;
    public RuntimeDevice(String abi,int api,int gles,long ramMb){this.abi=abi;this.api=api;this.gles=gles;this.ramMb=ramMb;}
    public static RuntimeDevice detect(Context context){ActivityManager am=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);ActivityManager.MemoryInfo m=new ActivityManager.MemoryInfo();am.getMemoryInfo(m);String abi=Build.SUPPORTED_ABIS.length==0?"unknown":Build.SUPPORTED_ABIS[0];return new RuntimeDevice(abi,Build.VERSION.SDK_INT,am.getDeviceConfigurationInfo().reqGlEsVersion,m.totalMem/1048576);}
}
