package net.spudzware.nativecore;
import android.app.ActivityManager;
import android.content.*;
import android.os.*;
import android.opengl.*;
import org.json.JSONObject;

public final class DeviceProfile {
    public static JSONObject detect(Context context) throws Exception {
        ActivityManager manager=(ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo memory=new ActivityManager.MemoryInfo();manager.getMemoryInfo(memory);
        StatFs storage=new StatFs(context.getFilesDir().getAbsolutePath());
        Intent battery=context.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int thermal=Build.VERSION.SDK_INT>=29?((PowerManager)context.getSystemService(Context.POWER_SERVICE)).getCurrentThermalStatus():-1;
        boolean arm64=java.util.Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
        int recommended=(int)Math.max(256,Math.min(2048,memory.availMem/1024/1024*35/100));
        return new JSONObject().put("model",Build.MANUFACTURER+" "+Build.MODEL).put("androidApi",Build.VERSION.SDK_INT)
            .put("abis",new org.json.JSONArray(java.util.Arrays.asList(Build.SUPPORTED_ABIS))).put("gpu",gpu())
            .put("ramMb",memory.totalMem/1024/1024).put("availableRamMb",memory.availMem/1024/1024).put("freeStorageMb",storage.getAvailableBytes()/1024/1024)
            .put("batteryPercent",battery==null?-1:battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1)*100/Math.max(1,battery.getIntExtra(BatteryManager.EXTRA_SCALE,100)))
            .put("thermalState",thermal).put("recommendedRamMb",recommended)
            .put("status",arm64&&Build.VERSION.SDK_INT>=29?"Limited":"Unsupported")
            .put("reason","Native launcher available; Minecraft JVM/graphics integration is not yet installed or verified.");
    }
    private static String gpu() {
        EGLDisplay display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);EGLContext context=EGL14.EGL_NO_CONTEXT;EGLSurface surface=EGL14.EGL_NO_SURFACE;
        try {
            int[] version=new int[2];if(!EGL14.eglInitialize(display,version,0,version,1))return "Unavailable";
            EGLConfig[] configs=new EGLConfig[1];int[] count=new int[1];
            int[] attrs={EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_NONE};
            if(!EGL14.eglChooseConfig(display,attrs,0,configs,0,1,count,0)||count[0]==0)return "Unavailable";
            context=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE},0);
            surface=EGL14.eglCreatePbufferSurface(display,configs[0],new int[]{EGL14.EGL_WIDTH,1,EGL14.EGL_HEIGHT,1,EGL14.EGL_NONE},0);
            if(!EGL14.eglMakeCurrent(display,surface,surface,context))return "Unavailable";
            String renderer=GLES20.glGetString(GLES20.GL_RENDERER);return renderer==null?"Unavailable":renderer;
        }catch(Exception error){return "Unavailable";}
        finally{EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT);if(surface!=EGL14.EGL_NO_SURFACE)EGL14.eglDestroySurface(display,surface);if(context!=EGL14.EGL_NO_CONTEXT)EGL14.eglDestroyContext(display,context);EGL14.eglTerminate(display);}
    }
}
